package vnt.addon.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vnt.addon.VntAddonClient;

@Mixin(ScreenEffectRenderer.class)
public class ScreenEffectRendererMixin {
    @Unique
    private static boolean vnt$pushedLowFire = false;

    @Inject(method = "submitFire", at = @At("HEAD"))
    private static void vnt$onSubmitFireHead(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (VntAddonClient.isLowFireActive()) {
            poseStack.pushPose();
            poseStack.translate(0.0f, -0.34f, 0.0f);
            vnt$pushedLowFire = true;
        } else {
            vnt$pushedLowFire = false;
        }
    }

    @Inject(method = "submitFire", at = @At("RETURN"))
    private static void vnt$onSubmitFireReturn(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (vnt$pushedLowFire) {
            poseStack.popPose();
            vnt$pushedLowFire = false;
        }
    }
}
