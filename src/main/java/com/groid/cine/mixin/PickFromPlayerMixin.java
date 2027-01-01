package com.groid.cine.mixin;

import com.groid.cine.client.Playing;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What a click meets is looked for from the camera; under a film camera a player plays on by, it is looked for again from them. pick, {@code m_109087_}. */
@Mixin(GameRenderer.class)
public abstract class PickFromPlayerMixin {
    @Inject(method = {"m_109087_(F)V", "pick(F)V"}, at = @At("TAIL"), remap = false, require = 1)
    private void cine$pick(float partial, CallbackInfo ci) {
        Playing.pick(partial);
    }
}
