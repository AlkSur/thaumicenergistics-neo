package thaumicenergistics.mixins.ae2.crafting;

import appeng.crafting.CraftingLink;
import appeng.crafting.CraftingLinkNexus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The CPU side of a crafting job's link, to follow its cancel state after a reload. */
@Mixin(value = CraftingLinkNexus.class, remap = false)
public interface AccessorCraftingLinkNexus {
    @Accessor(value = "cpu", remap = false)
    CraftingLink thaumicenergistics$cpuLink();
}
