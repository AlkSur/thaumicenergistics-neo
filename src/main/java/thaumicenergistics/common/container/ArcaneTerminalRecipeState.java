package thaumicenergistics.common.container;

import appeng.api.inventories.InternalInventory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import thaumcraft.api.ThaumcraftApi;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.wands.WandApi;

/** 配方解析与法杖成本计算；菜单只负责槽位及同步状态。 */
public final class ArcaneTerminalRecipeState {
    public record Match(ItemStack output, AspectList cost, boolean arcane) { }

    private ArcaneTerminalRecipeState() { }

    public static Match resolve(InternalInventory grid, ItemStack wand, Player player,
            net.minecraft.world.inventory.AbstractContainerMenu menu) {
        var level = player.level();
        if (level.getServer() != null) {
            var container = grid.toContainer();
            var arcane = ThaumcraftApi.findArcaneRecipe(container, player);
            var output = arcane == null ? ItemStack.EMPTY : arcane.getCraftingResult(container);
            if (!output.isEmpty()) {
                var cost = arcane.cost(container);
                thaumicenergistics.common.integration.polymorph.CraftingRecipes.clearChoices(player);
                return new Match(hasEnoughVis(wand, cost, player) ? output : ItemStack.EMPTY, cost, true);
            }
        }
        var items = new ArrayList<ItemStack>(grid.size());
        for (int i = 0; i < grid.size(); i++) items.add(grid.getStackInSlot(i).copy());
        var input = CraftingInput.ofPositioned(3, 3, items).input();
        var recipe = thaumicenergistics.common.integration.polymorph.CraftingRecipes.find(menu, input, level, player);
        return new Match(recipe.map(holder -> holder.value().assemble(input, level.registryAccess()))
                .orElse(ItemStack.EMPTY), null, false);
    }

    public static boolean hasEnoughVis(ItemStack stack, AspectList cost, Player player) {
        if (cost == null || cost.isEmpty()) return true;
        if (stack.isEmpty() || !WandApi.isWand(stack)
                || !WandApi.fitsArcaneWorkbench(stack)) return false;
        var centivis = new AspectList();
        for (var aspect : cost.aspects()) centivis.add(aspect, cost.amount(aspect) * 100);
        return WandApi.consumeVis(stack, player, centivis, false, true);
    }

    public static String displayedCosts(ItemStack stack, AspectList cost, Player player) {
        if (cost == null || cost.isEmpty()) return "";
        var result = new StringBuilder();
        for (var entry : cost.aspects.entrySet()) {
            if (!result.isEmpty()) result.append(',');
            float modifier = WandApi.costModifier(stack, player, entry.getKey(), true);
            result.append(entry.getKey().getTag()).append('=')
                    .append(Math.max(0, Math.round(entry.getValue() * modifier)));
        }
        return result.toString();
    }

    public static Map<String, Integer> parseCosts(String data) {
        var result = new LinkedHashMap<String, Integer>();
        for (var part : data.split(",")) {
            var pair = part.split("=", 2);
            if (pair.length != 2) continue;
            try { result.put(pair[0], Integer.parseInt(pair[1])); }
            catch (NumberFormatException ignored) { }
        }
        return result;
    }
}
