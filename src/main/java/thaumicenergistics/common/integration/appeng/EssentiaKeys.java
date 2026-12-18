package thaumicenergistics.common.integration.appeng;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.common.integration.tc.AspectIds;

/**
 * The AE keys of every registered aspect. Looking each one up in AE2's cached inventory costs
 * O(aspects); walking a network's whole inventory costs O(every item type) (TEC-02, TEM-04).
 */
public final class EssentiaKeys {
    /** Built again when an addon has registered more aspects since. */
    private record Table(int aspects, List<AEssentiaKey> keys, Map<ResourceLocation, AEssentiaKey> byId) { }

    private static volatile Table table = new Table(-1, List.of(), Map.of());

    private EssentiaKeys() {
    }

    public static List<AEssentiaKey> registered() {
        return table().keys();
    }

    /** The shared key of a registered aspect, or null when {@code id} names none. */
    @Nullable
    static AEssentiaKey find(ResourceLocation id) {
        return table().byId().get(id);
    }

    private static Table table() {
        var current = table;
        var aspects = Aspect.all();
        if (aspects.size() == current.aspects()) return current;
        synchronized (EssentiaKeys.class) {
            if (aspects.size() != table.aspects()) {
                var byId = new LinkedHashMap<ResourceLocation, AEssentiaKey>();
                for (Aspect aspect : aspects.values()) {
                    var id = AspectIds.getAspectId(aspect);
                    if (id != null) byId.computeIfAbsent(id, AEssentiaKey::intern);
                }
                table = new Table(aspects.size(), List.copyOf(byId.values()), byId);
            }
            return table;
        }
    }
}
