package com.groid.cine.client;

import com.groid.cine.CinematicEngine;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.List;

/**
 * What is sharp: a lens held open is in focus at one distance, and soft before and behind it. Drawn over the finished world from its depth, before the
 * hand and the screen. If it cannot be (a shader pack keeps its own depth), the picture is sharp all through, as it would be without.
 */
public final class FocusFx {
    @Nullable private static PostChain chain;
    private static Field passes;
    private static boolean broken;
    private static int width, height;
    /** Blocks off, and how soft the rest is (0: nothing is). */
    private static float distance, strength;

    private FocusFx() {}

    /** In focus so many blocks off; {@code soft} 0 is a pinhole, 1 a long lens wide open. Until told again. */
    public static void at(float blocks, float soft) {
        distance = blocks;
        strength = soft;
    }

    static void off() {
        strength = 0;
        if (chain != null) chain.close();
        chain = null;
    }

    /** The world is drawn, and its depth is still there. */
    static void draw(float partial) {
        if (broken || strength <= 0.01F || !CineCamera.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        var main = mc.getMainRenderTarget();
        try {
            if (chain == null) {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), main, CinematicEngine.id("shaders/post/focus.json"));
                width = 0;
            }
            if (width != main.width || height != main.height) chain.resize(width = main.width, height = main.height);
            if (passes == null) passes = ObfuscationReflectionHelper.findField(PostChain.class, "f_110009_");
            @SuppressWarnings("unchecked")
            List<PostPass> all = (List<PostPass>) passes.get(chain);
            for (PostPass p : all) {
                p.getEffect().safeGetUniform("Focus").set(distance);
                p.getEffect().safeGetUniform("Soft").set(strength);
                p.getEffect().safeGetUniform("Far").set(mc.gameRenderer.getDepthFar());
            }
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            chain.process(partial);
        } catch (Exception e) {
            broken = true;
            CinematicEngine.LOG.warn("[cine] no focus for the cutscene, all of it is sharp: {}", e.toString());
        } finally {
            main.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
        }
    }
}
