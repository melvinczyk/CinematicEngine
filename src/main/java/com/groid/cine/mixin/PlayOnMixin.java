package com.groid.cine.mixin;

import com.groid.cine.client.Playing;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game moves the player, and tells the server where they are, only while the view is through their eyes. In a live scene they play on under, it is not,
 * and they are still moved. isControlledCamera, {@code m_108636_}.
 */
@Mixin(LocalPlayer.class)
public abstract class PlayOnMixin {
    @Inject(method = {"m_108636_()Z", "isControlledCamera()Z"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void cine$playOn(CallbackInfoReturnable<Boolean> cir) {
        if (Playing.on()) cir.setReturnValue(true);
    }
}
