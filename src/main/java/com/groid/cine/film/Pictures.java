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
    private final List<double[]> set = new ArrayList<>();

    private record Face(double far, double[][] at, Color color) {}

    Pictures(Film film) {
        this.film = film;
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

    BufferedImage frame(float t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Shot shot = s.camera(t, false);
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
        for (double[] b : set) box(faces, v, new Vec3((b[0] + b[3]) / 2, b[1], (b[2] + b[5]) / 2), 0, b[3] - b[0], b[5] - b[2], b[4] - b[1], 0x8A8078, false);
        int n = 0;
        for (Film.Role r : film.cast.values()) {
            int color = COLORS[n++ % COLORS.length];
            if (r.kind == Film.Kind.VIEWER ? !film.showViewer : r.kind == Film.Kind.ACTOR && !s.shown(r.name, t)) continue;
            Stage.Body b = s.body(r.name, t);
            double head = Mth.clamp((b.height() - b.eyes()) * 2.6, b.height() * 0.12, b.width() * 1.1), neck = b.height() - head;
            if (r.thing) box(faces, v, b.feet(), b.yaw(), b.width(), b.width(), b.height(), color, false);
            else {
                box(faces, v, b.feet(), b.yaw(), b.width() * 0.8, b.width() * 0.4, neck, color, false);
                box(faces, v, b.feet().add(0, neck, 0), b.yaw() + s.gaze(r.name, t)[0], head, head, head, brighter(color), true);
            }
        }
        faces.sort(Comparator.comparingDouble(Face::far).reversed());
        for (Face f : faces) {
            Polygon p = new Polygon();
            for (double[] q : f.at) p.addPoint((int) Math.round((q[0] + 1) / 2 * W), (int) Math.round((1 - q[1]) / 2 * H));
            g.setColor(f.color);
            g.fillPolygon(p);
            g.setColor(new Color(0, 0, 0, 90));
            g.drawPolygon(p);
        }
        over(g, t);
        g.dispose();
        return img;
    }

    /** What is laid over the picture: washes, bars, words. */
    private void over(Graphics2D g, float t) {
        wash(g, film.tintColor(t), film.tint(t));
        int bar = Math.round(H * 0.11F);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, W, bar);
        g.fillRect(0, H - bar, W, bar);
        for (Film.Cue c : film.cues) {
            if (t < c.at || t >= c.end()) continue;
            switch (c.act) {
                case SAY -> words(g, (c.who.isEmpty() ? "" : c.who + ": ") + (c.text == null ? "[" + c.id + "]" : FilmReader.plain(c.text)), H - 9, 11, new Color(0xF2EDE4));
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
        out.add(new Face(Double.isNaN(far) ? mid.distanceTo(v.eye()) : far, at, new Color((int) Math.min(255, k.getRed() * shade), (int) Math.min(255, k.getGreen() * shade), (int) Math.min(255, k.getBlue() * shade))));
    }
}
