package thaumicenergistics.tests;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.helpers.InventoryAction;
import appeng.menu.me.common.MEStorageMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.common.integration.appeng.AEssentiaKey;
import thaumicenergistics.common.integration.tc.AspectIds;
import thaumicenergistics.common.integration.tc.EssentiaItemContainers;
import thaumicenergistics.init.ModItems;

/** Player report: taking essentia into a phial from a plain ME terminal crashed. */
@GameTestHolder("thaumicenergistics_tests")
@PrefixGameTestTemplate(false)
public final class PhialTerminalChecks {
    private PhialTerminalChecks() { }

    private static ItemStack tc(String path, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("thaumcraft", path)), count);
    }

    private static void interact(MEStorageMenu menu, ServerPlayer player, AEssentiaKey key, InventoryAction action)
            throws ReflectiveOperationException {
        var method = MEStorageMenu.class.getDeclaredMethod("handleNetworkInteraction",
                ServerPlayer.class, appeng.api.stacks.AEKey.class, InventoryAction.class);
        method.setAccessible(true);
        method.invoke(menu, player, key, action);
    }

    /** Aer in the network, the cursor and the player's inventory. */
    private static long total(appeng.blockentity.storage.MEChestBlockEntity chest, AEssentiaKey key, ServerPlayer player,
            MEStorageMenu menu) {
        long sum = chest.getInventory().extract(key, Long.MAX_VALUE, Actionable.SIMULATE, IActionSource.ofMachine(chest));
        var stacks = new java.util.ArrayList<ItemStack>(player.getInventory().items);
        stacks.add(menu.getCarried());
        for (var stack : stacks) {
            sum += (long) EssentiaItemContainers.contents(stack).getAmount(Aspect.AIR) * stack.getCount();
        }
        return sum;
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void phialFillsFromPlainTerminal(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos.west(), appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, appeng.core.definitions.AEBlocks.ME_CHEST.block());
        appeng.blockentity.storage.MEChestBlockEntity chest = helper.getBlockEntity(pos);
        chest.setCell(new ItemStack(ModItems.ESSENTIA_CELL_1K.get()));
        helper.runAfterDelay(30, () -> {
            var key = AEssentiaKey.of(AspectIds.getAspectId(Aspect.AIR));
            helper.assertTrue(chest.getInventory().insert(key, 200, Actionable.MODULATE,
                    IActionSource.ofMachine(chest)) == 200, "The cell stores 200 Aer");
            var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(),
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "te_phial_test"));
            var menu = new MEStorageMenu(MEStorageMenu.TYPE, 91, player.getInventory(), chest);
            player.containerMenu = menu;
            menu.broadcastChanges();
            for (var action : InventoryAction.values()) {
                for (int count : new int[] {1, 5}) {
                    for (String item : new String[] {"glass_phial", "phial_of_essentia"}) {
                        var carried = tc(item, count);
                        if (item.equals("phial_of_essentia")) {
                            carried = EssentiaItemContainers.withContents(tc("glass_phial", 1),
                                    new thaumcraft.api.aspects.AspectList().add(Aspect.AIR, 8)).copyWithCount(count);
                        }
                        menu.setCarried(carried);
                        long before = total(chest, key, player, menu);
                        try {
                            interact(menu, player, key, action);
                        } catch (ReflectiveOperationException e) {
                            var cause = e.getCause() != null ? e.getCause() : e;
                            cause.printStackTrace();
                            helper.fail(action + " with " + count + " " + item + " threw " + cause);
                        }
                        long after = total(chest, key, player, menu);
                        helper.assertTrue(before == after, action + " with " + count + " " + item
                                + " changed the Aer total " + before + " -> " + after);
                    }
                }
            }
            player.getInventory().clearContent();
            chest.getInventory().insert(key, 64, Actionable.MODULATE, IActionSource.ofMachine(chest));
            for (var action : new InventoryAction[] {InventoryAction.FILL_ITEM, InventoryAction.FILL_ENTIRE_ITEM}) {
                menu.setCarried(tc("glass_phial", 1));
                try {
                    interact(menu, player, key, action);
                } catch (ReflectiveOperationException e) {
                    helper.fail(action + " threw " + e.getCause());
                }
                int amount = EssentiaItemContainers.contents(menu.getCarried()).getAmount(Aspect.AIR);
                helper.assertTrue(amount == 0 || amount == 8, action + " never makes a partial phial, got " + amount);
            }
            helper.assertTrue(EssentiaItemContainers.contents(menu.getCarried()).getAmount(Aspect.AIR) == 8,
                    "Filling the whole phial gives 8 Aer");
            for (int count : new int[] {1, 5}) {
                var phials = tc("glass_phial", count);
                try {
                    thaumicenergistics.common.container.EssentiaFillHelper.fillContainerFromGrid(
                            thaumicenergistics.common.container.MenuResources.getStorage(menu),
                            thaumicenergistics.common.container.MenuResources.getEnergySource(menu),
                            menu.getActionSource(), player, phials, key.getId());
                } catch (RuntimeException e) {
                    e.printStackTrace();
                    helper.fail("Right-click fill of " + count + " phials threw " + e);
                }
                helper.assertTrue(phials.getCount() == count - 1, "Right-click fill uses one phial of " + count);
            }
            helper.succeed();
        });
    }
}
