package thaumicenergistics.common.integration.polymorph;

import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

/**
 * Vanilla crafting lookups of the arcane terminal grid (S2). With Polymorph installed the player's chosen recipe
 * wins when several recipes share a grid, as in a crafting table; otherwise this is the plain recipe manager.
 * This class names no Polymorph type, so it loads without the mod.
 */
public final class CraftingRecipes {
    private static final boolean POLYMORPH = ModList.get().isLoaded("polymorph");

    private CraftingRecipes() { }

    public static Optional<RecipeHolder<CraftingRecipe>> find(AbstractContainerMenu menu, CraftingInput input,
            Level level, Player player) {
        if (POLYMORPH) {
            try {
                return ThEPolymorph.find(menu, input, level, player);
            } catch (LinkageError | RuntimeException e) {
                // An incompatible Polymorph must not break crafting.
            }
        }
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
    }

    /** The grid holds an arcane recipe or nothing: clear the choice list Polymorph shows. */
    public static void clearChoices(Player player) {
        if (POLYMORPH && player instanceof ServerPlayer serverPlayer) {
            try {
                ThEPolymorph.clearChoices(serverPlayer);
            } catch (LinkageError | RuntimeException ignored) {
            }
        }
    }
}
