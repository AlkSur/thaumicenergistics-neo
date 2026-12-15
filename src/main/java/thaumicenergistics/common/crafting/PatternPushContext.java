package thaumicenergistics.common.crafting;

import appeng.api.stacks.KeyCounter;
import org.jetbrains.annotations.Nullable;

/**
 * The inputs a pattern provider is pushing right now, set around {@code PatternProviderLogic.pushPattern}. AE2 asks a
 * target about one input at a time; a machine that needs room for the whole pattern (the infusion driver: one
 * pedestal per item) reads the rest here.
 */
public final class PatternPushContext {
    private static final ThreadLocal<KeyCounter[]> INPUTS = new ThreadLocal<>();

    private PatternPushContext() { }

    public static void enter(KeyCounter[] inputs) {
        INPUTS.set(inputs);
    }

    public static void exit() {
        INPUTS.remove();
    }

    @Nullable
    public static KeyCounter[] current() {
        return INPUTS.get();
    }
}
