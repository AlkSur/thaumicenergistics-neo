package thaumicenergistics.common.tiles;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.crafting.IInfusionMatrix;
import thaumcraft.api.crafting.IInfusionPedestal;
import thaumcraft.api.research.ResearchApi;
import thaumicenergistics.common.integration.appeng.AEssentiaKey;
import thaumicenergistics.init.ModBlockEntities;
import thaumicenergistics.init.ModItems;

/**
 * Infusion driver: runs an infusion altar for an AE2 pattern provider.
 *
 * <p>A pattern provider facing the driver pushes an infusion pattern into it (the JEI transfer writes the center item
 * first, then the components, then the essentia). The items go straight onto the altar's pedestals: the first one
 * onto the center pedestal under the matrix, the others onto empty pedestals around it. On the next tick the driver
 * starts the infusion as its owner would with a wand, with the owner's research. Essentia in the pattern goes back
 * into the network, and the matrix draws what it needs from the network through the driver (it is an infusion
 * provider too). When the infusion ends, whatever is on the pedestals it filled (the result on the center) goes into
 * the network, where the crafting job picks the result up. Items an unstable infusion throws off the pedestals are
 * put back on empty pedestals.
 *
 * <p>It takes a new pattern only while the matrix is active and idle, the center pedestal is empty and enough
 * pedestals are free; otherwise the provider keeps the pattern and tries again.
 */
public class TileInfusionDriver extends TileInfusionProvider {
    public enum Phase { IDLE, LOADED, INFUSING }

    private static final String NBT_PHASE = "DriverPhase";
    private static final String NBT_PLACED = "DriverPlaced";
    private static final String NBT_THROWN = "DriverItems";
    private static final String NBT_OWNER = "DriverOwner";
    private static final String NBT_OWNER_NAME = "DriverOwnerName";
    private static final String NBT_RESEARCH = "DriverResearch";
    private static final String NBT_STATUS = "DriverStatus";
    private static final String NBT_JOB = "DriverJob";
    private static final String NBT_CANCEL = "DriverCancel";
    private static final int SETTLE_TICKS = 100;
    private static final int CANCEL_TRIES = 60;
    private static final int RECOVER_INTERVAL = 10;

    private Phase phase = Phase.IDLE;
    /** The pedestals this job filled, the center first. */
    private final List<BlockPos> placed = new ArrayList<>();
    /** One of each item placed, to know which thrown items are ours. */
    private final List<ItemStack> placedItems = new ArrayList<>();
    private long loadedAt = -1;
    @Nullable private UUID owner;
    private String ownerName = "";
    /** The owner's completed research, kept while the owner is offline. */
    private final Set<String> ownerResearch = new LinkedHashSet<>();
    private String status = "idle";
    /** The crafting job this pattern belongs to, when a crafting CPU pushed it. After a reload only the id is left. */
    @Nullable private appeng.api.networking.crafting.ICraftingLink jobLink;
    @Nullable private UUID jobId;
    /** Failed jobs whose CPU was not loaded yet, to cancel once it is. */
    private final Set<UUID> cancelLater = new LinkedHashSet<>();
    private int cancelTries;
    /** Ticks left after a load in which a missing matrix or network only means it is not loaded yet. */
    private int settling;

    private final MEStorage intake = new MEStorage() {
        @Override
        public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
            return accept(what, amount, mode);
        }

        @Override
        public Component getDescription() {
            return getBlockState().getBlock().getName();
        }
    };

    public TileInfusionDriver(BlockPos pos, BlockState state) {
        super(ModBlockEntities.INFUSION_DRIVER.get(), pos, state);
    }

    @Override
    protected ItemStack getItemFromTile() {
        return new ItemStack(ModItems.INFUSION_DRIVER_ITEM.get());
    }

    @Override
    protected double getIdlePowerUsage() {
        return 8.0;
    }

    /** The intake a pattern provider pushes into (AE2's ME storage capability). */
    public MEStorage intake() {
        return this.intake;
    }

    public Phase phase() {
        return this.phase;
    }

    /** Status key suffix, {@code thaumicenergistics.infusion_driver.status.<status>}. */
    public String status() {
        return this.status;
    }

    public void setOwner(Player player) {
        this.owner = player.getUUID();
        this.ownerName = player.getGameProfile().getName();
        this.mainNode.setOwningPlayer(player);
        refreshResearch(player);
        setChanged();
    }

    // ---- intake -------------------------------------------------------------------------------------------------

    private long accept(AEKey what, long amount, Actionable mode) {
        if (!(this.level instanceof ServerLevel) || amount <= 0 || !this.mainNode.isActive()) {
            return 0;
        }
        if (what instanceof AEssentiaKey) {
            // The matrix draws essentia from the network through this block; send the pattern's share back there.
            var grid = this.mainNode.getGrid();
            return grid == null ? 0 : grid.getStorageService().getInventory().insert(what, amount, mode,
                    IActionSource.empty());
        }
        if (!(what instanceof AEItemKey item)) {
            return 0;
        }
        long now = this.level.getGameTime();
        // A pattern arrives in one tick; anything later waits until the infusion it belongs to is over.
        if (this.phase == Phase.INFUSING || this.phase == Phase.LOADED && this.loadedAt != now) {
            return 0;
        }
        IInfusionMatrix matrix = readyMatrix();
        if (matrix == null) {
            return 0;
        }
        List<IInfusionPedestal> free = freePedestals(matrix);
        // AE2 asks about one input at a time; a new job is refused whole when its items need more pedestals than
        // are free, so it never lands half on the altar and half in the provider.
        if (this.placed.isEmpty()) {
            long needed = itemsInPush();
            if (needed > free.size()) {
                setStatus("few_pedestals");
                return 0;
            }
        }
        long taken = Math.min(amount, free.size());
        if (mode == Actionable.MODULATE) {
            if (this.placed.isEmpty()) {
                this.jobLink = thaumicenergistics.common.crafting.CraftJobContext.current();
                this.jobId = this.jobLink == null ? null : this.jobLink.getCraftingID();
            }
            for (int i = 0; i < taken; i++) {
                IInfusionPedestal pedestal = free.get(i);
                ItemStack stack = item.toStack(1);
                pedestal.setItem(0, stack);
                this.placed.add(posOf(pedestal));
                if (this.placedItems.stream().noneMatch(known -> ItemStack.isSameItemSameComponents(known, stack))) {
                    this.placedItems.add(stack.copy());
                }
            }
            if (taken > 0) {
                this.phase = Phase.LOADED;
                this.loadedAt = now;
                setChanged();
            }
        }
        return taken;
    }

    /** Items in the pattern a provider is pushing now; 0 when the insert comes from elsewhere. */
    private static long itemsInPush() {
        var inputs = thaumicenergistics.common.crafting.PatternPushContext.current();
        if (inputs == null) {
            return 0;
        }
        long items = 0;
        for (var counter : inputs) {
            for (var entry : counter) {
                if (entry.getKey() instanceof AEItemKey) {
                    items += entry.getLongValue();
                }
            }
        }
        return items;
    }

    /** Free pedestals in placing order: the center first while it is empty, then the others. */
    private List<IInfusionPedestal> freePedestals(IInfusionMatrix matrix) {
        List<IInfusionPedestal> free = new ArrayList<>();
        if (this.level.getBlockEntity(posOf(matrix).below(2)) instanceof IInfusionPedestal center
                && center.heldStack().isEmpty()) {
            free.add(center);
        } else if (this.placed.isEmpty()) {
            return free; // a new job needs the center
        }
        for (BlockPos pos : pedestalsOf(matrix)) {
            if (this.level.getBlockEntity(pos) instanceof IInfusionPedestal pedestal
                    && pedestal.heldStack().isEmpty()) {
                free.add(pedestal);
            }
        }
        return free;
    }

    private final List<BlockPos> pedestalCache = new ArrayList<>();
    private long pedestalScanTick = Long.MIN_VALUE;

    /**
     * The matrix's outer pedestals, by Thaumcraft's own rule: in each column up to 8 blocks out (not the center), the
     * first pedestal below the matrix, at most 10 down. Scanned at most once a tick, over loaded chunks only.
     */
    private List<BlockPos> pedestalsOf(IInfusionMatrix matrix) {
        long now = this.level.getGameTime();
        if (now == this.pedestalScanTick) {
            return this.pedestalCache;
        }
        this.pedestalScanTick = now;
        BlockPos origin = posOf(matrix);
        java.util.Map<Long, BlockPos> highest = new java.util.HashMap<>();
        InfusionRiskCalculator.forEachLoadedBlockEntity(this.level, origin.offset(-8, -10, -8),
                origin.offset(8, -1, 8), be -> {
                    if (!(be instanceof IInfusionPedestal)) {
                        return;
                    }
                    BlockPos pos = be.getBlockPos();
                    if (pos.getX() == origin.getX() && pos.getZ() == origin.getZ()) {
                        return;
                    }
                    long column = ((long) pos.getX() << 32) ^ (pos.getZ() & 0xFFFFFFFFL);
                    highest.merge(column, pos.immutable(), (a, b) -> a.getY() >= b.getY() ? a : b);
                });
        this.pedestalCache.clear();
        this.pedestalCache.addAll(highest.values());
        // Nearest first, so a job stays close to the matrix.
        this.pedestalCache.sort(java.util.Comparator.comparingDouble(pos -> pos.distSqr(origin)));
        return this.pedestalCache;
    }

    /** The matrix this driver serves when it can take a new infusion: formed, activated with a wand, idle. */
    @Nullable
    private IInfusionMatrix readyMatrix() {
        IInfusionMatrix matrix = findMatrix();
        if (matrix == null) {
            setStatus("no_matrix");
            return null;
        }
        if (!matrix.active()) {
            setStatus("inactive");
            return null;
        }
        if (matrix.crafting()) {
            setStatus("busy");
            return null;
        }
        return matrix;
    }

    /** The last matrix found; the nearby scan walks chunks, so it runs again only when that one is gone. */
    @Nullable private BlockPos matrixPos;
    private long lastScan = Long.MIN_VALUE;

    @Nullable
    private IInfusionMatrix findMatrix() {
        if (this.matrixPos != null && this.level.isLoaded(this.matrixPos)
                && this.level.getBlockEntity(this.matrixPos) instanceof IInfusionMatrix cached) {
            return cached;
        }
        long now = this.level.getGameTime();
        if (this.lastScan != Long.MIN_VALUE && now - this.lastScan < 20) {
            return null;
        }
        this.lastScan = now;
        var info = InfusionRiskCalculator.scanNearbyMatrix(this.level, this.worldPosition);
        this.matrixPos = info != null ? info.matrixPos() : null;
        return info != null ? info.matrix() : null;
    }

    // ---- ticking ------------------------------------------------------------------------------------------------

    @Override
    public void serverTick() {
        super.serverTick();
        if (!(this.level instanceof ServerLevel server)) {
            return;
        }
        long now = server.getGameTime();
        if (now % 100 == 0 && this.owner != null && server.getPlayerByUUID(this.owner) instanceof Player online) {
            refreshResearch(online);
        }
        if (!this.cancelLater.isEmpty() && now % 20 == 0) {
            cancelWaiting();
        }
        if (this.settling > 0) {
            this.settling--;
            if (this.phase != Phase.IDLE && (!this.mainNode.isActive() || findMatrix() == null)) {
                return;
            }
        }
        switch (this.phase) {
            case LOADED -> {
                var link = jobLink();
                if (link != null && link.isCanceled()) {
                    finish(server, "canceled");
                } else if (now > this.loadedAt) {
                    start(server);
                }
            }
            case INFUSING -> {
                IInfusionMatrix matrix = findMatrix();
                if (matrix == null || !matrix.crafting()) {
                    finish(server, matrix == null ? "lost_matrix" : "done");
                } else {
                    if (now % RECOVER_INTERVAL == 0) {
                        recoverThrownItems(server, matrix);
                    }
                    setStatus(infusingStatus(matrix));
                }
            }
            default -> { }
        }
    }

    private void start(ServerLevel server) {
        IInfusionMatrix matrix = findMatrix();
        if (matrix == null || !matrix.active() || matrix.crafting()) {
            finish(server, matrix == null ? "no_matrix" : !matrix.active() ? "inactive" : "busy");
            return;
        }
        Player player = infusingPlayer(server);
        if (matrix.craftingStart(player)) {
            this.phase = Phase.INFUSING;
            setStatus("infusing");
            setChanged();
            return;
        }
        // The pattern may list the center elsewhere: try each other item on the center pedestal.
        BlockPos centerPos = this.placed.getFirst();
        for (int i = 1; i < this.placed.size(); i++) {
            if (!(server.getBlockEntity(centerPos) instanceof IInfusionPedestal center)
                    || !(server.getBlockEntity(this.placed.get(i)) instanceof IInfusionPedestal other)) {
                break;
            }
            ItemStack centerStack = center.heldStack().copy();
            ItemStack otherStack = other.heldStack().copy();
            if (ItemStack.isSameItemSameComponents(centerStack, otherStack)) {
                continue;
            }
            center.setItem(0, otherStack);
            other.setItem(0, centerStack);
            if (matrix.craftingStart(player)) {
                this.phase = Phase.INFUSING;
                setStatus("infusing");
                setChanged();
                return;
            }
            center.setItem(0, centerStack);
            other.setItem(0, otherStack);
        }
        finish(server, "no_recipe");
    }

    /** What a running infusion waits for, from the matrix's own stall report. */
    private static String infusingStatus(IInfusionMatrix matrix) {
        if (!matrix.stallVisible()) {
            return "infusing";
        }
        return switch (matrix.stall()) {
            case ESSENTIA -> "stalled_essentia";
            case EXPERIENCE -> "stalled_experience";
            case INGREDIENT -> "stalled_ingredient";
            default -> "infusing";
        };
    }

    /** Puts what is on the pedestals this job filled into the network (the result is on the center). */
    private void finish(ServerLevel server, String outcome) {
        var grid = this.mainNode.getGrid();
        for (BlockPos pos : this.placed) {
            if (!(server.getBlockEntity(pos) instanceof IInfusionPedestal pedestal)) {
                continue;
            }
            ItemStack stack = pedestal.heldStack();
            if (stack.isEmpty()) {
                continue;
            }
            pedestal.setItem(0, ItemStack.EMPTY);
            long left = stack.getCount();
            AEItemKey key = AEItemKey.of(stack);
            if (grid != null && key != null) {
                left -= grid.getStorageService().getInventory().insert(key, left, Actionable.MODULATE,
                        IActionSource.empty());
            }
            if (left > 0) {
                var drop = stack.copyWithCount((int) left);
                net.minecraft.world.Containers.dropItemStack(server, this.worldPosition.getX() + 0.5,
                        this.worldPosition.getY() + 1.0, this.worldPosition.getZ() + 0.5, drop);
            }
        }
        this.placed.clear();
        this.placedItems.clear();
        this.phase = Phase.IDLE;
        this.loadedAt = -1;
        // A job that cannot finish here is canceled, so it does not wait forever on the crafting CPU.
        if (!"done".equals(outcome) && this.jobId != null) {
            var link = jobLink();
            if (link == null) {
                this.cancelLater.add(this.jobId);
                this.cancelTries = 0;
            } else if (!link.isCanceled() && !link.isDone()) {
                link.cancel();
            }
        }
        this.jobLink = null;
        this.jobId = null;
        setStatus(outcome);
        setChanged();
    }

    @Nullable
    private appeng.api.networking.crafting.ICraftingLink jobLink() {
        var grid = this.mainNode.getGrid();
        if (this.jobLink == null && this.jobId != null && grid != null) {
            this.jobLink = thaumicenergistics.common.crafting.CraftJobLinks.find(grid, this.jobId);
        }
        return this.jobLink;
    }

    /** Cancels failed jobs whose CPU has loaded since; a job that does not turn up in a minute is over. */
    private void cancelWaiting() {
        var grid = this.mainNode.getGrid();
        if (grid == null) {
            return;
        }
        boolean changed = this.cancelLater.removeIf(id -> {
            var link = thaumicenergistics.common.crafting.CraftJobLinks.find(grid, id);
            if (link == null) {
                return false;
            }
            if (!link.isCanceled() && !link.isDone()) {
                link.cancel();
            }
            return true;
        });
        if (++this.cancelTries >= CANCEL_TRIES) {
            this.cancelLater.clear();
            changed = true;
        }
        if (changed) {
            setChanged();
        }
    }

    /** Instability can throw items off the pedestals; put ours back on empty ones so the infusion can go on. */
    private void recoverThrownItems(ServerLevel server, IInfusionMatrix matrix) {
        AABB area = new AABB(posOf(matrix)).inflate(12.0D, 10.0D, 12.0D);
        List<ItemEntity> thrown = server.getEntitiesOfClass(ItemEntity.class, area, entity -> entity.isAlive()
                && this.placedItems.stream().anyMatch(known -> ItemStack.isSameItemSameComponents(known,
                        entity.getItem())));
        if (thrown.isEmpty()) {
            return;
        }
        List<IInfusionPedestal> free = new ArrayList<>();
        for (BlockPos pos : pedestalsOf(matrix)) {
            if (server.getBlockEntity(pos) instanceof IInfusionPedestal pedestal && pedestal.heldStack().isEmpty()) {
                free.add(pedestal);
            }
        }
        int next = 0;
        for (ItemEntity entity : thrown) {
            ItemStack stack = entity.getItem();
            while (!stack.isEmpty() && next < free.size()) {
                IInfusionPedestal pedestal = free.get(next++);
                pedestal.setItem(0, stack.split(1));
                if (!this.placed.contains(posOf(pedestal))) {
                    this.placed.add(posOf(pedestal));
                }
            }
            if (stack.isEmpty()) {
                entity.discard();
            } else {
                entity.setItem(stack);
            }
        }
        setChanged();
    }

    // ---- the player behind the infusion -------------------------------------------------------------------------

    private void refreshResearch(Player player) {
        List<String> keys = ResearchApi.completedKeys(player);
        if (!this.ownerResearch.equals(new LinkedHashSet<>(keys))) {
            this.ownerResearch.clear();
            this.ownerResearch.addAll(keys);
            setChanged();
        }
    }

    /**
     * The owner when online; otherwise a stand-in with the owner's id and the research the owner had when last
     * seen. Recipes check the research of the player who starts the infusion.
     */
    private Player infusingPlayer(ServerLevel server) {
        if (this.owner != null && server.getPlayerByUUID(this.owner) instanceof Player online) {
            return online;
        }
        UUID id = this.owner != null ? this.owner : UUID.nameUUIDFromBytes(
                "thaumicenergistics:infusion_driver".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String name = this.ownerName.isEmpty() ? "[Infusion Driver]" : this.ownerName;
        FakePlayer fake = FakePlayerFactory.get(server, new GameProfile(id, name));
        CompoundTag research = new CompoundTag();
        for (String key : this.ownerResearch) {
            research.putBoolean(key, true);
        }
        fake.getPersistentData().put("ThaumcraftResearch", research);
        return fake;
    }

    private void setStatus(String status) {
        if (!this.status.equals(status)) {
            this.status = status;
            setChanged();
        }
    }

    // ---- saving -------------------------------------------------------------------------------------------------

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int phaseIndex = tag.getInt(NBT_PHASE);
        this.phase = phaseIndex >= 0 && phaseIndex < Phase.values().length ? Phase.values()[phaseIndex] : Phase.IDLE;
        // A job loaded before its first tick starts on the next one.
        this.loadedAt = -1;
        this.placed.clear();
        for (Tag entry : tag.getList(NBT_PLACED, Tag.TAG_INT_ARRAY)) {
            NbtUtils.readBlockPos(wrap(entry), "p").ifPresent(this.placed::add);
        }
        this.placedItems.clear();
        for (Tag entry : tag.getList(NBT_THROWN, Tag.TAG_COMPOUND)) {
            ItemStack.parse(registries, entry).ifPresent(this.placedItems::add);
        }
        this.owner = tag.hasUUID(NBT_OWNER) ? tag.getUUID(NBT_OWNER) : null;
        this.ownerName = tag.getString(NBT_OWNER_NAME);
        this.ownerResearch.clear();
        for (Tag entry : tag.getList(NBT_RESEARCH, Tag.TAG_STRING)) {
            this.ownerResearch.add(entry.getAsString());
        }
        this.status = tag.contains(NBT_STATUS) ? tag.getString(NBT_STATUS) : "idle";
        if (this.phase != Phase.IDLE && this.placed.isEmpty()) {
            this.phase = Phase.IDLE;
        }
        this.jobLink = null;
        this.jobId = this.phase != Phase.IDLE && tag.hasUUID(NBT_JOB) ? tag.getUUID(NBT_JOB) : null;
        this.cancelLater.clear();
        for (Tag entry : tag.getList(NBT_CANCEL, Tag.TAG_INT_ARRAY)) {
            this.cancelLater.add(NbtUtils.loadUUID(entry));
        }
        this.cancelTries = 0;
        this.settling = SETTLE_TICKS;
    }

    private static CompoundTag wrap(Tag pos) {
        CompoundTag holder = new CompoundTag();
        holder.put("p", pos);
        return holder;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(NBT_PHASE, this.phase.ordinal());
        ListTag placedTag = new ListTag();
        for (BlockPos pos : this.placed) {
            placedTag.add(NbtUtils.writeBlockPos(pos));
        }
        tag.put(NBT_PLACED, placedTag);
        ListTag items = new ListTag();
        for (ItemStack stack : this.placedItems) {
            items.add(stack.save(registries));
        }
        tag.put(NBT_THROWN, items);
        if (this.owner != null) {
            tag.putUUID(NBT_OWNER, this.owner);
        }
        tag.putString(NBT_OWNER_NAME, this.ownerName);
        ListTag research = new ListTag();
        for (String key : this.ownerResearch) {
            research.add(StringTag.valueOf(key));
        }
        tag.put(NBT_RESEARCH, research);
        tag.putString(NBT_STATUS, this.status);
        if (this.jobId != null) {
            tag.putUUID(NBT_JOB, this.jobId);
        }
        if (!this.cancelLater.isEmpty()) {
            ListTag cancel = new ListTag();
            for (UUID id : this.cancelLater) {
                cancel.add(NbtUtils.createUUID(id));
            }
            tag.put(NBT_CANCEL, cancel);
        }
    }

    /** A loaded job that never started returns its items when the block is broken. */
    @Override
    public void onBreakBlock() {
        if (this.level instanceof ServerLevel server && this.phase == Phase.LOADED) {
            finish(server, "idle");
        }
        super.onBreakBlock();
    }

    /** Thaumcraft's matrix and pedestal are block entities; the API interfaces carry no position. */
    private static BlockPos posOf(Object blockEntity) {
        return ((net.minecraft.world.level.block.entity.BlockEntity) blockEntity).getBlockPos();
    }
}
