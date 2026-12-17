package thaumicenergistics.common.tiles;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class ThETileBase extends BlockEntity {
    protected boolean isActive;
    public ThETileBase(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    public boolean isActive() { return isActive; }
    public void onBreakBlock() {}

    /**
     * Saves the block later, without the comparator update of {@link #setChanged}: for values that change every few
     * ticks. No block of this mod has a comparator signal.
     */
    protected void markUnsaved() {
        if (level != null) level.blockEntityChanged(worldPosition);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) { super.loadAdditional(tag, reg); isActive = tag.getBoolean("Active"); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) { super.saveAdditional(tag, reg); tag.putBoolean("Active", isActive); }
}
