package thaumicenergistics.mixins.tc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import thaumcraft.client.gui.ThaumonomiconData;
import thaumcraft.client.gui.ThaumonomiconScreen;
import thaumicenergistics.common.guide.ThEGuidePages;

/**
 * A Thaumic Energistics research shows a link to its AE2 guide page under the left page (the back link sits under
 * the right one). Idea from Thaumic Energistics CE (MIT).
 */
@OnlyIn(Dist.CLIENT)
@Mixin(ThaumonomiconScreen.class)
public abstract class MixinThaumonomiconGuideLink {
    @Unique private static final int thE$LINK_X = 58;      // DETAIL_LEFT_X
    @Unique private static final int thE$LINK_W = 168;     // DETAIL_PAGE_W
    @Unique private static final int thE$LINK_Y = 318 + 22; // DETAIL_FOOTER_Y + 22, the back link's row

    @Shadow private ThaumonomiconData.Entry selectedEntry;

    @Shadow private float currentScale() { throw new AssertionError(); }
    @Shadow private int currentWidth() { throw new AssertionError(); }
    @Shadow private int currentHeight() { throw new AssertionError(); }
    @Shadow private int left(float scale, int contentWidth) { throw new AssertionError(); }
    @Shadow private int top(float scale, int contentHeight) { throw new AssertionError(); }

    /** The page the link shown this frame opens; null when no link is shown (map view, other mods' research). */
    @Unique private ResourceLocation thE$linkedPage;
    @Unique private int thE$linkLeft;
    @Unique private int thE$linkRight;

    @Inject(method = "render", at = @At("HEAD"))
    private void thE$clearGuideLink(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        this.thE$linkedPage = null;
    }

    /** The left page is drawn once a frame, inside the book's transform; only in the page view. */
    @Inject(method = "drawResearchDetailPage", at = @At("HEAD"))
    private void thE$drawGuideLink(GuiGraphics graphics, int pageIndex, boolean rightSide, CallbackInfo ci) {
        if (rightSide || this.selectedEntry == null) {
            return;
        }
        ResourceLocation page = ThEGuidePages.pageFor(this.selectedEntry.key());
        if (page == null) {
            return;
        }
        var font = Minecraft.getInstance().font;
        String text = Component.translatable("thaumicenergistics.guide.open_in_book").getString();
        int width = font.width(text);
        int x = thE$LINK_X + Math.max(0, (thE$LINK_W - width) / 2);
        graphics.drawString(font, text, x, thE$LINK_Y, 0x2E5A88, false);
        graphics.fill(x, thE$LINK_Y + 9, x + width, thE$LINK_Y + 10, 0x802E5A88);
        this.thE$linkedPage = page;
        this.thE$linkLeft = x;
        this.thE$linkRight = x + width;
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void thE$openGuideLink(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        ResourceLocation page = this.thE$linkedPage;
        if (page == null || button != 0) {
            return;
        }
        float scale = currentScale();
        double localX = (mouseX - left(scale, currentWidth())) / scale;
        double localY = (mouseY - top(scale, currentHeight())) / scale;
        if (localX >= this.thE$linkLeft - 2 && localX <= this.thE$linkRight + 2
                && localY >= thE$LINK_Y - 2 && localY <= thE$LINK_Y + 11) {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                guideme.GuidesCommon.openGuide(player, ThEGuidePages.AE2_GUIDE, guideme.PageAnchor.page(page));
                cir.setReturnValue(true);
            }
        }
    }
}
