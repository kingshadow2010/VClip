package dev.vclip.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.vclip.VClip;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After the final blit, before swap. Fabric HUD callbacks still have deferred draw commands. */
@Mixin(Window.class)
abstract class PresentMixin {
    @Inject(method="updateDisplay", at=@At("HEAD"))
    private void vclip$beforeSwap(CallbackInfo ci) {
        VClip.present();
    }
}
