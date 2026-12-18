package thaumicenergistics.common.integration.tc;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;
import thaumicenergistics.common.crafting.ArcaneAssemblerPattern;

/**
 * 从 AE2 {@link IPatternDetails} 中提取 TC 研究键的辅助类。
 *
 * 两种样板携带研究键的方式：
 *  - 奥术装配器样板 {@link thaumicenergistics.common.crafting.ArcaneAssemblerPattern}：直接持 research 字段
 *  - 蒸馏处理样板（AE2 标准 processing pattern）：通过样板上 DataComponents.CUSTOM_DATA 的 research 字段标记
 */
public final class PatternResearchHelper {

    public static final String NBTKEY_RESEARCH = "research";

    private PatternResearchHelper() {}

    /**
     * 提取样板对应的 TC 研究键；无研究要求或未知样板时返回 null（表示不限制）。
     */
    @Nullable
    public static String getResearch(IPatternDetails pattern) {
        if (pattern instanceof ArcaneAssemblerPattern arcanePattern) {
            return arcanePattern.getResearch();
        }

        // 蒸馏处理样板：从样板上 CUSTOM_DATA 读 research 标记
        AEItemKey definition = pattern.getDefinition();
        if (definition != null) {
            ItemStack patternStack = definition.toStack();
            CustomData customData = patternStack.get(DataComponents.CUSTOM_DATA);
            if (customData != null) {
                CompoundTag tag = customData.copyTag();
                if (tag.contains(NBTKEY_RESEARCH)) {
                    String research = tag.getString(NBTKEY_RESEARCH);
                    return research.isEmpty() ? null : research;
                }
            }
        }
        return null;
    }

    /**
     * For a processing pattern that lays out an infusion (a center item and components, as the JEI transfer
     * encodes it), the research the player still lacks; null when the player knows a matching recipe or the
     * pattern is no infusion at all. The infusion driver starts these with the player's research, so a job
     * the player could not finish is refused when it is submitted, like arcane patterns.
     */
    @Nullable
    public static String missingInfusionResearch(IPatternDetails pattern, net.minecraft.world.entity.player.Player player) {
        if (pattern instanceof ArcaneAssemblerPattern) {
            return null;
        }
        java.util.List<ItemStack> items = new java.util.ArrayList<>();
        for (var input : pattern.getInputs()) {
            var possible = input.getPossibleInputs();
            if (possible.length == 0 || !(possible[0].what() instanceof AEItemKey key)) {
                continue;
            }
            long count = possible[0].amount() * input.getMultiplier();
            for (long i = 0; i < count && items.size() < 64; i++) {
                items.add(key.toStack(1));
            }
        }
        if (items.size() < 2) {
            return null;
        }
        String missing = null;
        for (Object candidate : thaumcraft.api.ThaumcraftApi.getCraftingRecipes()) {
            if (!(candidate instanceof thaumcraft.api.crafting.InfusionRecipe recipe)) {
                continue;
            }
            if (!layoutMatches(recipe, items)) {
                continue;
            }
            String research = recipe.research();
            if (research == null || research.isEmpty()
                    || thaumcraft.api.research.ResearchApi.isComplete(player, research)) {
                return null;
            }
            if (missing == null) {
                missing = research;
            }
        }
        return missing;
    }

    /** Whether the items are this recipe's center plus its components, with any one of them as the center. */
    private static boolean layoutMatches(thaumcraft.api.crafting.InfusionRecipe recipe, java.util.List<ItemStack> items) {
        for (int center = 0; center < items.size(); center++) {
            ItemStack central = items.get(center);
            if (center > 0 && ItemStack.isSameItemSameComponents(central, items.get(center - 1))) {
                continue; // the same item again, next to its twin: already tried as the center
            }
            try {
                if (!thaumcraft.api.crafting.InfusionRecipe.matchesIngredient(central, recipe.centralIngredient())) {
                    continue;
                }
                var components = new java.util.ArrayList<>(items);
                components.remove(center);
                if (thaumcraft.api.crafting.InfusionRecipe.matchesComponents(components,
                        recipe.componentIngredients(central))) {
                    return true;
                }
            } catch (RuntimeException broken) {
                return false; // an addon recipe that cannot judge these items is not the one
            }
        }
        return false;
    }
}
