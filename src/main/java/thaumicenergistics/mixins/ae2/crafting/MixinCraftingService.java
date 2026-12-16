package thaumicenergistics.mixins.ae2.crafting;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.CraftingSubmitErrorCode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.security.IActionSource;
import appeng.crafting.execution.CraftingSubmitResult;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import thaumcraft.api.research.ResearchApi;
import thaumicenergistics.common.integration.tc.PatternResearchHelper;
import thaumicenergistics.common.network.ResearchGateErrorPacket;

/**
 * 使用端研究限制：玩家从 AE 终端发起合成请求时（submitJob），
 * 若请求涉及尚未解锁对应 TC 研究的样板（奥术/蒸馏），则拒绝该请求。
 *
 * 机器自动合成（IActionSource 无玩家）不拦截。
 */
@Mixin(targets = "appeng.me.service.CraftingService", remap = false)
public abstract class MixinCraftingService {

    @Inject(method = "submitJob", at = @At("HEAD"), cancellable = true, remap = false)
    private void thaumicenergistics$checkResearchBeforeSubmit(
            ICraftingPlan job,
            ICraftingRequester requestingMachine,
            ICraftingCPU target,
            boolean prioritizePower,
            IActionSource src,
            CallbackInfoReturnable<ICraftingSubmitResult> cir) {
        // 仅玩家发起的请求需要研究校验；机器自动合成放行。
        // AE2 permits a player source to carry its terminal as machine too.
        // The presence of a machine proxy must not bypass the player's research check.
        if (src == null || src.player().isEmpty()) {
            return;
        }
        Player player = src.player().get();
        if (player == null) {
            return;
        }

        java.util.Collection<IPatternDetails> patterns = new java.util.ArrayList<>(job.patternTimes().keySet());
        // A Neo ECOAE big order arrives as an empty carrier; check the patterns of everything it will craft (TEN-02).
        if (patterns.isEmpty() && net.neoforged.fml.ModList.get().isLoaded("neoecoae")) {
            try {
                var service = (appeng.api.networking.crafting.ICraftingService) (Object) this;
                for (var key : thaumicenergistics.common.integration.neoecoae.ThENeoEcoOrders.bigOrderKeys(job)) {
                    patterns.addAll(service.getCraftingFor(key));
                }
            } catch (LinkageError incompatible) {
                // An ECO version without the big-order API: nothing more to check.
            }
        }
        for (IPatternDetails pattern : patterns) {
            String research = PatternResearchHelper.getResearch(pattern);
            if (research == null || research.isEmpty()) {
                // An infusion laid out by a processing pattern needs a recipe the player knows (infusion driver).
                research = PatternResearchHelper.missingInfusionResearch(pattern, player);
            }
            if (research == null || research.isEmpty()) {
                continue; // 无研究要求
            }
            if (!ResearchApi.isComplete(player, research)) {
                // 通过自定义网络包发送研究键到客户端（AE2 errorDetail 不跨网络传输）
                if (player instanceof ServerPlayer serverPlayer) {
                    PacketDistributor.sendToPlayer(
                            serverPlayer,
                            new ResearchGateErrorPacket(research));
                }
                // 拒绝提交（CPU_BUSY 触发 AE2 错误屏；具体提示由客户端网络包渲染）
                cir.setReturnValue(CraftingSubmitResult.simpleError(CraftingSubmitErrorCode.CPU_BUSY));
                return;
            }
        }
    }
}
