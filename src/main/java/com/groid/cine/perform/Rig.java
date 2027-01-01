package com.groid.cine.perform;

import com.groid.cine.perform.Posture.Joint;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A player's body made from a {@link Posture}: where its eyes and hands are, and, for one that is drawn from a skin, all of its faces, with elbows, knees and
 * a back that bend without a seam. Pure: the game and the offline pictures draw the same body. It stands on whatever is lowest of it, so that one who sits,
 * kneels or lies is on the ground and not in it.
 *
 * <p>Its own axes, in a skin's pixels: x to the body's left, y up, z the way it faces; the ground under its hips is 0. {@link #at} gives blocks from where it stands.
 */
public final class Rig {
    /** A skin's pixels to blocks: a player is 32 high, and drawn a sixteenth smaller than it is made. */
    private static final float PIXEL = 0.9375F / 16;
    private static final float DEG = Mth.DEG_TO_RAD;

    /** A skin's pixels, for what depends on them; 0 alpha: nothing there. */
    @FunctionalInterface
    public interface Skin { int argb(int x, int y); }

    /** Where a hand is to be, in blocks from where the body stands, and how surely (0..1). */
    public record Reach(Vec3 to, float how) {}

    /** One face: its corners in blocks from where the body stands, {@code uv} in a skin's pixels (null: a plain colour), {@code argb} its colour. */
    public record Quad(Vector3f[] at, Vector3f normal, @Nullable float[] uv, int argb) {}

    private final Matrix4f root = new Matrix4f(), hips, low, chest, head;
    private final Limb rightArm, leftArm, rightLeg, leftLeg;
    private final boolean slim;
    /** Pixels the hips are over the ground. */
    public final float hipsUp;

    /** An arm or a leg: its upper half's own frame (from the shoulder or hip, hanging down y) and how far the joint is bent, degrees, + forward. */
    private record Limb(Matrix4f upper, float bend) {
        Matrix4f lower(float joint) { return new Matrix4f(upper).translate(0, joint, 0).rotateX(-bend * DEG).translate(0, -joint, 0); }
    }

    public Rig(Posture p, float yaw, double scale, boolean slim, @Nullable Reach right, @Nullable Reach left) {
        this.slim = slim;
        float[] b = p.get(Joint.BODY), c = p.get(Joint.CHEST), h = p.get(Joint.HEAD);
        Matrix4f turn = new Matrix4f().rotateY(-b[1] * DEG).rotateX(b[0] * DEG).rotateZ(b[2] * DEG);
        Matrix4f r = leg(turn, p, true), l = leg(turn, p, false);
        // the lowest of it is on the ground: soles, knees, seat and back (not the arms: a hand may hang lower than a seat)
        float floor = 1e9F;
        for (Limb g : new Limb[]{new Limb(r, -p.get(Joint.RIGHT_KNEE)[0]), new Limb(l, -p.get(Joint.LEFT_KNEE)[0])}) {
            Matrix4f shin = g.lower(-6);
            for (int i = 0; i < 4; i++) {
                float x = i % 2 == 0 ? -2 : 2, z = i < 2 ? -2 : 2;
                floor = Math.min(floor, Math.min(shin.transformPosition(new Vector3f(x, -12, z)).y, Math.min(shin.transformPosition(new Vector3f(x, -6, z)).y, g.upper.transformPosition(new Vector3f(x, -6, z)).y)));
            }
        }
        for (int i = 0; i < 4; i++) floor = Math.min(floor, turn.transformPosition(new Vector3f(i % 2 == 0 ? -4 : 4, 0, i < 2 ? -2 : 2)).y);
        Matrix4f back = spine(turn, c, true);
        for (int i = 0; i < 4; i++) floor = Math.min(floor, back.transformPosition(new Vector3f(i % 2 == 0 ? -4 : 4, 6, i < 2 ? -2 : 2)).y);
        hipsUp = (float) (-floor + p.get(Joint.LIFT)[0] / (PIXEL * scale));

        root.rotateY(-yaw * DEG).scale((float) (PIXEL * scale));
        hips = new Matrix4f(root).translate(0, hipsUp, 0).mul(turn);
        low = spine(hips, c, false);
        chest = spine(hips, c, true);
        Vector3f neck = chest.transformPosition(new Vector3f(0, 6, 0));
        // the head keeps its own way, whatever the chest does under it: who bows over still looks where they look
        head = new Matrix4f().translation(neck).rotateY(-yaw * DEG).scale((float) (PIXEL * scale)).mul(turn).rotateY(-h[1] * DEG).rotateX(h[0] * DEG).rotateZ(h[2] * DEG);
        // a head is deeper than a back: of one who lies it rests on the ground, and not in it
        float under = 0;
        for (int i = 0; i < 8; i++) under = Math.min(under, head.transformPosition(new Vector3f((i & 1) == 0 ? -4.25F : 4.25F, (i & 2) == 0 ? 0 : 8.25F, (i & 4) == 0 ? -4.25F : 4.25F)).y);
        head.translateLocal(0, -under, 0);
        rightLeg = new Limb(leg(hips, p, true), -p.get(Joint.RIGHT_KNEE)[0]);
        leftLeg = new Limb(leg(hips, p, false), -p.get(Joint.LEFT_KNEE)[0]);
        rightArm = reach(arm(p, true), right, true);
        leftArm = reach(arm(p, false), left, false);
    }

    /** The back: its lower half takes a third of the bow, its upper half (from the waist up) the rest. */
    private static Matrix4f spine(Matrix4f hips, float[] c, boolean upper) {
        float k = 0.35F;
        Matrix4f m = new Matrix4f(hips).rotateY(-c[1] * k * DEG).rotateX(c[0] * k * DEG).rotateZ(c[2] * k * DEG);
        if (upper) m.translate(0, 6, 0).rotateY(-c[1] * (1 - k) * DEG).rotateX(c[0] * (1 - k) * DEG).rotateZ(c[2] * (1 - k) * DEG);
        return m;
    }

    private static Matrix4f leg(Matrix4f from, Posture p, boolean right) { return hang(new Matrix4f(from).translate(right ? -2 : 2, 0, 0), p.get(right ? Joint.RIGHT_LEG : Joint.LEFT_LEG), right); }

    private static Matrix4f hang(Matrix4f m, float[] a, boolean right) {
        int s = right ? 1 : -1;
        return m.rotateX(-a[0] * DEG).rotateZ(-s * a[1] * DEG).rotateY(s * a[2] * DEG);
    }

    private Limb arm(Posture p, boolean right) {
        return new Limb(hang(new Matrix4f(chest).translate(right ? -5 : 5, 4, 0), p.get(right ? Joint.RIGHT_ARM : Joint.LEFT_ARM), right), p.get(right ? Joint.RIGHT_ELBOW : Joint.LEFT_ELBOW)[0]);
    }

    /** The arm turned so that its hand is where it is told, the elbow down and out. */
    private Limb reach(Limb own, @Nullable Reach to, boolean right) {
        if (to == null || to.how <= 0.001F) return own;
        Matrix4f in = new Matrix4f(chest).invert();
        Vector3f shoulder = new Vector3f(right ? -5 : 5, 4, 0), hand = own.lower(-4).transformPosition(new Vector3f(0, -10, 0));
        in.transformPosition(hand);
        Vector3f want = in.transformPosition(to.to.toVector3f());
        hand.lerp(want, Math.min(1, to.how));
        Vec3 root = new Vec3(shoulder), pole = root.add(right ? -5 : 5, -9, -3);
        Ik.Reach got = Ik.solve(root, new Vec3(hand), 4, 6, pole, 0.4);
        Vector3f up = root.subtract(got.joint()).toVector3f().normalize(), fore = got.end().subtract(got.joint()).toVector3f().normalize();
        // the forearm folds toward the front of the upper arm
        Vector3f z = new Vector3f(fore).sub(new Vector3f(up).mul(fore.dot(up)));
        if (z.lengthSquared() < 1e-5F) z.set(0, 0, 1).sub(new Vector3f(up).mul(up.z));
        z.normalize();
        Vector3f x = new Vector3f(up).cross(z);
        Matrix4f m = new Matrix4f(x.x, x.y, x.z, 0, up.x, up.y, up.z, 0, z.x, z.y, z.z, 0, shoulder.x, shoulder.y, shoulder.z, 1);
        float bend = (float) Math.toDegrees(Math.acos(Mth.clamp(-fore.dot(up), -1F, 1F)));
        return new Limb(new Matrix4f(chest).mul(m), bend);
    }

    // ------------------------------------------------------------------ where things are

    public static final List<String> PARTS = List.of("eyes", "middle", "feet", "top", "head", "mouth", "chest", "right_hand", "left_hand");

    /** A part of the body, blocks from where it stands. */
    public Vec3 at(String part) {
        Matrix4f m;
        Vector3f p = new Vector3f();
        switch (part) {
            case "eyes" -> {
                m = head;
                p.set(0, 3.6F, 3);
            }
            case "head" -> {
                m = head;
                p.set(0, 4, 0);
            }
            case "mouth" -> {
                m = head;
                p.set(0, 1.2F, 4.6F);
            }
            case "top" -> {
                m = head;
                p.set(0, 8, 0);
            }
            case "right_hand", "left_hand" -> {
                m = (part.startsWith("right") ? rightArm : leftArm).lower(-4);
                p.set(0, -9.5F, 0);
            }
            case "chest" -> {
                m = chest;
                p.set(0, 3, 0);
            }
            case "middle" -> {
                m = low;
                p.set(0, 4, 0);
            }
            default -> { return Vec3.ZERO; }
        }
        return new Vec3(m.transformPosition(p));
    }

    /** The way the face looks. */
    public Vec3 facing() { return new Vec3(head.transformDirection(new Vector3f(0, 0, 1)).normalize()); }

    /**
     * The frame something held hangs in, as the game's own models have an arm (its shoulder at the top, y down it, z behind, in blocks): an item drawn by it is
     * held as a player holds it.
     */
    public Matrix4f hand(boolean right) {
        return new Matrix4f((right ? rightArm : leftArm).lower(-4)).scale(16).rotateX((float) Math.PI);
    }

    /** Where the game's item renderer is to begin for what it holds: {@code size} 1 as players hold things, {@code turn} degrees about the grip. */
    public Matrix4f held(boolean right, double size, float[] turn) {
        return hand(right).rotateX((float) Math.toRadians(-90)).rotateY((float) Math.PI).translate((right ? 1 : -1) / 16F, 0.125F, -0.625F)
                .rotateXYZ((float) Math.toRadians(turn[0]), (float) Math.toRadians(turn[1]), (float) Math.toRadians(turn[2])).scale((float) size);
    }

    // ------------------------------------------------------------------ all its faces

    /**
     * The body in a skin. {@code pixels}: with them the hat layer (hair, a hood) stands out of the head pixel by pixel; without, it is a box round it.
     * {@code face}: its features and what they show, or null for the skin's own.
     */
    public List<Quad> quads(@Nullable Skin pixels, @Nullable Face.Features features, @Nullable float[] face, float time) {
        List<Quad> out = new ArrayList<>(400);
        float a = slim ? 3 : 4, off = slim ? 0.5F : 1;
        for (int layer = 0; layer < 2; layer++) {
            float fat = layer * 0.25F;
            boolean over = layer == 1;
            tube(out, low, chest, 0, 6, 12, 6, 8, 4, 0, fat, over ? 16 : 16, over ? 32 : 16, 12, over);
            limb(out, rightArm, 2, -4, -10, a, 4, -off, fat, 40, over ? 32 : 16, over);
            limb(out, leftArm, 2, -4, -10, a, 4, off, fat, over ? 48 : 32, 48, over);
            limb(out, rightLeg, 0, -6, -12, 4, 4, 0, fat, 0, over ? 32 : 16, over);
            limb(out, leftLeg, 0, -6, -12, 4, 4, 0, fat, over ? 0 : 16, 48, over);
        }
        box(out, head, -4, 0, -4, 8, 8, 8, 0, 0, 0);
        if (features != null && face != null) face(out, features, face, pixels, time);
        if (pixels == null) box(out, head, -4, 0, -4, 8, 8, 8, 0.5F, 32, 0);
        else hair(out, pixels);
        return out;
    }

    private static void limb(List<Quad> out, Limb l, float top, float joint, float end, float w, float d, float x, float fat, int u, int v, boolean over) {
        Matrix4f lower = l.lower(joint);
        ring(out, l.upper, lower, top, joint, end, w, d, x, fat, u, v, (int) (top - end), l.bend, over);
    }

    /** The trunk: two halves that share the waist. */
    private static void tube(List<Quad> out, Matrix4f low, Matrix4f high, float y0, float y1, float y2, float shared, float w, float d, float x, float fat, int u, int v, int h, boolean over) {
        // told from the top down, as a limb is: the chest's own frame has the waist at 0
        Matrix4f up = new Matrix4f(high).translate(0, -shared, 0);
        ring(out, up, low, y2, y1, y0, w, d, x, fat, u, v, h, Float.NaN, over);
    }

    /**
     * A box that bends half way: a ring of corners at its top, one at its joint that both halves share (cut across the bend, as a mitre is), one at its end.
     */
    private static void ring(List<Quad> out, Matrix4f upper, Matrix4f lower, float top, float joint, float end, float w, float d, float x, float fat, int u, int v, int h, float bend, boolean over) {
        float[][] c = {{-1, 1}, {1, 1}, {1, -1}, {-1, -1}};
        Vector3f[][] r = new Vector3f[3][4];
        for (int i = 0; i < 4; i++) {
            float px = x + c[i][0] * (w / 2 + fat), pz = c[i][1] * (d / 2 + fat);
            r[0][i] = upper.transformPosition(new Vector3f(px, top + fat, pz));
            r[2][i] = lower.transformPosition(new Vector3f(px, end - fat, pz));
            if (Float.isNaN(bend)) {
                r[1][i] = upper.transformPosition(new Vector3f(px, joint, pz)).lerp(lower.transformPosition(new Vector3f(px, joint, pz)), 0.5F);
            } else {
                float half = -bend / 2 * DEG, wide = Math.min(1.28F, 1 / Math.max(0.2F, Mth.cos(half)));
                r[1][i] = new Matrix4f(upper).translate(0, joint, 0).rotateX(half).transformPosition(new Vector3f(px, 0, pz * wide));
            }
        }
        int wi = (int) w, di = (int) d;
        // front, their left, back, their right: where each is in the skin (its left edge is the corner it starts from)
        int[] at = {u + di, u + di + wi, u + 2 * di + wi, u}, wide = {wi, di, wi, di};
        float cut = v + di + (top - joint);
        for (int s = 0; s < 4; s++) {
            int i = s, k = (s + 1) % 4;
            quad(out, r[0][i], r[0][k], r[1][k], r[1][i], at[s], v + di, at[s] + wide[s], cut);
            quad(out, r[1][i], r[1][k], r[2][k], r[2][i], at[s], cut, at[s] + wide[s], v + di + h);
        }
        quad(out, r[0][3], r[0][2], r[0][1], r[0][0], u + di, v, u + di + wi, v + di);
        quad(out, r[2][0], r[2][1], r[2][2], r[2][3], u + di + wi, v, u + di + 2 * wi, v + di);
    }

    private static void box(List<Quad> out, Matrix4f m, float x, float y, float z, int w, int h, int d, float fat, int u, int v) {
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) p[i] = m.transformPosition(new Vector3f(x + ((i & 1) != 0 ? w + fat : -fat), y + ((i & 2) != 0 ? h + fat : -fat), z + ((i & 4) != 0 ? d + fat : -fat)));
        quad(out, p[6], p[7], p[5], p[4], u + d, v + d, u + d + w, v + d + h);
        quad(out, p[7], p[3], p[1], p[5], u + d + w, v + d, u + 2 * d + w, v + d + h);
        quad(out, p[3], p[2], p[0], p[1], u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h);
        quad(out, p[2], p[6], p[4], p[0], u, v + d, u + d, v + d + h);
        quad(out, p[2], p[3], p[7], p[6], u + d, v, u + d + w, v + d);
        quad(out, p[4], p[5], p[1], p[0], u + d + w, v, u + d + 2 * w, v + d);
    }

    /** Corners as the face is looked at: top left, top right, bottom right, bottom left. */
    private static void quad(List<Quad> out, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float u0, float v0, float u1, float v1) {
        Vector3f n = normal(a, b, c, d);
        if (n != null) out.add(new Quad(new Vector3f[]{a, b, c, d}, n, new float[]{u0, v0, u1, v1}, 0xFFFFFFFF));
    }

    private static void plain(List<Quad> out, int argb, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f n = normal(a, b, c, d);
        if (n != null) out.add(new Quad(new Vector3f[]{a, b, c, d}, n, null, argb));
    }

    @Nullable
    private static Vector3f normal(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f n = new Vector3f(d).sub(b).cross(new Vector3f(c).sub(a));
        return n.lengthSquared() < 1e-14F ? null : n.normalize();
    }

    /** The hat layer, each of its pixels a little block standing out of the head. */
    private void hair(List<Quad> out, Skin s) {
        for (Quad q : HAIR.computeIfAbsent(s, Rig::hair)) {
            Vector3f[] at = new Vector3f[4];
            for (int i = 0; i < 4; i++) at[i] = head.transformPosition(new Vector3f(q.at[i]));
            out.add(new Quad(at, head.transformDirection(new Vector3f(q.normal)).normalize(), q.uv, q.argb));
        }
    }

    /** A skin's hair in the head's own space: the same in every frame. */
    private static final Map<Skin, List<Quad>> HAIR = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static List<Quad> hair(Skin s) {
        List<Quad> out = new ArrayList<>();
        // each side of the head: where it is in the skin, which way it looks, which way its pixels run across and down
        int[][] at = {{40, 8}, {48, 8}, {56, 8}, {32, 8}, {40, 0}, {48, 0}};
        float[][][] way = {{{0, 0, 1}, {1, 0, 0}, {0, -1, 0}}, {{1, 0, 0}, {0, 0, -1}, {0, -1, 0}}, {{0, 0, -1}, {-1, 0, 0}, {0, -1, 0}}, {{-1, 0, 0}, {0, 0, 1}, {0, -1, 0}},
                {{0, 1, 0}, {1, 0, 0}, {0, 0, 1}}, {{0, -1, 0}, {1, 0, 0}, {0, 0, -1}}};
        float in = 3.98F, far = 4.85F, big = 1.1F;
        for (int f = 0; f < 6; f++) for (int i = 0; i < 8; i++) for (int j = 0; j < 8; j++) {
            int u = at[f][0] + i, v = at[f][1] + j;
            if (s.argb(u, v) >>> 24 < 24) continue;
            float x0 = (i - 4) * big, x1 = x0 + big, y0 = (j - 4) * big, y1 = y0 + big;
            Vector3f[] o = {hair(way[f], x0, y0, far), hair(way[f], x1, y0, far), hair(way[f], x1, y1, far), hair(way[f], x0, y1, far)};
            Vector3f[] n = {hair(way[f], x0, y0, in), hair(way[f], x1, y0, in), hair(way[f], x1, y1, in), hair(way[f], x0, y1, in)};
            quad(out, o[0], o[1], o[2], o[3], u, v, u + 1, v + 1);
            int[][] next = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            for (int e = 0; e < 4; e++) {
                int a = i + next[e][0], b = j + next[e][1];
                if (a >= 0 && a < 8 && b >= 0 && b < 8 && s.argb(at[f][0] + a, at[f][1] + b) >>> 24 >= 24) continue;
                int k = (e + 1) % 4;
                quad(out, n[e], n[k], o[k], o[e], u, v, u + 1, v + 1);
            }
        }
        return out;
    }

    private static Vector3f hair(float[][] way, float x, float y, float z) {
        Vector3f p = new Vector3f(0, 4, 0);
        float[] by = {z, x, y};
        for (int i = 0; i < 3; i++) p.add(way[i][0] * by[i], way[i][1] * by[i], way[i][2] * by[i]);
        return p;
    }

    /** A point of the face, in its own pixels from its top left as it is looked at, {@code z} out of it. */
    private Vector3f on(float x, float y, float z) { return head.transformPosition(new Vector3f(-4 + x, 8 - y, 4 + z)); }

    private void rect(List<Quad> out, int argb, float x0, float y0, float x1, float y1, float z) {
        if (x1 - x0 > 0.01F && y1 - y0 > 0.01F) plain(out, argb, on(x0, y0, z), on(x1, y0, z), on(x1, y1, z), on(x0, y1, z));
    }

    private void face(List<Quad> out, Face.Features f, float[] s, @Nullable Skin pixels, float time) {
        float w = f.wide(), h = f.high(), lids = s[Face.Part.LIDS.ordinal()], squint = s[Face.Part.SQUINT.ordinal()], tears = s[Face.Part.TEARS.ordinal()];
        float ex = s[Face.Part.EYES_X.ordinal()], ey = s[Face.Part.EYES_Y.ordinal()], brows = s[Face.Part.BROWS.ordinal()], slant = s[Face.Part.SLANT.ordinal()];
        for (int i = 0; i < 2; i++) {
            float x = f.eyes()[i][0], y = f.eyes()[i][1];
            int lid = 0xFF000000 | (f.lid() != 0 ? f.lid() : pixels == null ? 0xC89878 : pixels.argb(8 + Math.round((f.eyes()[0][0] + w + f.eyes()[1][0]) / 2 - 0.5F), 8 + (int) y));
            rect(out, f.white(), x, y, x + w, y + h, 0.03F);
            float iw = Math.max(0.5F, w * 0.5F), ih = Math.min(h, Math.max(0.9F, h * 0.8F)), slack = h - ih;
            // (their right is our left)
            float ix = x + (w - iw) * Mth.clamp(0.5F - ex * 0.5F, 0, 1), iy = y + slack / 2 - ey * (slack / 2 + 0.22F);
            float top = Math.max(y, iy), bottom = Math.min(y + h, iy + ih);
            rect(out, f.iris(), ix, top, ix + iw, bottom, 0.06F);
            rect(out, dark(f.iris()), ix + iw * 0.3F, Math.max(top, iy + ih * 0.25F), ix + iw * 0.7F, Math.min(bottom, iy + ih * 0.8F), 0.075F);
            float shut = Mth.clamp(lids, 0, 1) * h, up = Mth.clamp(squint, 0, 1) * h * 0.5F * (1 - 0.6F * lids);
            rect(out, lid, x - 0.02F, y - 0.02F, x + w + 0.02F, y + shut, 0.1F);
            // the lash: what makes a lid read as one
            if (shut > 0.02F) rect(out, shade(lid, 0.5F), x - 0.02F, y + shut - Math.min(0.16F, shut), x + w + 0.02F, y + shut, 0.11F);
            rect(out, lid, x - 0.02F, y + h - up, x + w + 0.02F, y + h + 0.02F, 0.1F);
            if (tears > 0.02F) {
                float well = Math.min(1, tears * 2) * 0.22F;
                rect(out, 0xFF8FC4F0, x + 0.1F, y + h - up - well, x + w - 0.1F, y + h - up + 0.04F, 0.12F);
                float run = Mth.clamp(tears * 2 - 1, 0, 1);
                if (run > 0) for (int k = 0; k < 2; k++) {
                    // two drops an eye, one after the other, each leaving its track
                    float u = (time / 46 + k * 0.5F + i * 0.23F) % 1, tx = x + w * (i == 0 ? 0.3F : 0.55F) + k * 0.28F, end = y + h + Math.min(1, u * 1.5F) * (7.6F - y - h) * run;
                    rect(out, 0xFFA9D2F2, tx, y + h, tx + 0.2F, end, 0.12F);
                    rect(out, 0xFFD8EEFF, tx - 0.06F, end - 0.3F, tx + 0.26F, end + 0.1F, 0.14F);
                }
            }
            if (f.brow() != 0) {
                float by = y - 0.75F - brows * 0.7F, tilt = slant * 0.5F, in = by + tilt, outer = by - tilt * 0.5F, l = i == 0 ? outer : in, r = i == 0 ? in : outer;
                plain(out, f.brow(), on(x - 0.15F, l - 0.38F, 0.2F), on(x + w + 0.15F, r - 0.38F, 0.2F), on(x + w + 0.15F, r + 0.38F, 0.2F), on(x - 0.15F, l + 0.38F, 0.2F));
            }
        }
        if (f.mouth() == null) return;
        float mx = f.mouth()[0], my = f.mouth()[1] + 0.5F, mw = f.mouth()[2], open = Mth.clamp(s[Face.Part.MOUTH.ordinal()], 0, 1), smile = s[Face.Part.SMILE.ordinal()];
        float half = 0.14F + open * 0.75F, in = open * mw * 0.16F;
        rect(out, 0xFF5A2A28, mx + in, my - half * 0.6F, mx + mw - in, my + half, 0.03F);
        if (open > 0.25F) rect(out, 0xFFE8E0D8, mx + in + 0.15F, my - half * 0.6F, mx + mw - in - 0.15F, my - half * 0.6F + 0.2F, 0.05F);
        // the corners, up or down
        for (int i = 0; i < 2; i++) {
            float x = i == 0 ? mx - 0.35F : mx + mw - 0.05F, y = my - smile * 0.42F;
            if (Math.abs(smile) > 0.15F) rect(out, 0xFF5A2A28, x, y - 0.17F, x + 0.4F, y + 0.17F, 0.04F);
        }
    }

    private static int dark(int c) { return shade(c, 0.35F); }

    private static int shade(int c, float k) {
        return c & 0xFF000000 | (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k);
    }
}
