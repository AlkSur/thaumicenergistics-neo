package thaumicenergistics.common.crafting;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.IVisDiscountGear;
import thaumcraft.api.IWarpingGear;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumicenergistics.common.integration.tc.TCReflection;
import thaumicenergistics.common.parts.VisInterfacePart;
import thaumicenergistics.config.ThEConfig;

/**
 * The vis an arcane assembler holds and what a craft costs it, both in cvis. The gear in its armor slots lowers the
 * cost and may raise the power use (warp).
 */
public final class AssemblerVis {
    public static final Aspect[] PRIMALS = {
            Aspect.AIR, Aspect.FIRE, Aspect.WATER,
            Aspect.EARTH, Aspect.ORDER, Aspect.ENTROPY
    };
    /** Stored cvis per point of vis: what a relay hands out counts this much. */
    public static final int CVIS_PER_VIS = 10;
    /** Share of the recipe's cost paid without any gear; gear lowers it further. */
    private static final float BASE_DISCOUNT = 0.8F;
    private static final float LOWEST_DISCOUNT = 0.1F;
    private static final String NBT_STORED = "StoredVis";

    private AspectList stored = new AspectList();
    private final Map<Aspect, Float> discounts = new HashMap<>();
    private float warpPower = 1.0F;

    public AspectList stored() {
        return stored;
    }

    public float discount(Aspect aspect) {
        return discounts.getOrDefault(aspect, BASE_DISCOUNT);
    }

    /** Factor on the power use: above 1 with warping gear. */
    public float warpPower() {
        return warpPower;
    }

    public void readGear(List<ItemStack> armor) {
        for (Aspect primal : PRIMALS) {
            float discount = BASE_DISCOUNT;
            for (ItemStack piece : armor) {
                if (piece.getItem() instanceof IVisDiscountGear gear) {
                    try {
                        discount -= gear.getVisDiscount(piece, null, primal) / 100.0F;
                    } catch (RuntimeException needsWearer) {
                        // Some gear can only judge a player wearing it: no discount here.
                    }
                }
            }
            discounts.put(primal, Math.max(LOWEST_DISCOUNT, discount));
        }
        warpPower = 1.0F;
        for (ItemStack piece : armor) {
            if (piece.getItem() instanceof IWarpingGear gear) {
                try {
                    warpPower += gear.getWarp(piece, null) * ThEConfig.assemblerWarpPowerFraction();
                } catch (RuntimeException needsWearer) {
                    // As above.
                }
            }
        }
    }

    /** What {@code crafts} crafts of a recipe take of one aspect, discounts included. */
    public int cost(@Nullable AspectList recipe, Aspect aspect, int crafts) {
        if (recipe == null) return 0;
        int base = recipe.getAmount(aspect) * CVIS_PER_VIS * crafts;
        return Math.max(0, Math.round(base * discount(aspect)));
    }

    public boolean covers(@Nullable AspectList recipe, int crafts) {
        if (recipe == null) return true;
        for (Aspect aspect : recipe.aspects()) {
            if (stored.getAmount(aspect) < cost(recipe, aspect, crafts)) return false;
        }
        return true;
    }

    public void pay(@Nullable AspectList recipe, int crafts) {
        if (recipe == null) return;
        for (Aspect aspect : recipe.aspects()) {
            stored.reduce(aspect, Math.min(cost(recipe, aspect, crafts), stored.getAmount(aspect)));
        }
    }

    /**
     * Cache limit for one primal: {@code capacity}, raised to what the running order needs. A modpack recipe
     * costing more than the cache could otherwise never start (TET-14).
     */
    private int limit(Aspect primal, int capacity, @Nullable AspectList running, int crafts) {
        return Math.max(capacity, cost(running, primal, crafts));
    }

    public boolean isFull(int capacity, @Nullable AspectList running, int crafts) {
        for (Aspect primal : PRIMALS) {
            if (stored.getAmount(primal) < limit(primal, capacity, running, crafts)) return false;
        }
        return true;
    }

    /**
     * Draws up to {@code most} cvis of every primal that is short, each from the first source that has some.
     *
     * @return whether anything came in
     */
    public boolean replenish(List<VisInterfacePart> sources, int most, int capacity, @Nullable AspectList running,
            int crafts) {
        boolean gained = false;
        for (Aspect primal : PRIMALS) {
            int missing = limit(primal, capacity, running, crafts) - stored.getAmount(primal);
            if (missing <= 0) continue;
            int wanted = Math.max(1, Math.min(missing, most) / CVIS_PER_VIS);
            var id = TCReflection.getAspectId(primal);
            for (VisInterfacePart source : sources) {
                int got = source.consumeVis(id, wanted);
                if (got > 0) {
                    stored.add(primal, got * CVIS_PER_VIS);
                    gained = true;
                    break;
                }
            }
        }
        return gained;
    }

    /** @param most the highest amount of one primal a save may hold */
    public void load(CompoundTag tag, long most) {
        stored = new AspectList();
        CompoundTag saved = tag.getCompound(NBT_STORED);
        for (Aspect primal : PRIMALS) {
            int amount = (int) Math.max(0, Math.min(most, saved.getInt(primal.getTag())));
            if (amount > 0) stored.add(primal, amount);
        }
    }

    public void save(CompoundTag tag) {
        var saved = new CompoundTag();
        for (Aspect primal : PRIMALS) {
            int amount = stored.getAmount(primal);
            if (amount > 0) saved.putInt(primal.getTag(), amount);
        }
        tag.put(NBT_STORED, saved);
    }
}
