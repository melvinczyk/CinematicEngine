package com.groid.cine.film;

import com.groid.cine.client.Replay;
import com.groid.cine.client.SceneCtx;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** The game's world as a live scene's {@link Director} sees it: every real body of the cast, tick by tick, as it is and as the camera follows it. */
final class LiveWorld implements Stage {
    private static final class Kept {
        Body was, now;
        Steady steady;
        int id, fallen = -1;

        Kept(Body b) {
            was = now = b;
            steady = new Steady(b);
        }
    }

    /** So long after a death there is nobody to see there. */
    static final int LEFT = 20;

    private final SceneCtx c;
    private final Film film;
    private final Function<Film.Role, Entity> who;
    private final Map<String, Kept> cast = new HashMap<>();
    private int tick;

    LiveWorld(SceneCtx c, Film film, Function<Film.Role, Entity> who) {
        this.c = c;
        this.film = film;
        this.who = who;
    }

    /** Everybody has moved. */
    void tick(int t) {
        tick = t;
        for (Film.Role r : film.cast.values()) {
            Kept k = cast.get(r.name);
            Entity e = who.apply(r);
            if (e == null) {
                // one who is gone is filmed where they were, lying there if they died
                if (k != null) {
                    if (k.fallen >= 0) k.fallen++;
                    k.was = k.now;
                    k.steady.tick(k.now);
                }
                continue;
            }
            Body b = body(r, e, e.position(), e instanceof LivingEntity l ? l.yBodyRot : e.getYRot());
            if (k == null) {
                cast.put(r.name, k = new Kept(b));
                k.id = e.getId();
                if (e instanceof LivingEntity l && l.isDeadOrDying()) k.fallen = l.deathTime;
            } else if (e instanceof LivingEntity l && l.isDeadOrDying()) k.fallen++;
            else k.fallen = -1;
            // (a player who has come back is another body)
            k.id = e.getId();
            k.was = k.now;
            k.now = k.fallen >= 0 ? b.fallen(k.fallen) : b;
            k.steady.tick(k.now);
        }
    }

    /** A new shot: the camera begins on them as they are. */
    void cut() { for (Kept k : cast.values()) k.steady.snap(k.was, k.now); }

    private static Body body(Film.Role r, Entity e, Vec3 at, float yaw) {
        double h = r.height > 0 ? r.height : e.getBbHeight();
        return new Body(at, yaw, h, r.eyes > 0 ? r.eyes : e.getEyeHeight() * h / Math.max(0.1, e.getBbHeight()), r.width > 0 ? r.width : e.getBbWidth(), r.head > 0 ? r.head : h / com.groid.cine.sim.Subject.HEADS);
    }

    @Override
    public Vec3 anchor() { return c.anchor; }

    @Override
    public float yaw() { return c.yaw; }

    @Override
    public boolean here(Film.Role r) { return cast.containsKey(r.name); }

    @Override
    public boolean gone(Film.Role r) {
        Kept k = cast.get(r.name);
        return k != null && k.fallen > LEFT;
    }

    @Override
    @Nullable
    public Body real(Film.Role r, float time) {
        Kept k = cast.get(r.name);
        return k == null ? null : Steady.between(k.was, k.now, Mth.clamp(time - tick, 0, 1));
    }

    @Override
    @Nullable
    public Body steady(Film.Role r, float time) {
        Kept k = cast.get(r.name);
        return k == null ? null : Steady.between(k.steady.was, k.steady.now, Mth.clamp(time - tick, 0, 1));
    }

    @Override
    @Nullable
    public Body past(Film.Role r, double at) {
        Kept k = cast.get(r.name);
        Object[] p = k == null ? null : Replay.where(k.id, at);
        if (p == null) return null;
        Body b = new Body((Vec3) p[0], (Float) p[1], k.now.height(), k.now.eyes(), k.now.width(), k.now.head());
        if (k.fallen >= 0) {
            // as tall as they stood, and then as low as they lay
            double whole = k.now.height() / (1 - 0.7 * Math.min(1, k.fallen / 14.0)), up = k.now.eyes() / k.now.height();
            b = new Body(b.feet(), b.yaw(), whole, whole * up, b.width(), b.head());
            if ((Float) p[2] > 0) b = b.fallen((Float) p[2]);
        }
        return b;
    }

    @Override
    public double now() { return Replay.now(); }

    @Override
    public double[] size(Film.Role r) { return new double[]{1.8, 1.62, 0.6}; }

    @Override
    public double reach(Vec3 from, Vec3 to) {
        var level = c.mc().level;
        double far = from.distanceTo(to);
        if (level == null || far < 1e-3) return 1;
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, c.mc().player));
        return hit.getType() == HitResult.Type.MISS ? 1 : hit.getLocation().distanceTo(from) / far;
    }

    @Override
    public boolean roomy(Vec3 eye) {
        var level = c.mc().level;
        return level == null || !level.getBlockCollisions(null, new AABB(eye, eye).inflate(0.25)).iterator().hasNext();
    }
}
