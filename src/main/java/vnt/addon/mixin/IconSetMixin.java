package vnt.addon.mixin;

import com.mojang.blaze3d.platform.IconSet;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.IoSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vnt.addon.VntAddonClient;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@Mixin(IconSet.class)
public class IconSetMixin {
    private static final String[] VNT_PNG_ICONS = {
            "/assets/vntaddon/icons/icon_16x16.png",
            "/assets/vntaddon/icons/icon_32x32.png",
            "/assets/vntaddon/icons/icon_48x48.png",
            "/assets/vntaddon/icons/icon_128x128.png",
            "/assets/vntaddon/icons/icon_256x256.png"
    };
    private static final String VNT_MAC_ICON = "/assets/vntaddon/icons/vntaddon.icns";

    @Inject(method = "getStandardIcons", at = @At("HEAD"), cancellable = true)
    private void vnt$getStandardIcons(PackResources resources, CallbackInfoReturnable<List<IoSupplier<InputStream>>> cir) {
        List<IoSupplier<InputStream>> list = new ArrayList<>(VNT_PNG_ICONS.length);
        for (String path : VNT_PNG_ICONS) {
            if (VntAddonClient.class.getResource(path) != null) {
                list.add(() -> VntAddonClient.class.getResourceAsStream(path));
            }
        }
        if (!list.isEmpty()) {
            cir.setReturnValue(list);
        }
    }

    @Inject(method = "getMacIcon", at = @At("HEAD"), cancellable = true)
    private void vnt$getMacIcon(PackResources resources, CallbackInfoReturnable<IoSupplier<InputStream>> cir) {
        if (VntAddonClient.class.getResource(VNT_MAC_ICON) != null) {
            cir.setReturnValue(() -> VntAddonClient.class.getResourceAsStream(VNT_MAC_ICON));
        }
    }
}
