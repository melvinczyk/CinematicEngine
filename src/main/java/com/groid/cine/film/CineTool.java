package com.groid.cine.film;

import com.groid.cine.scene.VoiceBank;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Scene files checked and pictured with no game; run by {@code tools/cine.py}, which says how. It ends with 1 when a film has errors or the critic fails
 * it, so a script or a build can stop on it.
 */
public final class CineTool {
    private CineTool() {}

    public static void main(String[] args) throws IOException {
        System.setProperty("java.awt.headless", "true");
        List<String> a = new ArrayList<>(Arrays.asList(args));
        String voices = option(a, "--voices"), out = option(a, "--out");
        if (voices != null) for (String ns : voices.split(",")) VoiceBank.register(ns);
        boolean brief = a.remove("--brief"), strict = a.remove("--strict");
        String runs = option(a, "--runs"), seed = option(a, "--seed"), take = option(a, "--take");
        as = option(a, "--as");
        ground = option(a, "--ground");
        if (as != null && !FilmReader.REHEARSALS.contains(as)) throw new IllegalArgumentException("--as: one of " + FilmReader.REHEARSALS);
        if (ground != null && !Rehearsal.GROUNDS.contains(ground)) throw new IllegalArgumentException("--ground: one of " + Rehearsal.GROUNDS);
        if (take != null) CineTool.take = com.google.gson.JsonParser.parseString(Files.readString(Path.of(take))).getAsJsonObject();
        if (runs != null) CineTool.runs = Integer.parseInt(runs);
        if (seed != null) CineTool.seed = Long.parseLong(seed);
        if (a.size() < 2) throw new IllegalArgumentException("cine.py check|frames|clip|track|new <file>");
        String what = a.remove(0);
        System.exit(switch (what) {
            case "check" -> check(files(a), brief, strict);
            case "frames" -> frames(files(a), out);
            case "clip" -> clip(files(a), out);
            case "track" -> track(files(a), out);
            case "new" -> make(Path.of(a.get(0)), a.size() > 1 ? a.get(1) : "boss_intro");
            default -> throw new IllegalArgumentException("no such command: " + what);
        });
    }

    /** How a live scene is rehearsed: how many times, as what, where, which one is pictured (null: the worst), or from a recording. */
    private static int runs = 40;
    private static Long seed;
    private static String as, ground;
    private static com.google.gson.JsonObject take;

    /** The run of a live scene that is pictured. */
    private static Rehearsal chosen(Film f) {
        FilmCheck.Run r = seed != null || take != null ? FilmCheck.rehearse(f, seed == null ? 0 : seed, as, ground, take) : FilmCheck.rehearse(f, Math.min(runs, 16), as, ground, null).worst();
        System.out.println(f.id + ": " + r.as().title() + (seed == null && take == null ? " (the worst of " + Math.min(runs, 16) + "; another: --seed N)" : ""));
        return r.as();
    }

    private static boolean told(Film f) {
        if (f.ok()) return false;
        System.out.println("== " + f.id);
        for (String s : f.problems()) System.out.println(s);
        return true;
    }

    /** The whole of it, moving: {@code <film>.mp4}, 20 pictures a second, by ffmpeg. What is heard in it is listed beside it, for cine.py to put in. */
    private static int clip(List<Path> files, String out) throws IOException {
        int bad = files.isEmpty() ? 1 : 0;
        for (Path p : files) {
            Film f = Film.read(id(p), Files.readString(p));
            if (told(f)) {
                bad = 1;
                continue;
            }
            Pictures pics;
            if (f.live != null) {
                Rehearsal r = chosen(f);
                pics = new Pictures(r);
                f = r.film;
            } else pics = new Pictures(f);
            Path to = (out == null ? Path.of("build", "cine") : Path.of(out)).resolve(f.id.replace(':', '_').replace('/', '_') + ".mp4").toAbsolutePath();
            Files.createDirectories(to.getParent());
            java.awt.image.BufferedImage one = pics.frame(0, 2);
            Process ff = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "bgr24", "-s", one.getWidth() + "x" + one.getHeight(), "-r", "20", "-i", "-",
                    "-pix_fmt", "yuv420p", "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", to.toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).start();
            try (var pipe = new java.io.BufferedOutputStream(ff.getOutputStream(), 1 << 20)) {
                byte[] row = new byte[one.getWidth() * one.getHeight() * 3];
                // drawn by a few hands, a second at a time, written in order
                for (int from = 0; from < f.length; from += 20) {
                    java.awt.image.BufferedImage[] got = new java.awt.image.BufferedImage[Math.min(20, f.length - from)];
                    for (int i = 0; i < got.length; i++) got[i] = pics.frame(from + i, 2);
                    for (java.awt.image.BufferedImage img : got) {
                        int[] rgb = ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
                        for (int i = 0; i < rgb.length; i++) {
                            row[i * 3] = (byte) rgb[i];
                            row[i * 3 + 1] = (byte) (rgb[i] >> 8);
                            row[i * 3 + 2] = (byte) (rgb[i] >> 16);
                        }
                        pipe.write(row);
                    }
                }
            }
            try {
                if (ff.waitFor() != 0) bad = 1;
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            com.google.gson.JsonArray heard = new com.google.gson.JsonArray();
            for (Film.Cue q : f.cues) {
                if (q.id.isEmpty() || q.act != Film.Act.SAY && q.act != Film.Act.SOUND && q.act != Film.Act.LOOP) continue;
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("voice", q.act == Film.Act.SAY);
                o.addProperty("id", q.id);
                o.addProperty("at", q.at);
                o.addProperty("ticks", q.act == Film.Act.LOOP ? q.ticks : 0);
                o.addProperty("volume", q.act == Film.Act.SAY ? 1 : Math.min(1, q.amount));
                o.addProperty("pitch", q.act == Film.Act.SAY ? 1 : q.pitch);
                heard.add(o);
            }
            Files.writeString(Path.of(to + ".sounds.json"), heard.toString());
            System.out.println("clip " + to);
        }
        return bad;
    }

    private static String option(List<String> a, String name) {
        int i = a.indexOf(name);
        if (i < 0) return null;
        a.remove(i);
        return a.remove(i);
    }

    /** The files named, and every scene file in the folders named. */
    private static List<Path> files(List<String> named) throws IOException {
        List<Path> l = new ArrayList<>();
        for (String n : named) {
            Path p = Path.of(n);
            if (!Files.isDirectory(p)) {
                l.add(p);
                continue;
            }
            try (Stream<Path> all = Files.walk(p)) {
                all.filter(f -> f.toString().endsWith(".json") && f.toString().replace('\\', '/').contains("cine/")).sorted().forEach(l::add);
            }
        }
        if (l.isEmpty()) System.err.println("no scene files there");
        return l;
    }

    /** {@code data/<ns>/cine/<path>.json} is {@code ns:path}; a file anywhere else goes by its name. */
    static String id(Path p) {
        String s = p.toAbsolutePath().normalize().toString().replace('\\', '/');
        s = s.substring(0, s.length() - (s.endsWith(".json") ? 5 : 0));
        int cine = s.lastIndexOf("/cine/"), data = cine < 0 ? -1 : s.lastIndexOf("/data/", cine);
        return data < 0 ? s.substring(s.lastIndexOf('/') + 1) : s.substring(data + 6, cine) + ":" + s.substring(cine + 6);
    }

    private static int check(List<Path> files, boolean brief, boolean strict) throws IOException {
        int bad = files.isEmpty() ? 1 : 0;
        for (Path p : files) {
            Film f = Film.read(id(p), Files.readString(p));
            System.out.printf(Locale.ROOT, "== %s  (%s)%n", f.id, p);
            for (String s : f.problems()) System.out.println(s);
            if (!f.ok()) {
                System.out.println("BROKEN: it cannot be shown until the errors are put right\n");
                bad = 1;
                continue;
            }
            if (f.live != null) {
                FilmCheck.Runs r = FilmCheck.rehearse(f, take != null ? 8 : runs, as, ground, take);
                if (!brief) System.out.println(r.table());
                List<String> found = r.lines();
                for (String s : found) if (!brief || !s.startsWith("NOTE")) System.out.println(s);
                boolean clean = f.problems().isEmpty() && found.stream().noneMatch(s -> s.startsWith("WARN"));
                if (!brief) System.out.println("the worst: " + r.worst().as().title() + "  (frames or clip --seed " + r.worst().as().seed + ")");
                System.out.println((r.passes() ? clean ? "PASS" : "PASS, with warnings" : "FAIL") + "\n");
                if (!r.passes() || strict && !clean) bad = 1;
                continue;
            }
            FilmCheck.Result r = FilmCheck.bare(f);
            if (!brief) System.out.println(table(f));
            for (String s : r.lines()) if (!brief || !s.startsWith("NOTE")) System.out.println(s);
            boolean clean = f.problems().isEmpty() && r.lines().stream().noneMatch(s -> s.startsWith("WARN"));
            System.out.println((r.passes() ? clean ? "PASS" : "PASS, with warnings" : "FAIL") + "\n");
            if (!r.passes() || strict && !clean) bad = 1;
        }
        return bad;
    }

    /** The film as it was laid out: every shot, and every cue in it, with their ticks. */
    static String table(Film f) {
        StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "%d ticks, %.1f s, %d shots%n", f.length, f.length / 20.0, f.cuts.size()));
        for (Film.Cut c : f.cuts) {
            b.append(String.format(Locale.ROOT, "%5d  %-24s %.1f s%n", c.from, c.name, c.ticks() / 20.0));
            for (Film.Cue q : f.cues) {
                if (q.at < c.from || q.at >= c.to && (q.at != f.length || c.to != f.length)) continue;
                String words = q.text != null ? "\"" + FilmReader.plain(q.text) + "\"" : q.id;
                b.append(String.format(Locale.ROOT, "%5d     %s %s%s%s%n", q.at, q.act.name().toLowerCase(Locale.ROOT), q.who.isEmpty() ? "" : q.who + " ", words, q.ticks > 0 ? " (" + q.ticks + ")" : ""));
            }
        }
        return b.toString();
    }

    private static int frames(List<Path> files, String out) throws IOException {
        int bad = files.isEmpty() ? 1 : 0;
        for (Path p : files) {
            Film f = Film.read(id(p), Files.readString(p));
            if (!f.ok()) {
                System.out.println("== " + f.id);
                for (String s : f.problems()) System.out.println(s);
                bad = 1;
                continue;
            }
            // nine shots a sheet: more than that and they are too small to judge
            Pictures pics;
            if (f.live != null) {
                Rehearsal r = chosen(f);
                pics = new Pictures(r);
                f = r.film;
            } else pics = new Pictures(f);
            int n = f.cuts.size(), sheets = (n + 8) / 9;
            for (int i = 0; i < sheets; i++) {
                String name = f.id.replace(':', '_').replace('/', '_') + (sheets > 1 ? "_" + (i + 1) : "") + ".png";
                Path to = (out == null ? Path.of("build", "cine") : Path.of(out)).resolve(name).toAbsolutePath();
                Files.createDirectories(to.getParent());
                ImageIO.write(pics.sheet(i * 9, Math.min(n, i * 9 + 9)), "png", to.toFile());
                System.out.println(to);
            }
        }
        return bad;
    }

    /**
     * A film as numbers, for a drawer of a mod's own (its models, its set, its sounds): every tick's camera, everybody's place, the washes, and the shots and
     * cues. Written beside the pictures as {@code <film>.track.json}.
     */
    private static int track(List<Path> files, String out) throws IOException {
        int bad = files.isEmpty() ? 1 : 0;
        for (Path p : files) {
            Film f = Film.read(id(p), Files.readString(p));
            if (!f.ok()) {
                System.out.println("== " + f.id);
                for (String s : f.problems()) System.out.println(s);
                bad = 1;
                continue;
            }
            Rehearsal run = f.live == null ? null : chosen(f);
            if (run != null) f = run.film;
            Staging s = run == null ? FilmCheck.staging(f) : run.staging;
            com.google.gson.JsonObject root = new com.google.gson.JsonObject();
            root.addProperty("id", f.id);
            root.addProperty("length", f.length);
            root.add("anchor", vec(s.stage.anchor()));
            root.addProperty("yaw", s.stage.yaw());
            com.google.gson.JsonArray shots = new com.google.gson.JsonArray(), cues = new com.google.gson.JsonArray(), ticks = new com.google.gson.JsonArray();
            for (Film.Cut c : f.cuts) {
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("name", c.name);
                o.addProperty("from", c.from);
                o.addProperty("to", c.to);
                shots.add(o);
            }
            for (Film.Cue q : f.cues) {
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("act", q.act.name().toLowerCase(Locale.ROOT));
                o.addProperty("at", q.at);
                o.addProperty("ticks", q.ticks);
                o.addProperty("id", q.id);
                o.addProperty("who", q.who);
                o.addProperty("amount", q.amount);
                o.addProperty("pitch", q.pitch);
                o.addProperty("color", q.color);
                if (q.text != null) o.add("text", q.text);
                if (q.small != null) o.add("small", q.small);
                if (q.where != null) o.add("where", vec(s.place(q.where, q.at, "eyes")));
                cues.add(o);
            }
            for (int t = 0; t < f.length; t++) {
                com.groid.cine.client.Shot shot = run == null ? s.camera(t, false) : run.director.shot(t, false);
                com.groid.cine.sim.View v = com.groid.cine.sim.View.of(shot);
                com.google.gson.JsonObject o = new com.google.gson.JsonObject(), cast = new com.google.gson.JsonObject();
                o.add("eye", vec(v.eye()));
                o.add("f", vec(v.f()));
                o.add("r", vec(v.r()));
                o.add("u", vec(v.u()));
                o.addProperty("fov", shot.fov());
                o.addProperty("black", f.black(t));
                o.addProperty("tint", f.tint(t));
                o.addProperty("tintColor", f.tintColor(t));
                o.addProperty("vignette", f.vignette(t));
                for (Film.Role r : f.cast.values()) {
                    Stage.Body b = s.body(r.name, t);
                    if (b == null || r.kind == Film.Kind.ACTOR && !s.shown(r.name, t)) continue;
                    com.google.gson.JsonObject w = new com.google.gson.JsonObject();
                    w.add("at", vec(b.feet()));
                    w.addProperty("yaw", b.yaw());
                    cast.add(r.name, w);
                }
                o.add("cast", cast);
                ticks.add(o);
            }
            root.add("shots", shots);
            root.add("cues", cues);
            root.add("ticks", ticks);
            Path to = (out == null ? Path.of("build", "cine") : Path.of(out)).resolve(f.id.replace(':', '_').replace('/', '_') + ".track.json").toAbsolutePath();
            Files.createDirectories(to.getParent());
            Files.writeString(to, root.toString());
            System.out.println(to);
        }
        return bad;
    }

    private static com.google.gson.JsonArray vec(net.minecraft.world.phys.Vec3 v) {
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        for (double d : new double[]{v.x, v.y, v.z}) a.add(Math.round(d * 1e5) / 1e5);
        return a;
    }

    private static int make(Path to, String kind) throws IOException {
        if (Files.exists(to)) {
            System.err.println(to + " is there already");
            return 1;
        }
        try (InputStream in = CineTool.class.getResourceAsStream("/data/cinematicengine/cine/example/" + kind + ".json")) {
            if (in == null) {
                System.err.println("no example \"" + kind + "\": boss_intro, conversation, place, faceoff, angles, live_fight, finishing_blow, meeting or party");
                return 1;
            }
            if (to.toAbsolutePath().getParent() != null) Files.createDirectories(to.toAbsolutePath().getParent());
            Files.writeString(to, new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        System.out.println(to + "  (/cine play " + id(to) + ")");
        return 0;
    }
}
