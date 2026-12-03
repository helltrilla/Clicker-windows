package vnt.addon.mixin;

import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vnt.addon.VntAddonClient;

@Mixin(LightmapRenderStateExtractor.class)
public class LightmapRenderStateExtractorMixin {
    @Shadow
    private boolean needsUpdate;

    @Unique
    private boolean vnt$prevFullBright = false;

    @Unique
    private boolean vnt$prevAntiBlind = false;

    @Inject(method = "extract", at = @At("HEAD"))
    private void vnt$onExtractHead(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        boolean fb = VntAddonClient.isFullBrightActive();
        boolean ab = VntAddonClient.isAntiBlindActive();
        if (fb != vnt$prevFullBright || ab != vnt$prevAntiBlind) {
            vnt$prevFullBright = fb;
            vnt$prevAntiBlind = ab;
            this.needsUpdate = true;
        }
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void vnt$onExtractReturn(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        if (VntAddonClient.isFullBrightActive()) {
            state.brightness = 16.0f;
        }
        if (VntAddonClient.isAntiBlindActive()) {
            state.darknessEffectScale = 0.0f;
        }
    }
}
