package thaumicenergistics.common.storage;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.parts.storagebus.StorageBusPart;
import java.util.function.ToLongFunction;
import thaumicenergistics.common.integration.appeng.AEssentiaKey;

/**
 * Pulls essentia that a crafting job waits for out of containers behind storage buses (idea from Thaumic
 * Energistics CE 2.7.6.3). A job only sees what is inserted into the network: essentia that an alembic drips into a
 * jar watched by a storage bus would sit there while the job waits forever.
 */
public final class CraftingEssentiaFeeder {
    private CraftingEssentiaFeeder() { }

    /** Moves up to {@code wanted} of each essentia from the storage bus views into the network; returns how much. */
    public static long feed(IGrid grid, ToLongFunction<AEKey> wanted) {
        var network = grid.getStorageService().getInventory();
        long moved = 0;
        for (StorageBusPart bus : grid.getActiveMachines(StorageBusPart.class)) {
            if (!(bus instanceof EssentiaBusView view) || view.thaumicenergistics$essentiaView() == null) {
                continue;
            }
            var container = view.thaumicenergistics$essentiaView();
            var stored = new KeyCounter();
            container.getAvailableStacks(stored);
            for (var entry : stored) {
                if (!(entry.getKey() instanceof AEssentiaKey key) || entry.getLongValue() <= 0) {
                    continue;
                }
                long amount = Math.min(entry.getLongValue(), wanted.applyAsLong(key));
                if (amount <= 0) {
                    continue;
                }
                long taken = container.extract(key, amount, Actionable.MODULATE, IActionSource.empty());
                if (taken <= 0) {
                    continue;
                }
                long inserted = network.insert(key, taken, Actionable.MODULATE, IActionSource.empty());
                if (inserted < taken) {
                    container.insert(key, taken - inserted, Actionable.MODULATE, IActionSource.empty());
                }
                moved += inserted;
            }
        }
        return moved;
    }
}
