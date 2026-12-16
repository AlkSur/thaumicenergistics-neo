package thaumicenergistics.client;

import thaumcraft.api.research.ScanApi;
import appeng.api.stacks.AEItemKey;
import appeng.client.gui.me.common.RepoSlot;
import appeng.menu.me.common.MEStorageMenu;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.inventory.Slot;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import thaumcraft.api.registry.ThaumcraftItems;
import thaumcraft.api.registry.ThaumcraftSounds;
import thaumicenergistics.common.network.TerminalThaumometerScanC2SPacket;

/**
 * Thaumometer scanning inside ME terminals (TEU-S0). Thaumcraft scans an inventory slot when the player holds a
 * Thaumometer on the cursor over it, but AE2's terminal entries are read-only client slots it skips. This does
 * the same for them: hover an item the network stores for {@link ScanApi#SCAN_TICKS} ticks and
 * the server scans it. While the cursor holds a Thaumometer, entries not yet scanned get a small gold mark.
 *
 * <p>Works in every screen whose menu is an AE2 {@link MEStorageMenu}: AE2's terminals, wireless terminals and
 * addon terminals built on them, and TE's arcane terminal. Craftable-only entries cannot be scanned.
 */
public final class TerminalThaumometerScanning {
    private static final int SOUND_START_TICK = 3;
    private static final int MARK_COLOR = 0xFFD7A43A;
    /** Scanned state is re-read this often; Thaumcraft syncs scans to the client. */
    private static final int MARK_CACHE_TICKS = 20;

    private static AEItemKey hovered;
    private static AEItemKey completed;
    private static int hoveredTicks;
    private static int containerId = -1;
    private static final Map<AEItemKey, Boolean> SCANNED = new HashMap<>();
    private static int cacheAge;

    private TerminalThaumometerScanning() {
    }

    private static boolean holdingThaumometer(AbstractContainerScreen<?> screen) {
        return screen.getMenu() instanceof MEStorageMenu
                && screen.getMenu().getCarried().is(ThaumcraftItems.THAUMOMETER.get());
    }

    /** The stored item under the mouse, or null: entries that are only craftable cannot be scanned. */
    private static AEItemKey scannableUnderMouse(AbstractContainerScreen<?> screen) {
        Slot slot = screen.getSlotUnderMouse();
        if (!(slot instanceof RepoSlot repo) || repo.getEntry() == null) return null;
        return repo.getEntry().getWhat() instanceof AEItemKey key && repo.getStoredAmount() > 0 ? key : null;
    }

    private static boolean scanned(AEItemKey key) {
        var player = Minecraft.getInstance().player;
        if (player == null) return true;
        return SCANNED.computeIfAbsent(key, k -> {
            var target = ScanApi.ofItem(k.toStack()).orElse(null);
            // Items with nothing to learn count as scanned: no mark, no scan.
            return target == null || target.rewardAspects().isEmpty()
                    || ScanApi.isScanned(player, target);
        });
    }

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen) || !holdingThaumometer(screen)) {
            reset();
            return;
        }
        var g = event.getGuiGraphics();
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 400.0F);
        for (Slot slot : screen.getMenu().slots) {
            if (slot instanceof RepoSlot repo && repo.getEntry() != null && repo.getStoredAmount() > 0
                    && repo.getEntry().getWhat() instanceof AEItemKey key && !scanned(key)) {
                int x = screen.getGuiLeft() + slot.x + 13;
                int y = screen.getGuiTop() + slot.y;
                g.fill(x, y, x + 3, y + 3, 0xFF3A2A10);
                g.fill(x, y, x + 2, y + 2, MARK_COLOR);
            }
        }
        AEItemKey key = scannableUnderMouse(screen);
        if (key == null || scanned(key)) {
            clearHover();
        } else {
            int menuId = screen.getMenu().containerId;
            if (!key.equals(hovered) || menuId != containerId) {
                hovered = key;
                containerId = menuId;
                hoveredTicks = 0;
                if (!key.equals(completed)) completed = null;
            }
            if (!key.equals(completed)) {
                String dots = hoveredTicks * 4 >= ScanApi.SCAN_TICKS * 3 ? "..."
                        : hoveredTicks * 2 >= ScanApi.SCAN_TICKS ? ".."
                        : hoveredTicks * 4 >= ScanApi.SCAN_TICKS ? "." : "";
                g.drawString(Minecraft.getInstance().font,
                        Component.translatable("message.thaumcraft.inventory_scanning", dots),
                        event.getMouseX(), event.getMouseY() - 30, MARK_COLOR, true);
            }
        }
        g.pose().popPose();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (++cacheAge >= MARK_CACHE_TICKS) {
            cacheAge = 0;
            SCANNED.clear();
        }
        if (mc.player == null || !(mc.screen instanceof AbstractContainerScreen<?> screen)
                || !holdingThaumometer(screen) || screen.getMenu().containerId != containerId) {
            clearHover();
            return;
        }
        if (hovered == null || hovered.equals(completed)) return;
        hoveredTicks++;
        if (hoveredTicks > SOUND_START_TICK && hoveredTicks % 4 == 0 && mc.level != null) {
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                    ThaumcraftSounds.event("cameraticks"), SoundSource.PLAYERS,
                    0.2F, 0.45F + mc.level.random.nextFloat() * 0.1F, false);
        }
        if (hoveredTicks >= ScanApi.SCAN_TICKS) {
            PacketDistributor.sendToServer(new TerminalThaumometerScanC2SPacket(containerId, hovered.toStack()));
            completed = hovered;
            hoveredTicks = 0;
            SCANNED.remove(hovered);
        }
    }

    private static void clearHover() {
        hovered = null;
        hoveredTicks = 0;
        containerId = -1;
    }

    private static void reset() {
        clearHover();
        completed = null;
    }
}
