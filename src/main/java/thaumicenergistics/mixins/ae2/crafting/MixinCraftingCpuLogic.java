package thaumicenergistics.mixins.ae2.crafting;

import appeng.crafting.execution.CraftingCpuLogic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import thaumicenergistics.common.crafting.CraftJobContext;

/** Lets crafting providers see which job pushes a pattern, so they can notice when it is canceled. */
@Mixin(value = CraftingCpuLogic.class, remap = false)
public abstract class MixinCraftingCpuLogic {

    @Inject(method = "executeCrafting", at = @At("HEAD"), remap = false)
    private void thaumicenergistics$enterJob(CallbackInfoReturnable<Integer> cir) {
        CraftJobContext.enter(((CraftingCpuLogic) (Object) this).getLastLink());
    }

    @Inject(method = "executeCrafting", at = @At("RETURN"), remap = false)
    private void thaumicenergistics$exitJob(CallbackInfoReturnable<Integer> cir) {
        CraftJobContext.exit();
    }
}
