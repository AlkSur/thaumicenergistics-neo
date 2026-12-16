package thaumicenergistics.tests;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.menu.me.common.MEStorageMenu;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import thaumcraft.api.registry.ThaumcraftItems;
import thaumcraft.common.research.ThaumometerScanManager;
import thaumicenergistics.common.network.TerminalThaumometerScanC2SPacket;

/** Checks for phase 3 (addon linkage and usability). */
@GameTestHolder("thaumicenergistics_tests")
@PrefixGameTestTemplate(false)
public final class P3Checks {
    private P3Checks() { }

    /** S0: an item the ME network stores can be scanned from the terminal with a Thaumometer on the cursor. */
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void thaumometerScansTerminalItems(GameTestHelper helper) {
        var pos = new net.minecraft.core.BlockPos(1, 1, 1);
        helper.setBlock(pos.west(), appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, appeng.core.definitions.AEBlocks.ME_CHEST.block());
        appeng.blockentity.storage.MEChestBlockEntity chest = helper.getBlockEntity(pos);
        chest.setCell(appeng.core.definitions.AEItems.ITEM_CELL_1K.stack());
        helper.runAfterDelay(30, () -> {
            var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(),
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "te_scan_test"));
            var stored = AEItemKey.of(Items.DIRT);
            helper.assertTrue(chest.getInventory().insert(stored, 8, Actionable.MODULATE,
                    IActionSource.ofMachine(chest)) == 8, "The chest stores dirt");
            var menu = new MEStorageMenu(MEStorageMenu.TYPE, 77, player.getInventory(), chest);
            player.containerMenu = menu;
            menu.broadcastChanges();
            var target = ThaumometerScanManager.itemTarget(stored.toStack()).orElseThrow();
            helper.assertTrue(ThaumometerScanManager.missingRequiredAspect(player, target).isEmpty()
                    && !ThaumometerScanManager.hasBeenScanned(player, target), "A new player can learn dirt");

            helper.assertFalse(TerminalThaumometerScanC2SPacket.scan(player, 77, stored.toStack()),
                    "No Thaumometer on the cursor, no scan");
            menu.setCarried(new ItemStack(ThaumcraftItems.THAUMOMETER.get()));
            helper.assertFalse(TerminalThaumometerScanC2SPacket.scan(player, 78, stored.toStack()),
                    "Another menu id is refused");
            helper.assertFalse(TerminalThaumometerScanC2SPacket.scan(player, 77, new ItemStack(Items.DIAMOND)),
                    "An item the network does not store is refused");
            helper.assertTrue(TerminalThaumometerScanC2SPacket.scan(player, 77, stored.toStack()),
                    "A stored item scans like an inventory stack");
            helper.assertTrue(ThaumometerScanManager.hasBeenScanned(player, target),
                    "and the scan is recorded");
            TerminalThaumometerScanC2SPacket.resetCooldown(player);
            helper.assertFalse(TerminalThaumometerScanC2SPacket.scan(player, 77, stored.toStack()),
                    "A second scan adds nothing");
            helper.succeed();
        });
    }

    /** S1: with AE2 Crystal Science installed (-PcompatAE2CS=true), its interfaces and providers take the card. */
    @GameTest(template = "empty")
    public static void addonHostsTakeTheEssentiaCard(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("ae2cs")) {
            helper.succeed();
            return;
        }
        var card = thaumicenergistics.init.ModItems.ESSENTIA_UPGRADE_CARD.get();
        for (String path : new String[] {"ender_interface", "extended_ender_interface_part",
                "meteorite_pattern_provider", "resonating_pattern_provider_part"}) {
            var host = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ae2cs", path));
            helper.assertTrue(appeng.api.upgrades.Upgrades.getMaxInstallable(card, host) == 1,
                    "ae2cs:" + path + " takes one essentia card");
        }
        helper.succeed();
    }

    /** S2: with Polymorph (-PcompatPolymorph=true), the arcane terminal grid uses the recipe the player chose. */
    @GameTest(template = "empty")
    public static void polymorphChoiceDrivesTerminalCrafting(GameTestHelper helper) {
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "te_polymorph_test"));
        var level = helper.getLevel();
        var input = net.minecraft.world.item.crafting.CraftingInput.of(2, 1, java.util.List.of(
                new ItemStack(Items.DEAD_BUSH), new ItemStack(Items.SPONGE)));
        var menu = player.inventoryMenu;
        var found = thaumicenergistics.common.integration.polymorph.CraftingRecipes.find(menu, input, level, player);
        helper.assertTrue(found.isPresent(), "One of the two test recipes matches");
        if (!net.neoforged.fml.ModList.get().isLoaded("polymorph")) {
            helper.succeed();
            return;
        }
        var other = level.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                "thaumicenergistics_tests", found.get().id().getPath().endsWith("diamond")
                        ? "polymorph_choice_emerald" : "polymorph_choice_diamond")).orElseThrow();
        com.illusivesoulworks.polymorph.api.PolymorphApi.getInstance().getPlayerRecipeData(player).selectRecipe(other);
        var chosen = thaumicenergistics.common.integration.polymorph.CraftingRecipes.find(menu, input, level, player);
        helper.assertTrue(chosen.isPresent() && chosen.get().id().equals(other.id()),
                "The player's Polymorph choice wins");
        helper.succeed();
    }

    /** S3: with ExtendedAE (-PenableExtendedAeCompatTest=true), its precise storage bus mounts a jar's essentia. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void extendedAeStorageBusMountsJars(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("extendedae")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var cablePos = new net.minecraft.core.BlockPos(1, 1, 1);
        helper.setBlock(cablePos.west(), appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(cablePos.above(), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumcraft", "jar_of_essentia")));
        thaumcraft.common.blockentities.JarBlockEntity jar = helper.getBlockEntity(cablePos.above());
        var key = thaumicenergistics.common.integration.appeng.AEssentiaKey.of(
                thaumicenergistics.common.integration.tc.AspectIds.getAspectId(thaumcraft.api.aspects.Aspect.LIFE));
        thaumicenergistics.common.integration.tc.EssentiaEndpoints.insert(jar, key.getId(), 20,
                net.minecraft.core.Direction.DOWN);
        var abs = helper.absolutePos(cablePos);
        appeng.api.parts.PartHelper.setPart(level, abs, null, null,
                appeng.core.definitions.AEParts.GLASS_CABLE.item(appeng.api.util.AEColor.TRANSPARENT));
        var busItem = (appeng.api.parts.IPartItem<?>) net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("extendedae", "precise_storage_bus"));
        var bus = appeng.api.parts.PartHelper.setPart(level, abs, net.minecraft.core.Direction.UP, null, busItem);
        helper.assertTrue(bus instanceof appeng.parts.automation.UpgradeablePart, "The precise storage bus is placed");
        var upgrades = ((appeng.parts.automation.UpgradeablePart) bus).getUpgrades();
        helper.runAfterDelay(20, () -> {
            var grid = ((appeng.parts.AEBasePart) bus).getMainNode().getGrid();
            helper.assertTrue(grid != null, "The bus is on a grid");
            var storage = grid.getStorageService();
            helper.assertTrue(storage.getCachedInventory().get(key) == 0, "No card, no essentia");
            helper.assertTrue(upgrades.addItems(new ItemStack(thaumicenergistics.init.ModItems.ESSENTIA_UPGRADE_CARD.get()))
                    .isEmpty(), "The bus takes the essentia card");
            helper.runAfterDelay(30, () -> {
                helper.assertTrue(storage.getInventory().getAvailableStacks().get(key) == 20,
                        "The network sees the jar's 20 Victus");
                var source = appeng.api.networking.security.IActionSource.empty();
                helper.assertTrue(storage.getInventory().extract(key, 5, Actionable.MODULATE, source) == 5
                        && jar.getAmount() == 15, "and can take essentia out of it");
                helper.succeed();
            });
        });
    }

    /** P4: TE's recipes for addon machines load when their mod is there (each parses with that mod's serializer). */
    @GameTest(template = "empty")
    public static void addonMachineRecipesLoad(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        var expected = java.util.Map.of(
                "extendedae", java.util.List.of("circuit_cutter_mystic_circuit_board", "crystal_assembler_mystic_processor",
                        "crystal_fixer_damaged_budding_thaumic_crystal", "crystal_fixer_chipped_budding_thaumic_crystal",
                        "crystal_fixer_flawed_budding_thaumic_crystal"),
                "ae2lt", java.util.List.of("overload_processing_mystic_processor",
                        "crystal_catalyzer_flawless_budding_thaumic_crystal", "crystal_catalyzer_mystic_crystal_block",
                        "crystal_catalyzer_mystic_crystal_dust"),
                "ae2cs", java.util.List.of("circuit_etcher_mystic_processor", "crystal_aggregator_mystic_processor",
                        "crystal_pulverizer_mystic_crystal_dust"));
        expected.forEach((mod, names) -> {
            boolean loaded = net.neoforged.fml.ModList.get().isLoaded(mod);
            for (String name : names) {
                var id = thaumicenergistics.ThaumicEnergistics.id("compat/" + mod + "/" + name);
                helper.assertTrue(recipes.byKey(id).isPresent() == loaded,
                        id + (loaded ? " loads with " : " is skipped without ") + mod);
            }
        });
        helper.succeed();
    }
}
