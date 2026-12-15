package thaumicenergistics.common.guide;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import thaumicenergistics.ThaumicEnergistics;

/**
 * Which page of the AE2 guide (GuideME) explains a Thaumic Energistics research. The Thaumonomicon shows a link to it
 * under the research (idea from Thaumic Energistics CE, MIT). Pages live in
 * {@code assets/thaumicenergistics/ae2guide/thaumicenergistics/}.
 */
public final class ThEGuidePages {
    /** The AE2 guide, which our pages are part of. */
    public static final ResourceLocation AE2_GUIDE = ResourceLocation.fromNamespaceAndPath("ae2", "guide");

    private static final Map<String, String> PAGES = Map.ofEntries(
            Map.entry("BASEENERGISTICS", "index"),
            Map.entry("ESSENTIASTORAGE", "essentia_storage"),
            Map.entry("DIGISENTIA", "essentia_storage"),
            Map.entry("ESSENTIAACCESSCARD", "essentia_io"),
            Map.entry("ESSENTIAPROVIDER", "essentia_io"),
            Map.entry("ESSENTIAVIBRATIONCHAMBER", "essentia_io"),
            Map.entry("FOCUS_AEWRENCH", "essentia_io"),
            Map.entry("ARCANECRAFTINGTERMINAL", "arcane_crafting"),
            Map.entry("WIRELESSARCANECRAFTINGTERMINAL", "arcane_crafting"),
            Map.entry("ARCANEASSEMBLER", "arcane_crafting"),
            Map.entry("KNOWLEDGEINSCRIBER", "arcane_crafting"),
            Map.entry("VISINTERFACE", "arcane_crafting"),
            Map.entry("MYSTICCRYSTALGROWTH", "crystals"),
            Map.entry("MYSTICCRYSTALCIRCUIT", "crystals"),
            Map.entry("MYSTICPROCESSOR", "crystals"),
            Map.entry("THAUMICCRYSTALTOOLS", "crystals"),
            Map.entry("CERTUS_DUPE", "crystals"),
            Map.entry("DISTILLATIONENCODER", "alchemy_automation"),
            Map.entry("INFUSIONPROVIDER", "infusion_automation"),
            Map.entry("INFUSIONMONITOR", "infusion_automation"),
            Map.entry("INFUSIONDRIVER", "infusion_automation"),
            Map.entry("GOLEMWIFIBACKPACK", "alchemy_automation"));

    private ThEGuidePages() { }

    /** The guide page for a research key, or null when there is none. */
    @Nullable
    public static ResourceLocation pageFor(String researchKey) {
        String page = PAGES.get(researchKey);
        return page == null ? null : ThaumicEnergistics.id("thaumicenergistics/" + page + ".md");
    }

    /** Every mapped page, for the check that they all exist. */
    public static java.util.Collection<String> allPages() {
        return new java.util.TreeSet<>(PAGES.values());
    }
}
