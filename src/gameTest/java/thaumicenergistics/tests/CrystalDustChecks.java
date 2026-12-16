package thaumicenergistics.tests;

import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.util.AEColor;
import appeng.blockentity.storage.MEChestBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.items.storage.BasicStorageCell;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import thaumicenergistics.ThaumicEnergistics;
import thaumicenergistics.init.ModBlocks;
import thaumicenergistics.init.ModItems;

/** Thaumic crystal buds drop dust like AE2's quartz buds, so crystal-only annihilation planes wait for clusters. */
@GameTestHolder("thaumicenergistics_tests")
@PrefixGameTestTemplate(false)
public final class CrystalDustChecks {
    private CrystalDustChecks() { }

    /** An immature bud gives one dust, silk touch keeps the bud, a cluster gives four crystals. */
    @GameTest(template = "empty")
    public static void budsDropDustLikeAe2(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var silk = new ItemStack(Items.DIAMOND_PICKAXE);
        silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        var pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
        for (Block bud : List.of(ModBlocks.SMALL_MYSTIC_CRYSTAL_BUD.get(), ModBlocks.MEDIUM_MYSTIC_CRYSTAL_BUD.get(),
                ModBlocks.LARGE_MYSTIC_CRYSTAL_BUD.get())) {
            BlockState state = bud.defaultBlockState();
            for (ItemStack tool : List.of(pickaxe, ItemStack.EMPTY)) {
                var drops = Block.getDrops(state, level, pos, null, null, tool);
                helper.assertTrue(drops.size() == 1 && drops.get(0).is(ModItems.MYSTIC_CRYSTAL_DUST.get())
                        && drops.get(0).getCount() == 1, bud + " drops one dust, got " + drops);
            }
            var kept = Block.getDrops(state, level, pos, null, null, silk);
            helper.assertTrue(kept.size() == 1 && kept.get(0).is(bud.asItem()), bud + " keeps itself under silk touch");
        }
        var cluster = Block.getDrops(ModBlocks.MYSTIC_CRYSTAL_CLUSTER.get().defaultBlockState(), level, pos, null, null,
                pickaxe);
        helper.assertTrue(cluster.size() == 1 && cluster.get(0).is(ModItems.MYSTIC_CRYSTAL.get())
                && cluster.get(0).getCount() == 4, "A cluster still drops four crystals, got " + cluster);
        helper.succeed();
    }

    /** Dust is ground like certus dust: the arcane recipe is gone, the inscriber and Create millstone make it. */
    @GameTest(template = "empty")
    public static void dustIsGroundLikeCertus(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        helper.assertTrue(recipes.byKey(ThaumicEnergistics.id("arcane/mystic_crystal_dust")).isEmpty(),
                "The arcane dust recipe is removed");
        var inscriber = recipes.byKey(ThaumicEnergistics.id("inscriber/mystic_crystal_dust"));
        helper.assertTrue(inscriber.isPresent(), "The inscriber grinds a crystal into dust");
        var result = inscriber.get().value().getResultItem(helper.getLevel().registryAccess());
        helper.assertTrue(result.is(ModItems.MYSTIC_CRYSTAL_DUST.get()) && result.getCount() == 1,
                "One crystal gives one dust, got " + result);
        boolean create = net.neoforged.fml.ModList.get().isLoaded("create");
        helper.assertTrue(recipes.byKey(ThaumicEnergistics.id("compat/create/milling_mystic_crystal_dust")).isPresent() == create,
                "The millstone recipe follows Create being installed");
        helper.succeed();
    }

    /** The player report: a plane on a network that only takes crystals must leave buds to grow. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void crystalOnlyPlaneWaitsForCluster(GameTestHelper helper) {
        var level = helper.getLevel();
        var chestPos = new BlockPos(1, 1, 1);
        var cablePos = new BlockPos(2, 1, 1);
        var budPos = new BlockPos(2, 2, 1);
        helper.setBlock(chestPos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(chestPos, AEBlocks.ME_CHEST.block());
        MEChestBlockEntity chest = helper.getBlockEntity(chestPos);
        Item crystal = ModItems.MYSTIC_CRYSTAL.get();
        var cell = AEItems.ITEM_CELL_1K.stack();
        ((BasicStorageCell) cell.getItem()).getConfigInventory(cell).setStack(0,
                new GenericStack(AEItemKey.of(crystal), 1));
        chest.setCell(cell);

        helper.setBlock(budPos.south(), Blocks.STONE);
        helper.setBlock(budPos, ModBlocks.SMALL_MYSTIC_CRYSTAL_BUD.get().defaultBlockState()
                .setValue(AmethystClusterBlock.FACING, Direction.NORTH));
        var abs = helper.absolutePos(cablePos);
        PartHelper.setPart(level, abs, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        PartHelper.setPart(level, abs, Direction.UP, null, AEParts.ANNIHILATION_PLANE.get());

        helper.runAfterDelay(60, () -> {
            helper.assertBlockPresent(ModBlocks.SMALL_MYSTIC_CRYSTAL_BUD.get(), budPos);
            helper.setBlock(budPos, ModBlocks.MYSTIC_CRYSTAL_CLUSTER.get().defaultBlockState()
                    .setValue(AmethystClusterBlock.FACING, Direction.NORTH));
            helper.runAfterDelay(60, () -> {
                helper.assertBlockPresent(Blocks.AIR, budPos);
                long stored = chest.getInventory().getAvailableStacks().get(AEItemKey.of(crystal));
                helper.assertTrue(stored == 4, "The plane stores the cluster's four crystals, got " + stored);
                helper.succeed();
            });
        });
    }
}
