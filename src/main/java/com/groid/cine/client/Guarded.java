package com.groid.cine.client;

import com.groid.cine.CinematicEngine;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * A script as the engine calls it. Whatever fails in it (a boss that is gone, a missing sound, a sum gone wrong) is logged once a place and
 * answered with nothing: that shot leaves the camera with the player, that effect is not drawn, and the rest of the scene goes on. A mistake in a
 * cutscene must never take the game down with it.
 */
final class Guarded implements CineScript {
    private final String key;
    private final CineScript script;
    private final Set<String> said = new HashSet<>();

    Guarded(String key, CineScript script) {
        this.key = key;
        this.script = script;
    }

    private void failed(String what, @Nullable SceneCtx c, Throwable e) {
        if (!said.add(what + e)) return;
        CinematicEngine.LOG.error("[cine] '{}': its {} failed at tick {} (said once; the scene goes on without it)", key, what, c == null ? 0 : c.t(), e);
        CineDebug.note("FAILED " + what + ": " + e);
    }

    private <T> T ask(String what, SceneCtx c, T otherwise, Supplier<T> s) {
        try {
            return s.get();
        } catch (Throwable e) {
            failed(what, c, e);
            return otherwise;
        }
    }

    private void run(String what, @Nullable SceneCtx c, Runnable r) {
        try {
            r.run();
        } catch (Throwable e) {
            failed(what, c, e);
        }
    }

    @Override public @Nullable Shot shot(SceneCtx c) { return whole("shot", c, ask("shot", c, null, () -> script.shot(c))); }

    @Override public @Nullable Shot frameShot(SceneCtx c, float partial) { return whole("frame shot", c, ask("frame shot", c, null, () -> script.frameShot(c, partial))); }

    @Override public @Nullable Shot preview(SceneCtx c, float time) { return whole("preview", c, ask("preview", c, null, () -> script.preview(c, time))); }

    /** A camera at no place at all (a division by nothing) blanks the screen for good: it is no shot. */
    @Nullable
    private Shot whole(String what, SceneCtx c, @Nullable Shot s) {
        if (s == null || sound(s)) return s;
        failed(what, c, new ArithmeticException("a camera that is nowhere"));
        return null;
    }

    static boolean sound(Shot s) {
        Vec3 e = s.eye(), a = s.lookAt();
        return Double.isFinite(e.x + e.y + e.z + a.x + a.y + a.z) && Float.isFinite(s.fov() + s.roll());
    }

    @Override public boolean hideMobs(SceneCtx c) { return ask("hideMobs", c, false, () -> script.hideMobs(c)); }

    @Override public boolean hides(SceneCtx c, Entity e) { return ask("hides", c, false, () -> script.hides(c, e)); }

    @Override public void preload(@Nullable SceneCtx c, CinePreload p) { run("preload", c, () -> script.preload(c, p)); }

    @Override public void tick(SceneCtx c, int t) { run("cue", c, () -> script.tick(c, t)); }

    @Override public void catchUp(SceneCtx c, int from, int to) { run("catching up", c, () -> script.catchUp(c, from, to)); }

    /** Its own stack, at the same place: one that failed half way would leave the world's unbalanced, and the game stops at that. */
    @Override
    public void render(SceneCtx c, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, float partial) {
        PoseStack own = new PoseStack();
        own.last().pose().set(pose.last().pose());
        own.last().normal().set(pose.last().normal());
        run("render", c, () -> script.render(c, own, buffers, cam, partial));
    }

    @Override
    public void hud(SceneCtx c, GuiGraphics g, int w, int h, float partial) {
        g.pose().pushPose();
        var at = g.pose().last();
        run("hud", c, () -> script.hud(c, g, w, h, partial));
        // whatever it pushed and did not pop
        while (g.pose().last() != at && !g.pose().clear()) g.pose().popPose();
        if (!g.pose().clear()) g.pose().popPose();
    }

    @Override
    public void hudOver(SceneCtx c, GuiGraphics g, int w, int h, float partial) {
        g.pose().pushPose();
        var at = g.pose().last();
        run("hud", c, () -> script.hudOver(c, g, w, h, partial));
        while (g.pose().last() != at && !g.pose().clear()) g.pose().popPose();
        if (!g.pose().clear()) g.pose().popPose();
    }

    @Override public float bar(SceneCtx c, int w, int h) { return ask("bar", c, 0.11F, () -> script.bar(c, w, h)); }

    @Override public @Nullable Fog fog(SceneCtx c, float partial) { return ask("fog", c, null, () -> script.fog(c, partial)); }

    @Override public boolean showSelf(SceneCtx c) { return ask("showSelf", c, false, () -> script.showSelf(c)); }

    @Override public boolean hushWorld(SceneCtx c) { return ask("hushWorld", c, false, () -> script.hushWorld(c)); }

    @Override public boolean keepsMusic(SceneCtx c) { return ask("keepsMusic", c, false, () -> script.keepsMusic(c)); }

    @Override public boolean skippable(SceneCtx c) { return ask("skippable", c, true, () -> script.skippable(c)); }

    @Override public boolean playable(SceneCtx c) { return ask("playable", c, false, () -> script.playable(c)); }

    @Override public void signal(SceneCtx c, String what, String who, @Nullable net.minecraft.network.chat.Component words) { run("signal", c, () -> script.signal(c, what, who, words)); }

    @Override public boolean untouched(SceneCtx c) { return ask("untouched", c, false, () -> script.untouched(c)); }

    @Override public @Nullable String shotName(SceneCtx c) { return ask("shotName", c, null, () -> script.shotName(c)); }

    @Override public void end(SceneCtx c) { run("end", c, () -> script.end(c)); }
}
