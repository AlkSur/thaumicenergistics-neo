package thaumicenergistics.common.inventory;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import org.jetbrains.annotations.Nullable;
import thaumicenergistics.ThaumicEnergistics;
import thaumicenergistics.common.crafting.ArcaneAssemblerPattern;
import thaumicenergistics.common.integration.tc.ArcaneCraftingPattern;

/**
 * What a knowledge core holds, decoded once. Item data never changes in place: an edited core gets a new
 * {@link CustomData}, and copies of a stack share the old one. So the decoded form is kept per data object, and
 * every reader of the same core (machines, AE2 pattern updates, menus, tooltips) uses it.
 *
 * <p>Immutable; the patterns and their stacks are shared, so callers copy a stack before changing it.
 */
@EventBusSubscriber(modid = ThaumicEnergistics.MODID)
public final class KnowledgeCoreContents {
    static final String PATTERNS = "Patterns";
    static final KnowledgeCoreContents EMPTY = new KnowledgeCoreContents(List.of(), true);
    /** Keys are compared by identity and do not keep the item data alive. */
    private static final Cache<CustomData, KnowledgeCoreContents> DECODED = CacheBuilder.newBuilder().weakKeys().build();

    /** One saved record: its exact data, unknown fields included, and the pattern when it can be read. */
    record Entry(CompoundTag original, @Nullable ArcaneCraftingPattern pattern) { }

    private final List<Entry> entries;
    private final List<ArcaneCraftingPattern> patterns;
    private final boolean editable;
    @Nullable private volatile List<ArcaneAssemblerPattern> craftable;

    private KnowledgeCoreContents(List<Entry> entries, boolean editable) {
        this.entries = List.copyOf(entries);
        this.patterns = this.entries.stream().map(Entry::pattern).filter(java.util.Objects::nonNull).toList();
        this.editable = editable;
    }

    public static KnowledgeCoreContents of(ItemStack core) {
        CustomData data = core.get(DataComponents.CUSTOM_DATA);
        if (data == null) return EMPTY;
        var known = DECODED.getIfPresent(data);
        if (known == null) {
            known = decode(data);
            DECODED.put(data, known);
        }
        return known;
    }

    /** Every record, unreadable ones included. */
    List<Entry> entries() { return entries; }

    /** The readable patterns, in the order they are stored. */
    public List<ArcaneCraftingPattern> patterns() { return patterns; }

    /** False when the record list has a format this version does not know: it is kept as it is. */
    boolean editable() { return editable; }

    /** The readable patterns as AE2 crafting patterns. */
    public List<ArcaneAssemblerPattern> craftable() {
        var built = craftable;
        if (built == null) {
            built = patterns.stream().map(ArcaneAssemblerPattern::of).filter(java.util.Objects::nonNull).toList();
            craftable = built;
        }
        return built;
    }

    boolean sameEntries(KnowledgeCoreContents other) {
        if (this == other) return true;
        if (entries.size() != other.entries.size()) return false;
        for (int i = 0; i < entries.size(); i++) {
            if (!entries.get(i).original().equals(other.entries.get(i).original())) return false;
        }
        return true;
    }

    /** Writes these records into the core, next to whatever else its data holds. */
    static KnowledgeCoreContents write(ItemStack core, List<Entry> entries) {
        CustomData old = core.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = old == null ? new CompoundTag() : old.copyTag();
        if (entries.isEmpty()) {
            tag.remove(PATTERNS);
        } else {
            var list = new ListTag();
            for (Entry entry : entries) list.add(entry.original());
            tag.put(PATTERNS, list);
        }
        CustomData data = CustomData.of(tag); // copies the records
        core.set(DataComponents.CUSTOM_DATA, data);
        var contents = new KnowledgeCoreContents(entries, true);
        DECODED.put(data, contents);
        return contents;
    }

    @SuppressWarnings("deprecation") // read only, never changed or handed out
    private static KnowledgeCoreContents decode(CustomData data) {
        Tag saved = data.getUnsafe().get(PATTERNS);
        if (saved == null) return EMPTY;
        if (!(saved instanceof ListTag list) || !list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND) {
            // Unknown root format is opaque. Reject edits rather than replacing it with an empty list.
            return new KnowledgeCoreContents(List.of(), false);
        }
        var entries = new ArrayList<Entry>(list.size());
        for (int i = 0; i < list.size(); i++) {
            CompoundTag original = list.getCompound(i);
            ArcaneCraftingPattern decoded = null;
            try {
                var pattern = new ArcaneCraftingPattern(original);
                if (pattern.isPatternValid()) decoded = pattern;
            } catch (RuntimeException exception) {
                // Only this entry is unusable; its raw data is retained alongside healthy entries.
                ThaumicEnergistics.LOG.warn("Cannot decode knowledge core pattern at index {}; retaining raw data",
                        i, exception);
            }
            entries.add(new Entry(original, decoded));
        }
        return new KnowledgeCoreContents(entries, true);
    }

    /** Ingredient alternatives come from item tags, and stacks may name datapack entries. */
    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        DECODED.invalidateAll();
    }
}
