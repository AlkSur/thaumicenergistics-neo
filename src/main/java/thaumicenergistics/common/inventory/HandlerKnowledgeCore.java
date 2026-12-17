package thaumicenergistics.common.inventory;

import java.util.ArrayList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import thaumicenergistics.common.integration.tc.ArcaneCraftingPattern;
import thaumicenergistics.init.ModItems;

/**
 * 管理知识核心中存储的奥术合成样板。
 * 从 1.7.10 HandlerKnowledgeCore 移植。 Reads and edits one core stack; the decoded records are
 * {@link KnowledgeCoreContents}.
 */
public class HandlerKnowledgeCore {
    public static final int MAXIMUM_STORED_PATTERNS = 21;

    private ItemStack kCore;
    private KnowledgeCoreContents contents = KnowledgeCoreContents.EMPTY;

    public HandlerKnowledgeCore() {}

    public HandlerKnowledgeCore(ItemStack kCore) {
        open(kCore);
    }

    public void open(ItemStack kCore) {
        this.kCore = kCore;
        this.contents = KnowledgeCoreContents.of(kCore);
    }

    public void close() {
        this.kCore = null;
        this.contents = KnowledgeCoreContents.EMPTY;
    }

    public boolean hasCore() {
        return this.kCore != null;
    }

    public boolean isHandlingCore(ItemStack kCore) {
        if (this.kCore == null) return false;
        if (kCore == null || kCore.isEmpty()) return false;
        if (!kCore.is(ModItems.KNOWLEDGE_CORE.get())) return false;
        return ItemStack.matches(this.kCore, kCore);
    }

    public boolean hasRoomToStorePattern() {
        return currentEntriesMatch() && contents.entries().size() < MAXIMUM_STORED_PATTERNS;
    }

    public boolean hasPatternFor(ItemStack resultStack) {
        return getPatternForItem(resultStack) != null;
    }

    public ArcaneCraftingPattern getPatternForItem(ItemStack resultStack) {
        for (ArcaneCraftingPattern pattern : contents.patterns()) {
            if (ItemStack.isSameItemSameComponents(pattern.getResult(), resultStack)) return pattern;
        }
        return null;
    }

    /** Match the complete definition, never just the displayed output. */
    public ArcaneCraftingPattern getMatchingPattern(ArcaneCraftingPattern candidate) {
        if (candidate == null || !candidate.isPatternValid()) return null;
        // Full definition includes the input components, costs, research and output components.
        CompoundTag definition = candidate.definition();
        for (ArcaneCraftingPattern stored : contents.patterns()) {
            if (stored.definition().equals(definition)) return stored;
        }
        return null;
    }

    public ArrayList<ArcaneCraftingPattern> getPatterns() {
        return new ArrayList<>(contents.patterns());
    }

    /** Editor indices include opaque entries; crafting consumers still see only decoded patterns. */
    public int getStoredEntryCount() {
        return contents.entries().size();
    }

    public CompoundTag getStoredEntry(int index) {
        return contents.entries().get(index).original().copy();
    }

    public boolean matchesStoredEntry(int index, CompoundTag expected) {
        return expected != null && index >= 0 && index < contents.entries().size()
                && contents.entries().get(index).original().equals(expected)
                && currentEntriesMatch();
    }

    public boolean removeStoredEntry(int index, CompoundTag expected) {
        if (!matchesStoredEntry(index, expected)) return false;
        var entries = new ArrayList<>(contents.entries());
        entries.remove(index);
        contents = KnowledgeCoreContents.write(kCore, entries);
        return true;
    }

    /** Best-effort display only. A missing item never hides the record or makes it executable. */
    public ItemStack getStoredEntryOutput(int index) {
        var entry = contents.entries().get(index);
        ItemStack output = entry.pattern() != null ? entry.pattern().getResult().copy()
                : ArcaneCraftingPattern.readOutput(entry.original());
        if (!output.isEmpty()) return output;
        ItemStack placeholder = new ItemStack(Items.BARRIER);
        placeholder.set(DataComponents.CUSTOM_NAME, Component.translatable(
                "thaumicenergistics.gui.knowledge_inscriber.unreadable_pattern"));
        return placeholder;
    }

    public ItemStack[] getStoredEntryInputs(int index) {
        CompoundTag original = contents.entries().get(index).original();
        ItemStack[] inputs = new ItemStack[9];
        for (int i = 0; i < inputs.length; i++) inputs[i] = ArcaneCraftingPattern.readInput(original, i);
        return inputs;
    }

    public ArrayList<ItemStack> getStoredOutputs() {
        ArrayList<ItemStack> results = new ArrayList<>();
        for (ArcaneCraftingPattern pattern : contents.patterns()) results.add(pattern.getResult().copy());
        return results;
    }

    public void addPattern(@Nullable ArcaneCraftingPattern pattern) {
        if (pattern == null || !pattern.isPatternValid()) return;
        if (!hasRoomToStorePattern()) return;
        // Equal outputs alone do not imply the same recipe.
        if (getMatchingPattern(pattern) != null) return;
        var entries = new ArrayList<>(contents.entries());
        entries.add(new KnowledgeCoreContents.Entry(pattern.definition(), pattern));
        contents = KnowledgeCoreContents.write(kCore, entries);
    }

    public void removePattern(ArcaneCraftingPattern pattern) {
        if (!currentEntriesMatch()) return;
        var entries = new ArrayList<>(contents.entries());
        if (entries.removeIf(entry -> entry.pattern() != null && entry.pattern() == pattern)) {
            contents = KnowledgeCoreContents.write(kCore, entries);
        }
    }

    /** Whether the core still holds what this handler read: another path may have changed it since. */
    private boolean currentEntriesMatch() {
        if (!hasCore() || !contents.editable()) return false;
        var current = KnowledgeCoreContents.of(kCore);
        return current.editable() && current.sameEntries(contents);
    }
}
