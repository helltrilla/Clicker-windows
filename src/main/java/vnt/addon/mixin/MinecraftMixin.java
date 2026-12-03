package vnt.addon.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vnt.addon.VntAddonClient;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void vnt$onRenderFrameHead(boolean renderLevel, CallbackInfo ci) {
        VntAddonClient.inRenderFrame = false;
        VntAddonClient.onFrame((Minecraft) (Object) this);
        VntAddonClient.inRenderFrame = renderLevel;
    }

    @Inject(method = "renderFrame", at = @At("RETURN"))
    private void vnt$onRenderFrameReturn(boolean renderLevel, CallbackInfo ci) {
        VntAddonClient.inRenderFrame = false;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void vnt$onTickHead(CallbackInfo ci) {
        VntAddonClient.inClientTick = true;
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void vnt$onTickReturn(CallbackInfo ci) {
        VntAddonClient.inClientTick = false;
    }

    @Inject(method = "createTitle", at = @At("RETURN"), cancellable = true)
    private void vnt$customWindowTitle(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue("VNT Addon — " + cir.getReturnValue());
    }
}
