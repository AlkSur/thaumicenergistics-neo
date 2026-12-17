package thaumicenergistics.common.grid;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridServiceProvider;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.StorageHelper;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import thaumicenergistics.api.grid.IEssentiaGrid;
import thaumicenergistics.api.storage.AspectStack;
import thaumicenergistics.api.storage.IAspectStack;
import thaumicenergistics.common.integration.appeng.AEssentiaKey;
import thaumicenergistics.common.integration.appeng.EssentiaKeys;
import thaumicenergistics.common.storage.CraftingEssentiaFeeder;
import thaumicenergistics.config.ThEConfig;

/**
 * Essentia access for the machines of one ME network. All essentia lives in AE2's own storage: what it cannot
 * take is reported as not accepted, so the caller keeps it in its container.
 *
 * <p>AE2's cached inventory is rebuilt from every stored item type the first time it is read in a tick, unless the
 * network has a storage watcher. Machines ask for single aspects all the time, so {@link #getExtractableAmount}
 * asks the storages for that one key and remembers the answer until the end of the tick.
 */
public class EssentiaGridService implements IEssentiaGrid, IGridServiceProvider {
    private static final int FEED_INTERVAL = 20;
    private static final int RECENT_LIST_TICKS = 20;
    private static final long UNKNOWN = -1;

    private final IGrid grid;
    /** Extractable amounts asked for during this tick. */
    private final Object2LongOpenHashMap<ResourceLocation> extractable = new Object2LongOpenHashMap<>();
    private List<IAspectStack> recentList = List.of();
    private int recentListTicks;
    private int feedCountdown;

    public EssentiaGridService(IGrid grid) {
        this.grid = grid;
        this.extractable.defaultReturnValue(UNKNOWN);
    }

    @Override
    public void onServerEndTick() {
        if (!extractable.isEmpty()) extractable.clear();
        if (recentListTicks > 0) recentListTicks--;
        if (--feedCountdown <= 0) {
            feedCountdown = FEED_INTERVAL;
            feedCrafting();
        }
    }

    /** Once a second, while a crafting job waits for essentia, pull it out of jars behind storage buses. */
    private void feedCrafting() {
        if (!ThEConfig.storageBusFeedsCrafting()) return;
        var crafting = grid.getCraftingService();
        if (!crafting.isRequestingAny()) return;
        CraftingEssentiaFeeder.feed(grid, key -> crafting.isRequesting(key) ? crafting.getRequestedAmount(key) : 0);
    }

    @Override
    public long getEssentiaAmount(ResourceLocation aspectId) {
        return grid.getStorageService().getCachedInventory().get(AEssentiaKey.of(aspectId));
    }

    @Override
    public long getExtractableAmount(ResourceLocation aspectId) {
        long known = extractable.getLong(aspectId);
        if (known != UNKNOWN) return known;
        long amount = grid.getStorageService().getInventory().extract(AEssentiaKey.of(aspectId), Long.MAX_VALUE,
                Actionable.SIMULATE, IActionSource.empty());
        // AE2 answers 0 to a question asked while it walks the storages: never remember that.
        if (amount > 0) extractable.put(aspectId, amount);
        return amount;
    }

    @Override
    public long extractEssentia(ResourceLocation aspectId, long amount, boolean simulate) {
        if (amount <= 0) return 0;
        long extracted = StorageHelper.poweredExtraction(grid.getEnergyService(),
                grid.getStorageService().getInventory(), AEssentiaKey.of(aspectId), amount,
                IActionSource.empty(), simulate ? Actionable.SIMULATE : Actionable.MODULATE);
        if (!simulate) extractable.removeLong(aspectId);
        return extracted;
    }

    @Override
    public long injectEssentia(ResourceLocation aspectId, long amount, boolean simulate) {
        if (amount <= 0) return 0;
        long inserted = StorageHelper.poweredInsert(grid.getEnergyService(),
                grid.getStorageService().getInventory(), AEssentiaKey.of(aspectId), amount,
                IActionSource.empty(), simulate ? Actionable.SIMULATE : Actionable.MODULATE);
        if (!simulate) extractable.removeLong(aspectId);
        return amount - inserted;
    }

    @Override
    public List<IAspectStack> getEssentiaList() {
        var cached = grid.getStorageService().getCachedInventory();
        List<IAspectStack> result = new ArrayList<>();
        for (var key : EssentiaKeys.registered()) {
            long amount = cached.get(key);
            if (amount > 0) result.add(new AspectStack(key.getId(), amount));
        }
        return result;
    }

    @Override
    public List<IAspectStack> getRecentEssentiaList() {
        if (recentListTicks <= 0) {
            recentListTicks = RECENT_LIST_TICKS;
            recentList = List.copyOf(getEssentiaList());
        }
        return recentList;
    }
}
