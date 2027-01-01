package com.groid.cine.film;

import com.groid.cine.client.Shot;
import com.groid.cine.sim.View;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * What a film's shots frame, drawn with no game: a row a shot (its start, its middle, its end), everybody in it a figure of their own size and colour with
 * a face on the side they look to, on a floor of one-block squares. For judging the framing; what it looks like is seen in the game.
 */
final class Pictures {
    private static final int W = 400, H = 225, GAP = 6, HEAD = 20;
    private static final int[] COLORS = {0xE0A040, 0x5AA0E0, 0xD06070, 0x70C080, 0xB080E0, 0xD0D060, 0x60C8C8, 0xE08850};

    private final Film film;
    private final Staging s;
    /** A live scene's run; null for a film with a script. */
    @org.jetbrains.annotations.Nullable private final Rehearsal run;
    private final List<double[]> set = new ArrayList<>();

    /** {@code fine}: a pixel of a skin, a flake: drawn with no line round it. */
    private record Face(double far, double[][] at, Color color, boolean fine) {}

    /** One run of a live scene, in the place it was played in. */
    Pictures(Rehearsal run) {
        this.run = run;
        film = run.film;
        s = run.staging;
        for (com.groid.cine.sim.Solid.Box b : run.set.boxes()) set.add(new double[]{b.x0(), b.y0(), b.z0(), b.x1(), b.y1(), b.z1()});
    }

    private Shot camera(float t) { return run != null ? run.director.shot(t, true) : s.camera(t, false); }

    Pictures(Film film) {
        this.film = film;
        run = null;
        s = FilmCheck.staging(film);
        for (double[] b : film.set) {
            Vec3 p = s.place(Place.at(b[0], b[1], b[2]), 0, "feet"), q = s.place(Place.at(b[3], b[4], b[5]), 0, "feet");
            set.add(new double[]{Math.min(p.x, q.x), Math.min(p.y, q.y), Math.min(p.z, q.z), Math.max(p.x, q.x), Math.max(p.y, q.y), Math.max(p.z, q.z)});
        }
    }

    /** Every shot, {@code from}..{@code to} of them (from 0). */
    BufferedImage sheet(int from, int to) {
        BufferedImage out = new BufferedImage(3 * W + 4 * GAP, (to - from) * (H + HEAD + GAP) + GAP, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x202024));
        g.fillRect(0, 0, out.getWidth(), out.getHeight());
        for (int i = from; i < to; i++) {
            Film.Cut c = film.cuts.get(i);
            int y = GAP + (i - from) * (H + HEAD + GAP);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            g.drawString(String.format(Locale.ROOT, "%d  %s   ticks %d-%d (%.1f s)%s", i + 1, c.name, c.from, c.to, c.ticks() / 20.0, c.move == null ? "" : "   " + c.move), GAP + 2, y + 14);
            float[] at = {c.from, (c.from + c.to) / 2F, c.to - 1};
            for (int k = 0; k < 3; k++) g.drawImage(frame(at[k]), GAP + k * (W + GAP), y + HEAD, null);
        }
        g.dispose();
        return out;
    }

    BufferedImage frame(float t) { return frame(t, 1); }

    /** The picture {@code times} as large as the sheets have it. */
    BufferedImage frame(float t, double times) {
        BufferedImage img = new BufferedImage((int) Math.round(W * times) & ~1, (int) Math.round(H * times) & ~1, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.scale(times, times);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Shot shot = camera(t);
        View v = View.of(shot);
        // the sky down to the horizon, the floor under it
        double horizon = H / 2.0 + v.pitch() / shot.fov() * H;
        g.setColor(new Color(0x8FA8C0));
        g.fillRect(0, 0, W, H);
        g.setColor(new Color(0x5E6A58));
        g.fillRect(0, (int) Mth.clamp(horizon, 0, H), W, H);
        Vec3 o = s.stage.anchor();
        g.setStroke(new BasicStroke(0.6F));
        for (int i = -24; i <= 24; i++) {
            g.setColor(new Color(i % 4 == 0 ? 0x3E473A : 0x505B4B));
            line(g, v, new Vec3(o.x + i, o.y, o.z - 24), new Vec3(o.x + i, o.y, o.z + 24));
            line(g, v, new Vec3(o.x - 24, o.y, o.z + i), new Vec3(o.x + 24, o.y, o.z + i));
        }
        List<Face> faces = new ArrayList<>();
        // (a long wall in pieces: things are drawn by how far off their middles are)
        for (double[] b : set) {
            int nx = (int) Math.ceil((b[3] - b[0]) / 2.5), nz = (int) Math.ceil((b[5] - b[2]) / 2.5), color = b[4] - b[1] <= 3.01 && b[3] - b[0] > 4.5 && b[1] > v.eye().y - 20 && b[1] - o.y > 3 && b[3] - b[0] < 5.5 ? 0x5C7A48 : 0x8A8078;
            double wx = (b[3] - b[0]) / nx, wz = (b[5] - b[2]) / nz;
            for (int i = 0; i < nx; i++) for (int k = 0; k < nz; k++) box(faces, v, new Vec3(b[0] + wx * (i + 0.5), b[1], b[2] + wz * (k + 0.5)), 0, wx, wz, b[4] - b[1], color, false);
        }
        int n = 0;
        float drawn = film.look.drawn(t);
        for (Film.Role r : film.cast.values()) {
            int color = COLORS[n++ % COLORS.length];
            if (film.live != null ? !s.here(r.name) : r.kind == Film.Kind.VIEWER ? !film.showViewer : r.kind == Film.Kind.ACTOR && !s.shown(r.name, t)) continue;
            if (r.kind == Film.Kind.ACTOR && s.acting.posed(r)) {
                if (s.shown(r.name, t)) posed(faces, v, r, drawn, color);
                continue;
            }
            Stage.Body b = s.body(r.name, t);
            // (a fallen one is as low as they lie: drawn whole, and laid down)
            if (run != null) b = new Stage.Body(b.feet(), b.yaw(), run.tall(r.name), run.tall(r.name) * 0.9, b.width(), b.head());
            double head = Mth.clamp((b.height() - b.eyes()) * 2.6, b.height() * 0.12, b.width() * 1.1), neck = b.height() - head;
            if (r.thing) box(faces, v, b.feet(), b.yaw(), b.width(), b.width(), b.height(), color, false);
            else person(faces, v, r, b, t, head, neck, color);
        }
        snow(faces, v, t);
        faces.sort(Comparator.comparingDouble(Face::far).reversed());
        float foggy = film.fogginess(t);
        Film.Cue fog = foggy > 0 ? film.fog(t) : null;
        if (fog != null) {
            // the sky and the far floor are the fog's
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1, foggy)));
            g.setColor(new Color(fog.color));
            g.fillRect(0, 0, W, (int) Mth.clamp(horizon, 0, H));
            for (int y = (int) Mth.clamp(horizon, 0, H); y < H; y++) {
                double down = Math.toRadians((y - horizon) / H * shot.fov()), far = down < 1e-3 ? 1e6 : (v.eye().y - o.y) / Math.tan(down);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (Math.min(1, foggy) * clouded(fog, far))));
                g.fillRect(0, y, W, 1);
            }
            g.setComposite(AlphaComposite.SrcOver);
        }
        for (Face f : faces) {
            Polygon p = new Polygon();
            for (double[] q : f.at) p.addPoint((int) Math.round((q[0] + 1) / 2 * W), (int) Math.round((1 - q[1]) / 2 * H));
            Color c = f.color;
            if (fog != null) {
                int m = mix(c.getRGB() & 0xFFFFFF, fog.color, foggy * clouded(fog, f.far));
                c = new Color(m >> 16 & 255, m >> 8 & 255, m & 255, c.getAlpha());
            }
            g.setColor(c);
            g.fillPolygon(p);
            if (f.fine) {
                // (a skin's pixels meet: no light is to come through between them)
                if (c.getAlpha() == 255) g.drawPolygon(p);
                continue;
            }
            g.setColor(new Color(0, 0, 0, 90));
            g.drawPolygon(p);
        }
        g.dispose();
        grade(img, film.grade(t), (int) t);
        g = img.createGraphics();
        g.scale(times, times);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        over(g, t);
        if (run != null) notes(g, t);
        g.dispose();
        return img;
    }

    /** How much of a thing so far off is lost in the fog. */
    private static double clouded(Film.Cue fog, double far) {
        double near = fog.near >= 0 ? Math.min(fog.near, fog.spread - 0.5) : fog.spread * 0.1;
        return Mth.clamp((far - near) / Math.max(0.5, fog.spread - near), 0, 1);
    }

    private static final java.util.Map<BufferedImage, com.groid.cine.perform.Rig.Skin> SKINS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<String, java.util.Optional<BufferedImage>> TEXTURES = new java.util.concurrent.ConcurrentHashMap<>();

    /** A texture from the resources at hand (the game's own, and those of the folders the tool was given), or null. */
    @org.jetbrains.annotations.Nullable
    private static BufferedImage texture(String id) {
        return TEXTURES.computeIfAbsent(id, k -> {
            String ns = k.contains(":") ? k.substring(0, k.indexOf(':')) : "minecraft", p = k.substring(k.indexOf(':') + 1);
            try (var in = Pictures.class.getResourceAsStream("/assets/" + ns + "/" + (p.endsWith(".png") ? p : "textures/" + p + ".png"))) {
                if (in != null) return java.util.Optional.of(javax.imageio.ImageIO.read(in));
            } catch (java.io.IOException e) { /* said below */ }
            System.err.println("no picture of " + k + " here: it is drawn plain (--assets DIR: a resources folder that has it)");
            return java.util.Optional.empty();
        }).orElse(null);
    }

    /** An actor in a posture, by the very body the game draws: in its skin, pixel by pixel, if the skin is here. */
    private void posed(List<Face> out, View v, Film.Role r, float t, int color) {
        Vec3 feet = s.feet(r.name, t), way = Vec3.directionFromRotation(0, s.facing(r.name, t));
        double tilt = Math.toRadians(s.tilt(r.name, t)), ct = Math.cos(tilt), st = Math.sin(tilt);
        BufferedImage skin = r.skin == null || r.skin.startsWith("@") ? texture("minecraft:entity/player/wide/steve") : texture(r.skin);
        int by = skin == null ? 1 : Math.max(1, skin.getWidth() / 64);
        com.groid.cine.perform.Rig.Skin pixels = skin == null ? null : SKINS.computeIfAbsent(skin, z -> (x, y) -> y * by < skin.getHeight() ? skin.getRGB((x & 63) * by, (y & 63) * by) : 0);
        float hurt = s.since(Film.Act.HURT, r.name, t);
        var rig = s.acting.rig(r, t, Acting.How.WHOLE, true);
        for (var q : rig.quads(pixels, r.features, r.features == null ? null : s.acting.face(r, t), t)) {
            Vec3[] at = new Vec3[4];
            for (int i = 0; i < 4; i++) {
                Vec3 p = feet.add(q.at()[i].x, q.at()[i].y, q.at()[i].z);
                at[i] = tilt == 0 ? p : over(p, feet, way, ct, st);
            }
            Vec3 n = new Vec3(q.normal());
            if (tilt != 0) n = over(feet.add(n).add(0, 4, 0), feet.add(0, 0, 0), way, ct, st).subtract(over(feet.add(0, 4, 0), feet, way, ct, st));
            if (at[0].add(at[2]).scale(0.5).subtract(v.eye()).dot(n) >= 0) continue;
            // lit as the game lights a body: from over each shoulder
            double lit = Math.min(1, 0.42 + 0.6 * Math.max(0, n.dot(new Vec3(0.16, 0.81, -0.57))) + 0.6 * Math.max(0, n.dot(new Vec3(-0.16, 0.81, 0.57))));
            if (q.uv() == null || pixels == null) {
                int c = q.uv() == null ? q.argb() : color;
                fine(out, v, at[0], at[1], at[2], at[3], c & 0xFFFFFF, lit, q.uv() == null ? -0.02 : 0, hurt >= 0 && hurt < 9);
                continue;
            }
            float[] uv = q.uv();
            int nu = Math.max(1, Math.round(Math.abs(uv[2] - uv[0]))), nv = Math.max(1, Math.round(Math.abs(uv[3] - uv[1])));
            for (int i = 0; i < nu; i++) for (int j = 0; j < nv; j++) {
                int c = pixels.argb((int) (Math.min(uv[0], uv[2]) + (uv[2] >= uv[0] ? i : nu - 1 - i)), (int) (Math.min(uv[1], uv[3]) + j));
                if (c >>> 24 < 24) continue;
                double a0 = i / (double) nu, a1 = (i + 1) / (double) nu, b0 = j / (double) nv, b1 = (j + 1) / (double) nv;
                fine(out, v, in(at, a0, b0), in(at, a1, b0), in(at, a1, b1), in(at, a0, b1), c & 0xFFFFFF, lit, 0, hurt >= 0 && hurt < 9);
            }
        }
        // what it holds, as the game would lay it in the hand
        for (int i = 0; i < 2; i++) {
            String what = i == 0 ? r.holding : r.offHand;
            if (what == null) continue;
            BufferedImage art = texture(what.contains(":") ? what.replaceFirst(":", ":item/") : "minecraft:item/" + what);
            org.joml.Matrix4f m = rig.held(i == 0, r.heldSize, r.heldTurn);
            boolean tool = what.matches(".*(sword|axe|shovel|hoe|stick|rod)$");
            if (tool) m.translate(0, 4 / 16F, 0.5F / 16).rotateXYZ(0, (float) Math.toRadians(i == 0 ? -90 : 90), (float) Math.toRadians(i == 0 ? 55 : -55)).scale(0.85F);
            else m.translate(0, 3 / 16F, 1 / 16F).scale(0.55F);
            int n = art == null ? 1 : 16, step = art == null ? 1 : Math.max(1, art.getWidth() / 16);
            for (int x = 0; x < n; x++) for (int y = 0; y < n; y++) {
                int c = art == null ? 0xFF4E7FB0 : art.getRGB(x * step, y * step);
                if (c >>> 24 < 24) continue;
                for (int side = -1; side <= 1; side += 2) {
                    Vec3[] at = new Vec3[4];
                    for (int k = 0; k < 4; k++) {
                        var p = m.transformPosition(new org.joml.Vector3f((x + (k == 1 || k == 2 ? 1 : 0)) / (float) n - 0.5F, 0.5F - (y + (k > 1 ? 1 : 0)) / (float) n, side / 32F));
                        at[k] = feet.add(p.x, p.y, p.z);
                        if (tilt != 0) at[k] = over(at[k], feet, way, ct, st);
                    }
                    fine(out, v, at[0], at[1], at[2], at[3], c & 0xFFFFFF, 0.9, 0, false);
                }
            }
        }
    }

    private static Vec3 in(Vec3[] q, double a, double b) { return q[0].lerp(q[1], a).lerp(q[3].lerp(q[2], a), b); }

    /** A small face with no line round it. {@code nearer}: blocks it is taken to be nearer than it is, to lie over what it is on. */
    private static void fine(List<Face> out, View v, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double shade, double nearer, boolean red) {
        double[][] at = new double[4][];
        Vec3[] q = {a, b, c, d};
        for (int i = 0; i < 4; i++) {
            if (q[i].subtract(v.eye()).dot(v.f()) < 0.06) return;
            at[i] = v.project(q[i]);
            if (at[i] == null) return;
            at[i][0] = Mth.clamp(at[i][0], -40, 40);
            at[i][1] = Mth.clamp(at[i][1], -40, 40);
        }
        if (red) color = mix(color, 0xE03030, 0.45);
        out.add(new Face(a.add(c).scale(0.5).distanceTo(v.eye()) + nearer, at, new Color((int) ((color >> 16 & 255) * shade), (int) ((color >> 8 & 255) * shade), (int) ((color & 255) * shade)), true));
    }

    private void snow(List<Face> out, View v, float t) {
        Film.Cue air = film.air(t);
        if (air == null || air.id.equals("none")) return;
        Vec3 o = s.stage.anchor(), front = Vec3.directionFromRotation(0, s.stage.yaw());
        Vec3 wind = Float.isNaN(air.numbers[0]) ? null : s.place(Place.at(air.numbers[0], air.numbers[1], 0), t, "feet").subtract(o).scale(0.05);
        for (com.groid.cine.fx.Air.Flake f : com.groid.cine.fx.Air.flakes(air.id, t, film.airiness(t), v.eye(), wind, front, film.id.hashCode())) {
            if (f.at().y < o.y || f.at().subtract(v.eye()).dot(v.f()) < 0.2) continue;
            Vec3 half = f.tail() == null ? v.u().scale(f.size()) : f.tail().subtract(f.at()).scale(0.5), side = v.r().scale(f.size() * (f.tail() == null ? 1 : 0.5));
            Vec3 m = f.tail() == null ? f.at() : f.at().add(half);
            double[][] at = {v.project(m.add(side).add(half)), v.project(m.subtract(side).add(half)), v.project(m.subtract(side).subtract(half)), v.project(m.add(side).subtract(half))};
            boolean seen = true;
            for (double[] p : at) seen &= p != null && Math.abs(p[0]) < 3 && Math.abs(p[1]) < 3;
            if (seen) out.add(new Face(f.at().distanceTo(v.eye()), at, new Color(f.argb(), true), true));
        }
    }

    /** The same sums as shaders/program/grade.fsh. */
    private static void grade(BufferedImage img, float[] k, int seed) {
        if (java.util.Arrays.equals(k, Look.PLAIN)) return;
        int w = img.getWidth(), h = img.getHeight();
        int[] px = ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
        // what spills from the bright: gathered small, and spread
        int sw = w / 8 + 1, sh = h / 8 + 1;
        float[] glow = new float[sw * sh * 3];
        if (k[5] > 0) {
            for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) {
                int c = px[Math.min(h - 1, y * 8 + 4) * w + Math.min(w - 1, x * 8 + 4)];
                float r = (c >> 16 & 255) / 255F, g = (c >> 8 & 255) / 255F, b = (c & 255) / 255F, on = smooth((r * 0.2126F + g * 0.7152F + b * 0.0722F - 0.45F) / 0.5F);
                glow[(y * sw + x) * 3] = r * on;
                glow[(y * sw + x) * 3 + 1] = g * on;
                glow[(y * sw + x) * 3 + 2] = b * on;
            }
            for (int pass = 0; pass < 2; pass++) {
                float[] to = new float[glow.length];
                for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) for (int c = 0; c < 3; c++) {
                    float sum = 0;
                    for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) sum += glow[(Mth.clamp(y + j, 0, sh - 1) * sw + Mth.clamp(x + i, 0, sw - 1)) * 3 + c];
                    to[(y * sw + x) * 3 + c] = sum / 9;
                }
                glow = to;
            }
        }
        java.util.Random grain = new java.util.Random(seed);
        float[] warm = {1 + 0.22F * k[3], 1 + 0.03F * k[3], 1 - 0.24F * k[3]}, c = new float[3];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = px[y * w + x], at = ((y / 8) * sw + x / 8) * 3;
            for (int i = 0; i < 3; i++) {
                c[i] = (p >> 16 - i * 8 & 255) / 255F;
                if (k[5] > 0) c[i] += (1 - c[i]) * glow[at + i] * k[5] * 0.7F;
                c[i] *= k[2];
            }
            float grey = c[0] * 0.2126F + c[1] * 0.7152F + c[2] * 0.0722F, noise = k[6] > 0 ? (grain.nextFloat() - 0.5F) * k[6] * 0.16F : 0;
            int rgb = 0;
            for (int i = 0; i < 3; i++) {
                float a = ((grey + (c[i] - grey) * k[0]) * warm[i] - 0.5F) * k[1] + 0.5F;
                rgb = rgb << 8 | (int) (Mth.clamp(k[4] + Math.max(0, a) * (1 - k[4]) + noise, 0, 1) * 255);
            }
            px[y * w + x] = rgb;
        }
    }

    private static float smooth(float u) {
        u = Mth.clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    /** Somebody: legs that walk as far as they go, arms, a head that looks where they look; struck, they go red; dead, they lie. */
    private void person(List<Face> out, View v, Film.Role r, Stage.Body b, float t, double head, double neck, int color) {
        Stage.Body was = s.body(r.name, t - 1);
        double speed = Math.min(1, was.feet().subtract(b.feet()).multiply(1, 0, 1).length() * 5), tilt = Math.toRadians(s.tilt(r.name, t)), arm = 0;
        if (run != null) {
            Film.Cut c = film.cut(t);
            int[] does = run.doing(r.name, c.replay > 0 ? c.past + (t - c.from) * c.speed : t - 1 + run.now() - run.film.length);
            if (does[0] < 7) arm = Math.sin(does[0] / 7.0 * Math.PI) * 1.7;
            if (does[1] < 9) color = mix(color, 0xE03030, 0.6);
            if (does[2] < 999) tilt = Math.min(1, does[2] / 12.0) * Math.PI / 2;
        } else {
            float swung = s.since(Film.Act.SWING, r.name, t), hurt = s.since(Film.Act.HURT, r.name, t);
            if (swung >= 0 && swung < 7) arm = Math.sin(swung / 7 * Math.PI) * 1.7;
            if (hurt >= 0 && hurt < 9) color = mix(color, 0xE03030, 0.6);
        }
        double step = Math.sin((b.feet().x + b.feet().z) * 2.2 / Math.max(0.6, b.height() / 1.9)) * 0.7 * speed;
        double leg = neck * 0.46, w = b.width() * 0.8, limb = w * 0.36;
        Vec3 f = Vec3.directionFromRotation(0, b.yaw()), side = new Vec3(-f.z, 0, f.x), feet = b.feet();
        // (fallen: everything turned over about the feet, backwards)
        double ct = Math.cos(tilt), st = Math.sin(tilt);
        List<Face> mine = new ArrayList<>();
        int dark = mix(color, 0x202028, 0.35);
        for (int i = -1; i <= 1; i += 2) {
            hung(mine, v, feet.add(side.scale(i * w * 0.25)).add(0, leg, 0), b.yaw(), limb, leg, i * step, dark, feet, f, ct, st);
            hung(mine, v, feet.add(side.scale(i * (w * 0.5 + limb * 0.45))).add(0, neck, 0), b.yaw(), limb * 0.9, neck * 0.5, i < 0 ? -step * 0.8 : Math.max(arm, step * 0.8), color, feet, f, ct, st);
        }
        part(mine, v, feet.add(0, leg, 0), b.yaw(), w, b.width() * 0.42, neck - leg, color, false, feet, f, ct, st);
        part(mine, v, feet.add(0, neck, 0), b.yaw() + s.gaze(r.name, t)[0], head, head, head, brighter(color), true, feet, f, ct, st);
        out.addAll(mine);
    }

    private static int mix(int a, int b, double k) {
        Color x = new Color(a), y = new Color(b);
        return new Color((int) Mth.lerp(k, x.getRed(), y.getRed()), (int) Mth.lerp(k, x.getGreen(), y.getGreen()), (int) Mth.lerp(k, x.getBlue(), y.getBlue())).getRGB() & 0xFFFFFF;
    }

    /** A limb hanging from {@code top}, swung {@code by} radians forward. */
    private static void hung(List<Face> out, View v, Vec3 top, float yaw, double wide, double length, double by, int color, Vec3 feet, Vec3 f, double ct, double st) {
        Vec3 side = new Vec3(-f.z, 0, f.x), down = f.scale(Math.sin(by)).add(0, -Math.cos(by), 0), ahead = f.scale(Math.cos(by)).add(0, Math.sin(by), 0);
        solid(out, v, top.add(down.scale(length / 2)), side.scale(wide / 2), down.scale(length / 2), ahead.scale(wide / 2), color, false, feet, f, ct, st);
    }

    private static void part(List<Face> out, View v, Vec3 at, float yaw, double wide, double deep, double high, int color, boolean eyes, Vec3 feet, Vec3 f, double ct, double st) {
        Vec3 a = Vec3.directionFromRotation(0, yaw), side = new Vec3(-a.z, 0, a.x);
        solid(out, v, at.add(0, high / 2, 0), side.scale(wide / 2), new Vec3(0, -high / 2, 0), a.scale(deep / 2), color, eyes, feet, f, ct, st);
    }

    private static Vec3 over(Vec3 p, Vec3 feet, Vec3 f, double ct, double st) {
        Vec3 d = p.subtract(feet);
        double a = d.dot(f), u = d.y;
        return feet.add(d.subtract(f.scale(a)).multiply(1, 0, 1)).add(f.scale(a * ct - u * st)).add(0, Math.max(0.03, u * ct + a * st), 0);
    }

    /** A box by its middle and its half sides (right, down, ahead). */
    private static void solid(List<Face> out, View v, Vec3 mid, Vec3 r, Vec3 d, Vec3 f, int color, boolean eyes, Vec3 feet, Vec3 way, double ct, double st) {
        Vec3[] n = {f, r, f.scale(-1), r.scale(-1), d.scale(-1), d}, across = {r, f, r, f, r, r}, up = {d, d, d, d, f, f};
        double[] shade = {1, 0.8, 0.6, 0.8, 1.1, 0.45};
        Vec3 m2 = over(mid, feet, way, ct, st);
        for (int i = 0; i < 6; i++) {
            Vec3 c = mid.add(n[i]);
            Vec3[] q = {c.subtract(across[i]).subtract(up[i]), c.add(across[i]).subtract(up[i]), c.add(across[i]).add(up[i]), c.subtract(across[i]).add(up[i])};
            for (int k = 0; k < 4; k++) q[k] = over(q[k], feet, way, ct, st);
            Vec3 out2 = over(c, feet, way, ct, st).subtract(m2);
            quad(out, v, out2, q[0], q[1], q[2], q[3], color, shade[i], Double.NaN);
            if (!eyes || i != 0) continue;
            for (int e = -1; e <= 1; e += 2) {
                Vec3 p = c.add(r.scale(e * 0.48)).add(d.scale(-0.05)).add(f.scale(0.02)), a = r.scale(0.2), b = d.scale(0.16);
                Vec3[] w = {p.subtract(a).subtract(b), p.add(a).subtract(b), p.add(a).add(b), p.subtract(a).add(b)};
                for (int k = 0; k < 4; k++) w[k] = over(w[k], feet, way, ct, st);
                quad(out, v, out2, w[0], w[1], w[2], w[3], 0x181818, 1, over(c, feet, way, ct, st).distanceTo(v.eye()) - 0.001);
            }
        }
    }

    /** What is laid over the picture: washes, bars, words. */
    private void over(Graphics2D g, float t) {
        wash(g, film.tintColor(t), film.tint(t));
        int bar = (int) Math.round(H * film.look.bar(16, 9));
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, W, bar);
        g.fillRect(0, H - bar, W, bar);
        for (Film.Cue c : film.cues) {
            if (t < c.at || t >= c.end()) continue;
            switch (c.act) {
                case SAY -> {
                    if (film.look.film) line(g, c, bar);
                    else words(g, (c.who.isEmpty() ? "" : c.who + ": ") + (c.text == null ? "[" + c.id + "]" : FilmReader.plain(c.text)), H - 9, 11, new Color(0xF2EDE4));
                }
                case TITLE -> {
                    words(g, FilmReader.plain(c.text), H / 2 + 6, 26, new Color(c.color));
                    words(g, FilmReader.plain(c.small), H / 2 + 24, 12, new Color(0xE8DCC8));
                }
                case CARD -> {
                    g.setFont(new Font(Font.SERIF, Font.PLAIN, 15));
                    g.setColor(new Color(0xF2EDE4));
                    g.drawString(FilmReader.plain(c.text), 14, H - bar - 12);
                }
                default -> { }
            }
        }
        wash(g, 0, film.black(t));
        for (Film.Cue c : film.cues) {
            if (c.act != Film.Act.WORDS && c.act != Film.Act.IMAGE || t < c.at || t >= c.end()) continue;
            float a = Mth.clamp(Math.min(c.in <= 0 ? 1 : (t - c.at) / c.in, c.out <= 0 ? 1 : (c.end() - t) / c.out), 0, 1);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
            double y = H * (0.5 - c.near * 0.5);
            if (c.act == Film.Act.IMAGE) {
                BufferedImage img = texture(c.id);
                double high = H * c.amount, wide = img == null ? high * 3 : high * img.getWidth() / img.getHeight();
                if (img != null) g.drawImage(img, (int) (W / 2.0 - wide / 2), (int) (y - high / 2), (int) wide, (int) high, null);
                else {
                    g.setColor(Color.WHITE);
                    g.drawRect((int) (W / 2.0 - wide / 2), (int) (y - high / 2), (int) wide, (int) high);
                }
            } else {
                int size = (int) Math.round(11 * c.amount), n = 0;
                String[] rows = FilmReader.plain(c.text).split("\n");
                for (String row : rows) lettered(g, row, (int) (y + size * 0.35 + (n++ - (rows.length - 1) / 2.0) * size * 1.3), size, film.look.film ? Font.ITALIC : Font.PLAIN, new Color(c.color));
            }
            g.setComposite(AlphaComposite.SrcOver);
        }
    }

    /** A line alone in the bar, leaning, in its speaker's colour. */
    private void line(Graphics2D g, Film.Cue c, int bar) {
        Film.Role r = film.cast.get(c.who);
        lettered(g, c.text == null ? "[" + c.id + "]" : FilmReader.plain(c.text), H - Math.max(4, bar / 2 - 4), 10, Font.ITALIC, new Color(r == null ? 0xF2EDE4 : r.color));
    }

    private static void lettered(Graphics2D g, String s, int y, int size, int how, Color c) {
        g.setFont(new Font(Font.SANS_SERIF, how, size));
        while (size > 6 && g.getFontMetrics().stringWidth(s) > W - 12) g.setFont(new Font(Font.SANS_SERIF, how, --size));
        g.setColor(c);
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2, y);
    }

    /** What the director had to go by: the last things that happened, and the shot it took. */
    private void notes(Graphics2D g, float t) {
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 9));
        Film.Cut c = film.cut(t);
        g.setColor(new Color(0xB8C4D0));
        g.drawString(c.name + (c.replay > 0 ? "   (again, at " + c.speed + ")" : ""), 6, 12);
        String last = "";
        for (String d : run.diary) {
            int at = Integer.parseInt(d.substring(0, d.indexOf(' ')));
            if (at <= t && at > t - 24) last += (last.isEmpty() ? "" : ", ") + d.substring(d.indexOf(' ') + 1);
        }
        g.setColor(new Color(0xF0C060));
        g.drawString(last, W - 6 - g.getFontMetrics().stringWidth(last), 12);
    }

    private static void wash(Graphics2D g, int rgb, float k) {
        if (k <= 0) return;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1, k)));
        g.setColor(new Color(rgb));
        g.fillRect(0, 0, W, H);
        g.setComposite(AlphaComposite.SrcOver);
    }

    private static void words(Graphics2D g, String s, int y, int size, Color c) {
        g.setFont(new Font(Font.SERIF, Font.BOLD, size));
        while (size > 7 && g.getFontMetrics().stringWidth(s) > W - 12) g.setFont(new Font(Font.SERIF, Font.BOLD, --size));
        int x = (W - g.getFontMetrics().stringWidth(s)) / 2;
        g.setColor(new Color(0, 0, 0, 160));
        g.drawString(s, x + 1, y + 1);
        g.setColor(c);
        g.drawString(s, x, y);
    }

    private static int brighter(int c) { return new Color(c).brighter().getRGB() & 0xFFFFFF; }

    private static void line(Graphics2D g, View v, Vec3 a, Vec3 b) {
        double za = a.subtract(v.eye()).dot(v.f()), zb = b.subtract(v.eye()).dot(v.f());
        if (za < 0.1 && zb < 0.1) return;
        if (za < 0.1) a = a.lerp(b, (0.1 - za) / (zb - za));
        else if (zb < 0.1) b = b.lerp(a, (0.1 - zb) / (za - zb));
        double[] p = v.project(a), q = v.project(b);
        if (p == null || q == null) return;
        g.drawLine((int) Mth.clamp((p[0] + 1) / 2 * W, -9999, 9999), (int) Mth.clamp((1 - p[1]) / 2 * H, -9999, 9999), (int) Mth.clamp((q[0] + 1) / 2 * W, -9999, 9999),
                (int) Mth.clamp((1 - q[1]) / 2 * H, -9999, 9999));
    }

    /** A box standing at {@code at}, turned to {@code yaw}: its sides that face the camera. {@code eyes}: a face on its front. */
    private static void box(List<Face> out, View v, Vec3 at, float yaw, double wide, double deep, double high, int color, boolean eyes) {
        Vec3 f = Vec3.directionFromRotation(0, yaw), r = new Vec3(-f.z, 0, f.x);
        double w = wide / 2, d = deep / 2;
        int[][] sides = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};
        double[] shade = {1, 0.8, 0.6, 0.8};
        for (int i = 0; i < 4; i++) {
            Vec3 n = f.scale(sides[i][1]).add(r.scale(sides[i][0])), across = new Vec3(-n.z, 0, n.x);
            boolean front = sides[i][0] == 0;
            Vec3 mid = at.add(n.scale(front ? d : w));
            Vec3 half = across.scale(front ? w : d);
            quad(out, v, n, mid.subtract(half), mid.add(half), mid.add(half).add(0, high, 0), mid.subtract(half).add(0, high, 0), color, shade[i], Double.NaN);
            if (!eyes || i != 0) continue;
            for (int e = -1; e <= 1; e += 2) {
                Vec3 c = mid.add(across.scale(e * w * 0.48)).add(0, high * 0.42, 0).add(n.scale(high * 0.01));
                Vec3 q = across.scale(w * 0.2);
                quad(out, v, n, c.subtract(q), c.add(q), c.add(q).add(0, high * 0.16, 0), c.subtract(q).add(0, high * 0.16, 0), 0x181818, 1, mid.add(0, high / 2, 0).distanceTo(v.eye()) - 0.001);
            }
        }
        for (int up = 0; up < 2; up++) {
            Vec3 m = at.add(0, up * high, 0), a = f.scale(d), b = r.scale(w);
            quad(out, v, new Vec3(0, up == 1 ? 1 : -1, 0), m.add(a).add(b), m.add(a).subtract(b), m.subtract(a).subtract(b), m.subtract(a).add(b), color, up == 1 ? 1.1 : 0.45, Double.NaN);
        }
    }

    /** {@code far}: how far off it is taken to be, for the order things are drawn in (NaN: its middle). */
    private static void quad(List<Face> out, View v, Vec3 normal, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double shade, double far) {
        Vec3 mid = a.add(c).scale(0.5);
        if (mid.subtract(v.eye()).dot(normal) >= 0) return;
        List<Vec3> in = List.of(a, b, c, d), cut = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Vec3 p = in.get(i), q = in.get((i + 1) % 4);
            double zp = p.subtract(v.eye()).dot(v.f()) - 0.08, zq = q.subtract(v.eye()).dot(v.f()) - 0.08;
            if (zp >= 0) cut.add(p);
            if (zp >= 0 != zq >= 0) cut.add(p.lerp(q, zp / (zp - zq)));
        }
        if (cut.size() < 3) return;
        double[][] at = new double[cut.size()][];
        for (int i = 0; i < at.length; i++) {
            double[] p = v.project(cut.get(i));
            if (p == null) return;
            at[i] = new double[]{Mth.clamp(p[0], -40, 40), Mth.clamp(p[1], -40, 40)};
        }
        Color k = new Color(color);
        out.add(new Face(Double.isNaN(far) ? mid.distanceTo(v.eye()) : far, at, new Color((int) Math.min(255, k.getRed() * shade), (int) Math.min(255, k.getGreen() * shade), (int) Math.min(255, k.getBlue() * shade)), false));
    }
}
