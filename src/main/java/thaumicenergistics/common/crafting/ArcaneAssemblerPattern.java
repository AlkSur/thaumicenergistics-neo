package thaumicenergistics.common.crafting;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.aspects.IEssentiaContainerItem;
import thaumicenergistics.ThaumicEnergistics;
import thaumicenergistics.common.integration.tc.ArcaneCraftingPattern;

public final class ArcaneAssemblerPattern implements IPatternDetails {
    private static final ResourceLocation PRIMORDIAL_PEARL_ID =
            ResourceLocation.fromNamespaceAndPath("thaumcraft", "primordial_pearl");
    private final AEItemKey definition;
    private final AspectList aspects;
    private final ItemStack resultStack;
    private final List<GenericStack> outputs;
    private final IInput[] inputs;
    private final String research;
    /** 3×3 配方网格（知识核心存储的 9 格材料，GUI 配方预览用）。 */
    private final ItemStack[] grid;

    private ArcaneAssemblerPattern(AEItemKey definition, AspectList aspects, ItemStack resultStack,
                                   String research, ItemStack[] grid,
                                   List<GenericStack[]> inputAlternatives) {
        this.definition = definition;
        this.aspects = aspects;
        this.resultStack = resultStack;
        this.outputs = List.of(new GenericStack(AEItemKey.of(resultStack), resultStack.getCount()));
        this.research = research;
        this.grid = grid;
        this.inputs = new IInput[inputAlternatives.size()];
        for (int i = 0; i < inputAlternatives.size(); i++) {
            // 通配变体组（tag 展开结果）；单元素即精确匹配
            GenericStack[] alts = inputAlternatives.get(i);
            this.inputs[i] = new IInput() {
                @Override
                public GenericStack[] getPossibleInputs() {
                    return alts;
                }

                @Override
                public long getMultiplier() {
                    return 1;
                }

                @Override
                public boolean isValid(AEKey input, Level level) {
                    if (!(input instanceof AEItemKey itemKey)) return false;
                    for (GenericStack alt : alts) {
                        if (alt.what() instanceof AEItemKey altKey && altKey.equals(itemKey)) {
                            return true;
                        }
                    }
                    return false;
                }

                @Nullable
                @Override
                public AEKey getRemainingKey(AEKey what) {
                    // 元始珍珠作为"催化"原料：声明合成后它会返回网络（AE2 原生容器机制）。
                    // 规划端据此按"每次 1 单"顺序模拟、执行端把珍珠计入 CPU waitingFor，
                    // 机器合成完成把珍珠退回网络后 CPU 自动捕获续下一单——1 颗珍珠可连续多单。
                    if (what instanceof AEItemKey itemKey
                            && itemKey.getItem() == BuiltInRegistries.ITEM.get(PRIMORDIAL_PEARL_ID)) {
                        return what;
                    }
                    return null;
                }
            };
        }
    }

    @Override
    public AEItemKey getDefinition() { return definition; }

    @Override
    public IInput[] getInputs() { return inputs; }

    @Override
    public List<GenericStack> getOutputs() {
        return outputs;
    }

    @Override
    public boolean supportsPushInputsToExternalInventory() {
        return false;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ArcaneAssemblerPattern other)) return false;
        return definition != null && definition.equals(other.definition);
    }

    @Override
    public int hashCode() {
        return definition != null ? definition.hashCode() : 0;
    }

    public AspectList getAspects() { return aspects; }
    public ItemStack getResultStack() { return resultStack; }
    /** 3×3 配方网格（可能为 null/短数组，GUI 预览用）。 */
    @Nullable
    public ItemStack[] getGrid() { return grid; }
    /** 对应 TC 奥术配方的研究键；无研究要求/老数据时可能为 null。 */
    @Nullable
    public String getResearch() { return research; }

    /** The AE2 pattern of a recipe stored in a knowledge core, or null when it has no output. */
    @Nullable
    public static ArcaneAssemblerPattern of(ArcaneCraftingPattern acp) {
        ItemStack result = acp.getResult();
        if (result == null || result.isEmpty()) return null;

        AspectList aspects = acp.getAspects();
        ItemStack[] ingredients = acp.getIngredients();

        List<GenericStack[]> alternatives = new ArrayList<>();
        if (ingredients != null) {
            for (ItemStack ing : ingredients) {
                if (ing == null || ing.isEmpty()) continue;
                AEItemKey key = AEItemKey.of(ing);
                if (key != null) {
                    alternatives.add(expandTagAlternates(ing));
                }
            }
        }

        return new ArcaneAssemblerPattern(ArcanePatternDecoder.definition(acp), aspects, result,
                acp.getResearch(), acp.getIngredients(), alternatives);
    }

    /**
     * Keep the encoded stack as the primary input shown by the crafting planner.
     * Explicit component patches are part of its identity and must never be
     * replaced with bare items from a tag. Component-free tag recipes can still
     * substitute other valid variants, after the originally selected item.
     */
    private static GenericStack[] expandTagAlternates(ItemStack ing) {
        GenericStack encoded = new GenericStack(AEItemKey.of(ing), ing.getCount());
        if (!ing.getComponentsPatch().isEmpty()) {
            return new GenericStack[]{encoded};
        }
        for (TagKey<Item> tag : ing.getItemHolder().tags().toList()) {
            if (!tag.location().getNamespace().equals(ThaumicEnergistics.MODID)) continue;
            var named = BuiltInRegistries.ITEM.getTag(tag);
            if (named.isEmpty()) continue;
            List<GenericStack> alts = new ArrayList<>();
            alts.add(encoded);
            for (Holder<Item> holder : named.get()) {
                ItemStack candidate = holder.value().getDefaultInstance();
                // The generic wisp essence has no aspect without its component.
                // Tag membership alone does not make it a usable alternative.
                if (tag.location().getPath().equals("wisp_essences")
                        && !hasWispAspect(candidate)) continue;
                AEItemKey key = AEItemKey.of(candidate);
                if (key != null && alts.stream().noneMatch(alt -> alt.what().equals(key))) {
                    alts.add(new GenericStack(key, ing.getCount()));
                }
            }
            if (alts.size() > 1) return alts.toArray(new GenericStack[0]);
        }
        return new GenericStack[]{encoded};
    }

    private static boolean hasWispAspect(ItemStack stack) {
        if (!(stack.getItem() instanceof IEssentiaContainerItem container)) {
            return false;
        }
        AspectList contents = container.getAspects(stack);
        return contents != null && !contents.isEmpty();
    }

    /** 在接收任务前校验 CPU 的真实材料；失败时保持所有输入不变。 */
    @Nullable
    public ItemStack[] materializeInputs(KeyCounter[] holders, Level level) {
        if (grid == null || holders.length != inputs.length) return null;
        ItemStack[] actual = new ItemStack[9];
        Arrays.fill(actual, ItemStack.EMPTY);
        int inputIndex = 0;
        for (int slot = 0; slot < grid.length && slot < actual.length; slot++) {
            if (grid[slot] == null || grid[slot].isEmpty()) continue;
            if (inputIndex >= inputs.length) return null;
            IInput input = inputs[inputIndex];
            ItemStack selected = ItemStack.EMPTY;
            for (var entry : holders[inputIndex]) {
                if (entry.getLongValue() <= 0) continue;
                if (!selected.isEmpty() || !(entry.getKey() instanceof AEItemKey key)
                        || !input.isValid(key, level) || entry.getLongValue() != grid[slot].getCount()) {
                    return null;
                }
                selected = key.toStack(grid[slot].getCount());
            }
            if (selected.isEmpty()) return null;
            actual[slot] = selected;
            inputIndex++;
        }
        return inputIndex == inputs.length ? actual : null;
    }
}
