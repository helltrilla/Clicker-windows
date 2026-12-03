package vnt.addon.mixin;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vnt.addon.VntPlayerTags;

@Mixin(PlayerTabOverlay.class)
public class PlayerTabOverlayMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void vnt$decorateTabName(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        if (info == null || info.getProfile() == null || cir.getReturnValue() == null) return;
        String rawName = info.getProfile().name();
        cir.setReturnValue(VntPlayerTags.decorateForTab(rawName, cir.getReturnValue()));
    }
}
