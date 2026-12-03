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
    private void vnt$onRenderFrame(boolean renderLevel, CallbackInfo ci) {
        VntAddonClient.onFrame((Minecraft) (Object) this);
    }

    @Inject(method = "createTitle", at = @At("RETURN"), cancellable = true)
    private void vnt$customWindowTitle(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue("VNT Addon — " + cir.getReturnValue());
    }
}
