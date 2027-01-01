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
 * A scene's grade: how much colour, contrast and light the finished picture has, how warm it is, the haze in its blacks, the light that spills from what is
 * bright, the grain. Laid over the world once it is drawn (a shader pack's picture too), under the bars and the words.
 */
public final class GradeFx {
    private static final String[] NAMES = {"Saturation", "Contrast", "Exposure", "Warmth", "Lift", "Glow", "Grain"};
    private static final float[] PLAIN = {1, 1, 1, 0, 0, 0, 0};
    @Nullable private static PostChain chain;
    private static Field passes;
    private static boolean broken;
    private static int width, height;
    @Nullable private static float[] now;

    private GradeFx() {}

    /** The picture's grade from this frame on: saturation, contrast, exposure (1 is plain), warmth, lift, glow, grain (0 is none); null for none. */
    public static void set(@Nullable float[] grade) { now = grade == null || java.util.Arrays.equals(grade, PLAIN) ? null : grade.clone(); }

    static void off() {
        now = null;
        // (kept, its shaders built, and next to none of the card's memory held)
        if (chain != null && width > 1) chain.resize(width = 1, height = 1);
    }

    /** As the game loads its resources: building the shaders takes a quarter of a second, and the first picture of a scene is no time for it. */
    static void load() {
        if (chain != null) chain.close();
        chain = null;
        broken = false;
        try {
            long from = System.nanoTime();
            build(Minecraft.getInstance());
            chain.resize(width = 1, height = 1);
            CinematicEngine.LOG.info("[cine] the grade is ready ({} ms)", (System.nanoTime() - from) / 1_000_000);
        } catch (Exception e) {
            broken = true;
            CinematicEngine.LOG.warn("[cine] no grade for the cutscenes: {}", e.toString());
        } finally {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }
    }

    private static void build(Minecraft mc) throws java.io.IOException {
        chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), mc.getMainRenderTarget(), CinematicEngine.id("shaders/post/grade.json"));
        width = 0;
        for (String small : new String[]{"glow_a", "glow_b"}) chain.getTempTarget(small).setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
    }

    static void draw(float partial) {
        if (broken || now == null || !CineCamera.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        var main = mc.getMainRenderTarget();
        try {
            if (chain == null) build(mc);
            if (width != main.width || height != main.height) chain.resize(width = main.width, height = main.height);
            if (passes == null) passes = ObfuscationReflectionHelper.findField(PostChain.class, "f_110009_");
            @SuppressWarnings("unchecked")
            List<PostPass> all = (List<PostPass>) passes.get(chain);
            for (PostPass p : all) {
                for (int i = 0; i < NAMES.length; i++) p.getEffect().safeGetUniform(NAMES[i]).set(now[i]);
                p.getEffect().safeGetUniform("Seed").set(GameClock.time() % 997 + partial);
            }
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            chain.process(partial);
        } catch (Exception e) {
            broken = true;
            CinematicEngine.LOG.warn("[cine] no grade for the cutscene: {}", e.toString());
        } finally {
            main.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
        }
    }
}
