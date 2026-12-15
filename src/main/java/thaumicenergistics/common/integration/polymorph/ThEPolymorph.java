package thaumicenergistics.common.integration.polymorph;

import com.illusivesoulworks.polymorph.api.PolymorphApi;
import java.util.Optional;
import java.util.TreeSet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/** Polymorph calls for {@link CraftingRecipes}; loaded only when Polymorph is installed. */
final class ThEPolymorph {
    private ThEPolymorph() { }

    static Optional<RecipeHolder<CraftingRecipe>> find(AbstractContainerMenu menu, CraftingInput input, Level level,
            Player player) {
        return PolymorphApi.getInstance().getRecipeManager()
                .getPlayerRecipe(menu, RecipeType.CRAFTING, input, level, player);
    }

    static void clearChoices(ServerPlayer player) {
        PolymorphApi.getInstance().getNetwork().sendRecipesListS2C(player, new TreeSet<>());
    }
}
