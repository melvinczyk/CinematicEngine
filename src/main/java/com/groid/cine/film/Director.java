package com.groid.cine.film;

import com.groid.cine.client.Shot;
import com.groid.cine.sim.Solid;
import com.groid.cine.sim.Take;
import com.groid.cine.sim.View;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Films a live scene: told what happens as it happens, it takes shots from the film's pool, one after another, and so writes the film
 * ({@link Film#cuts}, {@link Film#cues}) that everything else shows and checks as it does any other. It knows nothing of what is to come. What it goes by,
 * the most important first:
 * <ol>
 * <li>what has just happened is shown, the bigger thing first, once the shot before has been up long enough to be read;</li>
 * <li>the subject is seen: no wall or body before them, from that side, at the beginning of the shot and as its move ends;</li>
 * <li>nobody changes sides: the camera stays on its side of the two it films;</li>
 * <li>each shot is another picture than the one before: its size, its angle, who it is of;</li>
 * <li>no shot of the pool is worn out.</li>
 * </ol>
 * The game and the rehearsal ({@link Rehearsal}) run this same class.
 */
final class Director {
    /** Something that has happened and has not been shown yet. */
    private record News(String what, String who, int at) {
        int rank() { return FilmReader.rank(what); }
    }

    /** What is found when a shot is tried. */
    private record Try(Film.Cut cut, double score) {}

    /** Ticks a thing that happened is still worth cutting to; a great one is waited for longer. */
    private static final int FRESH = 12, GREAT = 30;
    /** Ticks the subject may be lost before the shot is given up. */
    private static final int LOST = 5;

    final Film film;
    final Staging staging;
    private final RandomSource random;
    private final List<News> news = new ArrayList<>();
    /** The shots of the pool by when they were last taken: how many takes ago. */
    private final Map<Film.Cut, Integer> used = new HashMap<>();
    private final Set<Film.Cut> spent = new HashSet<>();
    /** How near its place the camera is at each tick and the next, for walls that come between: 1 there, less drawn in. */
    private final List<float[]> pulls = new ArrayList<>();
    /** How far out of its place the camera has gone at each tick and the next, out of the way of whoever comes at it. */
    private final List<Vec3[]> ways = new ArrayList<>();
    private int first = -1, takes, lost, rank;
    private boolean ended;
    /** What became of what happened, for the rehearsal: how many things worth a shot there were, and how many got one. */
    int asked, shown;

    Director(Film film, Staging staging, long seed) {
        this.film = film;
        this.staging = staging;
        random = RandomSource.create(seed);
    }

    /** Something happened ({@link FilmReader#MOMENTS}, or a name of a mod's own) to somebody of the cast, or to nobody in particular. */
    void happened(String what, String who, int t) {
        for (News n : news) if (n.what.equals(what) && n.who.equals(who)) return;
        News n = new News(what, who, t);
        if (film.live.pool.stream().anyMatch(c -> wants(c, n))) {
            news.add(n);
            if (n.rank() >= 6 && film.live.pool.stream().anyMatch(c -> wants(c, n) && ready(c))) asked++;
        }
        if (what.equals("end") && !ended) {
            ended = true;
            for (Film.Cue q : film.live.ending) film.cues.add(q.copy(t, null));
            film.cues.sort(Comparator.comparingInt(q -> q.at));
            film.length = t + film.live.linger;
        }
    }

    boolean ended() { return ended; }

    private boolean here(String who) { return staging.here(who); }

    private static boolean wants(Film.Cut c, News n) { return c.when.stream().anyMatch(m -> m.is(n.what, n.who)); }

    @Nullable
    Film.Cut now() { return film.cuts.isEmpty() ? null : film.cuts.get(film.cuts.size() - 1); }

    /** One tick, after everybody has moved and before anything is drawn. True when it cut. */
    boolean tick(int t) {
        if (first < 0) first = t;
        news.removeIf(n -> t - n.at > (n.rank() >= 6 ? GREAT : FRESH));
        Film.Cut cur = now();
        boolean cut = false;
        if (cur == null) {
            News first = news.stream().filter(n -> film.live.pool.stream().anyMatch(c -> wants(c, n) && ready(c))).max(Comparator.comparingInt(News::rank)).orElse(null);
            cut = take(t, best(t, null, first));
        }
        else {
            int ran = t - cur.from;
            lost = ran > 0 && blind(cur, t) ? lost + 1 : 0;
            // on its way into a wall: left before it is there
            boolean wall = ran > half(cur) && cur.replay == 0 && (walledIn(cur, t, 3) || walledIn(cur, t, 6) || walledIn(cur, t, 9));
            // nothing new for the last moment of it
            boolean closing = ended && film.length - t < 40 && ran > 0 && news.stream().noneMatch(n -> n.rank() >= 7 && film.live.pool.stream().anyMatch(c -> wants(c, n) && ready(c)));
            if (closing) {
                cur.to = Math.max(cur.to, film.length);
                lost = 0;
            }
            News big = closing ? null : pressing(cur, ran);
            boolean over = t >= cur.to, gone = wall || (lost >= LOST || empty(cur)) && ran >= glimpse(cur) && cur.replay == 0;
            if (big != null || over || gone) {
                Film.Cut next = best(t, cur, big);
                if (next != null) {
                    // left for something great: short on purpose
                    if (big != null && big.rank() >= 7) {
                        cur.tags = new HashSet<>(cur.tags);
                        cur.tags.add("break:edit.length");
                    }
                    cut = take(t, next);
                }
                // nothing better: it is held a little longer
                else if (over) cur.to = t + 6;
                if (!cut) lost = 0;
            }
        }
        pull(t, cut);
        return cut;
    }

    /** The least a shot of its size is read in, whatever happens: shorter than that it is a flicker. */
    private static int glimpse(Film.Cut c) {
        Take.Size s = c.first.size;
        return Math.min(c.least, (int) Math.ceil((s == null ? 1.5 : s.shortest) * 20 * 0.6));
    }

    /** It is of somebody who is gone, and not because of how they went. */
    private boolean empty(Film.Cut c) {
        if (c.replay > 0 || c.when.stream().anyMatch(m -> m.what().equals("death") || m.what().equals("end"))) return false;
        for (String s : new String[]{c.on, c.over, c.pov, c.group() ? null : c.with}) if (s != null && staging.stage.gone(film.cast.get(s))) return true;
        return false;
    }

    /** What is no shot at all of its size, only a flicker of one. */
    private static int half(Film.Cut c) {
        Take.Size s = c.first.size;
        return (int) Math.ceil((s == null ? 1.5 : s.shortest) * 10);
    }

    /** What is worth cutting to now: bigger than what is on, or the shot has been read. */
    @Nullable
    private News pressing(Film.Cut cur, int ran) {
        News best = null;
        for (News n : news) {
            int r = n.rank();
            boolean bigger = r >= 7 && r > rank;
            if (cur.replay > 0 && ran < cur.ticks()) continue;
            // (a death is over in a second)
            if (ran < (bigger ? r >= 10 ? Math.min(8, glimpse(cur)) : glimpse(cur) : r >= 5 ? cur.least : Math.max(cur.least, cur.ticks() * 0.6))) continue;
            // a great moment is not left for a small one
            if (rank > r && ran < cur.ticks() * 0.8) continue;
            // the same small thing again and again is shown now and then: what it is a part of is the story
            if (film.live.pool.stream().noneMatch(c -> wants(c, n) && ready(c) && (r >= 5 || takes - used.getOrDefault(c, -9) >= 2))) continue;
            if (best == null || r > best.rank()) best = n;
        }
        return best;
    }

    private boolean ready(Film.Cut c) {
        if (c.once && spent.contains(c) || empty(c)) return false;
        for (String s : new String[]{c.on, c.over, c.pov, c.focus}) if (s != null && !staging.here(s)) return false;
        if (c.group()) return Staging.subjects(c).stream().filter(staging::here).count() > 1;
        return c.with == null || staging.here(c.with);
    }

    // ------------------------------------------------------------------ choosing

    @Nullable
    private Film.Cut best(int t, @Nullable Film.Cut cur, @Nullable News why) {
        List<Film.Cut> pool = new ArrayList<>();
        for (Film.Cut c : film.live.pool) if (ready(c) && (why != null ? wants(c, why) : c.when.isEmpty())) pool.add(c);
        if (pool.isEmpty() && why == null && cur == null) for (Film.Cut c : film.live.pool) if (ready(c)) pool.add(c);
        Shot on = cur == null ? null : shot(t, false);
        Try best = null;
        for (Film.Cut c : pool) for (Film.Cut v : ways(c, t, c.replay == 0 ? 0 : Math.max(0, (why == null ? staging.stage.now() : staging.stage.now() - (t - why.at)) - c.replay * 0.7))) {
            v.from = t;
            v.to = t + length(c);
            v.span = v.ticks();
            v.of = c;
            double s = score(c, v, t, cur, on);
            if (best != null && s <= best.score) {
                staging.forget(v);
                continue;
            }
            if (best != null) staging.forget(best.cut);
            best = new Try(v, s);
        }
        if (best == null) return null;
        // a shot that is over is held rather than left for one that shows nothing
        if (why == null && cur != null && best.score < -14 && blind(best.cut, t) && !blind(cur, t) && t < cur.from + cur.span * 2) {
            staging.forget(best.cut);
            return null;
        }
        rank = why == null ? 0 : why.rank();
        if (why != null && rank >= 6) shown++;
        if (why != null) for (Iterator<News> i = news.iterator(); i.hasNext(); ) if (wants(best.cut, i.next())) i.remove();
        return best.cut;
    }

    private int length(Film.Cut c) {
        // never to a beat: a third longer or shorter than it says, unless it says when it ends
        return c.replay > 0 ? c.to : Math.max(c.least, Math.round(c.to * (0.82F + 0.36F * random.nextFloat())));
    }

    /** The shot as it is written, and the others it could be and still be that shot: from another side, a little higher. */
    private List<Film.Cut> ways(Film.Cut given, int t, double past) {
        List<Film.Cut> l = new ArrayList<>();
        Film.Cut c = given.copy();
        c.from = t;
        c.past = past;
        if (c.placed()) {
            l.add(c.copy());
            return l;
        }
        if (c.over != null) {
            for (int side : c.shoulder != 0 ? new int[]{c.shoulder} : new int[]{1, -1}) {
                Film.Cut v = c.copy();
                v.shoulder = side;
                l.add(v);
            }
            return l;
        }
        boolean said = c.first.angle != null, across = c.with != null;
        double base = said ? c.first.angle : 30;
        double[] round = said ? new double[]{0, 15, -15, 30, -30, -2 * base, 60, -60} : across ? new double[]{0, 180, 25, -25, 205, 155} : new double[]{0, -60, 25, -25, 50, -95, 80, -125, 110, -160};
        for (double tilt : new double[]{0, -18, -38}) for (double by : round) {
            Film.Cut v = c.copy();
            // (across two people the side is theirs: the angle is kept unsaid, and only turned from)
            if (across && !said) {
                if (by != 0) v.first.angle = across(c, t) + by;
            } else v.first.angle = (double) Mth.wrapDegrees((float) (base + by));
            if (v.last != null && v.last.angle != null) v.last.angle += v.first.angle == null ? 0 : v.first.angle - base;
            if (tilt != 0) v.first.tilt = Mth.clamp((c.first.tilt == null ? 0 : c.first.tilt) + tilt, -82, 85);
            l.add(v);
        }
        return l;
    }

    /** The angle, from the way the subject faces, that looks straight across the two (or the group) of a shot. */
    private double across(Film.Cut c, float t) {
        if (c.group()) return 16;
        Stage.Body on = staging.bodyIn(c, c.on, t), with = staging.bodyIn(c, c.with, t);
        Vec3 d = with.feet().subtract(on.feet());
        Vec3 side = new Vec3(-d.z, 0, d.x);
        if (side.dot(Vec3.directionFromRotation(0, staging.stage.yaw())) < 0) side = side.scale(-1);
        return Mth.wrapDegrees(Math.toDegrees(Math.atan2(-side.x, side.z)) - on.yaw());
    }

    private double score(Film.Cut c, Film.Cut v, int t, @Nullable Film.Cut cur, @Nullable Shot on) {
        double s = 3 * Math.log(Math.max(0.05, c.weight)) + random.nextDouble() * 1.2;
        // as it begins, and when its move is well on
        for (float at : new float[]{v.move != null && v.move.startsWith("whip") ? t + Staging.WHIP : v.move != null && v.move.startsWith("reveal") ? t + v.span * 0.8F : t, t + v.span * 0.9F}) {
            Shot x = staging.tried(v, at);
            if (x == null) return -1000;
            s -= at == t ? trouble(v, x, t) : trouble(v, x, at) * 0.5;
        }
        for (int i = 1; i < 6; i++) if (walled(v, t + v.span * i / 6F)) s -= 6 - i;
        // what is shown again has already happened: all of it can be looked at first
        if (v.replay > 0) for (int i = 1; i < 6; i++) {
            Shot x = staging.tried(v, t + v.span * i / 6F);
            if (x != null) s -= trouble(v, x, t + v.span * i / 6F) * 0.5;
        }
        // turned from what it says: as little as will do
        if (v.first.angle != null) {
            double said = c.first.angle != null ? c.first.angle : c.with != null ? across(v, t) : 30;
            s -= Math.abs(Mth.wrapDegrees(v.first.angle - said)) * (c.first.angle != null ? 0.03 : 0.006);
        }
        if (v.first.tilt != null && (c.first.tilt == null || !c.first.tilt.equals(v.first.tilt))) s -= Math.abs(v.first.tilt - (c.first.tilt == null ? 0 : c.first.tilt)) * 0.07;
        s -= ahead(v, t);
        Integer ago = used.get(c);
        if (ago != null) s -= 9.0 / (takes - ago + 1);
        if (cur == null || on == null) {
            // the first shot tells where we are
            if (c.when.isEmpty()) s += c.with != null || rankOf(v) <= 1 ? 5 : 0;
            return s;
        }
        Shot first = staging.tried(v, t);
        boolean same = cur.on != null && cur.on.equals(v.on);
        int steps = Math.abs(rankOf(cur) - rankOf(v));
        if (same && cur.replay == 0 && v.replay == 0 && v.on != null) {
            Vec3 at = staging.body(v.on, t).eyesAt();
            double turn = degrees(on.eye().subtract(at), first.eye().subtract(at));
            if (turn < 32) s -= steps == 0 ? 7 : steps == 1 ? 2.5 : 0;
            if (steps == 0) s -= 1.5;
        } else if (!same) s += 1;
        // two pictures so alike that the cut is a hiccup
        View a = View.of(on), b = View.of(first);
        if (a.turnTo(b) < 22 && on.eye().distanceTo(first.eye()) < 2.8 && Math.max(on.fov(), first.fov()) / Math.min(on.fov(), first.fov()) < 1.35) s -= 12;
        if (v.replay == 0 && v.on != null && cur.on != null) s -= crosses(cur, v, a, b, t);
        return s;
    }

    /** Who turns round on the screen, or changes places there, though they have not moved: the camera went over to the other side of them. */
    private double crosses(Film.Cut cur, Film.Cut v, View a, View b, int t) {
        double bad = 0;
        Stage.Body was = staging.body(cur.on, t), is = staging.body(v.on, t);
        double fa = a.facing(was.yaw())[0], fb = b.facing(is.yaw())[0];
        if (cur.on.equals(v.on)) {
            if (Math.abs(fa) > 0.25 && Math.abs(fb) > 0.25 && fa * fb < 0) bad += 8;
            Vec3 by = staging.body(v.on, t + 1).feet().subtract(is.feet());
            double ma = by.dot(a.r()), mb = by.dot(b.r());
            if (Math.abs(ma) > 0.02 && Math.abs(mb) > 0.02 && ma * mb < 0) bad += 9;
        } else if (Math.abs(fa) > 0.3 && Math.abs(fb) > 0.3 && fa * fb > 0) {
            Vec3 d = is.feet().subtract(was.feet()).multiply(1, 0, 1).normalize();
            if (d.dot(Vec3.directionFromRotation(0, was.yaw())) > 0.6 && d.dot(Vec3.directionFromRotation(0, is.yaw())) < -0.6) bad += 5;
        }
        List<double[]> seen = new ArrayList<>();
        for (Film.Role r : film.cast.values()) {
            if (r.thing || !staging.here(r.name)) continue;
            Stage.Body one = staging.body(r.name, t);
            if (one.down()) continue;
            Vec3 at = one.eyesAt();
            double[] p = a.project(at), q = b.project(at);
            if (p != null && q != null && Math.abs(p[0]) < 1 && Math.abs(q[0]) < 1) seen.add(new double[]{p[0], q[0]});
        }
        for (int i = 0; i < seen.size(); i++) for (int j = i + 1; j < seen.size(); j++) {
            double p = seen.get(i)[0] - seen.get(j)[0], q = seen.get(i)[1] - seen.get(j)[1];
            if (Math.abs(p) > 0.12 && Math.abs(q) > 0.12 && p * q < 0) bad += 4;
        }
        return Math.min(bad, 12);
    }

    /** Where they are going: out past the camera, behind a wall, or the face turned from the lens. */
    private double ahead(Film.Cut v, int t) {
        if (v.on == null || v.placed() || v.replay > 0 || v.follow) return 0;
        Shot x = staging.tried(v, t);
        Stage.Body b = staging.body(v.on, t);
        Vec3 go = staging.body(v.on, t + 1).feet().subtract(b.feet()).multiply(1, 0, 1).scale(14);
        if (go.length() > 4) go = go.normalize().scale(4);
        Vec3 then = b.eyesAt().add(go);
        double bad = 0, far = x.eye().distanceTo(b.eyesAt());
        if (x.eye().distanceTo(then) < far * 0.6) bad += 7;
        if (!v.free && staging.stage.reach(then, x.eye()) < 1) bad += 3;
        // a shot near enough to read a face has one, unless it was written from behind
        if (v.over == null && v.with == null && !film.cast.get(v.on).thing && rankOf(v) >= 3 && (v.of == null || v.of.first.angle == null || Math.abs(v.of.first.angle) < 100)
                && View.of(x).facing(b.yaw())[1] < 0.15) bad += 6;
        return bad;
    }

    /** The camera would be in a wall. */
    private boolean walled(Film.Cut c, float t) {
        if (c.free) return false;
        Shot s = staging.tried(c, t);
        return s != null && !staging.stage.roomy(s.eye());
    }

    /** It will be, going as it goes, so many ticks from now. */
    private boolean walledIn(Film.Cut c, int t, int ticks) {
        if (c.free) return false;
        Shot s = staging.tried(c, t + ticks);
        return s != null && !staging.stage.roomy(s.eye().add(drift(c, t).scale(ticks)));
    }

    /** How the camera is being carried along with who it follows, a tick. */
    private Vec3 drift(Film.Cut c, int t) {
        return c.on == null || c.replay > 0 ? Vec3.ZERO : staging.steadyIn(c, c.on, t + 1).feet().subtract(staging.steadyIn(c, c.on, t).feet()).multiply(1, 0, 1);
    }

    private static double degrees(Vec3 a, Vec3 b) {
        double l = a.length() * b.length();
        return l < 1e-9 ? 0 : Math.toDegrees(Math.acos(Mth.clamp(a.dot(b) / l, -1, 1)));
    }

    private static int rankOf(Film.Cut c) {
        Take.Size s = c.first.size;
        return s == null ? c.with != null ? 2 : 3 : s == Take.Size.INSERT ? 6 : s.ordinal();
    }

    /** What is wrong with the picture: walls and bodies before the subject, or the subject out of it. */
    private double trouble(Film.Cut c, Shot s, float t) {
        double bad = 0;
        View v = View.of(s);
        List<String> who = new ArrayList<>(Staging.subjects(c));
        who.removeIf(n -> !staging.here(n));
        for (int i = 0; i < who.size(); i++) {
            Stage.Body b = staging.bodyIn(c, who.get(i), t);
            double weight = i == 0 ? 1 : 0.5;
            double[] p = v.project(c.thingOn(film) ? b.part("middle") : b.eyesAt());
            if (p == null || Math.abs(p[0]) > 0.95 || Math.abs(p[1]) > 0.95) bad += 12 * weight;
            if (!c.free) {
                double clear = staging.stage.reach(b.eyesAt(), s.eye());
                if (clear < 1) bad += weight * (4 + 9 * (1 - clear));
                if (staging.stage.reach(b.part("middle"), s.eye()) < 0.97) bad += weight * 1.5;
                if (i == 0 && !staging.stage.roomy(s.eye())) bad += 8;
            }
            for (Film.Role r : film.cast.values()) {
                if (r.name.equals(who.get(i)) || r.name.equals(c.over) || r.name.equals(c.pov) || !staging.here(r.name)) continue;
                Solid.Body o = solid(r.name, staging.bodyIn(c, r.name, t));
                if (o.cuts(s.eye(), b.eyesAt(), 0.02)) bad += 7 * weight;
                if (o.inside(s.eye(), 0.5)) bad += 14;
            }
            if (i == 0 && !c.follow && solid(who.get(0), b).inside(s.eye(), 0.2)) bad += 14;
        }
        return bad;
    }

    private static Solid.Body solid(String who, Stage.Body b) { return new Solid.Body(who, b.feet(), b.yaw(), b.width(), b.width(), 0, b.height()); }

    /** Its subject cannot be seen now. */
    private boolean blind(Film.Cut c, int t) {
        if (c.on == null || t < c.from + (c.move != null && (c.move.startsWith("whip") || c.move.startsWith("reveal")) ? c.span * 0.6 : 0)) return false;
        Shot s = t >= c.from && c == now() ? shot(t, false) : staging.tried(c, t);
        if (s == null) return true;
        Stage.Body b = staging.bodyIn(c, c.on, t);
        double[] p = View.of(s).project(b.eyesAt());
        if (p == null || Math.abs(p[0]) > 1 || Math.abs(p[1]) > 1) return true;
        if (!c.free) for (Film.Role r : film.cast.values()) if (!r.name.equals(c.pov) && staging.here(r.name) && solid(r.name, staging.bodyIn(c, r.name, t)).inside(s.eye(), 0.3)) return true;
        // the back of a head in a close shot: there is nothing to see in it
        if (!c.follow && c.over == null && c.with == null && c.pov == null && !c.placed() && rankOf(c) >= 3 && !film.cast.get(c.on).thing && (c.of == null || c.of.first.angle == null || Math.abs(c.of.first.angle) < 100)
                && t - c.from > c.least && View.of(s).facing(b.yaw())[1] < -0.35) return true;
        if (!c.free && staging.stage.reach(b.eyesAt(), s.eye()) < 0.98) return true;
        for (Film.Role r : film.cast.values())
            if (!r.name.equals(c.on) && !r.name.equals(c.over) && !r.name.equals(c.pov) && staging.here(r.name) && solid(r.name, staging.bodyIn(c, r.name, t)).cuts(s.eye(), b.eyesAt(), 0.05)) return true;
        return false;
    }

    // ------------------------------------------------------------------ taking

    private boolean take(int t, @Nullable Film.Cut c) {
        if (c == null) return false;
        Film.Cut was = now();
        if (was != null) {
            was.to = t;
            // what it had still to do is not done; what it would have left on the screen is
            for (Iterator<Film.Cue> i = film.cues.iterator(); i.hasNext(); ) {
                Film.Cue q = i.next();
                if (q.owner != was || q.at <= t) continue;
                if (q.act == Film.Act.FADE || q.act == Film.Act.TINT || q.act == Film.Act.VIGNETTE || q.act == Film.Act.FOG) q.at = t;
                else i.remove();
            }
        }
        boolean again = !spent.add(c.of);
        takes++;
        used.put(c.of, takes);
        c.name = c.of.name + " #" + takes;
        if (c.replay > 0 || was == null || was.replay > 0) c.blend = 0;
        for (Film.Cue q : c.of.cues) {
            // a name is given once
            if (again && (q.act == Film.Act.SAY || q.act == Film.Act.TITLE || q.act == Film.Act.CARD)) continue;
            film.cues.add(q.copy(t + q.at, c));
        }
        film.cues.sort(Comparator.comparingInt(q -> q.at));
        film.cuts.add(c);
        lost = 0;
        return true;
    }

    /**
     * The camera is coming to a wall: it is drawn in toward its subject before it is there, and let out again slowly. (A tree that only passes between
     * them is let pass: if it stays, the shot is {@link #blind} and is left.) A shot with no clear side at all begins in front of what is in the way.
     */
    private void pull(int t, boolean cut) {
        Film.Cut c = now();
        float was = pulls.isEmpty() ? 1 : pulls.get(pulls.size() - 1)[1], want = 1;
        boolean in = false;
        if (c != null && !c.free && c.on != null) {
            Vec3 from = staging.bodyIn(c, c.on, t).eyesAt();
            for (int ahead = 0; ahead <= (cut ? 0 : 12); ahead += 3) {
                Shot s = staging.tried(c, t + ahead);
                if (s == null) continue;
                Vec3 way = s.eye().subtract(from).add(drift(c, t).scale(ahead));
                double far = Math.max(0.5, way.length());
                float least = (float) Math.min(1, 0.8 / far);
                float k = 1;
                if (cut) {
                    double clear = staging.stage.reach(from, from.add(way.scale(1 + 0.3 / far)));
                    if (clear < 1) k = (float) Mth.clamp(clear * (1 + 0.3 / far) - 0.35 / far, least, 1);
                }
                while (k > least && !staging.stage.roomy(from.add(way.scale(k)))) k = (float) Math.max(least, k - 0.2 / far);
                if (k < want) want = k;
                if (ahead == 0 && k < was) in = true;
            }
        }
        float now = cut ? want : want < was ? was + (want - was) * (in ? 0.5F : 0.16F) : was + (want - was) * 0.05F;
        // no faster than a camera can be run
        if (!cut && c != null && c.on != null && now < was) {
            Shot s = staging.tried(c, t);
            if (s != null) now = Math.max(now, was - (float) (0.75 / Math.max(1, s.eye().distanceTo(staging.bodyIn(c, c.on, t).eyesAt()))));
        }
        if (Math.abs(now - want) < 0.004F) now = want;
        while (pulls.size() <= t - first) pulls.add(new float[]{cut ? now : was, now});
        Vec3 stood = ways.isEmpty() ? Vec3.ZERO : ways.get(ways.size() - 1)[1], go = c == null ? Vec3.ZERO : clear(c, t + (cut ? 0 : 1), now), step = go.subtract(stood);
        if (!cut && step.length() > 0.4) go = stood.add(step.normalize().scale(0.4));
        while (ways.size() <= t - first) ways.add(new Vec3[]{cut ? go : stood, go});
    }

    /** Out of the way of anybody who comes to where the camera stands: it gives way before they are on it. */
    private Vec3 aside(Film.Cut c, Vec3 eye, float t) {
        for (Film.Role r : film.cast.values()) {
            if (r.name.equals(c.on) || r.name.equals(c.over) || r.name.equals(c.pov) || !staging.here(r.name)) continue;
            Stage.Body b = staging.bodyIn(c, r.name, t);
            if (eye.y > b.feet().y + b.height() + 0.5 || eye.y < b.feet().y - 0.5) continue;
            Vec3 d = eye.subtract(b.feet()).multiply(1, 0, 1);
            double far = d.length(), least = b.width() * 0.72 + 0.35;
            if (far < 1e-3 || far > least + 1.2) continue;
            double to = least + 0.25 * Math.log1p(Math.exp((far - least) / 0.25));
            eye = eye.add(d.scale((to - far) / far));
        }
        return eye;
    }

    /** How far from its place the camera should be to be clear of everybody. */
    private Vec3 clear(Film.Cut c, int t, float k) {
        if (c.free || c.on == null) return Vec3.ZERO;
        Shot s = staging.tried(c, t);
        if (s == null) return Vec3.ZERO;
        Vec3 eyes = staging.bodyIn(c, c.on, t).eyesAt(), eye = s.eye().add(eyes.subtract(s.eye()).scale(1 - k)), out = eye;
        // they come at the lens: it goes back before them, the way it looks
        if (!c.placed() && c.over == null) {
            Vec3 f = s.lookAt().subtract(s.eye()).normalize();
            double meant = staging.steadyIn(c, c.on, t).eyesAt().subtract(s.eye()).length() * k, level = Math.max(0.4, Math.sqrt(1 - f.y * f.y));
            double least = Math.max(meant * 0.72, (staging.bodyIn(c, c.on, t).width() * 0.72 + 0.4) / level), deep = eyes.subtract(eye).dot(f);
            if (deep < least + 1) out = out.subtract(f.scale(0.15 * Math.log1p(Math.exp(Math.min(40, (least - deep) / 0.15)))));
        }
        out = aside(c, out, t);
        // and not into a wall for it
        if (out != eye && !staging.stage.roomy(out) && staging.stage.roomy(eye)) for (int i = 1; i <= 8 && !staging.stage.roomy(out); i++) out = out.lerp(eye, i / 8.0);
        return out.subtract(eye);
    }

    /** As much of an excursion across the frame as is let be: all of a little one, and never more than to the edge of the safe part. */
    private static double kept(double x, double free) {
        double over = Math.abs(x) - free;
        return over <= 0 ? x : Math.signum(x) * (free + 0.34 * Math.tanh(over / 0.34));
    }

    /** The picture at a time of the scene; null before its first. */
    @Nullable
    Shot shot(float t, boolean shaken) {
        if (film.cuts.isEmpty() || first < 0) return null;
        Shot s = staging.camera(t, shaken);
        Film.Cut c = film.cut(t);
        if (s == null || c.on == null || pulls.isEmpty()) return s;
        float[] p = pulls.get(Mth.clamp((int) Math.floor(t) - first, 0, pulls.size() - 1));
        float k = Mth.lerp(Mth.clamp(t - (float) Math.floor(t), 0, 1), p[0], p[1]);
        Vec3 eyes = staging.bodyIn(c, c.on, t).eyesAt(), by = eyes.subtract(s.eye()).scale(1 - k);
        // nearer than it was to be, the lens opens: they stay as big as the shot says
        float lens = k >= 0.999F ? s.fov() : (float) Math.min(Math.max(82, s.fov()), Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(s.fov()) / 2) / Math.max(0.2, k))));
        Vec3[] w = ways.get(Mth.clamp((int) Math.floor(t) - first, 0, ways.size() - 1));
        Vec3 eye = s.eye().add(by), out = eye.add(w[0].lerp(w[1], Mth.clamp(t - Math.floor(t), 0, 1)));
        Shot x = new Shot(out, s.lookAt().add(by).add(out.subtract(eye)), lens, s.roll(), s.cut(), s.free(), s.exact());
        // one who leaps, or is thrown, goes some way across the frame; then the camera turns with them
        boolean arriving = c.move != null && (c.move.startsWith("whip") || c.move.startsWith("reveal"));
        if (c.placed() || arriving) return x;
        if (c.with != null) {
            // one of them goes out of it: the lens opens as far as will keep them both
            View v = View.of(x);
            double most = 0;
            for (String n : Staging.subjects(c)) {
                double[] q = here(n) ? v.project(staging.bodyIn(c, n, t).eyesAt()) : null;
                if (q != null) most = Math.max(most, Math.max(Math.abs(q[0]) / 0.84, Math.abs(q[1]) / 0.72));
            }
            double wide = 1 + 0.06 * Math.log1p(Math.exp(Math.min(40, (most - 1) / 0.06)));
            return new Shot(x.eye(), x.lookAt(), (float) Math.min(95, Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(lens) / 2) * wide))), x.roll(), x.cut(), x.free(), x.exact());
        }
        View v = View.of(new Shot(eye, s.lookAt().add(by), lens, 0, false));
        double[] at = v.project(c.thingOn(film) ? staging.bodyIn(c, c.on, t).part("middle") : eyes);
        if (at == null) return x;
        double px = kept(at[0], 0.4), py = kept(at[1], 0.3);
        if (px == at[0] && py == at[1] && out.distanceToSqr(eye) < 1e-9) return x;
        // (half of it by moving, half by turning)
        out = out.add(v.r().scale((at[0] - px) * 0.5 * at[2] * v.tanH())).add(v.u().scale((at[1] - py) * 0.5 * at[2] * v.tanV()));
        Shot a = Staging.aimed(out, eyes, lens, px, py, s.roll());
        return new Shot(a.eye(), a.lookAt(), lens, s.roll(), s.cut(), s.free(), s.exact());
    }
}
