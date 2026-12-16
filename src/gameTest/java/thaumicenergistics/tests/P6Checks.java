package thaumicenergistics.tests;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import thaumcraft.api.ThaumcraftApi;
import thaumcraft.api.aspects.AspectList;
import thaumicenergistics.common.crafting.CraftJobContext;
import thaumicenergistics.common.crafting.PatternPushContext;
import thaumicenergistics.common.integration.tc.PatternResearchHelper;

/** Checks for the p6 batch: infusion driver robustness. */
@GameTestHolder("thaumicenergistics_tests")
@PrefixGameTestTemplate(false)
public final class P6Checks {
    private P6Checks() { }

    private static final String RESEARCH = "INFUSION";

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
     * An infusion laid out as a processing pattern names the research its recipe needs, so the crafting service
     * refuses the job at submit for a player without it; a player with the research, or a pattern that is no
     * infusion, passes.
     */
    @GameTest(template = "empty")
    public static void infusionPatternNeedsResearch(GameTestHelper helper) {
        var recipe = ThaumcraftApi.addInfusionCraftingRecipe(RESEARCH, new ItemStack(Items.DIAMOND), 0,
                new AspectList(), new ItemStack(Items.HEART_OF_THE_SEA), new ItemStack(Items.FEATHER),
                new ItemStack(Items.NAUTILUS_SHELL));
        try {
            // Inputs in any order: the center does not have to come first.
            var encoded = PatternDetailsHelper.encodeProcessingPattern(
                    java.util.List.of(new GenericStack(AEItemKey.of(Items.FEATHER), 1),
                            new GenericStack(AEItemKey.of(Items.HEART_OF_THE_SEA), 1),
                            new GenericStack(AEItemKey.of(Items.NAUTILUS_SHELL), 1)),
                    java.util.List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 1)));
            var pattern = PatternDetailsHelper.decodePattern(encoded, helper.getLevel());
            helper.assertTrue(pattern != null, "The processing pattern decodes");
            var other = PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                    java.util.List.of(new GenericStack(AEItemKey.of(Items.FEATHER), 1),
                            new GenericStack(AEItemKey.of(Items.STICK), 1)),
                    java.util.List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 1))), helper.getLevel());

            var player = helper.makeMockPlayer(GameType.SURVIVAL);
            helper.assertTrue(RESEARCH.equals(PatternResearchHelper.missingInfusionResearch(pattern, player)),
                    "Without the research the pattern is refused, got "
                            + PatternResearchHelper.missingInfusionResearch(pattern, player));
            helper.assertTrue(PatternResearchHelper.missingInfusionResearch(other, player) == null,
                    "A pattern that is no infusion is not held back");
            thaumcraft.common.research.TCResearchManager.complete(player, RESEARCH, true);
            helper.assertTrue(thaumcraft.common.research.TCResearchManager.has(player, RESEARCH),
                    "The mock player learned the research");
            helper.assertTrue(PatternResearchHelper.missingInfusionResearch(pattern, player) == null,
                    "With the research the pattern passes");
        } finally {
            ThaumcraftApi.removeCraftingRecipe(recipe);
        }
        helper.succeed();
    }

    /** A job whose items match no recipe is canceled, so the crafting CPU does not wait for a result forever. */
    @GameTest(template = "altar", timeoutTicks = 120)
    public static void driverCancelsFailedJobs(GameTestHelper helper) {
        var altar = P5Checks.buildAltar(helper, true);
        var link = new TestLink();
        helper.runAfterDelay(30, () -> {
            CraftJobContext.enter(link);
            try {
                helper.assertTrue(P5Checks.push(altar, Items.STICK) == 1, "Center taken");
                helper.assertTrue(P5Checks.push(altar, Items.DIRT) == 1, "Component taken");
            } finally {
                CraftJobContext.exit();
            }
        });
        helper.runAfterDelay(35, () -> {
            helper.assertTrue("no_recipe".equals(altar.driver().status()), "Status " + altar.driver().status());
            helper.assertTrue(link.canceled, "The failed job is canceled");
            helper.succeed();
        });
    }

    /** A pattern with more items than free pedestals is refused whole; one that fits is taken. */
    @GameTest(template = "altar", timeoutTicks = 120)
    public static void driverRefusesPatternsThatDoNotFit(GameTestHelper helper) {
        var altar = P5Checks.buildAltar(helper, true);
        helper.runAfterDelay(30, () -> {
            var big = new KeyCounter();
            big.add(AEItemKey.of(Items.STICK), 1);
            big.add(AEItemKey.of(Items.DIRT), 5);
            PatternPushContext.enter(new KeyCounter[]{big});
            try {
                helper.assertTrue(P5Checks.push(altar, Items.STICK) == 0, "Six items for five pedestals: refused");
            } finally {
                PatternPushContext.exit();
            }
            helper.assertTrue("few_pedestals".equals(altar.driver().status()), "Status " + altar.driver().status());
            helper.assertFalse(P5Checks.pedestalHolds(helper, altar, Items.STICK)
                    || altar.driver().phase() != thaumicenergistics.common.tiles.TileInfusionDriver.Phase.IDLE,
                    "Nothing was laid out");

            var small = new KeyCounter();
            small.add(AEItemKey.of(Items.STICK), 1);
            small.add(AEItemKey.of(Items.DIRT), 2);
            PatternPushContext.enter(new KeyCounter[]{small});
            try {
                helper.assertTrue(P5Checks.push(altar, Items.STICK) == 1, "Three items fit");
            } finally {
                PatternPushContext.exit();
            }
            helper.succeed();
        });
    }
}
