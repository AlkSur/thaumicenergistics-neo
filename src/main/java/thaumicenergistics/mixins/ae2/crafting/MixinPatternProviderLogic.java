package thaumicenergistics.mixins.ae2.crafting;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderLogic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import thaumicenergistics.common.crafting.PatternPushContext;

/** Lets a target see the whole pattern being pushed (see {@link PatternPushContext}). */
@Mixin(value = PatternProviderLogic.class, remap = false)
public abstract class MixinPatternProviderLogic {
    @Inject(method = "pushPattern", at = @At("HEAD"))
    private void thaumicenergistics$enterPush(IPatternDetails pattern, KeyCounter[] inputs,
            CallbackInfoReturnable<Boolean> cir) {
        PatternPushContext.enter(inputs);
    }

    @Inject(method = "pushPattern", at = @At("RETURN"))
    private void thaumicenergistics$exitPush(IPatternDetails pattern, KeyCounter[] inputs,
            CallbackInfoReturnable<Boolean> cir) {
        PatternPushContext.exit();
    }
}
