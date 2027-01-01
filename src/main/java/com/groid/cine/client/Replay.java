package com.groid.cine.client;

import com.groid.cine.CinematicEngine;
import com.groid.cine.fx.Actor;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The last few seconds of everybody near, kept so that a live scene can show them again, slowly: where each stood, which way they looked, their step, their
 * swing, the blow that landed. They are drawn by their own renderers, in their own skins; a model that animates itself (GeckoLib) is where it was, and
 * plays on at its own pace.
 */
public final class Replay {
    /** Ticks kept, how near one has to be, and the most of them. */
    private static final int KEPT = 130, MOST = 64;
    private static final double NEAR = 48;

    /** A body at a tick. */
    private record Snap(Vec3 at, float body, float head, float pitch, float step, float stride, float swing, int hurt, int death, int age, float height) {
        static Snap of(LivingEntity e) {
            return new Snap(e.position(), e.yBodyRot, e.yHeadRot, e.getXRot(), e.walkAnimation.position(), e.walkAnimation.speed(), e.attackAnim, e.hurtTime, e.deathTime, e.tickCount, e.getBbHeight());
        }
    }

    private static final class Track {
        final LivingEntity who;
        final Snap[] ring = new Snap[KEPT];
        long last, first;

        Track(LivingEntity who, long now) {
            this.who = who;
            first = now;
        }

        @Nullable
        Snap at(long tick) {
            return tick < first || tick > last || tick <= last - KEPT ? null : ring[(int) (tick % KEPT)];
        }
    }

    private static final Map<Integer, Track> TRACKS = new HashMap<>();
    private static long now;
    @Nullable private static Object level;

    private Replay() {}

    /** The count of ticks the past is asked for by. */
    public static long now() { return now; }

    /** Once a client tick, when everybody has moved. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            TRACKS.clear();
            level = mc.level;
        }
        if (mc.level == null || mc.player == null) return;
        now++;
        int n = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity l) || n >= MOST && e != mc.player || l.distanceToSqr(mc.player) > NEAR * NEAR) continue;
            n++;
            Track t = TRACKS.get(l.getId());
            // (one who comes back from the dead has their number, and is another body)
            if (t == null || t.who != l || t.last != now - 1) TRACKS.put(l.getId(), t = new Track(l, now));
            t.ring[(int) (now % KEPT)] = Snap.of(l);
            t.last = now;
        }
        for (Iterator<Track> i = TRACKS.values().iterator(); i.hasNext(); ) if (i.next().last < now - KEPT) i.remove();
    }

    /** Where somebody was, between ticks included: feet, and the way their body faced; null when it is not known. */
    @Nullable
    public static Object[] where(int id, double tick) {
        Track t = TRACKS.get(id);
        if (t == null) return null;
        long a = Mth.lfloor(Mth.clamp(tick, t.first, t.last));
        Snap x = t.at(a), y = t.at(Math.min(t.last, a + 1));
        if (x == null) return null;
        if (y == null) y = x;
        float k = (float) Mth.clamp(tick - a, 0, 1);
        return new Object[]{x.at.lerp(y.at, k), Mth.rotLerp(k, x.body, y.body), Mth.lerp(k, x.death, y.death)};
    }

    /** It is drawn from what is kept, and not where it is now. */
    public static boolean has(Entity e, double tick) {
        Track t = TRACKS.get(e.getId());
        return t != null && t.who == e && t.at(Mth.lfloor(tick)) != null;
    }

    private static boolean said;

    /** Everybody as they were at {@code tick}. */
    public static void draw(double tick, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam) {
        long a = Mth.lfloor(tick);
        float k = (float) (tick - a);
        for (Track t : TRACKS.values()) {
            Snap x = t.at(a), y = t.at(a + 1);
            if (x == null) continue;
            if (y == null) y = x;
            LivingEntity e = t.who;
            Vec3 at = x.at.lerp(y.at, k);
            if (e.isInvisible() || e.isSpectator() || !CineFx.seen(at.add(0, x.height / 2, 0), x.height + 2)) continue;
            Live live = new Live(e);
            try {
                Snap u = x, v = y;
                float swing = y.swing < x.swing ? k < 0.5F ? x.swing : 0 : Mth.lerp(k, x.swing, y.swing);
                Actor.draw(e, at, Mth.rotLerp(k, x.body, y.body), 1, x.age + k, Actor.light(at), 0, pose, buffers, cam, z -> {
                    Actor.walk(e, Mth.lerp(k, u.step, v.step), Mth.lerp(k, u.stride, v.stride), k);
                    Actor.look(e, Mth.wrapDegrees(Mth.rotLerp(k, u.head, v.head) - e.yBodyRot), Mth.lerp(k, u.pitch, v.pitch));
                    e.attackAnim = e.oAttackAnim = swing;
                    e.hurtTime = u.hurt;
                    e.deathTime = u.death;
                });
            } catch (RuntimeException bad) {
                if (!said) CinematicEngine.LOG.warn("[cine] {} could not be drawn as it was", e, bad);
                said = true;
            } finally {
                live.back(e);
            }
        }
    }

    /** All of a body that drawing it as it was has to borrow, put back after: it is a real one, and goes on. */
    private static final class Live {
        private final double x, y, z, xo, yo, zo, xOld, yOld, zOld;
        private final float yRot, yRotO, xRot, xRotO, body, bodyO, head, headO, attack, attackO, position, speed, speedO;
        private final int age, hurt, death, swingTime;
        private final boolean swinging;

        Live(LivingEntity e) {
            x = e.getX();
            y = e.getY();
            z = e.getZ();
            xo = e.xo;
            yo = e.yo;
            zo = e.zo;
            xOld = e.xOld;
            yOld = e.yOld;
            zOld = e.zOld;
            yRot = e.getYRot();
            yRotO = e.yRotO;
            xRot = e.getXRot();
            xRotO = e.xRotO;
            body = e.yBodyRot;
            bodyO = e.yBodyRotO;
            head = e.yHeadRot;
            headO = e.yHeadRotO;
            attack = e.attackAnim;
            attackO = e.oAttackAnim;
            position = e.walkAnimation.position();
            speed = e.walkAnimation.speed();
            speedO = e.walkAnimation.speed(0);
            age = e.tickCount;
            hurt = e.hurtTime;
            death = e.deathTime;
            swingTime = e.swingTime;
            swinging = e.swinging;
        }

        void back(LivingEntity e) {
            e.setPos(x, y, z);
            e.xo = xo;
            e.yo = yo;
            e.zo = zo;
            e.xOld = xOld;
            e.yOld = yOld;
            e.zOld = zOld;
            e.setYRot(yRot);
            e.yRotO = yRotO;
            e.setXRot(xRot);
            e.xRotO = xRotO;
            e.yBodyRot = body;
            e.yBodyRotO = bodyO;
            e.yHeadRot = head;
            e.yHeadRotO = headO;
            e.attackAnim = attack;
            e.oAttackAnim = attackO;
            // update() moves the step on by the speed and keeps the speed before: put so that it ends on what each was
            var w = e.walkAnimation;
            w.setSpeed(position - speed - w.position());
            w.update(0, 0);
            w.setSpeed(speedO);
            w.update(speed, 1);
            e.tickCount = age;
            e.hurtTime = hurt;
            e.deathTime = death;
            e.swingTime = swingTime;
            e.swinging = swinging;
        }
    }
}
