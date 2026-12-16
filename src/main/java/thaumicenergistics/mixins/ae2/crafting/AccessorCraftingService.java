package thaumicenergistics.mixins.ae2.crafting;

import appeng.crafting.CraftingLinkNexus;
import appeng.me.service.CraftingService;
import java.util.Map;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Finds a crafting job's link by id after a reload, when the live link object is gone. */
@Mixin(value = CraftingService.class, remap = false)
public interface AccessorCraftingService {
    @Accessor(value = "craftingLinks", remap = false)
    Map<UUID, CraftingLinkNexus> thaumicenergistics$craftingLinks();
}
