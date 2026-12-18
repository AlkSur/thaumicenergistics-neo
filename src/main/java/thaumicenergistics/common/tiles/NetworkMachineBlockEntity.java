package thaumicenergistics.common.tiles;

import appeng.api.networking.GridFlags;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import appeng.api.util.AECableType;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * A block that is one ME network machine: it owns a grid node that takes a channel and connects on every side,
 * creates it when the block loads, removes it with the block or its chunk, and saves it.
 */
public abstract class NetworkMachineBlockEntity extends ThETileBase implements IInWorldGridNodeHost {
    private static final IGridNodeListener<NetworkMachineBlockEntity> NODE_LISTENER = new IGridNodeListener<>() {
        @Override
        public void onSaveChanges(NetworkMachineBlockEntity owner, IGridNode node) {
            owner.setChanged();
        }

        @Override
        public void onStateChanged(NetworkMachineBlockEntity owner, IGridNode node, State state) {
            owner.onNodeStateChanged(state);
        }
    };

    protected final IManagedGridNode mainNode;

    /** @param nodeTag the name the node is saved under */
    protected NetworkMachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, String nodeTag) {
        super(type, pos, state);
        this.mainNode = GridHelper.createManagedNode(this, NODE_LISTENER)
                .setInWorldNode(true)
                .setTagName(nodeTag)
                .setFlags(GridFlags.REQUIRE_CHANNEL)
                .setExposedOnSides(EnumSet.allOf(Direction.class));
    }

    protected NetworkMachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, String nodeTag,
            ItemLike visual) {
        this(type, pos, state, nodeTag);
        this.mainNode.setVisualRepresentation(visual);
    }

    /** Power, channel or boot state of the node changed. */
    protected void onNodeStateChanged(IGridNodeListener.State state) {
        markForUpdate();
    }

    /** Makes the block state show what the machine is doing. Called on the server, also for a block being removed. */
    protected void updateAppearance() { }

    public void markForUpdate() {
        if (level == null) return;
        updateAppearance();
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) {
            mainNode.create(level, getBlockPos());
            updateAppearance();
        }
    }

    /** Also runs when the chunk unloads. The block counts as removed first, so node callbacks leave its state alone. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        mainNode.destroy();
    }

    @Override
    @Nullable
    public IGridNode getGridNode(Direction dir) {
        return mainNode.getNode();
    }

    @Override
    public AECableType getCableConnectionType(Direction dir) {
        return AECableType.SMART;
    }

    public IManagedGridNode getMainNode() {
        return mainNode;
    }

    /** Powered and with a channel. */
    public boolean isNodeActive() {
        return mainNode.isActive();
    }

    /** Powered, with or without a channel. */
    public boolean isNodePowered() {
        return mainNode.isPowered();
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mainNode.loadFromNBT(tag);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        mainNode.saveToNBT(tag);
    }
}
