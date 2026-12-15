package thaumicenergistics.tests;

import appeng.api.config.Settings;
import appeng.api.config.YesNo;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.common.integration.appeng.AEssentiaKey;
import thaumicenergistics.common.integration.tc.AspectIds;
import thaumicenergistics.common.parts.EssentiaLevelEmitterPart;
import thaumicenergistics.init.ModBlocks;
import thaumicenergistics.init.ModItems;

/** Checks for the p5 batch (usability, Thaumic Energistics CE features). */
@GameTestHolder("thaumicenergistics_tests")
@PrefixGameTestTemplate(false)
public final class P5Checks {
    private P5Checks() { }

    /** The essentia level emitter takes a crafting card; "craft via redstone" offers its essentia to crafting. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void emitterCraftingCard(GameTestHelper helper) {
        var level = helper.getLevel();
        var cablePos = new BlockPos(1, 1, 1);
        helper.setBlock(cablePos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        var abs = helper.absolutePos(cablePos);
        PartHelper.setPart(level, abs, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        EssentiaLevelEmitterPart emitter = PartHelper.setPart(level, abs, Direction.UP, null,
                ModItems.ESSENTIA_LEVEL_EMITTER.get());
        var aer = AEssentiaKey.of(AspectIds.getAspectId(Aspect.AIR));
        emitter.setTrackedAspect(Aspect.AIR);
        helper.runAfterDelay(30, () -> {
            var grid = emitter.getMainNode().getGrid();
            helper.assertTrue(grid != null, "Network must form");
            helper.assertFalse(grid.getCraftingService().canEmitFor(aer), "No card: aer is not offered");
            var card = AEItems.CRAFTING_CARD.stack();
            helper.assertTrue(emitter.getUpgrades().addItems(card).isEmpty(), "The emitter takes a crafting card");
            emitter.getConfigManager().putSetting(Settings.CRAFT_VIA_REDSTONE, YesNo.YES);
        });
        helper.runAfterDelay(60, () -> {
            var grid = emitter.getMainNode().getGrid();
            helper.assertTrue(emitter.getEmitableItems().contains(aer), "Craft via redstone offers the aer");
            helper.assertTrue(grid.getCraftingService().canEmitFor(aer), "and the network sees it as emitable");
            helper.assertTrue(emitter.isProvidingWeakPower() == 0, "With no job asking for it the emitter is off");
            emitter.getConfigManager().putSetting(Settings.CRAFT_VIA_REDSTONE, YesNo.NO);
            helper.assertTrue(emitter.getEmitableItems().isEmpty(), "Turned off, nothing is offered");
            helper.succeed();
        });
    }

    // ---- infusion driver ------------------------------------------------------------------------------------------

    record Altar(thaumcraft.common.blockentities.InfusionMatrixBlockEntity matrix,
            thaumicenergistics.common.tiles.TileInfusionDriver driver,
            appeng.blockentity.storage.MEChestBlockEntity chest, java.util.List<BlockPos> pedestals) { }

    /** A real altar (matrix, pillars, center and four pedestals) with a driver on a small network 6 blocks away. */
    static Altar buildAltar(GameTestHelper helper, boolean activate) {
        var level = helper.getLevel();
        BlockPos matrixPos = helper.absolutePos(new BlockPos(7, 5, 7));
        var pedestal = thaumcraft.api.registry.ThaumcraftBlocks.INFUSION_PEDESTAL.get().defaultBlockState();
        var pillar = thaumcraft.api.registry.ThaumcraftBlocks.INFUSION_PILLAR.get().defaultBlockState();
        level.setBlock(matrixPos.below(2), pedestal, 3);
        level.setBlock(matrixPos, thaumcraft.api.registry.ThaumcraftBlocks.INFUSION_MATRIX.get().defaultBlockState(), 3);
        for (int[] corner : new int[][]{{-1, -1, 2}, {-1, 1, 3}, {1, -1, 4}, {1, 1, 5}}) {
            BlockPos lower = matrixPos.offset(corner[0], -2, corner[1]);
            level.setBlock(lower, pillar.setValue(thaumcraft.common.blocks.InfusionPillarBlock.UPPER, false)
                    .setValue(thaumcraft.common.blocks.InfusionPillarBlock.ORIENTATION, corner[2]), 3);
            level.setBlock(lower.above(), pillar.setValue(thaumcraft.common.blocks.InfusionPillarBlock.UPPER, true)
                    .setValue(thaumcraft.common.blocks.InfusionPillarBlock.ORIENTATION, corner[2]), 3);
        }
        var pedestals = new java.util.ArrayList<BlockPos>();
        for (int[] offset : new int[][]{{-3, 0}, {3, 0}, {0, -3}, {0, 3}}) {
            BlockPos pos = matrixPos.offset(offset[0], -2, offset[1]);
            level.setBlock(pos, pedestal, 3);
            pedestals.add(pos);
        }
        var driverPos = new BlockPos(7, 1, 1);
        helper.setBlock(driverPos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(driverPos, ModBlocks.INFUSION_DRIVER.get());
        helper.setBlock(driverPos.east(), AEBlocks.ME_CHEST.block());
        appeng.blockentity.storage.MEChestBlockEntity chest = helper.getBlockEntity(driverPos.east());
        chest.setCell(AEItems.ITEM_CELL_1K.stack());
        thaumicenergistics.common.tiles.TileInfusionDriver driver = helper.getBlockEntity(driverPos);
        driver.setOwner(helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL));
        var matrix = (thaumcraft.common.blockentities.InfusionMatrixBlockEntity) level.getBlockEntity(matrixPos);
        if (activate) {
            matrix.activate();
        }
        return new Altar(matrix, driver, chest, pedestals);
    }

    static long push(Altar altar, net.minecraft.world.item.Item item) {
        return altar.driver().intake().insert(appeng.api.stacks.AEItemKey.of(item), 1,
                appeng.api.config.Actionable.MODULATE, appeng.api.networking.security.IActionSource.empty());
    }

    static boolean pedestalHolds(GameTestHelper helper, Altar altar, net.minecraft.world.item.Item item) {
        for (BlockPos pos : altar.pedestals()) {
            if (helper.getLevel().getBlockEntity(pos) instanceof thaumcraft.common.blockentities.PedestalBlockEntity p
                    && p.heldStack().is(item)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A pattern pushed into the driver is laid on the altar and infused; an item thrown off a pedestal is put back,
     * and the result lands in the network.
     */
    @GameTest(template = "altar", timeoutTicks = 600)
    public static void infusionDriverRunsTheAltar(GameTestHelper helper) {
        var recipe = thaumcraft.api.ThaumcraftApi.addInfusionCraftingRecipe("",
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND), 0,
                new thaumcraft.api.aspects.AspectList(),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.HEART_OF_THE_SEA),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.FEATHER),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NAUTILUS_SHELL));
        var altar = buildAltar(helper, false);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(push(altar, net.minecraft.world.item.Items.HEART_OF_THE_SEA) == 0,
                    "An inactive matrix takes no pattern");
            altar.matrix().activate();
        });
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(push(altar, net.minecraft.world.item.Items.HEART_OF_THE_SEA) == 1, "Center taken, status " + altar.driver().status() + ", active " + altar.matrix().active() + ", node " + altar.driver().getMainNode().isActive());
            helper.assertTrue(push(altar, net.minecraft.world.item.Items.FEATHER) == 1, "Feather taken");
            helper.assertTrue(push(altar, net.minecraft.world.item.Items.NAUTILUS_SHELL) == 1, "Shell taken");
            var center = (thaumcraft.common.blockentities.PedestalBlockEntity) helper.getLevel()
                    .getBlockEntity(altar.matrix().getBlockPos().below(2));
            helper.assertTrue(center.heldStack().is(net.minecraft.world.item.Items.HEART_OF_THE_SEA),
                    "The first item goes on the center pedestal");
            helper.assertTrue(pedestalHolds(helper, altar, net.minecraft.world.item.Items.FEATHER)
                    && pedestalHolds(helper, altar, net.minecraft.world.item.Items.NAUTILUS_SHELL),
                    "The components go on the pedestals around");
        });
        helper.runAfterDelay(43, () -> {
            helper.assertTrue(altar.matrix().crafting(), "The driver started the infusion, status "
                    + altar.driver().status());
            // Instability throws a component off its pedestal.
            for (BlockPos pos : altar.pedestals()) {
                if (helper.getLevel().getBlockEntity(pos) instanceof thaumcraft.common.blockentities.PedestalBlockEntity p
                        && p.heldStack().is(net.minecraft.world.item.Items.NAUTILUS_SHELL)) {
                    var thrown = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(),
                            pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 2.5, p.heldStack().copy());
                    p.setItem(0, net.minecraft.world.item.ItemStack.EMPTY);
                    helper.getLevel().addFreshEntity(thrown);
                }
            }
        });
        helper.runAfterDelay(60, () -> helper.assertTrue(
                pedestalHolds(helper, altar, net.minecraft.world.item.Items.NAUTILUS_SHELL)
                        || !altar.matrix().crafting(),
                "The thrown shell is back on a pedestal"));
        helper.runAfterDelay(61, () -> helper.succeedWhen(() -> {
            var stored = altar.chest().getInventory().getAvailableStacks();
            helper.assertTrue(stored.get(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.DIAMOND)) == 1,
                    "The result reaches the network, status " + altar.driver().status());
            helper.assertTrue(altar.driver().phase() == thaumicenergistics.common.tiles.TileInfusionDriver.Phase.IDLE,
                    "and the driver is ready again");
            thaumcraft.api.ThaumcraftApi.removeCraftingRecipe(recipe);
        }));
    }

    /** Items that match no known recipe go back to the network instead of sitting on the altar. */
    @GameTest(template = "altar", timeoutTicks = 120)
    public static void infusionDriverReturnsUnknownPatterns(GameTestHelper helper) {
        var altar = buildAltar(helper, true);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(push(altar, net.minecraft.world.item.Items.STICK) == 1, "Center taken, status " + altar.driver().status() + ", active " + altar.matrix().active() + ", node " + altar.driver().getMainNode().isActive());
            helper.assertTrue(push(altar, net.minecraft.world.item.Items.DIRT) == 1, "Component taken");
            helper.assertTrue(push(altar, net.minecraft.world.item.Items.DIRT) == 1, "Same tick, still the same job");
        });
        helper.runAfterDelay(35, () -> {
            var stored = altar.chest().getInventory().getAvailableStacks();
            helper.assertTrue("no_recipe".equals(altar.driver().status()), "Status " + altar.driver().status());
            helper.assertTrue(stored.get(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.STICK)) == 1
                    && stored.get(appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.DIRT)) == 2,
                    "Everything went back to the network");
            helper.assertFalse(pedestalHolds(helper, altar, net.minecraft.world.item.Items.DIRT), "Pedestals cleared");
            helper.succeed();
        });
    }

    /** Every research the Thaumonomicon links to the guide has a page, in English and in Chinese. */
    @GameTest(template = "empty")
    public static void guideLinksHavePages(GameTestHelper helper) {
        var loader = P5Checks.class.getClassLoader();
        for (String page : thaumicenergistics.common.guide.ThEGuidePages.allPages()) {
            for (String dir : new String[]{"", "_zh_cn/"}) {
                String path = "assets/thaumicenergistics/ae2guide/" + dir + "thaumicenergistics/" + page + ".md";
                helper.assertTrue(loader.getResource(path) != null, "Missing guide page " + path);
            }
        }
        helper.assertTrue(thaumicenergistics.common.guide.ThEGuidePages.pageFor("INFUSIONDRIVER") != null,
                "The driver research links to its page");
        helper.assertTrue(thaumicenergistics.common.guide.ThEGuidePages.pageFor("PSEUDO_INFUSION") == null,
                "Thaumcraft's own research does not");
        helper.succeed();
    }

    /** The arcane terminal's "write to knowledge core" writes the grid's recipe into a core the player carries. */
    @GameTest(template = "empty")
    public static void terminalWritesKnowledgeCore(GameTestHelper helper) {
        var recipe = thaumcraft.api.ThaumcraftApi.addShapelessArcaneCraftingRecipe("",
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD),
                new thaumcraft.api.aspects.AspectList().add(Aspect.ORDER, 3),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CLAY_BALL),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CLAY_BALL));
        try {
            var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.getInventory().clearContent();
            var grid = new net.minecraft.world.SimpleContainer(9);
            grid.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CLAY_BALL, 5));
            grid.setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CLAY_BALL, 5));
            helper.assertTrue(thaumicenergistics.common.crafting.KnowledgeCoreWriter.write(player, grid)
                    == thaumicenergistics.common.crafting.KnowledgeCoreWriter.Result.NO_CORE, "No core carried");
            player.getInventory().add(new net.minecraft.world.item.ItemStack(ModItems.KNOWLEDGE_CORE.get(), 2));
            helper.assertTrue(thaumicenergistics.common.crafting.KnowledgeCoreWriter.write(player, grid)
                    == thaumicenergistics.common.crafting.KnowledgeCoreWriter.Result.WRITTEN, "Written");
            int written = 0;
            int blank = 0;
            for (var stack : player.getInventory().items) {
                if (!stack.is(ModItems.KNOWLEDGE_CORE.get())) {
                    continue;
                }
                var handler = new thaumicenergistics.common.inventory.HandlerKnowledgeCore(stack);
                if (handler.hasPatternFor(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD))) {
                    written += stack.getCount();
                } else {
                    blank += stack.getCount();
                }
            }
            helper.assertTrue(written == 1 && blank == 1, "One core of the stack is written, got " + written
                    + " written and " + blank + " blank");
            helper.assertTrue(thaumicenergistics.common.crafting.KnowledgeCoreWriter.write(player, grid)
                    == thaumicenergistics.common.crafting.KnowledgeCoreWriter.Result.ALREADY_STORED, "Not twice");
            grid.setItem(4, net.minecraft.world.item.ItemStack.EMPTY);
            helper.assertTrue(thaumicenergistics.common.crafting.KnowledgeCoreWriter.write(player, grid)
                    == thaumicenergistics.common.crafting.KnowledgeCoreWriter.Result.NO_RECIPE, "No recipe");
            helper.assertTrue(grid.getItem(0).getCount() == 5, "The grid is left alone");
        } finally {
            thaumcraft.api.ThaumcraftApi.removeCraftingRecipe(recipe);
        }
        helper.succeed();
    }

    /** CE 2.7.6.3: essentia a crafting job waits for is pulled out of a jar behind a storage bus. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void storageBusFeedsWaitingCrafting(GameTestHelper helper) {
        var level = helper.getLevel();
        var cablePos = new BlockPos(1, 1, 1);
        helper.setBlock(cablePos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(cablePos.below(), AEBlocks.ME_CHEST.block());
        appeng.blockentity.storage.MEChestBlockEntity chest = helper.getBlockEntity(cablePos.below());
        chest.setCell(new net.minecraft.world.item.ItemStack(ModItems.ESSENTIA_CELL_1K.get()));
        helper.setBlock(cablePos.east(), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumcraft", "jar_of_essentia")));
        thaumcraft.common.blockentities.JarBlockEntity jar = helper.getBlockEntity(cablePos.east());
        var aer = AEssentiaKey.of(AspectIds.getAspectId(Aspect.AIR));
        thaumicenergistics.common.integration.tc.EssentiaEndpoints.insert(jar, aer.getId(), 20, Direction.WEST);
        var abs = helper.absolutePos(cablePos);
        PartHelper.setPart(level, abs, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        appeng.parts.storagebus.StorageBusPart bus = PartHelper.setPart(level, abs, Direction.EAST, null,
                AEParts.STORAGE_BUS.get());
        bus.setPriority(-10);
        bus.getUpgrades().addItems(new net.minecraft.world.item.ItemStack(ModItems.ESSENTIA_UPGRADE_CARD.get()));
        helper.runAfterDelay(40, () -> {
            var grid = bus.getMainNode().getGrid();
            helper.assertTrue(grid != null, "Network must form");
            helper.assertTrue(((thaumicenergistics.common.storage.EssentiaBusView) bus)
                    .thaumicenergistics$essentiaView() != null, "The bus shows the jar");
            long moved = thaumicenergistics.common.storage.CraftingEssentiaFeeder.feed(grid,
                    key -> key.equals(aer) ? 5 : 0);
            helper.assertTrue(moved == 5, "Five aer moved, got " + moved);
            helper.assertTrue(jar.getAmount() == 15, "The jar gave five, holds " + jar.getAmount());
            helper.assertTrue(chest.getInventory().getAvailableStacks().get(aer) == 5, "and the network took them");
            helper.assertTrue(thaumicenergistics.common.storage.CraftingEssentiaFeeder.feed(grid, key -> 0) == 0,
                    "Nothing moves when nothing is wanted");
            helper.succeed();
        });
    }
}
