package thaumicenergistics.common.entities;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.aspects.IEssentiaContainerItem;
import thaumcraft.api.golems.IGolem;
import thaumicenergistics.ThaumicEnergistics;
import thaumicenergistics.common.integration.tc.TCReflection;
import thaumicenergistics.common.network.GolemBackpackSyncPacket;

/**
 * 傀儡背包无线网络交互的 Tick 驱动 AI。
 * 按 1.7.10 的 AI 体系，根据傀儡核心类型执行不同 AE 网络操作：
 * FILL(0)/GATHER(2) 物品、LIQUID(5) 流体、ESSENTIA(6) 源质。
 */
@EventBusSubscriber(modid = ThaumicEnergistics.MODID)
public final class GolemBackpackTickHandler {

    /**
     * 网络操作冷却时间（tick），与 1.7.10 {@code AIAENetworkGolem.NETWORK_COOLDOWN} 一致。
     */
    private static final int NETWORK_COOLDOWN = 20;

    /**
     * What the clients were last told about each golem, and when it next uses the network. Server thread only;
     * after a reload the golem simply starts over.
     */
    private static final Map<IGolem, State> STATES = new WeakHashMap<>();

    private static final class State {
        private int nextWork;
        @Nullable private GolemBackpackSyncPacket sent;
    }

    private GolemBackpackTickHandler() {
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof IGolem golem)) {
            return;
        }

        if (!(golem.asMob().level() instanceof ServerLevel)) {
            return;
        }

        if (!GolemBackpackHandler.hasBackpack(golem)) {
            forget(golem);
            return;
        }

        GlobalPos linkTarget = GolemBackpackHandler.getBackpackLink(golem);
        if (linkTarget == null) {
            return;
        }

        State state = STATES.computeIfAbsent(golem, ignored -> new State());
        if (golem.asMob().tickCount < state.nextWork) {
            return;
        }
        state.nextWork = golem.asMob().tickCount + NETWORK_COOLDOWN;

        WirelessAELinkGolem link = new WirelessAELinkGolem(golem, linkTarget);
        boolean connected = link.isConnected();
        syncBackpackStatus(golem, state, connected);
        if (!connected) {
            return;
        }

        int maxRate = WirelessAELinkGolem.getMaxItemRate(golem);

        int core = golem.getCore();
        switch (core) {
            case 0 -> doFill(golem, link, maxRate);
            case 2 -> doGather(golem, link, maxRate);
            case 5 -> doLiquid(golem, link);
            case 6 -> doEssentia(golem, link);
            default -> {}
        }
    }

    /** The golem has no backpack any more: tell the clients that drew one. */
    static void forget(IGolem golem) {
        State state = STATES.isEmpty() ? null : STATES.remove(golem);
        if (state != null && state.sent != null) {
            PacketDistributor.sendToPlayersTrackingEntity(golem.asMob(), new GolemBackpackSyncPacket(
                    golem.asMob().getId(), GolemBackpackSyncPacket.STATUS_NO_BACKPACK, 0));
        }
    }

    /** Changes are sent once, so a player who comes near later gets the current state here. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof IGolem golem) || !(event.getEntity() instanceof ServerPlayer player)) return;
        State state = STATES.get(golem);
        if (state != null && state.sent != null) PacketDistributor.sendToPlayer(player, state.sent);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        STATES.clear();
    }

    /**
     * GATHER 核心 (ID=2): 傀儡手持物品时存入 AE 网络（对应 1.7.10 AIGolemWifiGather）。
     */
    private static void doGather(IGolem golem, WirelessAELinkGolem link, int maxRate) {
        ItemStack held = golem.carried();
        if (held.isEmpty()) {
            return;
        }

        link.depositStack(held, maxRate);

        if (held.isEmpty()) {
            golem.setCarried(ItemStack.EMPTY);
            golem.startActionTimer();
        }
    }

    /**
     * FILL 核心 (ID=0): 从 AE 网络提取物品给傀儡，用于填充 home 容器（对应 1.7.10 AIGolemWifiFill）。
     * 与 TC 原版 workFill 的区别：原版从附近标记容器取物，无线背包版直接从 ME 网络取。
     */
    private static void doFill(IGolem golem, WirelessAELinkGolem link, int maxRate) {
        if (!golem.carried().isEmpty()) {
            return;
        }

        Container homeContainer = getHomeContainer(golem);
        if (homeContainer == null) {
            return;
        }

        ItemStack filterToExtract = null;
        int extractAmount = 0;

        for (int slot = 0; slot < 9; slot++) {
            ItemStack filter = golem.getFilter(slot);
            if (filter.isEmpty()) {
                continue;
            }

            int desired = Math.max(1, filter.getCount());
            int current = countInContainer(homeContainer, filter);
            int needed = desired - current;

            if (needed <= 0) {
                continue;
            }

            if (!hasRoom(homeContainer, filter, golem.homeFacing())) {
                continue;
            }

            filterToExtract = filter.copyWithCount(1);
            extractAmount = Math.min(needed, golem.carryLimit());
            break;
        }

        if (filterToExtract == null) {
            return;
        }

        ItemStack request = filterToExtract.copyWithCount(extractAmount);
        ItemStack extracted = link.extractStack(request, maxRate);
        if (extracted != null && !extracted.isEmpty()) {
            golem.setCarried(extracted);
            golem.startActionTimer();
        }
    }

    /**
     * 获取傀儡 home 位置的容器（对应 TC 的 homeContainer）。
     */
    @Nullable
    private static Container getHomeContainer(IGolem golem) {
        BlockPos home = golem.home();
        BlockPos apparatusPos = home.relative(golem.homeFacing().getOpposite());

        Container container = containerAt(golem.asMob().level(), apparatusPos);
        if (container != null) {
            return container;
        }

        return containerAt(golem.asMob().level(), home);
    }

    @Nullable
    private static Container containerAt(Level level, BlockPos pos) {
        BlockEntity be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        if (be instanceof Container container) {
            return container;
        }
        return null;
    }

    /**
     * 计算容器中匹配物品的数量。
     * 对应 TC 的 {@code count} 方法。
     */
    private static int countInContainer(Container container, ItemStack match) {
        int count = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (ItemStack.isSameItemSameComponents(stack, match)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /**
     * 检查容器是否还有空间放入指定物品（对应 TC 的 hasRoom）。
     */
    private static boolean hasRoom(Container container, ItemStack stack, Direction side) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty()) {
                return true;
            }
            if (ItemStack.isSameItemSameComponents(existing, stack) && existing.getCount() < existing.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    /** 背包连接状态或皮肤有变化时通知客户端（替代 1.7.10 DataWatcher 同步）。 */
    private static void syncBackpackStatus(IGolem golem, State state, boolean connected) {
        var packet = new GolemBackpackSyncPacket(golem.asMob().getId(),
                connected ? GolemBackpackSyncPacket.STATUS_IN_RANGE : GolemBackpackSyncPacket.STATUS_OUT_OF_RANGE,
                GolemBackpackHandler.getBackpackSkin(golem).ordinal());
        if (packet.equals(state.sent)) return;
        state.sent = packet;
        PacketDistributor.sendToPlayersTrackingEntity(golem.asMob(), packet);
    }

    /**
     * LIQUID 核心 (ID=5): 从 AE 网络提取流体给傀儡（对应 1.7.10 AIGolemWifiLiquid）。
     */
    private static void doLiquid(IGolem golem, WirelessAELinkGolem link) {
        FluidStack carried = golem.fluidCarried();
        if (!carried.isEmpty()) {
            return;
        }

        for (int slot = 0; slot < 9; slot++) {
            ItemStack filter = golem.getFilter(slot);
            if (filter.isEmpty()) continue;

            var fluidHandler = filter.getCapability(Capabilities.FluidHandler.ITEM);
            if (fluidHandler == null) continue;

            for (int tank = 0; tank < fluidHandler.getTanks(); tank++) {
                FluidStack fluid = fluidHandler.getFluidInTank(tank);
                if (fluid.isEmpty()) continue;

                int maxRate = WirelessAELinkGolem.getMaxFluidRate(golem);
                int requestAmount = Math.min(golem.fluidCarryLimit(), maxRate);
                FluidStack request = fluid.copyWithAmount(requestAmount);
                FluidStack extracted = link.extractFluid(request, maxRate);

                if (extracted != null && !extracted.isEmpty()) {
                    golem.setFluidCarried(extracted);
                    golem.startActionTimer();
                    return;
                }
            }
        }
    }

    /**
     * ESSENTIA 核心 (ID=6): 傀儡与 AE 源质网络交互（对应 1.7.10 AIGolemWifiEssentia）。
     */
    private static final String NBT_FROM_NETWORK_ASPECT = "ThEEssentiaFromNetwork";
    private static final String NBT_FROM_NETWORK_TIME = "ThEEssentiaFromNetworkTime";
    /** How long essentia taken from the network may be carried before it goes back (30 s). */
    private static final long NETWORK_HOLD_TICKS = 600;

    private static void clearNetworkMark(net.minecraft.nbt.CompoundTag data) {
        data.remove(NBT_FROM_NETWORK_ASPECT);
        data.remove(NBT_FROM_NETWORK_TIME);
    }

    private static void doEssentia(IGolem golem, WirelessAELinkGolem link) {
        Aspect aspect = golem.essentiaCarried();
        int amount = golem.essentiaAmount();
        var data = golem.asMob().getPersistentData();
        long now = golem.asMob().level().getGameTime();

        if (aspect != null && amount > 0) {
            // Essentia this core just took from the network is on its way to a jar: do not put it straight
            // back (a slow walk used to undo every delivery). Only after NETWORK_HOLD_TICKS, e.g. when every
            // jar is full, does it return to the network (TEG-02).
            if (aspect.getTag().equals(data.getString(NBT_FROM_NETWORK_ASPECT))
                    && now - data.getLong(NBT_FROM_NETWORK_TIME) < NETWORK_HOLD_TICKS) {
                return;
            }
            ResourceLocation aspectId = TCReflection.getAspectId(aspect);
            int deposited = link.depositEssentia(aspectId, amount);
            if (deposited > 0) {
                int remaining = amount - deposited;
                golem.setEssentiaCarried(remaining > 0 ? aspect : null, remaining);
                golem.startActionTimer();
                if (remaining <= 0) clearNetworkMark(data);
            }
            return;
        }
        clearNetworkMark(data);

        for (int slot = 0; slot < 9; slot++) {
            ItemStack filter = golem.getFilter(slot);
            if (filter.isEmpty()) continue;

            if (filter.getItem() instanceof IEssentiaContainerItem containerItem) {
                AspectList aspectList = containerItem.getAspects(filter);
                if (aspectList == null || aspectList.size() == 0) continue;

                for (Aspect filterAspect : aspectList.getAspects()) {
                    ResourceLocation aspectId = TCReflection.getAspectId(filterAspect);
                    int requestAmount = Math.min(golem.carryLimit(), WirelessAELinkGolem.getMaxEssentiaRate(golem));
                    int extracted = link.extractEssentia(aspectId, requestAmount);
                    if (extracted > 0) {
                        golem.setEssentiaCarried(filterAspect, extracted);
                        golem.startActionTimer();
                        data.putString(NBT_FROM_NETWORK_ASPECT, filterAspect.getTag());
                        data.putLong(NBT_FROM_NETWORK_TIME, now);
                        return;
                    }
                }
            }
        }
    }
}
