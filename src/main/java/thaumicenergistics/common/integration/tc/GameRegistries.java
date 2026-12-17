package thaumicenergistics.common.integration.tc;

import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * The registries of the running game, for stacks saved inside item data where no level is at hand. The built-in
 * registries alone lack what datapacks define, so a stack with an enchantment or an armor trim could be neither
 * written nor read (TE-R4).
 */
final class GameRegistries implements HolderLookup.Provider {
    static final GameRegistries INSTANCE = new GameRegistries();
    private static final HolderLookup.Provider BUILT_IN =
            RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    private GameRegistries() { }

    @Override
    public Stream<ResourceKey<? extends Registry<?>>> listRegistries() {
        return BUILT_IN.listRegistries();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Optional<HolderLookup.RegistryLookup<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) {
        HolderLookup.RegistryLookup<T> current =
                CommonHooks.resolveLookup((ResourceKey<? extends Registry<T>>) key);
        return current != null ? Optional.of(current) : BUILT_IN.lookup(key);
    }
}
