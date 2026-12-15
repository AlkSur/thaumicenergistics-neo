package thaumicenergistics.mixins.compat.eae;

import appeng.api.stacks.AEKeyType;
import appeng.api.storage.MEStorage;
import appeng.parts.AEBasePart;
import appeng.parts.automation.UpgradeablePart;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import thaumcraft.api.aspects.IAspectContainer;
import thaumicenergistics.common.essentia.capability.EssentiaContainerStorage;
import thaumicenergistics.common.integration.appeng.AEssentiaKeyType;
import thaumicenergistics.common.integration.tc.EssentiaEndpoints;
import thaumicenergistics.init.ModItems;

/**
 * ExtendedAE's precise, tag and mod storage buses (S3) do not extend AE2's StorageBusPart, so TE's storage bus
 * hook never sees them. With the essentia card installed, a Thaumcraft essentia container they face becomes the
 * bus's external storage for essentia, next to the item and fluid strategies. The bus then applies its own
 * filter, access mode, extract filtering and void card to it, and only looks here when the neighbour is not an
 * ME storage itself. Names no ExtendedAE class at compile time.
 */
@Pseudo
@Mixin(targets = "com.glodblock.github.extendedae.common.parts.base.PartSpecialStorageBus", remap = false)
public abstract class MixinSpecialStorageBusEssentia {

    @Inject(method = "findExternalStorages", at = @At("TAIL"))
    private void thE$essentiaContainer(Map<AEKeyType, MEStorage> storages, CallbackInfo ci) {
        if (storages.containsKey(AEssentiaKeyType.INSTANCE)
                || !((UpgradeablePart) (Object) this).getUpgrades().isInstalled(ModItems.ESSENTIA_UPGRADE_CARD.get())) {
            return;
        }
        var self = (AEBasePart) (Object) this;
        Direction side = self.getSide();
        BlockEntity target = thE$adjacent();
        if (side == null || target == null
                || !(target instanceof IAspectContainer) && EssentiaEndpoints.transport(target, side.getOpposite()) == null) {
            return;
        }
        storages.put(AEssentiaKeyType.INSTANCE, new EssentiaContainerStorage(this::thE$adjacent,
                self.getPartItem().asItem().getDescription(), () -> side.getOpposite()));
    }

    /** The block the bus faces, read live: the container may be replaced or removed. */
    @Unique
    @Nullable
    private BlockEntity thE$adjacent() {
        var self = (AEBasePart) (Object) this;
        var side = self.getSide();
        var level = self.getLevel();
        if (side == null || level == null) return null;
        var pos = self.getBlockEntity().getBlockPos().relative(side);
        return level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
    }
}
