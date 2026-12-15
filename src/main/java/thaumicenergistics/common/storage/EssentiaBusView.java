package thaumicenergistics.common.storage;

import appeng.api.storage.MEStorage;
import org.jetbrains.annotations.Nullable;

/** A storage bus that shows the essentia container in front of it (mixed into AE2's storage bus). */
public interface EssentiaBusView {
    /** The mounted essentia container view, or null without an essentia access card. */
    @Nullable
    MEStorage thaumicenergistics$essentiaView();
}
