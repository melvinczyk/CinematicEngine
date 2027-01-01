package com.groid.cine.film;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.groid.cine.client.Shot;
import com.groid.cine.sim.Beat;
import com.groid.cine.sim.Critic;
import com.groid.cine.sim.SimScene;
import com.groid.cine.sim.Simulator;
import com.groid.cine.sim.Solid;
import com.groid.cine.sim.Subject;
import com.groid.cine.sim.Take;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Films a {@link Film} with nobody watching and has the critic ({@link Simulator}) say what is wrong with it, and which field puts it right. */
public final class FilmCheck {
    private FilmCheck() {}

    /** What the critic found. */
    public record Result(Simulator.Result run, List<String> notes) {
        public boolean passes() { return run.passes(); }

        /** Every finding, a line each, the failures first, each with what to do about it. */
        public List<String> lines() {
            List<String> l = new ArrayList<>();
            for (Critic.Severity s : Critic.Severity.values()) for (Critic.Finding f : run.critic().of(s)) {
                String fix = FIXES.get(f.rule());
                l.add(s + " " + f.line() + (fix == null || s == Critic.Severity.NOTE ? "" : "\n     fix: " + fix));
            }
            for (String n : notes) l.add("NOTE " + n);
            return l;
        }
    }

    /** What to change in the file, by the critic's rule. */
    static final Map<String, String> FIXES = new HashMap<>();

    static {
        FIXES.put("cam.inside", "another \"angle\" or a higher \"tilt\", a closer \"size\", or a narrower \"lens\"; in the open on purpose: \"free\": true");
        FIXES.put("cam.vertical", "bring \"tilt\" (or \"eye\") off the vertical");
        FIXES.put("cam.roll", "drop \"roll\", or if it is meant add \"dutch\" to \"tags\"");
        FIXES.put("cam.speed", "a longer \"for\", or a smaller \"amount\"");
        FIXES.put("cam.turn", "a longer \"for\", a smaller \"amount\", or stand farther off");
        FIXES.put("cam.sway", "less \"handheld\" (0 in a close-up); a camera put by \"eye\" off somebody's head goes where the head goes: put it off their \"feet\"");
        FIXES.put("cam.jerk", "\"ease\": \"inout\" (or \"smooth\" keys: no \"ease\" on a path's keys)");
        FIXES.put("cam.dead", "leave \"float\" at 1, or give it a \"move\"");
        FIXES.put("comp.frame", "a wider \"size\", or \"place\": \"center\"; somebody who walks out of it needs a wider shot or one of their own");
        FIXES.put("comp.edge", "\"place\" nearer the middle");
        FIXES.put("comp.headroom", "leave out the height in \"place\" (the eyes go on the upper third by themselves)");
        FIXES.put("comp.lookroom", "\"place\" them on the other side, the way they look open before them");
        FIXES.put("comp.balance", "a wider \"angle\", or add \"dominant\" to \"tags\" if one is meant to loom");
        FIXES.put("comp.centre", "leave out \"place\", or say \"left\" or \"right\"");
        FIXES.put("sight.primary", "another \"angle\" or \"shoulder\", or move whoever stands between (\"at\")");
        FIXES.put("sight.others", "another \"angle\" or \"shoulder\", or move whoever stands between (\"at\")");
        FIXES.put("cont.jump", "a \"walk\" or a \"fall\" with more time");
        FIXES.put("cont.direction", "an \"angle\" on the same side as the shot before: keep its sign (right is +, left is -)");
        FIXES.put("cont.line", "an \"angle\" on the same side of the two of them as the shot before");
        FIXES.put("cont.eyeline", "for two who talk: \"over\" each other's shoulder, which keeps the side by itself");
        FIXES.put("cut.jump", "change \"size\" by a step or more, or \"angle\" by 30 degrees; or ease into it with \"blend\"");
        FIXES.put("edit.thirty", "change \"size\" by a step, or \"angle\" by 30 degrees");
        FIXES.put("edit.length", "a longer (or shorter) \"for\"; leave it out and the shot lasts as long as its lines");
        FIXES.put("edit.asl", "split the long shots, or give the short ones time");
        FIXES.put("edit.rhythm", "vary \"for\": a long one, then short ones");
        FIXES.put("edit.variety", "vary \"size\"");
        FIXES.put("edit.angles", "give a shot or two a \"tilt\" (+ from below: power; - from above: small)");
        FIXES.put("edit.static", "give some shots a \"move\"");
        FIXES.put("edit.establish", "open on \"size\": \"establishing\" or \"wide\"");
        FIXES.put("edit.line_cut", "end the shot after the line: leave out its \"for\"");
        FIXES.put("edit.reaction", "hold on whoever hears it a moment longer");
        FIXES.put("act.speaker", "show whoever speaks, or say it is meant: \"offscreen\": true");
        FIXES.put("size.intent", "leave \"size\" to its name, or change the \"lens\" and \"to\"");
        FIXES.put("floor", "a higher \"eye\", or \"free\": true if the ground is not there");
    }

    // ------------------------------------------------------------------ stages

    /** {@code [height, width]} of the vanilla mobs. */
    private static Map<String, double[]> sizes;

    private static synchronized Map<String, double[]> sizes() {
        if (sizes != null) return sizes;
        Map<String, double[]> m = new HashMap<>();
        try (Reader r = new InputStreamReader(FilmCheck.class.getResourceAsStream("/data/cinematicengine/mob_sizes.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(r).getAsJsonObject().entrySet()) {
                JsonArray a = e.getValue().getAsJsonArray();
                m.put(e.getKey(), new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble()});
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return sizes = m;
    }

    static double[] size(Film.Role r) {
        double[] s = r.entity == null ? null : sizes().get(r.entity.contains(":") ? r.entity : "minecraft:" + r.entity);
        return s == null ? new double[]{1.8, 1.62, 0.6} : new double[]{s[0], s[0] * 0.87, s[1]};
    }

    /** A bare floor, its real bodies standing where the file says to take them to be. */
    private record Floor() implements Stage {
        @Override
        public Vec3 anchor() { return new Vec3(0.5, 64, 0.5); }

        @Override
        public float yaw() { return 0; }

        @Override
        public Body real(Film.Role r, float time) { return null; }

        @Override
        public double[] size(Film.Role r) { return FilmCheck.size(r); }
    }

    /** The film on a bare floor (and its own {@code "set"}): what the tool checks, with no game. */
    public static Result bare(Film f) {
        List<String> notes = new ArrayList<>();
        for (Film.Role r : f.cast.values()) {
            if (r.height > 0 || r.kind == Film.Kind.VIEWER || r.player != null || r.skin != null) continue;
            if (r.entity == null) notes.add("cast." + r.name + ": taken to be as big as a player: give its \"height\" (and \"width\") and it is checked as it is");
            else if (!sizes().containsKey(r.entity.contains(":") ? r.entity : "minecraft:" + r.entity)) notes.add("cast." + r.name + ": the size of " + r.entity + " is only known in the game, and taken as a player's here: give its \"height\" (and \"width\")");
        }
        Staging s = new Staging(f, new Floor());
        Solid set = new Solid();
        for (double[] b : f.set) {
            Vec3 p = s.place(Place.at(b[0], b[1], b[2]), 0, "feet"), q = s.place(Place.at(b[3], b[4], b[5]), 0, "feet");
            set.add(new Solid.Box("the set", Math.min(p.x, q.x), Math.min(p.y, q.y), Math.min(p.z, q.z), Math.max(p.x, q.x), Math.max(p.y, q.y), Math.max(p.z, q.z), false));
        }
        return run(f, s, set, s.stage.anchor().y, notes);
    }

    /** The film here, among these blocks, about this body. */
    public static Result in(Film f, ServerLevel level, Vec3 anchor, float yaw, @Nullable Entity subject) {
        Stage here = new Stage() {
            @Override
            public Vec3 anchor() { return anchor; }

            @Override
            public float yaw() { return yaw; }

            @Override
            @Nullable
            public Body real(Film.Role r, float time) {
                if (r.kind != Film.Kind.SUBJECT || subject == null) return null;
                double h = r.height > 0 ? r.height : subject.getBbHeight();
                return new Body(subject.position(), subject instanceof LivingEntity l ? l.yBodyRot : subject.getYRot(), h, r.eyes > 0 ? r.eyes : subject.getEyeHeight() * h / subject.getBbHeight(),
                        r.width > 0 ? r.width : subject.getBbWidth(), r.head > 0 ? r.head : h / Subject.HEADS);
            }

            @Override
            public double[] size(Film.Role r) {
                if (r.entity == null) return FilmCheck.size(r);
                var t = net.minecraft.world.entity.EntityType.byString(r.entity);
                return t.isEmpty() ? FilmCheck.size(r) : new double[]{t.get().getHeight(), t.get().getHeight() * 0.87, t.get().getWidth()};
            }

            @Override
            public Vec3 ground(Vec3 p) {
                for (int y = BlockPos.containing(p.add(0, 1.5, 0)).getY(), low = y - 8; y > low; y--) {
                    BlockPos at = BlockPos.containing(p.x, y, p.z);
                    var shape = level.getBlockState(at).getCollisionShape(level, at);
                    if (!shape.isEmpty()) return new Vec3(p.x, y + shape.max(net.minecraft.core.Direction.Axis.Y), p.z);
                }
                return p;
            }
        };
        Staging s = new Staging(f, here);
        // the blocks round everywhere the camera goes, and between it and what it films
        Solid set = new Solid();
        Set<BlockPos> asked = new HashSet<>();
        for (float t = 0; t < f.length; t += 2) {
            Shot shot = s.camera(t, false);
            if (shot == null) continue;
            Vec3 to = shot.lookAt().subtract(shot.eye());
            int n = (int) Math.min(64, Math.ceil(to.length()));
            for (int i = 0; i <= n; i++) {
                BlockPos mid = BlockPos.containing(shot.eye().add(to.scale(i / (double) Math.max(1, n))));
                for (BlockPos p : BlockPos.betweenClosed(mid.offset(-1, -1, -1), mid.offset(1, 1, 1))) {
                    if (!asked.add(p.immutable()) || !level.isLoaded(p)) continue;
                    var state = level.getBlockState(p);
                    var shape = state.getCollisionShape(level, p);
                    if (shape.isEmpty()) continue;
                    var b = shape.bounds().move(p);
                    set.add(new Solid.Box(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()) + " at " + p.toShortString(), b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, !state.canOcclude()));
                }
            }
        }
        return run(f, s, set, Double.NEGATIVE_INFINITY, new ArrayList<>());
    }

    private static Result run(Film f, Staging s, Solid set, double floor, List<String> notes) {
        try {
            return new Result(new Simulator(new Scene(f, s, set, floor, t -> s.camera(t, false))).noFrames().run(), notes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------ a live scene, rehearsed

    /** What a live scene came to in one run. */
    record Run(Rehearsal as, Simulator.Result found, double seen, int asked, int shown) {
        /** How bad it was: what fails, then what could be better, then what was missed. */
        double bad() { return found.critic().of(Critic.Severity.FAIL).size() * 10 + found.critic().of(Critic.Severity.WARN).size() + (1 - seen) * 60 + (asked - shown) * 4; }
    }

    /** What a live scene came to in many. */
    record Runs(List<Run> runs) {
        Run worst() { return runs.stream().max(java.util.Comparator.comparingDouble(Run::bad)).orElseThrow(); }

        double seen() { return runs.stream().mapToDouble(Run::seen).average().orElse(0); }

        int asked() { return runs.stream().mapToInt(Run::asked).sum(); }

        int shown() { return runs.stream().mapToInt(Run::shown).sum(); }

        /** It is filmed well whatever happens: nothing is wrong for more than a hundredth of the time, or at more than a tenth of the cuts, its subject is nearly always seen, and what matters is shown. */
        boolean passes() { return lines().stream().noneMatch(l -> l.startsWith("FAIL")); }

        /** What was found, by how many of the runs it was found in. */
        List<String> lines() {
            List<String> l = new ArrayList<>();
            int n = runs.size();
            if (seen() < 0.9) l.add(String.format(java.util.Locale.ROOT, "FAIL [live.seen] the subject is seen %.0f%% of the time: 90%% at least\n     fix: more shots with no \"when\", from more than one size; fewer fixed \"angle\"s", seen() * 100));
            if (asked() > 0 && shown() < asked() * 0.8) l.add(String.format(java.util.Locale.ROOT, "FAIL [live.missed] %d of %d great moments got a shot\n     fix: a shorter \"least\" on the other shots, or another shot \"when\" it happens", shown(), asked()));
            Map<String, List<Object[]>> by = new java.util.TreeMap<>();
            for (Run r : runs) for (Critic.Finding f : r.found.critic().findings())
                if (f.severity() != Critic.Severity.NOTE) by.computeIfAbsent(f.severity() + " " + f.rule(), k -> new ArrayList<>()).add(new Object[]{r, f});
            double frames = runs.stream().mapToDouble(r -> r.as.film.length * 2).sum(), cuts = runs.stream().mapToDouble(r -> r.as.film.cuts.size()).sum();
            for (var e : by.entrySet()) {
                long in = e.getValue().stream().map(x -> x[0]).distinct().count();
                boolean fail = e.getKey().startsWith("FAIL");
                String rule = e.getKey().substring(5);
                // what lasts is judged by how long it is on the screen, what is a matter of the cut by how many of the cuts: a frame in a minute is the luck of it
                boolean lasts = rule.startsWith("cam.") || List.of("comp.frame", "sight.primary", "cont.jump", "floor").contains(rule);
                double share = e.getValue().stream().mapToDouble(x -> ((Critic.Finding) x[1]).count()).sum() / (lasts ? frames : cuts);
                String sev = fail && share > (lasts ? 0.01 : 0.1) ? "FAIL" : fail && share > (lasts ? 0.003 : 0.03) || !fail && in * 3 > n ? "WARN" : "NOTE";
                Object[] x = e.getValue().get(0);
                Critic.Finding f = (Critic.Finding) x[1];
                String fix = FIXES.get(f.rule());
                l.add(sev + String.format(java.util.Locale.ROOT, " %.1f%% of the %s, in %d of %d runs: ", share * 100, lasts ? "time" : "cuts", in, n) + f.line() + "  [" + ((Run) x[0]).as.title() + "]"
                        + (fix == null || sev.equals("NOTE") ? "" : "\n     fix: " + fix));
            }
            l.sort(java.util.Comparator.comparingInt(s -> s.startsWith("FAIL") ? 0 : s.startsWith("WARN") ? 1 : 2));
            return l;
        }

        /** How it was cut, in numbers. */
        String table() {
            double shots = 0, secs = 0, shortest = 1e9;
            Map<String, Integer> taken = new java.util.LinkedHashMap<>();
            for (Film.Cut c : runs.get(0).as.film.live.pool) taken.put(c.name, 0);
            for (Run r : runs) for (Film.Cut c : r.as.film.cuts) {
                shots++;
                secs += c.ticks() / 20.0;
                if (c.to < r.as.film.length) shortest = Math.min(shortest, c.ticks() / 20.0);
                taken.merge(c.of.name, 1, Integer::sum);
            }
            StringBuilder b = new StringBuilder(String.format(java.util.Locale.ROOT, "%d runs (%s), %.1f s and %.1f shots each, %.1f s a shot (shortest %.1f); subject seen %.1f%%; %d of %d great moments shown%n", runs.size(),
                    runs.get(0).as.kind, secs / runs.size(), shots / runs.size(), secs / shots, shortest, seen() * 100, shown(), asked()));
            for (var e : taken.entrySet()) b.append(String.format(java.util.Locale.ROOT, "%6.1f  a run: %s%s%n", e.getValue() / (double) runs.size(), e.getKey(), e.getValue() == 0 ? "   (never taken)" : ""));
            return b.toString();
        }
    }

    /** One rehearsal of a live scene, looked at by the critic. */
    static Run rehearse(Film f, long seed, @Nullable String kind, @Nullable String ground, @Nullable com.google.gson.JsonObject take) {
        Rehearsal r = Rehearsal.run(f, seed, kind, ground, take);
        Scene s = new Scene(r.film, r.staging, r.set, r.anchor().y, t -> r.director.shot(t, false));
        try {
            Simulator.Result found = new Simulator(s).style(live()).noFrames().run();
            int all = 0, seen = 0;
            for (float t = 0; t < r.film.length; t += 2) {
                Film.Cut c = r.film.cut(t);
                if (c.on == null || c.move != null && (c.move.startsWith("whip") || c.move.startsWith("reveal")) && c.through(t) < 0.6) continue;
                Take k = new Take(0, 1, "", Take.Size.ANY, null, null, c.over == null ? Set.of() : Set.of("see:" + c.over));
                all++;
                var x = com.groid.cine.sim.Sample.look(com.groid.cine.sim.View.of(r.director.shot(t, false)), s.subjects(t).get(c.on), r.set, s.bodies(t), k);
                if (x.onScreen(1) && x.hiddenBy() == null) seen++;
            }
            return new Run(r, found, all == 0 ? 1 : seen / (double) all, r.director.asked, r.director.shown);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What is asked of a camera that follows what it cannot foresee: it may move faster, and lose somebody behind a passing body for a moment longer. */
    private static Critic.Style live() {
        Critic.Style s = new Critic.Style();
        s.blink = 10;
        s.speed = 1.1;
        s.turn = 10;
        s.jerk = 0.2;
        s.frame = 0.97;
        return s;
    }

    /** Many rehearsals, as many at once as there is room for. */
    static Runs rehearse(Film f, int runs, @Nullable String kind, @Nullable String ground, @Nullable com.google.gson.JsonObject take) {
        int cores = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        var pool = java.util.concurrent.Executors.newFixedThreadPool(cores);
        try {
            List<java.util.concurrent.Future<Run>> l = new ArrayList<>();
            for (int i = 0; i < runs; i++) {
                long seed = i;
                l.add(pool.submit(() -> rehearse(f, seed, kind, ground, take)));
            }
            List<Run> out = new ArrayList<>();
            for (var x : l) out.add(x.get());
            return new Runs(out);
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException("a rehearsal failed", e.getCause() == null ? e : e.getCause());
        } finally {
            pool.shutdown();
        }
    }

    static Staging staging(Film f) { return new Staging(f, new Floor()); }

    // ------------------------------------------------------------------ as the simulator sees it

    private record Scene(Film film, Staging s, Solid set, double floor, java.util.function.Function<Float, Shot> camera) implements SimScene {
        @Override
        public String name() { return film.id; }

        @Override
        public int end() { return film.length; }

        @Override
        public List<Take> takes() {
            List<Take> l = new ArrayList<>();
            for (Film.Cut c : film.cuts) {
                Set<String> tags = new HashSet<>(c.tags);
                if (c.pov != null) {
                    tags.add("pov");
                    tags.add("see:" + c.pov);
                }
                if (c.over != null) tags.add("dominant");
                if (c.first.roll != null && Math.abs(c.first.roll) > 3) tags.add("dutch");
                if (c.drift == 0 && c.handheld == 0) tags.add("locked");
                // a size the shot was given by name is held to; one that changes, or was given in blocks, is what it is
                boolean named = c.first.size != null && !c.placed() && c.with == null && (c.last == null || c.last.size == null && c.last.height == null);
                boolean plain = c.first.size == null && c.first.height == null && !c.placed() && c.over == null && c.with == null && c.last == null;
                List<String> who = new ArrayList<>(Staging.subjects(c));
                who.removeIf(n -> !s.here(n));
                // a pan that lands out of a blur, a face that comes out from behind something: what they break, they break on purpose
                if (c.move != null && c.move.startsWith("whip")) for (String r : List.of("cam.turn", "comp.frame", "comp.edge", "sight.primary", "cont.eyeline", "cont.direction")) tags.add("break:" + r);
                if (c.move != null && c.move.startsWith("reveal")) for (String r : List.of("comp.frame", "comp.edge", "sight.primary", "size.intent")) tags.add("break:" + r);
                if (c.group()) tags.add("dominant");
                if (film.live != null && l.isEmpty() && c.with != null) tags.add("establishing");
                l.add(new Take(c.from, c.to, c.name, c.part != null ? Take.Size.INSERT : named ? c.first.size : plain ? Take.Size.MEDIUM : Take.Size.ANY, camera, t -> who, tags));
            }
            return l;
        }

        @Override
        public List<Beat> beats() {
            List<Beat> l = new ArrayList<>();
            int n = 0;
            for (Film.Cue c : film.cues) {
                if (c.act != Film.Act.SAY) continue;
                String words = c.text == null ? c.id : FilmReader.plain(c.text);
                l.add(new Beat(c.at, c.ticks, Beat.Kind.LINE, c.flag ? "" : c.who, ++n + " \"" + (words.length() > 32 ? words.substring(0, 32) + "..." : words) + "\""));
            }
            return l;
        }

        @Override
        public Map<String, Subject> subjects(float t) {
            Map<String, Subject> m = new LinkedHashMap<>();
            for (Film.Role r : film.cast.values()) {
                Stage.Body b = s.body(r.name, t), was = s.body(r.name, t - 0.5F), next = s.body(r.name, t + 0.5F);
                // (one who has fallen has no side of the line any more)
                Subject x = r.thing || film.live != null && b.down() && !r.name.equals(film.cut(t).on) ? Subject.object(r.name, b.part("middle"), b.height()) : Subject.person(r.name, b.eyesAt(), b.feet(), b.height(), b.yaw()).head(b.head());
                // (a shot of their hand is a shot of a thing)
                Film.Cut now = film.cuts.isEmpty() ? null : film.cut(t);
                if (now != null && now.part != null && r.name.equals(now.on)) x = Subject.object(r.name, b.part(now.part), 0.3);
                x = x.moving(next.feet().subtract(was.feet()));
                boolean here = film.live != null ? s.here(r.name) : r.kind == Film.Kind.VIEWER ? film.showViewer : r.kind != Film.Kind.ACTOR || s.shown(r.name, t);
                m.put(r.name, here ? x : x.hidden());
            }
            return m;
        }

        @Override
        public Solid set() { return set; }

        @Override
        public List<Solid.Body> bodies(float t) {
            List<Solid.Body> l = new ArrayList<>();
            for (Film.Role r : film.cast.values()) {
                if (film.live != null ? !s.here(r.name) : r.kind == Film.Kind.VIEWER ? !film.showViewer : r.kind == Film.Kind.ACTOR && !s.shown(r.name, t)) continue;
                Stage.Body b = s.body(r.name, t);
                l.add(new Solid.Body(r.name, b.feet(), b.yaw(), b.width(), b.width(), 0, b.height()));
            }
            return l;
        }

        @Override
        public void sample(Critic c, com.groid.cine.sim.Sample x) {
            if (!film.cut(x.t()).free && x.shot().eye().y < floor + 0.1) c.fail("floor", x.take(), x.t(), "the camera is under the floor");
        }
    }
}
