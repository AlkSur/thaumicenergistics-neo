package thaumicenergistics.common.crafting;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingLink;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.aspects.AspectList;

/** 装配器当前订单拥有的材料、产物和执行阶段；沿用原存档键。 */
public final class ArcaneCraftJob {
    private AspectList aspects = new AspectList();
    private ItemStack result = ItemStack.EMPTY;
    private ItemStack[] inputs = emptyGrid();
    private boolean produced;
    /** Crafts in this order: 1, or N when a Neo ECOAE crafting CPU pushed a parallel batch. */
    private int count = 1;
    private final List<ItemStack> outputs = new ArrayList<>();

    private boolean running;
    /** Ticks of work done. */
    private int progress;
    /** The AE2 crafting job this order belongs to, to stop when it is canceled; null for other callers. */
    @Nullable private ICraftingLink link;
    /** Saved id of that job: after a reload the link is looked up again. */
    @Nullable private UUID linkId;

    /** Whether the machine is busy, also while an old save's order waits for its recipe. */
    public boolean running() { return running; }
    public int progress() { return progress; }
    public void advance(int ticks) { progress += ticks; }

    public AspectList aspects() { return aspects; }
    public ItemStack result() { return result; }
    public ItemStack[] inputs() { return inputs; }
    public boolean produced() { return produced; }
    public int count() { return count; }

    /** What breaking the machine must give back before the order is produced: the inputs of every craft. */
    public List<ItemStack> refund() {
        var refund = new ArrayList<ItemStack>();
        for (var input : inputs) {
            if (!input.isEmpty()) addSplit(refund, input, (long) input.getCount() * count);
        }
        return refund;
    }
    public List<ItemStack> outputs() { return outputs; }

    /** Takes an order of {@code crafts} crafts, pushed by the AE2 job behind {@code from} when there is one. */
    public void begin(AspectList cost, ItemStack output, ItemStack[] actualInputs, int crafts,
            @Nullable ICraftingLink from) {
        start(cost, output, actualInputs, crafts);
        running = true;
        progress = 0;
        link = from;
        linkId = from == null ? null : from.getCraftingID();
    }

    /** The order is over, delivered or given back. */
    public void finish() {
        clear();
        running = false;
        link = null;
        linkId = null;
    }

    /**
     * Whether the AE2 job this craft was pushed for has been canceled. Before this check a canceled order kept
     * crafting (spending vis and power, its output landing in ME as surplus) or, short of vis, held its inputs and
     * the machine forever. Checked only until the output exists: from then on the output simply goes to ME.
     */
    public boolean canceled(IGrid grid, long gameTime) {
        if (linkId == null) return false;
        if (link == null) {
            // After a reload only the id is left: pick the CPU's link up again once AE2 has loaded the job. A job
            // that is not there (its CPU in an unloaded chunk, or canceled while this machine was unloaded) is
            // left alone, as before: refunding then could strand a job that is still running.
            if (gameTime % 20 != 0) return false;
            link = CraftJobLinks.find(grid, linkId);
            if (link == null) return false;
        }
        return link.isCanceled();
    }

    /** Sets the recipe of the order only: an old save's running order gets it back this way. */
    public void start(AspectList cost, ItemStack output, ItemStack[] actualInputs, int crafts) {
        clear();
        count = Math.max(1, crafts);
        aspects = cost.copy();
        result = output.copy();
        for (int i = 0; i < inputs.length && i < actualInputs.length; i++) {
            if (actualInputs[i] != null) inputs[i] = actualInputs[i].copy();
        }
    }

    public void produce(List<ItemStack> retainedInputs) {
        if (produced) throw new IllegalStateException("Arcane order was already produced");
        addSplit(outputs, result, (long) result.getCount() * count);
        for (var retained : retainedInputs) addSplit(outputs, retained, (long) retained.getCount() * count);
        produced = true;
    }

    private void clear() {
        aspects = new AspectList();
        result = ItemStack.EMPTY;
        inputs = emptyGrid();
        produced = false;
        count = 1;
        outputs.clear();
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        clear();
        running = tag.getBoolean("IsCrafting");
        progress = tag.getInt("CraftTick");
        link = null;
        linkId = tag.hasUUID("CraftJob") ? tag.getUUID("CraftJob") : null;
        result = ItemStack.parseOptional(registries, tag.getCompound("CurrentCraftResult"));
        aspects.readFromNBT(tag.getCompound("CurrentCraftAspects"));
        var grid = tag.getCompound("PreviewGrid");
        for (int i = 0; i < inputs.length; i++) inputs[i] = ItemStack.parseOptional(registries, grid.getCompound("g" + i));
        produced = tag.getBoolean("ResultProduced");
        count = tag.contains("CraftCount") ? Math.max(1, tag.getInt("CraftCount")) : 1;
        for (var output : tag.getList("PendingCraftOutputs", Tag.TAG_COMPOUND)) {
            var stack = ItemStack.parseOptional(registries, (CompoundTag) output);
            if (!stack.isEmpty()) outputs.add(stack);
        }
    }

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putBoolean("IsCrafting", running);
        tag.putInt("CraftTick", progress);
        if (linkId != null) tag.putUUID("CraftJob", linkId);
        tag.putBoolean("ResultProduced", produced);
        tag.putInt("CraftCount", count);
        tag.remove("CurrentCraftResult");
        if (!result.isEmpty()) tag.put("CurrentCraftResult", result.save(registries));
        var cost = new CompoundTag();
        aspects.writeToNBT(cost);
        tag.put("CurrentCraftAspects", cost);
        saveInputs(tag, registries);
        var pending = new ListTag();
        for (var output : outputs) if (!output.isEmpty()) pending.add(output.save(registries));
        tag.put("PendingCraftOutputs", pending);
    }

    /** One craft's inputs: part of the save, and what the client shows as the recipe preview. */
    public void saveInputs(CompoundTag tag, HolderLookup.Provider registries) {
        var grid = new CompoundTag();
        for (int i = 0; i < inputs.length; i++) if (!inputs[i].isEmpty()) grid.put("g" + i, inputs[i].save(registries));
        tag.put("PreviewGrid", grid);
    }

    /** Adds {@code total} of {@code stack} as stacks no larger than its max size (saved stacks must stay valid). */
    private static void addSplit(List<ItemStack> into, ItemStack stack, long total) {
        int max = Math.max(1, stack.getMaxStackSize());
        while (total > 0) {
            int part = (int) Math.min(max, total);
            into.add(stack.copyWithCount(part));
            total -= part;
        }
    }

    private static ItemStack[] emptyGrid() {
        var grid = new ItemStack[9];
        Arrays.fill(grid, ItemStack.EMPTY);
        return grid;
    }
}
