package thaumicenergistics.common.tiles;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNodeListener;
import appeng.api.util.AEColor;
import java.util.EnumSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.api.grid.IEssentiaGrid;
import thaumicenergistics.common.blocks.NetworkStatusEntityBlock;
import thaumicenergistics.common.integration.tc.TCReflection;

public abstract class TileProviderBase extends NetworkMachineBlockEntity {

    private static final String NBT_ATTACH_SIDE = "AttachSide";
    private static final String NBT_COLOR = "TEColor";
    private static final String NBT_COLOR_FORCED = "ColorForced";

    protected Direction attachmentSide = Direction.NORTH;
    protected AEColor providerColor = AEColor.TRANSPARENT;
    protected boolean isColorForced;

    public TileProviderBase(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state, "proxy");
        mainNode.setVisualRepresentation(getItemFromTile());
    }

    protected abstract ItemStack getItemFromTile();
    protected abstract double getIdlePowerUsage();

    @Override
    protected void onNodeStateChanged(IGridNodeListener.State state) {
        if (state == IGridNodeListener.State.POWER) onPowerChange(isActive());
        markForUpdate();
    }

    @Override
    protected void updateAppearance() {
        NetworkStatusEntityBlock.updateOnlineState(this, mainNode.isActive());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(NBT_ATTACH_SIDE)) {
            attachmentSide = Direction.from3DDataValue(tag.getInt(NBT_ATTACH_SIDE));
        }
        if (tag.contains(NBT_COLOR)) {
            int color = tag.getInt(NBT_COLOR);
            // A corrupt index used to throw and drop the whole block entity on load (TET-17).
            providerColor = color >= 0 && color < AEColor.values().length ? AEColor.values()[color] : AEColor.TRANSPARENT;
            mainNode.setGridColor(providerColor);
        }
        isColorForced = tag.getBoolean(NBT_COLOR_FORCED);
        mainNode.setIdlePowerUsage(getIdlePowerUsage());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(NBT_ATTACH_SIDE, attachmentSide.get3DDataValue());
        tag.putInt(NBT_COLOR, providerColor.ordinal());
        tag.putBoolean(NBT_COLOR_FORCED, isColorForced);
    }

    public Set<Direction> getGridConnectableSides() {
        return EnumSet.allOf(Direction.class);
    }

    @Override
    public boolean isActive() {
        return mainNode.isActive();
    }

    protected void onPowerChange(boolean isPowered) {
    }

    /** The network's essentia service, or null while this block is in no network. */
    @Nullable
    protected IEssentiaGrid essentiaGrid() {
        IGrid grid = mainNode.getGrid();
        return grid == null ? null : grid.getService(IEssentiaGrid.class);
    }

    /** How much of the aspect the network can hand out now. */
    protected long getAspectAmountInNetwork(Aspect aspect) {
        IEssentiaGrid essentia = essentiaGrid();
        ResourceLocation id = TCReflection.getAspectId(aspect);
        return essentia == null || id == null ? 0 : essentia.getExtractableAmount(id);
    }

    protected long extractEssentiaFromNetwork(Aspect aspect, long amount, boolean simulate) {
        IEssentiaGrid essentia = essentiaGrid();
        ResourceLocation id = TCReflection.getAspectId(aspect);
        return essentia == null || id == null ? 0 : essentia.extractEssentia(id, amount, simulate);
    }

    /** @return the amount NOT accepted, like {@link IEssentiaGrid#injectEssentia}: all of it when there is no network. */
    protected long injectEssentiaToNetwork(Aspect aspect, long amount, boolean simulate) {
        // Returning 0 here meant "everything accepted" and voided essentia when the grid was missing (TEC-12).
        IEssentiaGrid essentia = essentiaGrid();
        ResourceLocation id = TCReflection.getAspectId(aspect);
        return essentia == null || id == null ? amount : essentia.injectEssentia(id, amount, simulate);
    }
}
