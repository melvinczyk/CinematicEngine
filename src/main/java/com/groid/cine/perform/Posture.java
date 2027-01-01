package com.groid.cine.perform;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How a two-armed, two-legged body holds itself: its joints, in degrees, each with how much of it is posed ({@link #w}: 0 it does what it would do by
 * itself, walking or standing; 1 it is held). {@link Rig} makes a body of it. Angles as an actor would be told them: an arm or a leg is
 * {@code [raised forward, out to its side, turned inward]}; the head, the chest and the whole body {@code [down or forward, turned to their right, leant to
 * their right]}; an elbow and a knee, how far they are bent.
 */
public final class Posture {
    public enum Joint {
        HEAD(3), CHEST(3), BODY(3), RIGHT_ARM(3), LEFT_ARM(3), RIGHT_ELBOW(1), LEFT_ELBOW(1), RIGHT_LEG(3), LEFT_LEG(3), RIGHT_KNEE(1), LEFT_KNEE(1),
        /** Blocks off the ground. */
        LIFT(1),
        /** Shivering, sobbing, fear: 0..1. */
        TREMBLE(1);

        /** How many numbers it takes. */
        public final int n;

        Joint(int n) { this.n = n; }

        public String field() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    private static final Joint[] ALL = Joint.values();
    final float[][] v = new float[ALL.length][];
    public final float[] w = new float[ALL.length];

    public Posture() { for (Joint j : ALL) v[j.ordinal()] = new float[j.n]; }

    public float[] get(Joint j) { return v[j.ordinal()]; }

    public Posture set(Joint j, float... to) {
        System.arraycopy(to, 0, v[j.ordinal()], 0, Math.min(to.length, j.n));
        return this;
    }

    public Posture add(Joint j, float... by) {
        for (int i = 0; i < Math.min(by.length, j.n); i++) v[j.ordinal()][i] += by[i];
        return this;
    }

    /** {@code k} of the way on from how it is to {@code to}, in the joints that names; one named with null is let go. */
    public void toward(Map<Joint, float[]> to, float k) { toward(to, j -> k); }

    /** The same, each joint its own way on. */
    public void toward(Map<Joint, float[]> to, java.util.function.ToDoubleFunction<Joint> on) {
        for (Map.Entry<Joint, float[]> e : to.entrySet()) {
            int j = e.getKey().ordinal();
            float k = (float) on.applyAsDouble(e.getKey());
            float[] t = e.getValue();
            if (t == null) {
                w[j] *= 1 - Math.min(1, k);
                continue;
            }
            float was = w[j] * (1 - k), now = was + k;
            if (Math.abs(now) < 1e-4F) continue;
            for (int i = 0; i < v[j].length; i++) v[j][i] = (v[j][i] * was + t[i] * k) / now;
            w[j] = now;
        }
    }

    /** This laid over what the body does by itself. */
    public Posture over(Posture own) {
        Posture o = new Posture();
        for (int j = 0; j < v.length; j++) for (int i = 0; i < v[j].length; i++) o.v[j][i] = own.v[j][i] + (v[j][i] - own.v[j][i]) * w[j];
        Arrays.fill(o.w, 1);
        return o;
    }

    // ------------------------------------------------------------------ by name

    /** Poses by name, each saying only the joints that make it: {@code ["sit", "phone"]} is both. */
    public static final Map<String, Map<Joint, float[]>> NAMED = new LinkedHashMap<>();

    private static void named(String name, Object... said) {
        Map<Joint, float[]> m = new LinkedHashMap<>();
        for (int i = 0; i < said.length; i += 2) {
            Object a = said[i + 1];
            m.put((Joint) said[i], a instanceof float[] f ? f : new float[]{((Number) a).floatValue()});
        }
        NAMED.put(name, m);
    }

    private static float[] a(double x, double y, double z) { return new float[]{(float) x, (float) y, (float) z}; }

    static {
        Joint h = Joint.HEAD, c = Joint.CHEST, b = Joint.BODY, ra = Joint.RIGHT_ARM, la = Joint.LEFT_ARM, re = Joint.RIGHT_ELBOW, le = Joint.LEFT_ELBOW, rl = Joint.RIGHT_LEG,
                ll = Joint.LEFT_LEG, rk = Joint.RIGHT_KNEE, lk = Joint.LEFT_KNEE;
        // the whole body
        named("sit", b, a(-8, 0, 0), c, a(10, 0, 0), rl, a(82, 8, 0), ll, a(80, 10, 0), rk, 6, lk, 12, ra, a(12, 12, 10), la, a(10, 14, 10), re, 30, le, 26);
        named("sit_up", rl, a(90, 6, 0), ll, a(90, 6, 0), rk, 88, lk, 88, c, a(4, 0, 0), ra, a(28, 4, 8), la, a(28, 4, 8), re, 40, le, 40);
        named("huddle", b, a(-10, 0, 0), c, a(30, 0, 0), h, a(18, 0, 0), rl, a(122, 4, 0), ll, a(118, 5, 0), rk, 112, lk, 106, ra, a(62, 6, 30), la, a(58, 6, 30), re, 62, le, 66);
        named("slump", b, a(-24, 0, 4), c, a(26, 0, 6), h, a(20, 0, 8), rl, a(64, 10, 0), ll, a(84, 12, 0), rk, 4, lk, 38, ra, a(-14, 16, 0), la, a(4, 14, 0), re, 12, le, 18);
        named("kneel", b, a(2, 0, 0), c, a(8, 0, 0), rl, a(8, 5, 0), ll, a(8, 5, 0), rk, 96, lk, 96, ra, a(12, 6, 6), la, a(12, 6, 6), re, 22, le, 22);
        named("kneel_one", c, a(8, 0, 0), rl, a(-4, 3, 0), rk, 88, ll, a(86, 4, 0), lk, 86, ra, a(10, 8, 0), la, a(48, 2, 10), re, 18, le, 42);
        named("crouch", b, a(16, 0, 0), c, a(14, 0, 0), rl, a(78, 6, 0), ll, a(66, 6, 0), rk, 96, lk, 88, ra, a(34, 8, 8), la, a(34, 8, 8), re, 46, le, 46);
        named("lie", b, a(-90, 0, 0), rl, a(3, 5, 0), ll, a(8, 6, 0), rk, 4, lk, 14, ra, a(6, 22, 0), la, a(4, 30, 0), re, 14, le, 20, h, a(0, 8, 0));
        named("lie_face_down", b, a(90, 0, 0), rl, a(0, 6, 0), ll, a(-2, 8, 0), rk, 4, lk, 10, ra, a(176, 38, 0), la, a(4, 30, 0), re, 6, le, 4, h, a(0, 50, 0));
        named("hunch", c, a(24, 0, 0), h, a(16, 0, 0), ra, a(10, 2, 14), la, a(10, 2, 14), re, 24, le, 24);
        named("proud", c, a(-8, 0, 0), h, a(-4, 0, 0), ra, a(-10, 10, 0), la, a(-10, 10, 0), re, 12, le, 12);
        named("brace", c, a(18, 0, 0), rl, a(-22, 8, 0), ll, a(34, 6, 0), rk, 14, lk, 34, ra, a(44, 14, 10), la, a(60, 10, 14), re, 62, le, 70);
        // the arms (and what goes with them)
        named("arms_down", ra, a(0, 4, 0), la, a(0, 4, 0), re, 6, le, 6);
        named("phone", ra, a(70, 6, 46), re, 118, h, a(6, 8, 8));
        named("radio", ra, a(74, 2, 44), re, 92, h, a(8, 2, 0));
        named("hand_to_mouth", la, a(72, 2, 50), le, 104, h, a(12, 0, 0));
        named("cover_face", ra, a(92, -4, 26), la, a(92, -4, 26), re, 84, le, 84, h, a(24, 0, 0), c, a(14, 0, 0));
        named("hug_self", ra, a(46, -2, 62), la, a(50, -2, 62), re, 84, le, 80, c, a(12, 0, 0));
        named("arms_crossed", ra, a(42, 4, 66), la, a(48, 4, 66), re, 86, le, 84);
        named("hands_on_hips", ra, a(-18, 42, 34), la, a(-18, 42, 34), re, 84, le, 84);
        named("point", ra, a(88, 2, 0), re, 2);
        named("reach", ra, a(80, 4, 8), re, 14, c, a(12, -10, 0));
        named("wave", ra, a(20, 128, 0), re, 34);
        named("raise", ra, a(168, 8, 0), re, 8);
        named("cheer", ra, a(160, 24, 0), la, a(160, 24, 0), re, 16, le, 16, c, a(-10, 0, 0), h, a(-14, 0, 0));
        named("plead", ra, a(58, -2, 34), la, a(58, -2, 34), re, 76, le, 76, c, a(10, 0, 0), h, a(-8, 0, 0));
        named("aim", ra, a(86, -6, 20), la, a(80, -10, 46), re, 8, le, 46, c, a(0, 14, 0));
        named("shrug", ra, a(18, 24, -30), la, a(18, 24, -30), re, 84, le, 84, h, a(0, 0, 10));
    }

    /** Lets everything go: standing, walking and looking about by itself. */
    public static final String FREE = "stand";

    public static List<String> names() {
        List<String> l = new java.util.ArrayList<>(List.of(FREE));
        l.addAll(NAMED.keySet());
        return l;
    }
}
