package thaumicenergistics.api.grid;

import java.util.Collection;
import net.minecraft.resources.ResourceLocation;

/**
 * 监听源质网格变化并通知宿主。移植自 1.7.10。
 *
 * @deprecated Nothing in this mod calls it. Kept for addons that compile against it.
 */
@Deprecated
public interface IEssentiaWatcher extends Collection<ResourceLocation> {
    IEssentiaWatcherHost getHost();
}
