package thaumicenergistics.common.crafting;

import appeng.api.networking.crafting.ICraftingLink;
import org.jetbrains.annotations.Nullable;

/**
 * The AE2 crafting job whose patterns are being pushed right now. AE2 never tells a crafting provider which
 * job an order belongs to, so {@code MixinCraftingCpuLogic} sets this around {@code executeCrafting}; a machine
 * that takes an order records the link and can notice when the player cancels that job.
 */
public final class CraftJobContext {
    private static final ThreadLocal<ICraftingLink> CURRENT = new ThreadLocal<>();

    private CraftJobContext() { }

    public static void enter(@Nullable ICraftingLink link) {
        if (link == null) CURRENT.remove(); else CURRENT.set(link);
    }

    public static void exit() {
        CURRENT.remove();
    }

    /** The job pushing patterns on this thread, or null when the caller is not AE2's crafting CPU (e.g. Neo ECO AE). */
    @Nullable
    public static ICraftingLink current() {
        return CURRENT.get();
    }
}
