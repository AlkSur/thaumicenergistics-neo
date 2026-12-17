package thaumicenergistics.tests;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.common.entities.golem.ThaumcraftGolemEntity;
import thaumcraft.api.registry.ThaumcraftEntityTypes;
import thaumicenergistics.api.grid.IEssentiaGrid;
import thaumicenergistics.common.entities.GolemBackpackHandler;
import thaumicenergistics.common.integration.appeng.AEssentiaKey;
import thaumicenergistics.common.integration.tc.ArcaneCraftingPattern;
import thaumicenergistics.common.integration.tc.AspectIds;
import thaumicenergistics.common.inventory.HandlerKnowledgeCore;
import thaumicenergistics.common.inventory.KnowledgeCoreContents;
import thaumicenergistics.common.network.GolemBackpackSyncPacket;
import thaumicenergistics.common.tiles.NetworkMachineBlockEntity;
import thaumicenergistics.common.tiles.TileArcaneAssembler;
import thaumicenergistics.init.ModBlocks;
import thaumicenergistics.init.ModItems;

/** The cheaper paths give the same results, and really do the work less often. */
@GameTestHolder("thaumicenergistics_tests")
@PrefixGameTestTemplate(false)
public final class EfficiencyChecks {
    private EfficiencyChecks() { }

    /** One essentia in a storage that counts how often AE2 walks through it. */
    private static final class CountingStorage implements MEStorage {
        private final AEKey key;
        private long stored;
        private final boolean extractable;
        private int walks;
        private Runnable duringExtract = () -> { };

        private CountingStorage(AEKey key, long stored, boolean extractable) {
            this.key = key;
            this.stored = stored;
            this.extractable = extractable;
        }

        @Override public Component getDescription() { return Component.literal("counting storage"); }

        @Override public void getAvailableStacks(KeyCounter out) {
            walks++;
            out.add(AEItemKey.of(Items.STONE), 999);
            if (stored > 0) out.add(key, stored);
        }

        @Override public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
            duringExtract.run();
            if (!extractable || !key.equals(what)) return 0;
            long taken = Math.min(amount, stored);
            if (mode == Actionable.MODULATE) stored -= taken;
            return taken;
        }

        @Override public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
            if (!key.equals(what)) return 0;
            if (mode == Actionable.MODULATE) stored += amount;
            return amount;
        }
    }

    private static NetworkMachineBlockEntity poweredMachine(GameTestHelper helper, BlockPos pos,
            net.minecraft.world.level.block.Block block) {
        helper.setBlock(pos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, block);
        return helper.getBlockEntity(pos);
    }

    private static IEssentiaGrid essentia(NetworkMachineBlockEntity machine) {
        return machine.getMainNode().getGrid().getService(IEssentiaGrid.class);
    }

    /** TE-P1: single amounts come from the storages, stay right within a tick, and leave AE2's item list alone. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void extractableAmountFollowsTheStorage(GameTestHelper helper) {
        var machine = poweredMachine(helper, new BlockPos(1, 1, 1), ModBlocks.ESSENTIA_VIBRATION_CHAMBER.get());
        var terra = AEssentiaKey.of(AspectIds.getAspectId(Aspect.EARTH));
        var order = AEssentiaKey.of(AspectIds.getAspectId(Aspect.ORDER));
        var storage = new CountingStorage(terra, 1000, true);
        var writeOnly = new CountingStorage(order, 500, false);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(machine.isNodeActive(), "Network must be active");
            machine.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(mounts -> {
                mounts.mount(storage, 0);
                mounts.mount(writeOnly, 0);
            });
        });
        helper.runAfterDelay(50, () -> storage.walks = 0);
        helper.runAfterDelay(90, () -> {
            var grid = essentia(machine);
            helper.assertTrue(grid.getExtractableAmount(terra.getId()) == 1000, "Stored amount");
            helper.assertTrue(grid.getExtractableAmount(order.getId()) == 0, "Essentia that cannot be taken is not offered");
            helper.assertTrue(grid.extractEssentia(terra.getId(), 300, false) == 300, "Extraction works");
            helper.assertTrue(grid.getExtractableAmount(terra.getId()) == 700, "Right after taking some out");
            helper.assertTrue(grid.injectEssentia(terra.getId(), 50, false) == 0, "Everything is accepted");
            helper.assertTrue(grid.getExtractableAmount(terra.getId()) == 750, "Right after putting some in");
            writeOnly.duringExtract = () -> grid.getExtractableAmount(terra.getId());
            grid.extractEssentia(terra.getId(), 50, false);
            grid.extractEssentia(order.getId(), 1, true);
            writeOnly.duringExtract = () -> { };
            helper.assertTrue(grid.getExtractableAmount(terra.getId()) == 700, "A question from inside a storage, which"
                    + " AE2 answers with 0, must not stick");
            helper.assertTrue(storage.walks == 0, "40 ticks of a hungry vibration chamber and these queries must not"
                    + " rebuild the item list, got " + storage.walks);
            helper.assertTrue(grid.getEssentiaAmount(order.getId()) == 500, "The public amount still shows what is visible");
            helper.succeed();
        });
    }

    private static ArcaneCraftingPattern pattern(ItemStack input, ItemStack output, int cost) {
        ItemStack[] grid = new ItemStack[9];
        Arrays.fill(grid, ItemStack.EMPTY);
        grid[4] = input;
        return new ArcaneCraftingPattern(new AspectList().add(Aspect.AIR, cost), output, grid);
    }

    private static ItemStack core(ArcaneCraftingPattern... patterns) {
        var core = new ItemStack(ModItems.KNOWLEDGE_CORE.get());
        var handler = new HandlerKnowledgeCore(core);
        for (var pattern : patterns) handler.addPattern(pattern);
        return core;
    }

    /** TE-P2: a core is decoded once for all its readers, and an edited core is another one. */
    @GameTest(template = "empty")
    public static void knowledgeCoreIsDecodedOnce(GameTestHelper helper) {
        var core = core(pattern(new ItemStack(Items.STICK), new ItemStack(Items.DIAMOND), 1),
                pattern(new ItemStack(Items.DIRT), new ItemStack(Items.EMERALD), 2));
        var copy = core.copy();
        var contents = KnowledgeCoreContents.of(core);
        helper.assertTrue(contents.patterns().size() == 2, "Both recipes are stored");
        helper.assertTrue(KnowledgeCoreContents.of(copy) == contents, "A copy of the core shares the decoded recipes");
        helper.assertTrue(contents.craftable() == contents.craftable(), "AE2 patterns are built once");

        // What a world save gives back: equal data in another object.
        var registries = helper.getLevel().registryAccess();
        var reloaded = ItemStack.parseOptional(registries, (CompoundTag) core.save(registries));
        var fresh = KnowledgeCoreContents.of(reloaded);
        helper.assertTrue(fresh != contents, "Other data is decoded on its own");
        helper.assertTrue(KnowledgeCoreContents.of(reloaded) == fresh, "But only once");
        helper.assertTrue(fresh.craftable().equals(contents.craftable()), "The same recipes make the same AE2 patterns");

        var handler = new HandlerKnowledgeCore(copy);
        handler.removePattern(handler.getPatternForItem(new ItemStack(Items.DIAMOND)));
        helper.assertTrue(KnowledgeCoreContents.of(copy).patterns().size() == 1, "The edited copy lost one recipe");
        helper.assertTrue(KnowledgeCoreContents.of(core).patterns().size() == 2, "The other core is untouched");
        handler = new HandlerKnowledgeCore(core);
        handler.getStoredOutputs().forEach(stack -> stack.setCount(64));
        handler.getStoredEntry(0).putString("research", "changed");
        helper.assertTrue(KnowledgeCoreContents.of(core).patterns().getFirst().getResult().getCount() == 1,
                "Callers get their own stacks");
        helper.assertTrue(ItemStack.matches(core, reloaded), "Reading never changes the item");
        helper.succeed();
    }

    /** An entry that cannot be read keeps its exact data through edits of its neighbours. */
    @GameTest(template = "empty")
    public static void unreadableCoreEntrySurvivesEdits(GameTestHelper helper) {
        var core = core(pattern(new ItemStack(Items.STICK), new ItemStack(Items.DIAMOND), 1));
        var broken = new CompoundTag();
        broken.putString("from", "a removed mod");
        CustomData.update(DataComponents.CUSTOM_DATA, core, tag -> {
            tag.getList("Patterns", Tag.TAG_COMPOUND).add(0, broken);
            tag.putString("Other", "kept");
        });
        var handler = new HandlerKnowledgeCore(core);
        helper.assertTrue(handler.getStoredEntryCount() == 2 && handler.getPatterns().size() == 1, "One of two is readable");
        handler.addPattern(pattern(new ItemStack(Items.DIRT), new ItemStack(Items.EMERALD), 2));
        handler.removePattern(handler.getPatternForItem(new ItemStack(Items.DIAMOND)));
        var tag = core.get(DataComponents.CUSTOM_DATA).copyTag();
        ListTag entries = tag.getList("Patterns", Tag.TAG_COMPOUND);
        helper.assertTrue(entries.size() == 2 && entries.getCompound(0).equals(broken), "Raw entry kept: " + entries);
        helper.assertTrue(tag.getString("Other").equals("kept"), "Other data on the core is kept");
        helper.succeed();
    }

    /** TE-R4: an ingredient with data from a datapack registry can be stored and read again. */
    @GameTest(template = "empty")
    public static void enchantedIngredientCanBeStored(GameTestHelper helper) {
        var sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SHARPNESS), 3);
        var core = core(pattern(sword, new ItemStack(Items.DIAMOND), 1));
        var registries = helper.getLevel().registryAccess();
        var reloaded = ItemStack.parseOptional(registries, (CompoundTag) core.save(registries));
        var patterns = new HandlerKnowledgeCore(reloaded).getPatterns();
        helper.assertTrue(patterns.size() == 1, "The recipe is readable");
        helper.assertTrue(ItemStack.matches(patterns.getFirst().getIngredients()[4], sword), "With its enchantment");
        helper.succeed();
    }

    /** TE-P2: AE2 knows a core's recipes in the tick it goes in, no longer knows them once it is out, and learns
     * those of a core that was there before the network. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void assemblerOffersItsCoreAtOnce(GameTestHelper helper) {
        var assembler = (TileArcaneAssembler) poweredMachine(helper, new BlockPos(1, 1, 1), ModBlocks.ARCANE_ASSEMBLER.get());
        var loose = new BlockPos(3, 1, 3);
        helper.setBlock(loose, ModBlocks.ARCANE_ASSEMBLER.get());
        TileArcaneAssembler early = helper.getBlockEntity(loose);
        early.getInternalInventory().setItem(TileArcaneAssembler.KCORE_SLOT,
                core(pattern(new ItemStack(Items.DIRT), new ItemStack(Items.EMERALD), 2)));
        var diamond = AEItemKey.of(Items.DIAMOND);
        helper.runAfterDelay(40, () -> {
            var crafting = assembler.getMainNode().getGrid().getCraftingService();
            var slots = assembler.getInternalInventory();
            slots.setItem(TileArcaneAssembler.KCORE_SLOT,
                    core(pattern(new ItemStack(Items.STICK), new ItemStack(Items.DIAMOND), 1)));
            helper.assertTrue(crafting.isCraftable(diamond), "Known at once");
            helper.assertTrue(slots.getItem(TileArcaneAssembler.PATTERN_SLOT_START).is(Items.DIAMOND), "Shown in the menu");
            slots.setItem(TileArcaneAssembler.KCORE_SLOT, ItemStack.EMPTY);
            helper.assertFalse(crafting.isCraftable(diamond), "Gone at once");
            helper.assertTrue(slots.getItem(TileArcaneAssembler.PATTERN_SLOT_START).isEmpty(), "Display cleared");
            helper.setBlock(loose.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(early.getMainNode().getGrid().getCraftingService().isCraftable(AEItemKey.of(Items.EMERALD)),
                    "A core from before the network is offered too");
            helper.succeed();
        });
    }

    /** Every key of a running order, the vis and the slots come back from a save unchanged. */
    @GameTest(template = "empty")
    public static void assemblerSaveIsStable(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.ARCANE_ASSEMBLER.get());
        TileArcaneAssembler tile = helper.getBlockEntity(pos);
        var registries = helper.getLevel().registryAccess();
        var slots = tile.getInternalInventory();
        slots.setItem(TileArcaneAssembler.KCORE_SLOT, core(pattern(new ItemStack(Items.STICK), new ItemStack(Items.DIAMOND), 1)));
        var card = appeng.core.definitions.AEItems.SPEED_CARD.stack();
        slots.setItem(TileArcaneAssembler.UPGRADE_SLOT_START, card);
        slots.setItem(TileArcaneAssembler.UPGRADE_SLOT_START + 2, card.copy());
        slots.setItem(TileArcaneAssembler.TARGET_SLOT, new ItemStack(Items.DIAMOND));
        var tag = tile.saveWithFullMetadata(registries);
        tag.putBoolean("IsCrafting", true);
        tag.putInt("CraftTick", 7);
        tag.putInt("CraftCount", 3);
        tag.putUUID("CraftJob", java.util.UUID.randomUUID());
        tag.putShort("VisSourceFreq", (short) 1234);
        tag.putInt("AttachSide", 4);
        tag.put("CurrentCraftResult", new ItemStack(Items.DIAMOND).save(registries));
        var cost = new CompoundTag();
        new AspectList().add(Aspect.AIR, 5).writeToNBT(cost);
        tag.put("CurrentCraftAspects", cost);
        var grid = new CompoundTag();
        grid.put("g4", new ItemStack(Items.STICK).save(registries));
        tag.put("PreviewGrid", grid);
        var vis = new CompoundTag();
        vis.putInt(Aspect.AIR.getTag(), 11);
        vis.putInt(Aspect.ENTROPY.getTag(), 42);
        tag.put("StoredVis", vis);
        tile.loadWithComponents(tag, registries);
        var again = tile.saveWithFullMetadata(registries);
        var changed = new ArrayList<String>();
        for (String key : tag.getAllKeys()) if (!tag.get(key).equals(again.get(key))) changed.add(key);
        for (String key : again.getAllKeys()) if (!tag.contains(key)) changed.add("+" + key);
        helper.assertTrue(changed.isEmpty(), "Keys that changed: " + changed);
        helper.assertTrue(tile.getSpeedUpgrades() == 2 && tile.isCrafting() && tile.getCraftTickCounter() == 7,
                "State restored");
        helper.assertTrue(tile.getVisDiscountForAspect(Aspect.AIR) == 0.8F, "Default discount");
        helper.succeed();
    }

    /** TE-P5: without any vis source an idle assembler does not ask every tick. */
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void assemblerWithoutSourceSlowsDown(GameTestHelper helper) {
        var assembler = (TileArcaneAssembler) poweredMachine(helper, new BlockPos(1, 1, 1), ModBlocks.ARCANE_ASSEMBLER.get());
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(assembler.tickingRequest(assembler.getActionableNode(), 5) == TickRateModulation.IDLE,
                    "Nothing to draw from: idle rate");
            helper.succeed();
        });
    }

    /** TE-P10: the backpack state goes out when it changes and to players who come near, not every second. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void golemBackpackIsSentOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(1, 2, 1);
        var golem = (ThaumcraftGolemEntity) helper.spawn(ThaumcraftEntityTypes.GOLEM.get(), pos);
        GolemBackpackHandler.setBackpackLink(golem, GlobalPos.of(level.dimension(), helper.absolutePos(BlockPos.ZERO)));
        var first = watcher(helper, golem);
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(states(first, golem).equals(List.of(GolemBackpackSyncPacket.STATUS_OUT_OF_RANGE)),
                    "One packet in 80 ticks, got " + states(first, golem));
            var second = watcher(helper, golem);
            helper.runAfterDelay(30, () -> {
                helper.assertTrue(states(second, golem).equals(List.of(GolemBackpackSyncPacket.STATUS_OUT_OF_RANGE)),
                        "A player who comes near later is told too, got " + states(second, golem));
                GolemBackpackHandler.clearBackpackLink(golem);
                helper.runAfterDelay(5, () -> {
                    int none = GolemBackpackSyncPacket.STATUS_NO_BACKPACK;
                    helper.assertTrue(states(first, golem).getLast() == none && states(second, golem).getLast() == none,
                            "Both learn that the backpack is gone");
                    helper.assertTrue(states(first, golem).size() == 2, "And nothing else was sent");
                    for (var player : List.of(first, second)) level.getServer().getPlayerList().remove(player);
                    helper.succeed();
                });
            });
        });
    }

    private static ServerPlayer watcher(GameTestHelper helper, ThaumcraftGolemEntity golem) {
        var level = helper.getLevel();
        var profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "golem-watcher");
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.moveTo(golem.getX() + 2, golem.getY(), golem.getZ() + 2);
        level.getChunkSource().move(player);
        return player;
    }

    private static List<Integer> states(ServerPlayer player, ThaumcraftGolemEntity golem) {
        var channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        var result = new ArrayList<Integer>();
        for (Object message : channel.outboundMessages()) {
            if (message instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload() instanceof GolemBackpackSyncPacket sync && sync.entityId() == golem.getId()) {
                result.add(sync.connectionStatus());
            }
        }
        return result;
    }

    /** TE-P8: a bubble left in the world is still removed when the monitor has nothing to show. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void leftoverMonitorBubbleIsRemoved(GameTestHelper helper) {
        var pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, ModBlocks.INFUSION_MONITOR.get());
        var abs = helper.absolutePos(pos);
        var bubble = EntityType.TEXT_DISPLAY.create(helper.getLevel());
        bubble.setPos(abs.getX() + 0.5, abs.getY() + 1.2, abs.getZ() + 0.5);
        bubble.addTag("thaumicenergistics:monitor_bubble");
        // After the monitor's first look, as when entities load later than blocks.
        helper.runAfterDelay(10, () -> helper.getLevel().addFreshEntity(bubble));
        helper.runAfterDelay(70, () -> {
            helper.assertTrue(bubble.isRemoved(), "The old bubble must go");
            helper.succeed();
        });
    }
}
