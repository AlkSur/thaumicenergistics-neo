package thaumicenergistics.common.crafting;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.ThaumcraftApi;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.crafting.IArcaneRecipe;
import thaumicenergistics.common.inventory.HandlerKnowledgeCore;
import thaumicenergistics.common.integration.tc.ArcaneCraftingPattern;
import thaumicenergistics.init.ModItems;

/**
 * Writes the arcane recipe in a crafting grid into a knowledge core the player carries, so the arcane terminal can
 * record recipes without a knowledge inscriber. The recipe must be one the player can craft (research included),
 * the same rule as the inscriber.
 */
public final class KnowledgeCoreWriter {
    public enum Result { WRITTEN, NO_RECIPE, NO_CORE, ALREADY_STORED, CORE_FULL }

    private KnowledgeCoreWriter() { }

    public static Result write(Player player, Container grid) {
        ArcaneCraftingPattern pattern = patternFor(player, grid);
        if (pattern == null) {
            return Result.NO_RECIPE;
        }
        var inventory = player.getInventory();
        boolean sawCore = false;
        // A core that already has the recipe wins; otherwise the first with room.
        int target = -1;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.is(ModItems.KNOWLEDGE_CORE.get())) {
                continue;
            }
            sawCore = true;
            var handler = new HandlerKnowledgeCore(stack);
            if (handler.getMatchingPattern(pattern) != null) {
                return Result.ALREADY_STORED;
            }
            if (target < 0 && handler.hasRoomToStorePattern()) {
                target = slot;
            }
        }
        if (!sawCore) {
            return Result.NO_CORE;
        }
        if (target < 0) {
            return Result.CORE_FULL;
        }
        ItemStack stack = inventory.getItem(target);
        if (stack.getCount() > 1) {
            // Cores stack while blank: write a single one and give it back on its own.
            ItemStack single = stack.split(1);
            new HandlerKnowledgeCore(single).addPattern(pattern);
            if (!inventory.add(single)) {
                player.drop(single, false);
            }
        } else {
            new HandlerKnowledgeCore(stack).addPattern(pattern);
        }
        inventory.setChanged();
        return Result.WRITTEN;
    }

    /** The arcane recipe in the grid as the player may craft it, or null. */
    @Nullable
    static ArcaneCraftingPattern patternFor(Player player, Container grid) {
        IArcaneRecipe recipe = null;
        for (Object candidate : ThaumcraftApi.getCraftingRecipes()) {
            try {
                if (candidate instanceof IArcaneRecipe arcane && arcane.matches(grid, player.level(), player)) {
                    recipe = arcane;
                    break;
                }
            } catch (RuntimeException broken) {
                // An addon recipe that cannot judge this grid is not the one.
            }
        }
        if (recipe == null) {
            return null;
        }
        ItemStack result = recipe.getCraftingResult(grid);
        if (result.isEmpty()) {
            return null;
        }
        AspectList aspects = recipe.getAspects(grid);
        if (aspects == null || aspects.isEmpty()) {
            aspects = recipe.getAspects();
        }
        ItemStack[] inputs = new ItemStack[9];
        for (int i = 0; i < 9; i++) {
            ItemStack stack = i < grid.getContainerSize() ? grid.getItem(i) : ItemStack.EMPTY;
            inputs[i] = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        }
        return new ArcaneCraftingPattern(aspects == null ? new AspectList() : aspects.copy(), result.copy(), inputs,
                recipe.getResearch());
    }
}
