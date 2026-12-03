package vnt.addon.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vnt.addon.VntAddonClient;

@Mixin(ClientLevel.class)
public class ClientLevelMixin {
    @Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
    private void vnt$onAddDestroyBlockEffect(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (VntAddonClient.isNoBreakParticlesActive()) {
            ci.cancel();
        }
    }

    @Inject(method = "addBreakingBlockEffect", at = @At("HEAD"), cancellable = true)
    private void vnt$onAddBreakingBlockEffect(BlockPos pos, Direction direction, CallbackInfo ci) {
        if (VntAddonClient.isNoBreakParticlesActive()) {
            ci.cancel();
        }
    }
}
