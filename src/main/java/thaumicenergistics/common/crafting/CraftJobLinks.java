package thaumicenergistics.common.crafting;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import thaumicenergistics.mixins.ae2.crafting.AccessorCraftingLinkNexus;
import thaumicenergistics.mixins.ae2.crafting.AccessorCraftingService;

/** Finds the live link of an AE2 crafting job by its id, for a machine that kept only the id across a reload. */
public final class CraftJobLinks {
    private CraftJobLinks() { }

    /** The link, or null while the job's CPU is not loaded or when the job is over. */
    @Nullable
    public static ICraftingLink find(IGrid grid, UUID job) {
        var service = grid.getCraftingService();
        // A job a player ordered is a standalone link, which AE2 keeps only in the CPU that runs it.
        for (var cpu : service.getCpus()) {
            if (cpu instanceof CraftingCPUCluster cluster) {
                var link = cluster.craftingLogic.getLastLink();
                if (link != null && job.equals(link.getCraftingID())) {
                    return link;
                }
            }
        }
        if (service instanceof AccessorCraftingService links) {
            var nexus = links.thaumicenergistics$craftingLinks().get(job);
            if (nexus != null) {
                return ((AccessorCraftingLinkNexus) nexus).thaumicenergistics$cpuLink();
            }
        }
        return null;
    }
}
