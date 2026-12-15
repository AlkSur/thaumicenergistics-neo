package thaumicenergistics.common.tiles;

import thaumcraft.api.registry.ThaumcraftParticles;
import thaumicenergistics.ThaumicEnergistics;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.aspects.IAspectSource;
import thaumicenergistics.init.ModBlockEntities;
import thaumicenergistics.init.ModItems;

public class TileInfusionProvider extends TileProviderBase implements IAspectSource {

    public TileInfusionProvider(BlockPos pos, BlockState state) {
        super(ModBlockEntities.INFUSION_PROVIDER.get(), pos, state);
    }

    /** For blocks that also feed an altar from the network (the infusion driver). */
    protected TileInfusionProvider(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos,
            BlockState state) {
        super(type, pos, state);
    }

    @Override
    protected ItemStack getItemFromTile() {
        return new ItemStack(ModItems.INFUSION_PROVIDER_ITEM.get());
    }

    @Override
    protected double getIdlePowerUsage() {
        return 5.0;
    }

    public void serverTick() {
    }

    @Override
    public AspectList getAspects() {
        // 注魔供应器不存储源质；返回空列表避免调用方（TC 管道 suction）NPE
        return new AspectList();
    }

    @Override
    public void setAspects(AspectList aspects) {
    }

    @Override
    public boolean doesContainerAccept(Aspect tag) {
        return false;
    }

    @Override
    public int addToContainer(Aspect tag, int amount) {
        return 0;
    }

    @Override
    public boolean takeFromContainer(Aspect tag, int amount) {
        if (!mainNode.isActive() || amount <= 0) return false;
        // All or nothing: a short network used to keep a partial draw and report failure, voiding it.
        if (extractEssentiaFromNetwork(tag, amount, true) < amount) return false;
        long extracted = extractEssentiaFromNetwork(tag, amount, false);
        if (extracted >= amount) {
            doParticleFX(tag.getColor());
            return true;
        }
        if (extracted > 0) {
            long rejected = injectEssentiaToNetwork(tag, extracted, false);
            if (rejected > 0) {
                ThaumicEnergistics.LOG.warn("Infusion provider at {} could not return {} {} to the network",
                        worldPosition, rejected, tag.getTag());
            }
        }
        return false;
    }

    @Override
    @Deprecated
    public boolean takeFromContainer(AspectList ot) {
        return false;
    }

    @Override
    public boolean doesContainerContainAmount(Aspect tag, int amount) {
        if (!mainNode.isActive()) return false;
        return getAspectAmountInNetwork(tag) >= amount;
    }

    @Override
    @Deprecated
    public boolean doesContainerContain(AspectList ot) {
        return false;
    }

    @Override
    public int containerContains(Aspect tag) {
        if (!mainNode.isActive()) return 0;
        return (int) Math.min(getAspectAmountInNetwork(tag), Integer.MAX_VALUE);
    }

    private void doParticleFX(int aspectColor) {
        if (!(level instanceof ServerLevel serverLevel)) return;

        float red = (aspectColor >> 16 & 0xFF) / 255.0F;
        float green = (aspectColor >> 8 & 0xFF) / 255.0F;
        float blue = (aspectColor & 0xFF) / 255.0F;

        double x = worldPosition.getX() + 0.5;
        double y = worldPosition.getY() + 0.5;
        double z = worldPosition.getZ() + 0.5;

        for (int i = 0; i < 5; i++) {
            serverLevel.sendParticles(
                    ThaumcraftParticles.BLOCK_RUNE.get(),
                    x + level.random.nextFloat() * 0.6 - 0.3,
                    y + level.random.nextFloat() * 0.4 - 0.1,
                    z + level.random.nextFloat() * 0.6 - 0.3,
                    1, 0, 0, 0, 0.05);
        }
    }
}