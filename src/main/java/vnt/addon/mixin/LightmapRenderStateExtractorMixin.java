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

    @Inject(method = "extract", at = @At("HEAD"))
    private void vnt$onExtractHead(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        boolean active = VntAddonClient.isFullBrightActive();
        if (active != vnt$prevFullBright) {
            vnt$prevFullBright = active;
            this.needsUpdate = true;
        }
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void vnt$onExtractReturn(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        if (VntAddonClient.isFullBrightActive()) {
            state.brightness = 16.0f;
        }
    }
}
