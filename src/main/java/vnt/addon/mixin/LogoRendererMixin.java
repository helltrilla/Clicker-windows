package vnt.addon.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LogoRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vnt.addon.VntUiTheme;

@Mixin(LogoRenderer.class)
public class LogoRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IFI)V", at = @At("HEAD"), cancellable = true)
    private void vnt$renderHeroLogo(GuiGraphicsExtractor gfx, int screenWidth, float alpha, int heightOffset, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.font != null) {
            VntUiTheme.renderTitleHero(gfx, mc.font, screenWidth, alpha, heightOffset, "26.2");
            ci.cancel();
        }
    }
}
