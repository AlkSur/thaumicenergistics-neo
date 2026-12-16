package thaumicenergistics.tests;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.blockentity.misc.InterfaceBlockEntity;
import appeng.core.definitions.AEBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.common.integration.appeng.AEssentiaKey;
import thaumicenergistics.common.integration.tc.AspectIds;

/** Checks for the 2.6.10-scex.3 batch (fixes taken from Thaumic Energistics CE's changelog, usability). */
@GameTestHolder("thaumicenergistics_tests")
@PrefixGameTestTemplate(false)
public final class Scex3Checks {
    private Scex3Checks() { }

    /**
     * Dragging an aspect from JEI into an ME interface's config row goes through AE2-JEI-Integration's ghost
     * handler, which sets the slot only when the config inventory allows the key. The server side must allow it.
     */
    @GameTest(template = "empty")
    public static void interfaceConfigTakesEssentia(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, AEBlocks.INTERFACE.block());
        InterfaceBlockEntity iface = helper.getBlockEntity(pos);
        var config = iface.getInterfaceLogic().getConfig();
        var aer = AEssentiaKey.of(AspectIds.getAspectId(Aspect.AIR));
        helper.assertTrue(config.isAllowedIn(0, aer), "An interface config slot accepts essentia");
        config.setStack(0, new GenericStack(aer, 1));
        var stack = config.getStack(0);
        helper.assertTrue(stack != null && stack.what().equals(aer), "The essentia filter is kept, got " + stack);
        helper.succeed();
    }
    /** A link the test controls, standing in for an AE2 crafting job. */
    private static final class TestLink implements appeng.api.networking.crafting.ICraftingLink {
        private final java.util.UUID id = java.util.UUID.randomUUID();
        boolean canceled;
        @Override public boolean isCanceled() { return canceled; }
        @Override public boolean isDone() { return false; }
        @Override public void cancel() { canceled = true; }
        @Override public boolean isStandalone() { return false; }
        @Override public void writeToNBT(net.minecraft.nbt.CompoundTag tag) { }
        @Override public java.util.UUID getCraftingID() { return id; }
    }

    /**
     * CE 2.7.6.4: a canceled crafting job stops the arcane assembler and returns its inputs. Before, the machine kept
     * crafting (spending vis, the output landing in ME as surplus) or, short of vis, held the inputs forever.
     */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void canceledJobReturnsAssemblerInputs(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, thaumicenergistics.init.ModBlocks.ARCANE_ASSEMBLER.get());
        helper.setBlock(pos.east(), AEBlocks.ME_CHEST.block());
        appeng.blockentity.storage.MEChestBlockEntity chest = helper.getBlockEntity(pos.east());
        chest.setCell(appeng.core.definitions.AEItems.ITEM_CELL_1K.stack());
        thaumicenergistics.common.tiles.TileArcaneAssembler assembler = helper.getBlockEntity(pos);

        var grid = new ItemStack[9];
        java.util.Arrays.fill(grid, ItemStack.EMPTY);
        grid[0] = new ItemStack(Items.STONE);
        var recipe = new thaumicenergistics.common.integration.tc.ArcaneCraftingPattern(
                new thaumcraft.api.aspects.AspectList().add(Aspect.AIR, 2), new ItemStack(Items.DIAMOND), grid);
        var core = new ItemStack(thaumicenergistics.init.ModItems.KNOWLEDGE_CORE.get());
        new thaumicenergistics.common.inventory.HandlerKnowledgeCore(core).addPattern(recipe);
        var registries = helper.getLevel().registryAccess();
        var saved = assembler.saveWithFullMetadata(registries);
        var vis = new net.minecraft.nbt.CompoundTag();
        vis.putInt(Aspect.AIR.getTag(), 5000);
        saved.put("StoredVis", vis);
        assembler.loadWithComponents(saved, registries);
        assembler.getInternalInventory().setItem(thaumicenergistics.common.tiles.TileArcaneAssembler.KCORE_SLOT, core);

        var stone = AEItemKey.of(Items.STONE);
        var diamond = AEItemKey.of(Items.DIAMOND);
        helper.runAfterDelay(40, () -> {
            var patterns = assembler.getAvailablePatterns();
            helper.assertTrue(patterns.size() == 1, "The assembler offers the core's recipe");
            int visBefore = assembler.getStoredVis().getAmount(Aspect.AIR);

            var canceled = new TestLink();
            helper.assertTrue(push(assembler, patterns.getFirst(), canceled), "The order is taken");
            helper.assertTrue(assembler.isCrafting(), "The assembler is busy with it");
            canceled.canceled = true;
            helper.runAfterDelay(10, () -> {
                var stored = chest.getInventory().getAvailableStacks();
                helper.assertFalse(assembler.isCrafting(), "A canceled order frees the assembler");
                helper.assertTrue(stored.get(stone) == 1, "Its input goes back to ME, got " + stored.get(stone));
                helper.assertTrue(stored.get(diamond) == 0, "Nothing is crafted for a canceled order");
                helper.assertTrue(assembler.getStoredVis().getAmount(Aspect.AIR) == visBefore, "No vis is spent");

                chest.getInventory().extract(stone, 1, appeng.api.config.Actionable.MODULATE,
                        appeng.api.networking.security.IActionSource.empty());
                helper.assertTrue(push(assembler, patterns.getFirst(), new TestLink()), "A live order is taken");
                // A reload leaves only the job id; with no such job on this grid the craft must carry on, not refund.
                assembler.loadWithComponents(assembler.saveWithFullMetadata(registries), registries);
                helper.assertTrue(assembler.isCrafting(), "The order survives a reload");
                helper.runAfterDelay(60, () -> {
                    helper.assertTrue(chest.getInventory().getAvailableStacks().get(diamond) == 1,
                            "A live order still crafts, also after a reload");
                    helper.assertTrue(chest.getInventory().getAvailableStacks().get(stone) == 0,
                            "and its input was used, not refunded");
                    helper.succeed();
                });
            });
        });
    }

    /** The crafting mixins apply: a wrong target would only show up at the first real crafting job. */
    @GameTest(template = "empty")
    public static void craftingJobMixinsApply(GameTestHelper helper) {
        try {
            Class.forName("appeng.crafting.execution.CraftingCpuLogic");
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
        Object nexus = new appeng.crafting.CraftingLinkNexus(java.util.UUID.randomUUID());
        helper.assertTrue(nexus instanceof thaumicenergistics.mixins.ae2.crafting.AccessorCraftingLinkNexus accessor
                && accessor.thaumicenergistics$cpuLink() == null, "The link accessor applies");
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.runAfterDelay(5, () -> {
            appeng.blockentity.grid.AENetworkedBlockEntity cell = helper.getBlockEntity(pos);
            var service = cell.getMainNode().getGrid().getCraftingService();
            helper.assertTrue(service instanceof thaumicenergistics.mixins.ae2.crafting.AccessorCraftingService links
                    && links.thaumicenergistics$craftingLinks() != null, "The crafting service accessor applies");
            helper.succeed();
        });
    }

    /** CE 2.7.6.2: the infusion provider must not keep a partial draw it reports as failed. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void infusionProviderDrawsAllOrNothing(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, thaumicenergistics.init.ModBlocks.INFUSION_PROVIDER.get());
        helper.setBlock(pos.east(), AEBlocks.ME_CHEST.block());
        appeng.blockentity.storage.MEChestBlockEntity chest = helper.getBlockEntity(pos.east());
        chest.setCell(new ItemStack(thaumicenergistics.init.ModItems.ESSENTIA_CELL_1K.get()));
        var aer = AEssentiaKey.of(AspectIds.getAspectId(Aspect.AIR));
        helper.runAfterDelay(30, () -> {
            var source = appeng.api.networking.security.IActionSource.empty();
            helper.assertTrue(chest.getInventory().insert(aer, 1, appeng.api.config.Actionable.MODULATE, source) == 1,
                    "One aer is stored");
            thaumicenergistics.common.tiles.TileInfusionProvider provider = helper.getBlockEntity(pos);
            helper.assertFalse(provider.takeFromContainer(Aspect.AIR, 2), "Two aer cannot be drawn from one");
            helper.assertTrue(chest.getInventory().getAvailableStacks().get(aer) == 1, "The one aer is still there");
            helper.assertTrue(provider.takeFromContainer(Aspect.AIR, 1), "One aer can be drawn");
            helper.assertTrue(chest.getInventory().getAvailableStacks().get(aer) == 0, "and is gone");
            helper.succeed();
        });
    }

    private static boolean push(thaumicenergistics.common.tiles.TileArcaneAssembler assembler,
            appeng.api.crafting.IPatternDetails pattern, TestLink link) {
        var input = new appeng.api.stacks.KeyCounter();
        input.add(AEItemKey.of(Items.STONE), 1);
        thaumicenergistics.common.crafting.CraftJobContext.enter(link);
        try {
            return assembler.pushPattern(pattern, new appeng.api.stacks.KeyCounter[]{input});
        } finally {
            thaumicenergistics.common.crafting.CraftJobContext.exit();
        }
    }
}
