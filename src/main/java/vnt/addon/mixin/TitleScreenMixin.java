package vnt.addon.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vnt.addon.VntScreen;

@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void vnt$addAddonMenuButton(CallbackInfo ci) {
        this.addRenderableWidget(
                Button.builder(Component.literal("VNT Addon"), btn -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.gui != null) {
                        mc.gui.setScreen(new VntScreen((Screen) (Object) this));
                    }
                }).bounds(this.width - 88, 6, 82, 20).build()
        );
    }
}
