package thaumicenergistics.common.crafting;

import appeng.api.crafting.IPatternDetails;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import thaumicenergistics.common.integration.tc.ArcaneCraftingPattern;
import thaumicenergistics.common.inventory.KnowledgeCoreContents;
import thaumicenergistics.init.ModItems;

/** The recipes a machine offers from the knowledge cores in it. */
public final class KnowledgeCorePatterns {
    private KnowledgeCorePatterns() { }

    /** Every readable recipe; the same recipe on two cores is offered once. */
    public static List<IPatternDetails> available(List<ItemStack> cores) {
        var result = new ArrayList<IPatternDetails>();
        var seen = new HashSet<IPatternDetails>();
        for (ItemStack core : cores) {
            if (!core.is(ModItems.KNOWLEDGE_CORE.get())) continue;
            for (var pattern : KnowledgeCoreContents.of(core).craftable()) {
                if (seen.add(pattern)) result.add(pattern);
            }
        }
        return result;
    }

    /** The one recipe that makes exactly this stack, or null when there is none or more than one. */
    @Nullable
    public static ArcaneCraftingPattern onlyRecipeFor(ItemStack output, List<ItemStack> cores) {
        if (output.isEmpty()) return null;
        ArcaneCraftingPattern found = null;
        for (ItemStack core : cores) {
            if (!core.is(ModItems.KNOWLEDGE_CORE.get())) continue;
            for (var pattern : KnowledgeCoreContents.of(core).patterns()) {
                if (!ItemStack.matches(pattern.getResult(), output)) continue;
                if (found != null) return null;
                found = pattern;
            }
        }
        return found;
    }
}
