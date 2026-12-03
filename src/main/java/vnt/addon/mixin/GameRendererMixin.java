package vnt.addon.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vnt.addon.VntAddonClient;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void vnt$onBobHurt(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
        if (VntAddonClient.isNoHurtCamActive()) {
            ci.cancel();
        }
    }
}
