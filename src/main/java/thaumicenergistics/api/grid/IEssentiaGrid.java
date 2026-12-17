package thaumicenergistics.api.grid;

import appeng.api.networking.IGridService;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import thaumicenergistics.api.storage.IAspectStack;

/**
 * AE2 Grid 网络的源质网格服务。
 *
 * 通过 {@code grid.getCache(IEssentiaGrid.class)} 获取。
 * 提供源质的存取查询接口，供无线傀儡背包、源质提供器等使用。
 *
 * 注意：这是方案A（轻量级）实现——源质作为独立的 GridService，
 * 不注册为 AE2 的 AEKeyType。后续可升级为方案B（原生 AEKeyType 集成）。
 */
public interface IEssentiaGrid extends IGridService {

    /**
     * 获取网络中指定源质的存储量。
     *
     * @param aspectId 源质 ID（如 "thaumcraft:ignis"）
     * @return 存储量，不存在返回 0
     */
    long getEssentiaAmount(ResourceLocation aspectId);

    /**
     * How much of an aspect can be taken out right now, ignoring AE power. Unlike {@link #getEssentiaAmount} it
     * leaves out essentia the network shows but may not extract, and it never walks the items in the network, so
     * machines can ask every tick. A single storage cell may report at most {@link Integer#MAX_VALUE}.
     *
     * @param aspectId 源质 ID
     * @return extractable amount, 0 when there is none
     */
    default long getExtractableAmount(ResourceLocation aspectId) {
        return getEssentiaAmount(aspectId);
    }

    /**
     * 从网络提取源质。
     *
     * @param aspectId 源质 ID
     * @param amount 要提取的量
     * @param simulate true 为模拟，false 为实际执行
     * @return 实际提取的量
     */
    long extractEssentia(ResourceLocation aspectId, long amount, boolean simulate);

    /**
     * 向网络注入源质。
     *
     * @param aspectId 源质 ID
     * @param amount 要注入的量
     * @param simulate true 为模拟，false 为实际执行
     * @return 无法注入的量（0 表示全部成功）。注意与 {@link #extractEssentia} 相反：后者返回实际取出的量。
     */
    long injectEssentia(ResourceLocation aspectId, long amount, boolean simulate);

    List<IAspectStack> getEssentiaList();

    /** {@link #getEssentiaList}, up to a second old and shared by every machine on the network; read-only. */
    default List<IAspectStack> getRecentEssentiaList() {
        return getEssentiaList();
    }
}
