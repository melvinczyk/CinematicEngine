package com.groid.cine.mixin;

import com.groid.cine.client.Video;
import net.minecraft.client.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While a video is made, the game goes on by one picture's time a frame, however long the frame took (advanceTime, {@code m_92525_}). */
@Mixin(Timer.class)
public abstract class TimerMixin {
    @Inject(method = {"m_92525_(J)I", "advanceTime(J)I"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void cine$byThePicture(long now, CallbackInfoReturnable<Integer> cir) {
        if (!Video.on()) return;
        Timer t = (Timer) (Object) this;
        t.tickDelta = Video.step();
        t.partialTick += t.tickDelta;
        int ticks = (int) (t.partialTick + 1e-4F);
        t.partialTick = Math.max(0, t.partialTick - ticks);
        cir.setReturnValue(ticks);
    }
}
