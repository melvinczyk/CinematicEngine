package com.groid.cine.film;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.groid.cine.sim.Solid;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A live scene with nobody there: bodies that fight, talk, run or arrive as real ones might, by a number ({@code seed}) that makes each run another and the
 * same number the same again, on ground with things in the way; or a fight that was recorded in the game ({@code /cine record}). The {@link Director} films
 * it a tick at a time, seeing no further than the game would let it, and what it took is then a film like any other.
 */
final class Rehearsal implements Stage {
    /** The places it is played in, by turns. */
    static final List<String> GROUNDS = List.of("open", "pillars", "room", "trees");

    /** One of the cast, and all that became of them. */
    private static final int ALIVE = Integer.MIN_VALUE;

    private final class Body {
        final Film.Role role;
        final double height, eyes, width, head;
        final List<Stage.Body> real = new ArrayList<>();
        /** What the camera followed in each tick: from, to. */
        final List<Stage.Body[]> steady = new ArrayList<>();
        final Steady operator;
        Vec3 at, going = Vec3.ZERO;
        float yaw;
        double up;
        double health = 1;
        /** The tick of the scene they died on (one before it began too), and where that is among their places. */
        int struck = -99, hurt = -99, dead = ALIVE, laid = -1, wait;
        double round;
        boolean low;
        final List<int[]> marks = new ArrayList<>();

        Body(Film.Role r, Vec3 at, float yaw) {
            role = r;
            double[] s = FilmCheck.size(r);
            height = r.height > 0 ? r.height : s[0];
            eyes = r.eyes > 0 ? r.eyes : height * s[1] / s[0];
            width = r.width > 0 ? r.width : s[2];
            head = r.head > 0 ? r.head : height / com.groid.cine.sim.Subject.HEADS;
            this.at = at;
            this.yaw = yaw;
            operator = new Steady(now());
        }

        Stage.Body now() {
            Stage.Body b = new Stage.Body(at, yaw, height, eyes, width, head);
            return alive() ? b : b.fallen(t - dead);
        }

        boolean alive() { return dead == ALIVE; }

        void face(Vec3 to, float most) {
            Vec3 d = to.subtract(at);
            if (d.x * d.x + d.z * d.z > 1e-4) yaw += Mth.clamp(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-d.x, d.z)) - yaw), -most, most);
        }
    }

    final Film film;
    final long seed;
    final String kind, ground;
    final Solid set = new Solid();
    final Director director;
    final Staging staging;
    /** {@code "t what:who"}, as it happened. */
    final List<String> diary = new ArrayList<>();
    private final Map<String, Body> bodies = new LinkedHashMap<>();
    private final Map<String, Boolean> came = new HashMap<>();
    private final RandomSource random;
    private final boolean indoors;
    private int t, quiet;
    /** Ticks it has been going on for before the scene begins, for a scene that shows them again; and who has just fallen as it does. */
    private int before;
    @Nullable private String slain;
    private boolean close;
    @Nullable private final JsonObject take;
    private final Map<Film.Role, String> played = new HashMap<>();

    private Rehearsal(Film film, String kind, String ground, long seed, @Nullable JsonObject take) {
        this.film = film;
        this.kind = kind;
        this.ground = ground;
        this.seed = seed;
        this.take = take;
        random = RandomSource.create(seed * 7919 + 17);
        indoors = ground.equals("room");
        if (take == null) {
            build();
            people();
        } else recorded();
        for (Film.Cut c : film.live.pool) if (take == null && c.replay > 0 && c.when.stream().anyMatch(m -> m.what().equals("start"))) {
            before = 100;
            slain = List.of("fight", "duel").contains(kind) ? c.on : null;
        }
        staging = new Staging(film, this);
        director = new Director(film, staging, seed);
    }

    /** How a film would be rehearsed if it does not say. */
    static String kind(Film f) {
        if (f.live.rehearse != null) return f.live.rehearse;
        String all = f.live.pool.stream().map(c -> c.when.toString()).reduce("", String::concat) + f.live.until;
        if (all.contains("speaks")) return "talk";
        return all.contains("hurt") || all.contains("death") || all.contains("strike") ? "fight" : "arrive";
    }

    /** One run, all the way through. The film is read anew: it is written in as it is filmed. */
    static Rehearsal run(Film written, long seed, @Nullable String kind, @Nullable String ground, @Nullable JsonObject take) {
        Film f = Film.read(written.id, written.json);
        Rehearsal r = new Rehearsal(f, kind != null ? kind : kind(f), take != null ? "recorded" : ground != null ? ground : GROUNDS.get((int) (seed % GROUNDS.size())), seed, take);
        r.play();
        return r;
    }

    // ------------------------------------------------------------------ the ground

    private void block(String what, double x0, double y0, double z0, double x1, double y1, double z1) {
        Vec3 o = anchor();
        set.add(new Solid.Box(what, o.x + x0, o.y + y0, o.z + z0, o.x + x1, o.y + y1, o.z + z1, false));
    }

    private void build() {
        for (double[] b : film.set) block("the set", Math.min(-b[1], -b[4]), Math.min(b[2], b[5]), Math.min(b[0], b[3]), Math.max(-b[1], -b[4]), Math.max(b[2], b[5]), Math.max(b[0], b[3]));
        if (!film.set.isEmpty()) return;
        double big = size();
        switch (ground) {
            case "pillars" -> {
                for (int i = 0; i < 9; i++) {
                    double a = random.nextDouble() * Math.PI * 2, far = big * 2 + 3 + random.nextDouble() * 9, w = 1 + random.nextInt(2);
                    double x = beside(Math.floor(Math.cos(a) * far)), z = Math.floor(Math.sin(a) * far);
                    block("a pillar", x, 0, z, x + w, 3 + random.nextInt(5), z + w);
                }
            }
            case "room" -> {
                double w = Math.ceil(Math.max(8, big * 4) + random.nextInt(4)), d = kind.equals("chase") ? 70 : Math.ceil(Math.max(kind.equals("arrive") ? 16 : 8, big * 4) + random.nextInt(5)), h = Math.ceil(Math.max(5, big * 1.9));
                block("a wall", -w - 1, 0, -d, -w, h, d);
                block("a wall", w, 0, -d, w + 1, h, d);
                block("a wall", -w, 0, -d - 1, w, h, -d);
                block("a wall", -w, 0, d, w, h, d + 1);
                block("the ceiling", -w, h, -d, w, h + 1, d);
            }
            case "trees" -> {
                for (int i = 0; i < 15; i++) {
                    double a = random.nextDouble() * Math.PI * 2, far = big * 2 + 3 + random.nextDouble() * 14;
                    double x = beside(Math.floor(Math.cos(a) * far)), z = Math.floor(Math.sin(a) * far);
                    block("a trunk", x, 0, z, x + 1, 6, z + 1);
                    block("leaves", x - 2, 4, z - 2, x + 3, 7, z + 3);
                }
            }
            default -> { }
        }
    }

    /** Those who walk in have a way in. */
    private double beside(double x) { return kind.equals("arrive") && Math.abs(x) < 5 ? x < 0 ? x - 5 : x + 5 : x; }

    /** The tallest of them, against a person. */
    private double size() {
        double h = 1;
        for (Film.Role r : film.cast.values()) h = Math.max(h, (r.height > 0 ? r.height : FilmCheck.size(r)[0]) / 2);
        return Math.min(h, 8);
    }

    private void people() {
        int n = 0, all = film.cast.size();
        for (Film.Role r : film.cast.values()) {
            // those who need not be there are not, in some runs
            if (r.optional && random.nextInt(3) == 0) {
                came.put(r.name, false);
                continue;
            }
            Vec3 at;
            float yaw;
            double side = n - (all - 1) / 2.0;
            switch (kind) {
                case "arrive" -> {
                    at = anchor().add(-side * 1.7, 0, -9 - random.nextDouble() * 1.5);
                    yaw = 0;
                }
                case "chase" -> {
                    at = anchor().add((random.nextDouble() - 0.5) * (n > 0 ? 3 : 0), 0, -12 - n * 3.5);
                    yaw = 0;
                }
                default -> {
                    double a = n * Math.PI * 2 / Math.max(2, all) + (random.nextDouble() - 0.5) * 0.3, far = kind.equals("talk") ? 1.25 : 2.2 + size();
                    at = anchor().add(-Math.sin(a) * far, 0, Math.cos(a) * far);
                    yaw = (float) Math.toDegrees(a) + 180;
                }
            }
            Body b = new Body(r, at, yaw);
            b.wait = 20 + random.nextInt(30);
            b.round = random.nextBoolean() ? 1 : -1;
            bodies.put(r.name, b);
            n++;
        }
    }

    /** The cast, by the order they were recorded in. */
    private void recorded() {
        JsonArray who = take.getAsJsonArray("cast");
        int n = 0;
        for (Film.Role r : film.cast.values()) {
            if (n >= who.size()) {
                came.put(r.name, false);
                continue;
            }
            JsonObject o = who.get(n).getAsJsonObject();
            r.height = o.get("height").getAsDouble();
            r.eyes = o.get("eyes").getAsDouble();
            r.width = o.get("width").getAsDouble();
            Body b = new Body(r, Vec3.ZERO, 0);
            bodies.put(r.name, b);
            follow(b, n++, 0);
        }
        for (var e : take.getAsJsonArray("blocks")) {
            JsonArray a = e.getAsJsonArray();
            block("a block", a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble(), a.get(3).getAsDouble(), a.get(4).getAsDouble(), a.get(5).getAsDouble());
        }
    }

    private void follow(Body b, int n, int at) {
        JsonArray ticks = take.getAsJsonArray("ticks");
        JsonArray p = ticks.get(Math.min(at, ticks.size() - 1)).getAsJsonArray().get(n).getAsJsonArray();
        b.at = anchor().add(p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble());
        b.yaw = p.get(3).getAsFloat();
    }

    // ------------------------------------------------------------------ the action

    private void happens(String what, String who) {
        if (t < 0) return;
        diary.add(t + " " + what + (who.isEmpty() ? "" : ":" + who));
        director.happened(what, who, t);
        if (!List.of("start", "end", "calm", "apart").contains(what)) quiet = 0;
        for (Film.Moment m : film.live.until) if (m.is(what, who) && !director.ended() && t >= film.live.least) finish();
    }

    private void finish() {
        if (director.ended()) return;
        diary.add(t + " end");
        director.happened("end", "", t);
    }

    private void play() {
        for (t = -before; t < 0; t++) {
            act();
            // (they come together for it)
            if (t == -24 && slain != null) for (Body b : bodies.values()) if (!b.role.name.equals(slain)) b.wait = 0;
            if (t == -1 && slain != null && bodies.containsKey(slain)) last(bodies.get(slain));
            for (Body b : bodies.values()) b.real.add(b.now());
        }
        for (Body b : bodies.values()) {
            b.real.add(b.now());
            b.steady.add(new Stage.Body[]{b.now(), b.now()});
        }
        happens("start", "");
        for (t = 0; t < film.length; t++) {
            if (t > 0) {
                if (take != null) replayed();
                else if (!director.ended() || !kind.equals("arrive")) act();
                for (Body b : bodies.values()) {
                    b.real.add(b.now());
                    b.operator.tick(b.now());
                    b.steady.add(new Stage.Body[]{b.operator.was, b.operator.now});
                }
            }
            if (++quiet == film.live.calm) happens("calm", "");
            // (a scene that waits for nothing waits for the calm)
            if (!director.ended() && (t >= film.live.most - film.live.linger || take != null && t >= take.getAsJsonArray("ticks").size() - film.live.linger || film.live.until.isEmpty() && quiet >= film.live.calm && t >= film.live.least)) finish();
            if (director.tick(t)) for (Body b : bodies.values()) {
                Stage.Body was = b.real.get(Math.max(0, t - 1 + before));
                b.operator.snap(was, b.now());
                b.steady.set(t, new Stage.Body[]{was, b.now()});
            }
        }
        Film.Cut last = director.now();
        if (last != null) last.to = Math.max(last.from + 1, film.length);
    }

    private void replayed() {
        int n = 0;
        for (Body b : bodies.values()) follow(b, n++, t);
        for (var e : take.getAsJsonArray("events")) {
            JsonArray a = e.getAsJsonArray();
            if (a.get(0).getAsInt() != t) continue;
            int i = a.get(2).getAsInt(), k = 0;
            for (Body b : bodies.values()) if (k++ == i) {
                mark(b, a.get(1).getAsString());
                happens(a.get(1).getAsString(), b.role.name);
            }
        }
    }

    private void mark(Body b, String what) {
        // (its count of ticks as it is put away at the end of this one)
        int t = b.real.size();
        if (what.equals("strike")) b.struck = t;
        else if (what.equals("hurt")) b.hurt = t;
        else if (what.equals("death")) {
            b.laid = t;
            b.dead = this.t;
        }
        b.marks.add(new int[]{t, b.struck, b.hurt, b.laid});
    }

    private void act() {
        List<Body> all = new ArrayList<>(bodies.values());
        for (Body b : all) {
            if (!b.alive()) continue;
            switch (kind) {
                case "talk" -> talk(b, all);
                case "arrive" -> arrive(b, all);
                case "chase" -> chase(b, all);
                default -> fight(b, all);
            }
        }
        for (String s : film.live.signals) if (t == film.live.most / 4 + (s.hashCode() & 31) || t == film.live.most / 2 + (s.hashCode() & 31)) happens(s, all.isEmpty() ? "" : all.get(0).role.name);
        for (Body b : all) {
            move(b);
            if (b.low || b.health >= 0.34 || !b.alive()) continue;
            b.low = true;
            happens("low", b.role.name);
        }
        if (all.size() > 1) {
            double d = all.get(0).at.distanceTo(all.get(1).at) - (all.get(0).width + all.get(1).width) / 2;
            if (!close && d < 2.5) happens("near", all.get(0).role.name);
            if (close && d > 7) happens("apart", all.get(0).role.name);
            close = close ? d <= 7 : d < 2.5;
        }
    }

    private void fight(Body b, List<Body> all) {
        Body foe = null;
        // the first of them against the rest; a second only fights the first
        for (Body o : all) if (o != b && o.alive() && (b == all.get(0) || o == all.get(0)) && (foe == null || o.at.distanceTo(b.at) < foe.at.distanceTo(b.at))) foe = o;
        if (foe == null) {
            b.going = b.going.scale(0.6);
            return;
        }
        Vec3 d = foe.at.subtract(b.at).multiply(1, 0, 1);
        double reach = (b.width + foe.width) / 2 + 1.4, far = d.length(), pace = 0.19 + 0.02 * random.nextDouble();
        Vec3 to = far < 1e-3 ? Vec3.ZERO : d.scale(1 / far), across = new Vec3(-to.z, 0, to.x);
        b.face(foe.at, 22);
        boolean thrown = t - b.hurt < 7;
        if (thrown) b.going = b.going.scale(0.86);
        else if (b.wait-- > 0) {
            // round each other, a little in, a little out
            double want = reach + 1.6, in = Mth.clamp((far - want) * 0.06, -0.1, pace);
            if (random.nextInt(40) == 0) b.round = -b.round;
            b.going = b.going.lerp(across.scale(b.round * 0.1).add(to.scale(in)), 0.3);
            if (random.nextInt(90) == 0) leap(b);
        } else if (far > reach) {
            b.going = b.going.lerp(to.scale(pace * 1.45), 0.35);
            if (far > reach + 2 && random.nextInt(25) == 0) leap(b);
        } else if (t - b.struck > 12) {
            b.struck = t;
            mark(b, "strike");
            happens("strike", b.role.name);
            b.wait = 16 + random.nextInt(34);
            if (random.nextInt(4) > 0 && t - foe.hurt > 10) hit(foe, to, b.height / Math.max(1, foe.height));
        }
    }

    private void hit(Body foe, Vec3 way, double weight) {
        foe.hurt = t;
        mark(foe, "hurt");
        foe.health -= (0.07 + 0.08 * random.nextDouble()) * Mth.clamp(weight, 0.4, 1.6) * 340 / film.live.most;
        boolean mortal = film.live.until.stream().anyMatch(m -> m.what().equals("death") && (m.who() == null || m.who().equals(foe.role.name)));
        if (mortal && t > film.live.most * (0.45 + 0.3 * ((seed * 31 % 10) / 10.0))) foe.health = 0;
        else foe.health = Math.max(foe.health, 0.05);
        double hard = 0.42 * Mth.clamp(weight, 0.15, 1.8);
        foe.going = way.scale(hard);
        foe.up = Math.max(foe.up, 0.3 * Mth.clamp(weight, 0.1, 1.5));
        happens("hurt", foe.role.name);
        if (foe.health > 0) return;
        mark(foe, "death");
        happens("death", foe.role.name);
    }

    /** The blow the scene begins on: whoever is nearest strikes, and it is the last. */
    private void last(Body foe) {
        for (Body b : bodies.values()) {
            if (b == foe) continue;
            Vec3 way = foe.at.subtract(b.at).multiply(1, 0, 1);
            b.face(foe.at, 360);
            b.struck = t - 3;
            b.marks.add(new int[]{b.real.size() - 3, b.real.size() - 3, b.hurt, b.laid});
            foe.going = way.normalize().scale(0.45);
            foe.up = 0.3;
            break;
        }
        foe.hurt = foe.dead = t;
        foe.health = 0;
        foe.marks.add(new int[]{foe.real.size(), foe.struck, foe.real.size(), foe.real.size()});
    }

    private void leap(Body b) {
        if (b.at.y > anchor().y + 0.01 || b.height > 4) return;
        b.up = 0.42;
        happens("leap", b.role.name);
    }

    private int turn = -1, until = 25;

    private void talk(Body b, List<Body> all) {
        if (b != all.get(0)) return;
        if (t >= until) {
            turn = all.size() < 2 ? 0 : (turn + 1 + random.nextInt(all.size() - 1)) % all.size();
            until = t + 35 + random.nextInt(50);
            // and then nobody has anything more to say
            if (t < film.live.most * 0.7) happens("speaks", all.get(turn).role.name);
        }
        for (Body o : all) {
            o.face(all.get(turn < 0 || all.get(turn) == o ? (all.indexOf(o) + 1) % all.size() : turn).at, 5);
            if (random.nextInt(200) == 0) o.going = new Vec3(random.nextDouble() - 0.5, 0, random.nextDouble() - 0.5).scale(0.12);
            o.going = o.going.scale(0.93);
        }
    }

    private void arrive(Body b, List<Body> all) {
        double left = anchor().z - b.at.z;
        b.going = new Vec3(0, 0, Mth.clamp(left * 0.08, 0, 0.14 + (b.role.name.hashCode() & 3) * 0.004));
        b.yaw = (float) Mth.rotLerp(0.1F, b.yaw, 0);
    }

    private void chase(Body b, List<Body> all) {
        int n = all.indexOf(b);
        Vec3 to;
        if (n == 0) to = new Vec3(Math.sin(t * 0.045 + seed), 0, 1).normalize();
        else {
            to = all.get(0).at.subtract(b.at).multiply(1, 0, 1);
            if (to.length() < 2.2) {
                if (t - b.struck > 25) {
                    b.struck = t;
                    mark(b, "strike");
                    happens("strike", b.role.name);
                    if (random.nextBoolean()) hit(all.get(0), to.normalize(), 1);
                }
                to = to.scale(0.5);
            } else to = to.normalize();
        }
        b.going = b.going.lerp(to.scale(n == 0 ? 0.24 : 0.25), 0.2);
        b.face(b.at.add(b.going.scale(20)), 18);
        if (random.nextInt(50) == 0) leap(b);
    }

    private void move(Body b) {
        if (!b.alive()) b.going = b.going.scale(0.7);
        double floor = anchor().y, half = b.width / 2;
        b.up = b.at.y > floor || b.up > 0 ? b.up - 0.08 : 0;
        Vec3 to = new Vec3(b.at.x + b.going.x, Math.max(floor, b.at.y + b.up), b.at.z + b.going.z);
        if (to.y <= floor) b.up = 0;
        // round what is in the way
        for (Solid.Box x : set.near(b.at.add(0, 0.5, 0), to.add(0, 0.5, 0))) {
            if (to.y >= x.y1() || to.y + Math.min(b.height, 2) <= x.y0()) continue;
            double l = to.x - (x.x0() - half), r = x.x1() + half - to.x, n = to.z - (x.z0() - half), f = x.z1() + half - to.z;
            if (l <= 0 || r <= 0 || n <= 0 || f <= 0) continue;
            double m = Math.min(Math.min(l, r), Math.min(n, f));
            to = m == l ? new Vec3(x.x0() - half, to.y, to.z) : m == r ? new Vec3(x.x1() + half, to.y, to.z) : m == n ? new Vec3(to.x, to.y, x.z0() - half) : new Vec3(to.x, to.y, x.z1() + half);
        }
        // nor through each other
        for (Body o : bodies.values()) {
            if (o == b || !o.alive() || !b.alive()) continue;
            Vec3 d = to.subtract(o.at).multiply(1, 0, 1);
            double gap = half + o.width / 2;
            if (d.length() < gap && d.length() > 1e-3) to = to.add(d.normalize().scale((gap - d.length()) * 0.5));
        }
        b.at = to;
    }

    // ------------------------------------------------------------------ as a stage

    @Override
    public Vec3 anchor() { return new Vec3(0.5, 64, 0.5); }

    @Override
    public float yaw() { return 0; }

    @Override
    public boolean here(Film.Role r) { return !came.containsKey(r.name); }

    @Override
    public boolean gone(Film.Role r) {
        Body b = bodies.get(r.name);
        return b != null && !b.alive() && t - b.dead > LiveWorld.LEFT;
    }

    /** The world is drawn a tick behind itself, between the last it knows and the one before: so is this. */
    @Override
    @Nullable
    public Stage.Body real(Film.Role r, float time) {
        Body b = bodies.get(r.name);
        return b == null || b.real.isEmpty() ? null : at(b.real, time - 1 + before);
    }

    @Override
    @Nullable
    public Stage.Body steady(Film.Role r, float time) {
        Body b = bodies.get(r.name);
        if (b == null || b.steady.isEmpty()) return null;
        int i = Mth.clamp((int) Math.floor(time), 0, b.steady.size() - 1);
        Stage.Body[] two = b.steady.get(i);
        return Steady.between(two[0], two[1], Mth.clamp(time - i, 0, 1));
    }

    private static Stage.Body at(List<Stage.Body> l, double t) {
        int i = Mth.clamp((int) Math.floor(t), 0, l.size() - 1);
        return Steady.between(l.get(i), l.get(Math.min(l.size() - 1, i + 1)), Mth.clamp(t - i, 0, 1));
    }

    @Override
    @Nullable
    public Stage.Body past(Film.Role r, double tick) {
        Body b = bodies.get(r.name);
        return b == null ? null : at(b.real, tick);
    }

    @Override
    public double now() { return t + before; }

    @Override
    public double[] size(Film.Role r) { return FilmCheck.size(r); }

    @Override
    public double reach(Vec3 from, Vec3 to) { return Math.min(set.reach(from, to), to.y < anchor().y ? Math.max(0, (from.y - anchor().y) / (from.y - to.y)) : 1); }

    @Override
    public boolean roomy(Vec3 eye) { return set.camera(eye, 0.25, List.of(), java.util.Set.of()) == null && eye.y > anchor().y + 0.15; }

    /** How tall they stand. */
    double tall(String who) { return bodies.containsKey(who) ? bodies.get(who).height : 1.8; }

    /** For the pictures: ticks since they struck, were hurt, fell, at a tick of the stage's (a large number: never). */
    int[] doing(String who, double tick) {
        int[] now = {999, 999, 999};
        Body b = bodies.get(who);
        if (b != null) for (int[] m : b.marks) if (m[0] <= tick) for (int i = 0; i < 3; i++) now[i] = m[i + 1] < 0 ? 999 : (int) tick - m[i + 1];
        return now;
    }

    String title() { return String.format(java.util.Locale.ROOT, "run %d, %s, %s", seed, kind, ground); }
}
