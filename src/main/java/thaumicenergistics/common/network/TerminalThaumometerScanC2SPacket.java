package thaumicenergistics.common.network;

import thaumcraft.api.research.ScanApi;
import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.menu.me.common.MEStorageMenu;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import thaumcraft.api.registry.ThaumcraftItems;
import thaumicenergistics.ThaumicEnergistics;
import thaumicenergistics.common.container.MenuResources;

/**
 * Client to server: the player held a Thaumometer over an item in an ME terminal long enough to scan it (TEU-S0).
 * AE2's terminal entries are client-only read-only slots, so Thaumcraft's own inventory scan skips them.
 *
 * <p>The client names only the item. The server scans it only when the player's open menu is that ME terminal,
 * the cursor holds a Thaumometer, the terminal shows the item and the network can hand out at least one: the
 * same rule as scanning a stack in the inventory, which must be there to be scanned.
 */
public record TerminalThaumometerScanC2SPacket(int containerId, ItemStack stack) implements CustomPacketPayload {

    public static final Type<TerminalThaumometerScanC2SPacket> TYPE =
            new Type<>(ThaumicEnergistics.id("terminal_thaumometer_scan"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalThaumometerScanC2SPacket> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, TerminalThaumometerScanC2SPacket::containerId,
                    ItemStack.STREAM_CODEC, TerminalThaumometerScanC2SPacket::stack,
                    TerminalThaumometerScanC2SPacket::new);

    /** Scans take {@link ScanApi#SCAN_TICKS} ticks of hovering; refuse bursts faster than that. */
    private static final int MIN_INTERVAL_TICKS = Math.max(1, ScanApi.SCAN_TICKS - 5);
    private static final Map<UUID, Long> LAST_SCAN = new ConcurrentHashMap<>();

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handleOnServer(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) scan(player, containerId, stack);
        });
    }

    /** Validates and commits one terminal scan; true when it added the scan. Public for GameTests. */
    public static boolean scan(ServerPlayer player, int containerId, ItemStack stack) {
        if (stack.isEmpty() || !(player.containerMenu instanceof MEStorageMenu menu)
                || menu.containerId != containerId
                || !menu.getCarried().is(ThaumcraftItems.THAUMOMETER.get())
                || !menu.getLinkStatus().connected()) {
            return false;
        }
        var key = AEItemKey.of(stack);
        if (key == null || !menu.isKeyVisible(key)) return false;
        long now = player.serverLevel().getGameTime();
        Long last = LAST_SCAN.get(player.getUUID());
        if (last != null && now - last >= 0 && now - last < MIN_INTERVAL_TICKS) return false;
        if (MenuResources.getStorage(menu).extract(key, 1, Actionable.SIMULATE, menu.getActionSource()) < 1) {
            return false;
        }
        var target = ScanApi.ofItem(key.toStack()).orElse(null);
        if (target == null) return false;
        LAST_SCAN.put(player.getUUID(), now);
        if (ScanApi.complete(player, target)) return true;
        // As in Thaumcraft's inventory scan: say which aspect is missing, stay quiet on duplicates.
        if (!ScanApi.isScanned(player, target)) {
            ScanApi.missingAspect(player, target).ifPresent(aspect ->
                    player.displayClientMessage(Component.translatable("tc.discoveryerror", aspect.displayName()), false));
        }
        return false;
    }

    /** Forgets a player's cooldown, for GameTests that scan several items in a row. */
    public static void resetCooldown(ServerPlayer player) {
        LAST_SCAN.remove(player.getUUID());
    }
}
