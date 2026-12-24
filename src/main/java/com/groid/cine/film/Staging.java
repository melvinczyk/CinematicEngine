package com.groid.cine.film;

import com.groid.cine.client.Cam;
import com.groid.cine.client.CamPath;
import com.groid.cine.client.Frame;
import com.groid.cine.client.Shot;
import com.groid.cine.perform.Ease;
import com.groid.cine.perform.Gaze;
import com.groid.cine.sim.Take;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A film on a stage: where its actors are and which way they look at any time, and where that puts the camera. The game and the checker both ask
 * this, so what was checked is what is seen. Actors are sums of the time alone; real bodies are wherever the stage says they are.
 */
final class Staging {
    private record Step(float from, float to, Vec3 a, Vec3 b) {}

    private record Turn(float from, float to, float a, float b) {}

    /** One actor's movements through the film. */
    private static final class Track {
        Vec3 start = Vec3.ZERO;
        float yaw;
        double height, eyes, width, head;
        final List<Step> steps = new ArrayList<>();
        final List<Turn> turns = new ArrayList<>();
        final List<Gaze.Look> looks = new ArrayList<>();
        long seed;
    }

    /** How far an actor walks in a tick when no time is given: a mob's stroll. */
    private static final double PACE = 0.12;

    final Film film;
    final Stage stage;
    private final Vec3 front, right;
    private final Map<String, Track> tracks = new HashMap<>();
    /** Which way a real body faced as a shot began: the camera keeps the side it chose if they turn. */
    private final Map<String, Float> faced = new HashMap<>();
    private final Map<Film.Cut, CamPath> paths = new HashMap<>();

    Staging(Film film, Stage stage) {
        this.film = film;
        this.stage = stage;
        front = Vec3.directionFromRotation(0, stage.yaw());
        right = new Vec3(-front.z, 0, front.x);
        for (Film.Role r : film.cast.values()) if (r.kind == Film.Kind.ACTOR) {
            Track k = new Track();
            tracks.put(r.name, k);
            Stage.Body b = sized(r, Vec3.ZERO, 0);
            k.height = b.height();
            k.eyes = b.eyes();
            k.width = b.width();
            k.head = b.head();
            k.seed = r.name.hashCode();
        }
        // twice: one may be placed by another further down the list
        for (int i = 0; i < 2; i++) for (Film.Role r : film.cast.values()) {
            Track k = tracks.get(r.name);
            if (k == null) continue;
            Vec3 at = place(r.at, 0, "feet");
            k.start = r.ground ? stage.ground(at) : at;
            k.yaw = r.facing == null ? stage.yaw() + (float) r.face : toward(k.start, place(r.facing, 0, "eyes"), stage.yaw());
        }
        for (Film.Cue c : film.cues) if (c.act == Film.Act.WALK || c.act == Film.Act.TURN) move(c);
        // a head turns to whoever is speaking, until it is told where to look
        for (Map.Entry<String, Track> e : tracks.entrySet()) {
            boolean told = false;
            for (Film.Cue c : film.cues) {
                if (c.act == Film.Act.LOOK && c.who.equals(e.getKey())) {
                    told = true;
                    Place at = c.where;
                    e.getValue().looks.add(at == null ? new Gaze.Look(c.at, null) : new Gaze.Look(c.at, t -> place(at, t, "eyes")));
                } else if (c.act == Film.Act.SAY && !told && !c.who.isEmpty() && !c.who.equals(e.getKey())) {
                    String who = c.who;
                    e.getValue().looks.add(new Gaze.Look(c.at + 4, t -> {
                        Stage.Body b = body(who, t);
                        return b == null ? null : b.eyesAt();
                    }));
                }
            }
        }
    }

    private void move(Film.Cue c) {
        Track k = tracks.get(c.who);
        if (k == null) return;
        Vec3 from = at(k, c.at);
        float yaw = yaw(k, c.at);
        if (c.act == Film.Act.TURN) {
            float to = c.where == null ? stage.yaw() + (float) c.amount : toward(from, place(c.where, c.at, "eyes"), yaw);
            k.turns.add(new Turn(c.at, c.at + Math.max(1, c.ticks), yaw, to));
            return;
        }
        if (c.where == null) return;
        Vec3 to = place(c.where, c.at, "feet");
        // up to somebody, not into them
        if (c.where.who() != null && c.where.front() == 0 && c.where.right() == 0 && c.where.world() == null) {
            Stage.Body b = body(c.where.who(), c.at);
            Vec3 d = to.subtract(from).multiply(1, 0, 1);
            double gap = (b == null ? 0.6 : b.width()) / 2 + k.width / 2 + 1.0;
            to = d.length() <= gap ? from : to.subtract(d.normalize().scale(gap));
        }
        Film.Role r = film.cast.get(c.who);
        if (r.ground) to = stage.ground(to);
        double far = to.distanceTo(from);
        if (far < 0.05) return;
        int ticks = c.ticks > 0 ? c.ticks : Math.max(10, (int) Math.ceil(far / (PACE * Math.max(0.6, k.height / 1.95))));
        c.ticks = ticks;
        k.steps.add(new Step(c.at, c.at + ticks, from, to));
        k.turns.add(new Turn(c.at, c.at + Math.min(8, ticks), yaw, toward(from, to, yaw)));
    }

    private static float toward(Vec3 from, Vec3 to, float otherwise) {
        double x = to.x - from.x, z = to.z - from.z;
        return x * x + z * z < 1e-6 ? otherwise : (float) Math.toDegrees(Math.atan2(-x, z));
    }

    // ------------------------------------------------------------------ the cast

    /** A walk gets going and comes to rest over its first and last few steps. */
    private static float gait(Step s, float t) {
        float n = s.to - s.from, u = Mth.clamp(t - s.from, 0, n), e = Math.min(8, n / 3);
        float whole = n - e;
        if (u < e) return u * u / (2 * e) / whole;
        if (u > n - e) return 1 - (n - u) * (n - u) / (2 * e) / whole;
        return (u - e / 2) / whole;
    }

    private static Vec3 at(Track k, float t) {
        Vec3 p = k.start;
        for (Step s : k.steps) {
            if (t < s.from) break;
            p = s.a.lerp(s.b, gait(s, t));
        }
        return p;
    }

    private static float yaw(Track k, float t) {
        float y = k.yaw;
        for (Turn s : k.turns) {
            if (t < s.from) break;
            y = s.a + Mth.wrapDegrees(s.b - s.a) * Ease.INOUT.shape((t - s.from) / (s.to - s.from));
        }
        return y;
    }

    private Stage.Body sized(Film.Role r, Vec3 feet, float yaw) {
        double[] s = stage.size(r);
        double height = r.height > 0 ? r.height : s[0] * r.scale;
        return new Stage.Body(feet, yaw, height, r.eyes > 0 ? r.eyes : height * s[1] / s[0], r.width > 0 ? r.width : s[2] * r.scale, r.head > 0 ? r.head : height / com.groid.cine.sim.Subject.HEADS);
    }

    /** Somebody of the cast at a time; a real one who is not there is taken to be where the file says ({@code "at"}). */
    Stage.Body body(String name, float t) {
        Track k = tracks.get(name);
        if (k != null) return new Stage.Body(at(k, t), yaw(k, t), k.height, k.eyes, k.width, k.head);
        Film.Role r = film.cast.get(name);
        Stage.Body b = stage.real(r, t);
        if (b != null) return b;
        float ahead = stage.yaw() + (float) r.face;
        if (!placing.add(name)) return sized(r, stage.anchor(), ahead);
        try {
            Vec3 at = place(r.at, t, "feet");
            return sized(r, at, r.facing == null ? ahead : toward(at, place(r.facing, t, "eyes"), stage.yaw()));
        } finally {
            placing.remove(name);
        }
    }

    /** Who is being placed now: two who are placed by each other would go round for ever. */
    private final java.util.Set<String> placing = new java.util.HashSet<>();

    /** How far they have walked by {@code t}, blocks, and how fast they are going, blocks a tick. */
    float[] walked(String name, float t) {
        Track k = tracks.get(name);
        if (k == null) return new float[2];
        float d = 0;
        for (Step s : k.steps) if (t > s.from) d += (float) s.a.distanceTo(s.b) * gait(s, t);
        return new float[]{d, (float) at(k, t + 0.5F).distanceTo(at(k, t - 0.5F))};
    }

    /** The head's turn off the body: yaw and pitch, degrees. */
    float[] gaze(String name, float t) {
        Track k = tracks.get(name);
        if (k == null || k.looks.isEmpty()) return new float[2];
        Stage.Body b = body(name, t);
        return Gaze.aim(b.eyesAt(), b.yaw(), k.looks, t, k.seed);
    }

    /** On the stage at a time: told to hide, or to show, last. */
    boolean shown(String name, float t) {
        boolean on = !film.cast.get(name).hidden;
        for (Film.Cue c : film.cues) if (c.at <= t && c.who.equals(name) && (c.act == Film.Act.HIDE || c.act == Film.Act.SHOW)) on = c.act == Film.Act.SHOW;
        return on;
    }

    /** How far over it has fallen, degrees. */
    float tilt(String name, float t) {
        float v = 0;
        for (Film.Cue c : film.cues) if (c.act == Film.Act.FALL && c.who.equals(name) && c.at <= t) v += (float) (c.amount - v) * Ease.IN.shape((t - c.at) / Math.max(1, c.ticks));
        return v;
    }

    /** Ticks since the last cue of this kind on them, or -1. */
    float since(Film.Act act, String name, float t) {
        float v = -1;
        for (Film.Cue c : film.cues) if (c.act == act && c.who.equals(name) && c.at <= t) v = t - c.at;
        return v;
    }

    Vec3 place(Place p, float t, String part) {
        if (p.world() != null) return p.world();
        Vec3 o = stage.anchor(), f = front, r = right;
        if (p.who() != null) {
            Stage.Body b = body(p.who(), t);
            if (b != null) {
                boolean offset = p.front() != 0 || p.right() != 0 || p.up() != 0;
                o = b.part(p.part() != null ? p.part() : offset ? "feet" : part);
                f = Vec3.directionFromRotation(0, b.yaw());
                r = new Vec3(-f.z, 0, f.x);
            }
        }
        return o.add(f.scale(p.front())).add(r.scale(p.right())).add(0, p.up(), 0);
    }

    // ------------------------------------------------------------------ the camera

    /** How much of a person's height each size takes in: the middle of what the critic calls by that name. */
    private static double fill(Take.Size s) {
        return switch (s) {
            case ESTABLISHING -> 0.08;
            case WIDE -> 0.28;
            case FULL -> 0.6;
            case CLOSE -> 2.0;
            case EXTREME -> 4.4;
            case INSERT -> 0.9;
            default -> 1.25;
        };
    }

    private static double lens(Take.Size s) {
        return switch (s) {
            case ESTABLISHING -> 60;
            case WIDE -> 55;
            case FULL -> 48;
            case CLOSE -> 36;
            case EXTREME -> 30;
            default -> 42;
        };
    }

    private static Take.Size size(Film.Cut c) { return c.first.size != null ? c.first.size : c.over != null || c.with == null ? Take.Size.MEDIUM : Take.Size.FULL; }

    /** The numbers a composed shot is worked out from, which its move carries from one set to another. */
    private record View(double height, double angle, double tilt, @Nullable Double x, @Nullable Double y, double lens, double roll, double truck) {
        View to(View o, double k) {
            return new View(Mth.lerp(k, height, o.height), Mth.lerp(k, angle, o.angle), Mth.lerp(k, tilt, o.tilt), mix(x, o.x, k), mix(y, o.y, k), Mth.lerp(k, lens, o.lens),
                    Mth.lerp(k, roll, o.roll), Mth.lerp(k, truck, o.truck));
        }

        @Nullable
        private static Double mix(@Nullable Double a, @Nullable Double b, double k) { return a == null || b == null ? k < 0.5 ? a : b : (Double) Mth.lerp(k, a, b); }
    }

    private static View first(Film.Cut c, double frame, double angle) {
        Film.Framing f = c.first;
        Take.Size s = size(c);
        return new View(f.height != null ? f.height : frame / fill(s), f.angle != null ? f.angle : angle, f.tilt != null ? f.tilt : 0, f.x, f.y, f.lens != null ? f.lens : lens(s),
                f.roll != null ? f.roll : 0, 0);
    }

    /** Where the shot's move takes it. */
    private static View last(Film.Cut c, View a, double frame) {
        double n = c.amount;
        if (c.last != null) {
            Film.Framing f = c.last;
            return new View(f.height != null ? f.height : f.size != null ? frame / fill(f.size) : a.height, f.angle != null ? f.angle : a.angle, f.tilt != null ? f.tilt : a.tilt,
                    f.x != null ? f.x : a.x, f.y != null ? f.y : a.y, f.lens != null ? f.lens : a.lens, f.roll != null ? f.roll : a.roll, 0);
        }
        double h = a.height, g = a.angle, t = a.tilt, l = a.lens, u = 0;
        switch (c.move == null ? "still" : c.move) {
            case "push_in" -> h *= Math.pow(0.72, n);
            case "pull_out" -> h *= Math.pow(1.4, n);
            case "orbit_left" -> g += 40 * n;
            case "orbit_right" -> g -= 40 * n;
            case "rise" -> t -= 22 * n;
            case "sink" -> t += 22 * n;
            case "truck_left" -> u = -0.3 * n;
            case "truck_right" -> u = 0.3 * n;
            // the camera stands where it is and only the lens moves: what the frame takes in goes with it
            case "zoom_in", "zoom_out" -> {
                double k = Math.pow(c.move.equals("zoom_in") ? 0.62 : 1.6, n), half = Math.tan(Math.toRadians(l) / 2) * k;
                l = Mth.clamp(Math.toDegrees(2 * Math.atan(half)), 5, 110);
                h *= k;
            }
            // the subject stays as big as they are while the lens opens: the world behind them falls away
            case "dolly_zoom" -> l = Mth.clamp(l + 38 * n, 5, 110);
            default -> { }
        }
        return new View(h, g, Mth.clamp(t, -85, 85), a.x, a.y, l, a.roll, u);
    }

    private static float shape(Ease e, float k) { return e == Ease.INOUT ? Cam.ease(k) : e.shape(k); }

    /** The way they faced as the shot began. */
    private float facing(Film.Cut c, String who, Stage.Body now) {
        if (tracks.containsKey(who)) return yaw(tracks.get(who), c.from);
        return faced.computeIfAbsent(c.from + "|" + who, k -> now.yaw());
    }

    /** The camera at a time, with the shot before still in it while it blends; null when what it films is not there. {@code shaken}: jolts included. */
    @Nullable
    Shot camera(float t, boolean shaken) {
        Film.Cut c = film.cut(t);
        Shot s = camera(c, t);
        int i = film.cuts.indexOf(c);
        if (s != null && c.blend > 0 && i > 0 && t < c.from + c.blend) {
            Shot was = camera(film.cuts.get(i - 1), t);
            if (was != null) s = Cam.between(was, s, (t - c.from) / c.blend);
        }
        if (s == null) return null;
        for (Film.Cue q : film.cues) {
            if (q.at > t) break;
            if (q.act == Film.Act.PUNCH) s = Cam.punch(s, t, q.at, (float) q.amount);
            else if (shaken && q.act == Film.Act.SHAKE) s = Cam.shake(s, t, q.at, (float) q.amount, q.ticks / 3F);
        }
        return new Shot(s.eye(), s.lookAt(), Mth.clamp(s.fov(), 5F, 110F), s.roll(), false, c.free, true);
    }

    @Nullable
    private Shot camera(Film.Cut c, float t) {
        float k = shape(c.ease, Mth.clamp((t - c.from) / Math.max(1F, c.ticks()), 0, 1));
        Shot s;
        double wide = 2;
        if (!c.path.isEmpty()) {
            s = path(c, t);
        } else if (c.placed()) {
            s = placed(c, t, k);
        } else {
            Stage.Body on = body(c.on, t);
            if (on == null) return null;
            Stage.Body over = c.over == null ? null : body(c.over, t);
            s = over != null ? over(c, over, on, k) : composed(c, on, t, k);
            wide = on.frame() / fill(size(c));
        }
        if (s == null) return null;
        // never dead still, the way no operator is: a breath on a close-up, a little more on a wide
        if (c.drift > 0) s = Cam.drift(s, (float) (c.drift * Mth.clamp(wide * 0.012, 0.012, 0.1)), t);
        if (c.handheld > 0) s = Cam.handheld(s, (float) c.handheld, t);
        return s;
    }

    private Shot path(Film.Cut c, float t) {
        CamPath p = paths.get(c);
        boolean moving = false;
        for (Film.Key k : c.path) moving |= k.eye().who() != null || k.look().who() != null;
        if (p == null || moving) {
            p = CamPath.of();
            for (Film.Key k : c.path) p.key(k.at(), place(k.eye(), t, "eyes"), place(k.look(), t, "eyes"), (float) k.lens(), (float) k.roll(), k.ease());
            if (c.even) p.uniform(Ease.INOUT);
            paths.put(c, p);
        }
        return p.at(t - c.from);
    }

    @Nullable
    private Shot placed(Film.Cut c, float t, float k) {
        Film.Framing a = c.first, b = c.last;
        Vec3 look = look(c, a, t);
        if (look == null) return null;
        Vec3 eye;
        if (c.pov != null) {
            Stage.Body p = body(c.pov, t);
            if (p == null) return null;
            Vec3 d = look.subtract(p.eyesAt());
            eye = p.eyesAt().add(d.lengthSqr() < 1e-6 ? Vec3.ZERO : d.normalize().scale(p.width() * 0.5));
        } else eye = place(a.eye, t, "eyes");
        double lens = a.lens != null ? a.lens : c.pov != null ? 65 : 50, roll = a.roll != null ? a.roll : 0;
        if (b != null) {
            Vec3 look2 = b.look == null ? look : place(b.look, t, "eyes"), eye2 = b.eye == null ? eye : place(b.eye, t, "eyes");
            eye = eye.lerp(eye2, k);
            look = look.lerp(look2, k);
            lens = Mth.lerp(k, lens, b.lens != null ? b.lens : lens);
            roll = Mth.lerp(k, roll, b.roll != null ? b.roll : roll);
        }
        return new Shot(eye, look, (float) lens, (float) roll, false);
    }

    @Nullable
    private Vec3 look(Film.Cut c, Film.Framing f, float t) {
        if (f.look != null) return place(f.look, t, "eyes");
        Stage.Body on = c.on == null ? null : body(c.on, t);
        return on == null ? null : on.eyesAt();
    }

    private Shot composed(Film.Cut c, Stage.Body on, float t, float k) {
        float faces = facing(c, c.on, on);
        Stage.Body with = c.with == null ? null : body(c.with, t);
        double angle = 30;
        if (with != null) {
            // across the two of them, from the side the scene's front is on: the same side in every shot, so nobody changes places
            Vec3 d = with.feet().subtract(on.feet());
            Vec3 side = new Vec3(-d.z, 0, d.x);
            if (side.dot(front) < 0) side = side.scale(-1);
            if (side.lengthSqr() > 1e-6) angle = Mth.wrapDegrees(Math.toDegrees(Math.atan2(-side.x, side.z)) - faces);
        }
        double frame = on.frame();
        View a = first(c, frame, angle), v = a.to(last(c, a, frame), k);
        // the whole of them, or their eyes, as there is room for
        double fill = frame / v.height, near = c.thingOn(film) ? 0 : Mth.clamp((fill - 0.75) / 0.35, 0, 1);
        Vec3 at = on.part("middle").lerp(on.eyesAt(), near);
        double x = v.x != null ? v.x : with != null || c.thingOn(film) ? 0 : -0.33 * Mth.clamp(Math.sin(Math.toRadians(v.angle)) * 2, -1, 1);
        double y = v.y != null ? v.y : with != null ? 0.15 * near : Mth.lerp(near, -0.04, fill > 3.5 ? 0.12 : 0.24);
        Frame f = Frame.on(at, faces).height(v.height).angle((float) v.angle).tilt((float) v.tilt).place((float) x, (float) y).fov((float) v.lens).roll((float) v.roll);
        if (with != null) f.with(with.part("middle").lerp(with.eyesAt(), near));
        Shot s = f.shot();
        if (v.truck != 0) {
            Vec3 d = s.lookAt().subtract(s.eye()), side = new Vec3(-d.z, 0, d.x).normalize().scale(v.truck * v.height);
            s = new Shot(s.eye().add(side), s.lookAt().add(side), s.fov(), s.roll(), false);
        }
        // not under the floor they stand on, however low it is asked to go
        double floor = Math.min(on.feet().y, with == null ? on.feet().y : with.feet().y) + 0.25;
        if (!c.free && s.eye().y < floor) s = new Shot(new Vec3(s.eye().x, floor, s.eye().z), s.lookAt(), s.fov(), s.roll(), false);
        return s;
    }

    private Shot over(Film.Cut c, Stage.Body over, Stage.Body on, float k) {
        Vec3 d = on.eyesAt().subtract(over.eyesAt()).multiply(1, 0, 1);
        Vec3 f = d.lengthSqr() < 1e-6 ? Vec3.directionFromRotation(0, over.yaw()) : d.normalize(), r = new Vec3(-f.z, 0, f.x);
        int side = c.shoulder != 0 ? c.shoulder : r.dot(front) >= -1e-6 ? 1 : -1;
        View a = first(c, on.frame(), 0), v = a.to(last(c, a, on.frame()), k);
        double x = v.x != null ? v.x : side * 0.3, y = v.y != null ? v.y : 0.2;
        // behind them, and out to the side just so far that they fill a third of the frame at its edge and no more, whatever the lens
        double back = over.height() * 0.62 + over.width() * 0.5, gap = Math.max(0.5, Math.sqrt(d.lengthSqr()));
        double lens = c.first.lens != null ? v.lens : Mth.clamp(Math.toDegrees(2 * Math.atan(v.height / 2 / (gap + back))), 14, 75);
        double edge = Math.max(0.2, side * x + 0.35) * Math.tan(Math.toRadians(lens) / 2) * 16 / 9 * back;
        double out = (over.width() * 0.6 + edge) * (gap + back) / gap;
        Vec3 eye = over.eyesAt().subtract(f.scale(back)).add(r.scale(side * out)).add(0, over.height() * 0.04, 0);
        return aimed(eye, on.eyesAt(), lens, x, y, v.roll);
    }

    /** From {@code eye} with {@code at} sitting at {@code x, y} on the screen. */
    private static Shot aimed(Vec3 eye, Vec3 at, double lens, double x, double y, double roll) {
        Vec3 f = at.subtract(eye);
        double dist = Math.max(1e-3, f.length()), tv = Math.tan(Math.toRadians(lens) / 2);
        Vec3 r = new Vec3(-f.z, 0, f.x);
        r = r.lengthSqr() < 1e-9 ? new Vec3(1, 0, 0) : r.normalize();
        Vec3 u = r.cross(f.scale(1 / dist));
        return new Shot(eye, at.subtract(r.scale(x * 16 / 9 * tv * dist)).subtract(u.scale(y * tv * dist)), (float) lens, (float) roll, false);
    }

    /** What a shot is of, its subject first. */
    static List<String> subjects(Film.Cut c) {
        Map<String, Boolean> l = new LinkedHashMap<>();
        if (c.on != null) l.put(c.on, true);
        if (c.with != null) l.put(c.with, true);
        return new ArrayList<>(l.keySet());
    }
}
