package thaumicenergistics.common.tiles;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.crafting.IPatternDetails;
import appeng.api.ids.AEComponents;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumicenergistics.ThaumicEnergistics;
import thaumicenergistics.common.blocks.NetworkStatusEntityBlock;
import thaumicenergistics.common.crafting.ArcaneAssemblerPattern;
import thaumicenergistics.common.crafting.ArcaneCraftJob;
import thaumicenergistics.common.crafting.AssemblerVis;
import thaumicenergistics.common.crafting.CraftJobContext;
import thaumicenergistics.common.crafting.KnowledgeCorePatterns;
import thaumicenergistics.common.integration.tc.ArcaneCraftingPattern;
import thaumicenergistics.common.inventory.HandlerKnowledgeCore;
import thaumicenergistics.common.network.AssemblerPreviewSyncPacket;
import thaumicenergistics.common.parts.ArcaneVisReplenish;
import thaumicenergistics.common.parts.VisInterfacePart;
import thaumicenergistics.config.ThEConfig;
import thaumicenergistics.init.ModBlockEntities;
import thaumicenergistics.init.ModItems;

/**
 * Makes the arcane recipes of its knowledge core for AE2. This class holds the inventory and runs the machine on the
 * network; the vis it stores is {@link AssemblerVis}, the running order {@link ArcaneCraftJob}, and the recipes it
 * offers come from {@link KnowledgeCorePatterns}.
 */
public class TileArcaneAssembler extends NetworkMachineBlockEntity
        implements IActionHost, IGridTickable, ICraftingProvider, ICraftingMachine {

    public static final Aspect[] PRIMALS = AssemblerVis.PRIMALS;

    private static final int BASE_TICKS_PER_CRAFT = 20;
    private static final double IDLE_POWER = 0.0;
    private static final int MAX_SPEED_UPGRADES = 4;
    /** vis 充能间隔（tick）：每 5 tick 充一次，等效 20 cvis/tick，渐进但够快，避免合成长期卡"等待"。 */
    private static final int VIS_REPLENISH_INTERVAL = 5;
    /** 每次充能上限（cvis/次，每 VIS_REPLENISH_INTERVAL tick 一次 ≈ 20 cVis/tick）。 */
    private static final int MAX_CVIS_PER_REPLENISH = 100;
    /** An idle machine whose sources gave nothing this many times in a row asks at the idle rate. */
    private static final int DRY_REPLENISHES = 4;
    /** 元始珍珠：TC 奥术配方中唯一 retainIngredient 原料（ShapedArcaneRecipe.retainIngredient），合成不消耗。 */
    private static final ResourceLocation PRIMORDIAL_PEARL_ID =
            ResourceLocation.fromNamespaceAndPath("thaumcraft", "primordial_pearl");

    public static final int SLOT_COUNT = 31;
    public static final int KCORE_SLOT = 0;
    public static final int PATTERN_SLOT_START = 1;
    public static final int PATTERN_SLOT_END = 21;
    public static final int TARGET_SLOT = 22;
    public static final int ARMOR_SLOT_START = 23;
    public static final int ARMOR_SLOT_END = 26;
    /** 加速卡槽：持久化在 Tile 内（此前放容器局部 handler，关 GUI 即丢失→吞卡）。 */
    public static final int UPGRADE_SLOT_START = 27;
    public static final int UPGRADE_SLOT_END = 30;

    private final IActionSource actionSource;
    private final AssemblerVis vis = new AssemblerVis();
    private final ArcaneCraftJob job = new ArcaneCraftJob();
    /** 旧存档缺少订单定义时保留忙碌状态，等待核心提供唯一配方。 */
    private boolean legacyCraftBlocked;
    private int speedUpgrades = 0;
    /**
     * 从内存卡粘贴的 vis_interface P2P 频率；装配器优先从该频率的 vis_interface P2P 端抽 vis。
     * 0 = 未设置，走 essentia 网络。对应 1.7.10 的 visSourceInfo，但用 P2P 频率替代位置（适配 neo P2P 设计）。
     */
    private short visSourceFreq = 0;
    private int visTickCounter = 0;
    private int dryReplenishes = 0;
    /** Whether the last replenish left a reason to ask again soon. */
    private boolean charging = true;
    private Direction attachmentSide = Direction.NORTH;

    /** Set while slots are filled as a whole: the result is worked out once afterwards. */
    private boolean fillingSlots = false;
    private final SimpleContainer internalInventory = new SimpleContainer(SLOT_COUNT) {
        @Override
        public void setItem(int slot, ItemStack stack) {
            super.setItem(slot, stack);
            if (!fillingSlots) onInventoryChanged(slot);
        }
    };

    public TileArcaneAssembler(BlockPos pos, BlockState state) {
        this(ModBlockEntities.ARCANE_ASSEMBLER.get(), pos, state, ModItems.ARCANE_ASSEMBLER_ITEM.get());
    }

    /** For machines that run arcane jobs the same way with other limits, such as the arcane crafting chamber. */
    protected TileArcaneAssembler(BlockEntityType<?> type, BlockPos pos, BlockState state, ItemLike visual) {
        super(type, pos, state, "proxy", visual);
        mainNode.addService(IGridTickable.class, this).addService(ICraftingProvider.class, this);
        mainNode.setIdlePowerUsage(IDLE_POWER);
        actionSource = IActionSource.ofMachine(this);
    }

    // ---- Limits; the arcane crafting chamber has its own ----

    /** Vis cache per primal, in cvis. */
    protected int maxStoredCvis() {
        return ThEConfig.assemblerVisCache() * AssemblerVis.CVIS_PER_VIS;
    }

    /** Most cvis drawn per primal at each replenish. */
    protected int maxCvisPerReplenish() {
        return MAX_CVIS_PER_REPLENISH;
    }

    /** AE drawn per tick while a job runs. */
    protected double activePowerPerTick() {
        double base = ThEConfig.assemblerActivePower();
        return (base + (base * speedUpgrades) / 2.0) * vis.warpPower();
    }

    protected int ticksPerCraft() {
        return Math.max(4, BASE_TICKS_PER_CRAFT - (4 * speedUpgrades));
    }

    /** Batch size this machine takes when idle and online. */
    protected int parallelCapacity() {
        return Math.max(1, Math.min(ThEConfig.assemblerMaxParallel(),
                1 + ThEConfig.assemblerParallelPerCard() * speedUpgrades));
    }

    /** The knowledge cores whose recipes this machine offers. */
    protected List<ItemStack> knowledgeCores() {
        return List.of(internalInventory.getItem(KCORE_SLOT));
    }

    // ---- Network ----

    @Override
    protected void onNodeStateChanged(IGridNodeListener.State state) {
        if (state == IGridNodeListener.State.POWER) isActive = mainNode.isActive();
        markForUpdate();
    }

    @Override
    protected void updateAppearance() {
        NetworkStatusEntityBlock.updateOnlineState(this, mainNode.isActive());
    }

    @Override
    @Nullable
    public IGridNode getActionableNode() {
        return mainNode.getNode();
    }

    @Override
    public TickingRequest getTickingRequest(IGridNode node) {
        // Never asleep: the tick itself decides the rate, and a sleeping node would not charge its vis.
        return new TickingRequest(1, 20, false);
    }

    @Override
    public TickRateModulation tickingRequest(IGridNode node, int ticksSinceLast) {
        if (level == null || level.isClientSide()) return TickRateModulation.SLEEP;
        IGrid grid = node.getGrid();
        if (grid == null || !mainNode.isActive()) return TickRateModulation.IDLE;

        // Count ticks, not calls: at an idle interval of 20, counting calls charged 20x slower (TET-06).
        visTickCounter += ticksSinceLast;
        // 有 vis 源就持续充能：放置时要素条也显示充能过程，合成时直接用缓存，不会卡"等待"。
        boolean full = vis.isFull(maxStoredCvis(), job.aspects(), job.count());
        if (!full && visTickCounter >= VIS_REPLENISH_INTERVAL) {
            visTickCounter = 0;
            replenishVis(grid);
        }
        if (job.running()) return craftingTick(grid, ticksSinceLast);
        // Keep charging at full speed until the vis cache is full; only then drift to the idle rate.
        return !full && charging ? TickRateModulation.URGENT : TickRateModulation.IDLE;
    }

    private void replenishVis(IGrid grid) {
        // The bound interface, or with no binding every vis interface on the network (TEU-04).
        var sources = ArcaneVisReplenish.sources(grid, visSourceFreq);
        if (vis.replenish(sources, maxCvisPerReplenish(), maxStoredCvis(), job.aspects(), job.count())) {
            dryReplenishes = 0;
            charging = true;
            markUnsaved();
        } else {
            charging = ++dryReplenishes < DRY_REPLENISHES
                    && sources.stream().anyMatch(VisInterfacePart::hasAvailableRelay);
        }
    }

    /** The configured source must resolve to an active, loaded relay route. */
    public boolean isVisSourceAvailable() {
        return isNodeActive() && ArcaneVisReplenish.hasAvailableSource(mainNode.getGrid(), visSourceFreq);
    }

    // ---- The running order ----

    private TickRateModulation craftingTick(IGrid grid, int ticksSinceLast) {
        if (job.produced()) return flushCraftOutputs(grid);
        if (job.canceled(grid, level.getGameTime())) {
            returnCanceledInputs(grid);
            return TickRateModulation.URGENT;
        }
        if (job.result().isEmpty()) {
            if (!legacyCraftBlocked) restoreLegacyCraft();
            if (job.result().isEmpty()) return TickRateModulation.IDLE;
        }
        // Crafting runs at the fastest rate: at the idle interval of 20 the first order took at least
        // 40 ticks whatever the speed cards (TET-06).
        if (!vis.covers(job.aspects(), job.count())) return TickRateModulation.URGENT;

        if (job.progress() >= ticksPerCraft()) {
            vis.pay(job.aspects(), job.count());
            job.produce(retainedPearls());
            setChanged();
            return flushCraftOutputs(grid);
        }

        double need = activePowerPerTick() * ticksSinceLast;
        var energy = grid.getEnergyService();
        // Check before taking: a short network used to lose the partial draw for no progress.
        if (energy.extractAEPower(need, Actionable.SIMULATE, PowerMultiplier.CONFIG) >= need * 0.9) {
            energy.extractAEPower(need, Actionable.MODULATE, PowerMultiplier.CONFIG);
            job.advance(ticksSinceLast);
            markUnsaved();
        }
        return TickRateModulation.URGENT;
    }

    private TickRateModulation flushCraftOutputs(IGrid grid) {
        var storage = grid.getStorageService().getInventory();
        for (var output : job.outputs()) {
            if (output.isEmpty()) continue;
            long accepted = storage.insert(AEItemKey.of(output), output.getCount(), Actionable.MODULATE, actionSource);
            if (accepted > 0) {
                output.shrink((int) Math.min(accepted, output.getCount()));
                setChanged();
            }
        }
        job.outputs().removeIf(ItemStack::isEmpty);
        if (!job.outputs().isEmpty()) return TickRateModulation.SAME;
        finishCrafting();
        return TickRateModulation.URGENT;
    }

    /** Stops a canceled craft: its inputs go back to ME, whatever ME cannot take drops next to the machine. */
    private void returnCanceledInputs(IGrid grid) {
        var storage = grid.getStorageService().getInventory();
        for (var stack : job.refund()) {
            long accepted = storage.insert(AEItemKey.of(stack), stack.getCount(), Actionable.MODULATE, actionSource);
            int left = stack.getCount() - (int) Math.min(accepted, stack.getCount());
            if (left > 0) {
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1,
                        worldPosition.getZ() + 0.5, stack.copyWithCount(left));
            }
        }
        finishCrafting();
    }

    private void finishCrafting() {
        job.finish();
        legacyCraftBlocked = false;
        internalInventory.setItem(TARGET_SLOT, ItemStack.EMPTY);
        markForUpdate();
        AssemblerPreviewSyncPacket.send(this, false);
    }

    /**
     * 配方 3×3 网格中需保留的元始珍珠栈。TC 奥术配方中珍珠是唯一 retainIngredient 原料：
     * 在奥术工作台/奥术合成终端中作为"催化"留在合成格不消耗，装配器合成完成后也要退回网络。
     */
    private List<ItemStack> retainedPearls() {
        var pearl = BuiltInRegistries.ITEM.get(PRIMORDIAL_PEARL_ID);
        List<ItemStack> pearls = new ArrayList<>();
        for (ItemStack stack : job.inputs()) {
            if (!stack.isEmpty() && stack.is(pearl)) pearls.add(stack.copy());
        }
        return pearls;
    }

    /** {@code perCraft} holds one craft's inputs; {@code owned} is what to empty once the order is taken. */
    private boolean beginCrafting(ArcaneAssemblerPattern pattern, KeyCounter[] perCraft, int crafts,
            KeyCounter[] owned) {
        AspectList aspects = pattern.getAspects();
        ItemStack result = pattern.getResultStack();
        if (job.running() || !mainNode.isActive()) return false;
        if (aspects == null || aspects.isEmpty() || result.isEmpty()) return false;
        // No vis source and not enough stored vis: refuse, so the crafting CPU uses another provider or reports
        // the problem instead of waiting forever (TEU-01, decision 6). With a source, accept and show the deficit.
        if (!vis.covers(aspects, crafts) && !isVisSourceAvailable()) return false;
        var actualGrid = pattern.materializeInputs(perCraft, level);
        if (actualGrid == null) return false;

        job.begin(aspects, result, actualGrid, crafts, CraftJobContext.current());
        mainNode.ifPresent((grid, node) -> grid.getTickManager().alertDevice(node));
        for (var holder : owned) holder.reset();
        internalInventory.setItem(TARGET_SLOT, result.copy());
        markForUpdate();
        AssemblerPreviewSyncPacket.send(this, true);
        return true;
    }

    /** 老存档只保存目标槽：仅在知识核心能唯一确定配方时恢复，避免猜错配方。 */
    private void restoreLegacyCraft() {
        var target = internalInventory.getItem(TARGET_SLOT);
        var pattern = KnowledgeCorePatterns.onlyRecipeFor(target, knowledgeCores());
        legacyCraftBlocked = pattern == null;
        if (pattern != null) {
            job.start(pattern.getAspects(), target, pattern.getIngredients(), 1);
        } else {
            ThaumicEnergistics.LOG.warn("Pausing an arcane craft from an old save at {}: missing or ambiguous pattern; restore a unique knowledge-core recipe to resume", worldPosition);
        }
    }

    // ---- AE2 crafting provider ----

    @Override
    public List<IPatternDetails> getAvailablePatterns() {
        return KnowledgeCorePatterns.available(knowledgeCores());
    }

    @Override
    public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
        return details instanceof ArcaneAssemblerPattern pattern && beginCrafting(pattern, inputs, 1, inputs);
    }

    @Override
    public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs, Direction ejectionDirection) {
        return pushPattern(details, inputs);
    }

    /**
     * Crafts this assembler accepts in one batch from a Neo ECOAE crafting CPU (E2): 0 while busy or offline,
     * otherwise 1 plus the configured number per acceleration card, capped by the configured maximum.
     */
    public int parallelSlots() {
        return job.running() || !mainNode.isActive() ? 0 : parallelCapacity();
    }

    /**
     * Takes a batch of {@code crafts} identical arcane crafts whose inputs arrive as one total, or nothing:
     * the totals must split exactly into {@code crafts} copies of the pattern's inputs, and the vis for all of
     * them must be available or stored. Vis is paid N times; the craft takes as long as one.
     */
    public boolean pushBatch(IPatternDetails details, KeyCounter[] inputTotal, long crafts) {
        if (!(details instanceof ArcaneAssemblerPattern pattern) || crafts < 1 || crafts > parallelSlots()) {
            return false;
        }
        if (crafts == 1) return beginCrafting(pattern, inputTotal, 1, inputTotal);
        var perCraft = new KeyCounter[inputTotal.length];
        for (int i = 0; i < inputTotal.length; i++) {
            perCraft[i] = new KeyCounter();
            for (var entry : inputTotal[i]) {
                if (entry.getLongValue() % crafts != 0) return false;
                perCraft[i].add(entry.getKey(), entry.getLongValue() / crafts);
            }
        }
        return beginCrafting(pattern, perCraft, (int) crafts, inputTotal);
    }

    @Override
    public boolean isBusy() {
        return job.running();
    }

    @Override
    public boolean acceptsPlans() {
        return !job.running();
    }

    @Override
    public PatternContainerGroup getCraftingMachineInfo() {
        var block = getBlockState().getBlock();
        return new PatternContainerGroup(AEItemKey.of(block.asItem()), block.getName(), List.of());
    }

    public static ArcaneAssemblerPattern buildArcanePattern(ArcaneCraftingPattern pattern) {
        return ArcaneAssemblerPattern.of(pattern);
    }

    // ---- Inventory ----

    public void onInventoryChanged(int slot) {
        if (slot == KCORE_SLOT) {
            updatePatternSlots();
            onKnowledgeCoresChanged();
        } else if (slot >= ARMOR_SLOT_START && slot <= ARMOR_SLOT_END) {
            readGear();
        } else if (slot >= UPGRADE_SLOT_START && slot <= UPGRADE_SLOT_END) {
            recountSpeedUpgrades();
        }
        setChanged();
    }

    /**
     * Called when the cores change: re-advertise the recipes. AE2 reads them itself when the node joins a network,
     * so there is nothing to do while this machine is in none.
     */
    protected void onKnowledgeCoresChanged() {
        legacyCraftBlocked = false;
        if (level != null && !level.isClientSide() && mainNode.getGrid() != null) {
            ICraftingProvider.requestUpdate(mainNode);
        }
    }

    private void readGear() {
        vis.readGear(internalInventory.getItems().subList(ARMOR_SLOT_START, ARMOR_SLOT_END + 1));
    }

    /** 按 Tile 内加速卡槽的实际卡片数量刷新 speedUpgrades（持久化计数，不再依赖菜单存活）。 */
    private void recountSpeedUpgrades() {
        int count = 0;
        for (int i = UPGRADE_SLOT_START; i <= UPGRADE_SLOT_END; i++) {
            if (!internalInventory.getItem(i).isEmpty()) count++;
        }
        speedUpgrades = Math.min(count, MAX_SPEED_UPGRADES);
    }

    /** Shows the outputs of the core's recipes in the display slots. */
    private void updatePatternSlots() {
        ItemStack core = internalInventory.getItem(KCORE_SLOT);
        List<ItemStack> outputs = core.is(ModItems.KNOWLEDGE_CORE.get())
                ? new HandlerKnowledgeCore(core).getStoredOutputs() : List.of();
        fillSlots(() -> {
            for (int i = PATTERN_SLOT_START; i <= PATTERN_SLOT_END; i++) {
                int index = i - PATTERN_SLOT_START;
                internalInventory.setItem(i, index < outputs.size() ? outputs.get(index) : ItemStack.EMPTY);
            }
        });
    }

    private void fillSlots(Runnable fill) {
        boolean outer = fillingSlots;
        fillingSlots = true;
        try {
            fill.run();
        } finally {
            fillingSlots = outer;
        }
    }

    @Override
    public void onBreakBlock() {
        super.onBreakBlock();
        if (level == null || level.isClientSide) return;
        if (job.running()) {
            // 制作前退真实材料，制作后只掉落尚未输出的产物和催化剂。
            for (ItemStack stack : job.produced() ? job.outputs() : job.refund()) {
                if (!stack.isEmpty()) drop(stack.copy());
            }
            finishCrafting();
        }
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (i >= PATTERN_SLOT_START && i <= TARGET_SLOT) continue; // display only
            // removeItemNoUpdate：掉落的同时清空槽位，仍打开着的菜单无法再取出同一物品。
            ItemStack stack = internalInventory.removeItemNoUpdate(i);
            if (!stack.isEmpty()) drop(stack);
        }
    }

    protected final void drop(ItemStack stack) {
        Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
    }

    /**
     * 内存卡右键装配器：读 P2P 频率，设为 vis 源。
     * 复刻 1.7.10 onMemoryCardActivate，但用 P2P 频率替代 DigiVisSourceData 位置（适配 neo vis_interface P2P）。
     * 卡上有 EXPORTED_P2P_FREQUENCY → 存频率；空白卡 → 清空；其它 → 无效。
     */
    public void onMemoryCardActivate(Player player, IMemoryCard memoryCard, ItemStack heldItem) {
        Short freq = heldItem.get(AEComponents.EXPORTED_P2P_FREQUENCY);
        if (freq != null) {
            // 卡上带 P2P 频率（从 vis_interface shift+右键复制来的）→ 设为 vis 源；只接受魔力接口的频率
            var problem = ArcaneVisReplenish.checkFrequency(mainNode.getGrid(), freq);
            if (problem != null) {
                player.displayClientMessage(problem, true);
                return;
            }
            setVisSourceFreq(freq);
            memoryCard.notifyUser(player, MemoryCardMessages.SETTINGS_LOADED);
        } else if (heldItem.get(AEComponents.EXPORTED_SETTINGS_SOURCE) == null) {
            // 空白卡 → 清空 vis 源
            setVisSourceFreq((short) 0);
            memoryCard.notifyUser(player, MemoryCardMessages.SETTINGS_CLEARED);
        } else {
            // 卡上有其它配置（非 P2P 频率）→ 不兼容
            memoryCard.notifyUser(player, MemoryCardMessages.INVALID_MACHINE);
        }
    }

    private void setVisSourceFreq(short freq) {
        if (visSourceFreq == freq) return;
        visSourceFreq = freq;
        dryReplenishes = 0;
        charging = true;
        setChanged();
    }

    // ---- State for menus and overlays ----

    public boolean isCrafting() { return job.running(); }
    public int getSpeedUpgrades() { return speedUpgrades; }
    public int getCraftTickCounter() { return job.progress(); }
    public int getTicksPerCraft() { return ticksPerCraft(); }
    /** 当前合成配方的 3×3 材料网格（GUI 右下配方预览；未合成时为空数组）。 */
    public ItemStack[] getPreviewGrid() { return job.inputs(); }
    /** 当前合成产物（GUI 预产物显示；未合成为空）。 */
    public ItemStack getCurrentResult() { return job.result(); }
    public float getCraftProgress() {
        return job.running() ? Math.min(1f, (float) job.progress() / ticksPerCraft()) : 0f;
    }
    public AspectList getStoredVis() { return vis.stored(); }
    public SimpleContainer getInternalInventory() { return internalInventory; }
    public float getVisDiscountForAspect(Aspect aspect) { return vis.discount(aspect); }
    public float getWarpPowerMultiplier() { return vis.warpPower(); }
    public short getVisSourceFreq() { return visSourceFreq; }

    public void setSpeedUpgrades(int count) {
        this.speedUpgrades = Math.min(count, MAX_SPEED_UPGRADES);
        setChanged();
    }

    /** Crafts in the running job; 0 when idle. */
    protected int jobCount() {
        return job.running() ? job.count() : 0;
    }

    /** cvis the running order needs of {@code aspect} after discounts; 0 when idle. */
    public int requiredCvisForJob(Aspect aspect) {
        return job.running() ? vis.cost(job.aspects(), aspect, job.count()) : 0;
    }

    /** What the running order is waiting for: the first primal short of vis, or null (TEU-01). */
    @Nullable
    public VisWait visWait() {
        if (!job.running() || job.produced()) return null;
        for (Aspect primal : PRIMALS) {
            int need = requiredCvisForJob(primal);
            int have = vis.stored().getAmount(primal);
            if (have < need) return new VisWait(primal, have, need);
        }
        return null;
    }

    public record VisWait(Aspect aspect, int haveCvis, int needCvis) { }

    // ---- Saving ----

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag tag = super.getUpdateTag(reg);
        saveSlots(tag, reg);
        // 配方预览 3×3 材料（GUI 右下角显示）；客户端收到后按存档格式读取
        job.saveInputs(tag, reg);
        return tag;
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        if (tag.contains("AttachSide")) attachmentSide = Direction.from3DDataValue(tag.getInt("AttachSide"));
        visSourceFreq = tag.getShort("VisSourceFreq");
        // Up to 16x the normal cache: an order may have raised the limit before the save.
        vis.load(tag, maxStoredCvis() * 16L);
        fillSlots(() -> {
            for (int i = 0; i < SLOT_COUNT; i++) {
                internalInventory.setItem(i, ItemStack.parseOptional(reg, tag.getCompound("Slot" + i)));
            }
        });
        readGear();
        recountSpeedUpgrades();
        updatePatternSlots();
        job.load(tag, reg);
        onKnowledgeCoresChanged();
        if (job.running() && job.result().isEmpty()) restoreLegacyCraft();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("AttachSide", attachmentSide.get3DDataValue());
        tag.putInt("SpeedUpgrades", speedUpgrades);
        if (visSourceFreq != 0) tag.putShort("VisSourceFreq", visSourceFreq);
        vis.save(tag);
        job.save(tag, reg);
        saveSlots(tag, reg);
    }

    private void saveSlots(CompoundTag tag, HolderLookup.Provider reg) {
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack stack = internalInventory.getItem(i);
            if (!stack.isEmpty()) tag.put("Slot" + i, stack.save(reg));
        }
    }
}
