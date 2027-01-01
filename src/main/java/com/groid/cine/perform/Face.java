package com.groid.cine.perform;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A face that acts: eyes that turn, lids, brows, a mouth and tears, drawn over the face of a skin ({@link Rig}). What it shows is numbers
 * ({@link Part}); where its features are is {@link Features}.
 */
public final class Face {
    public enum Part {
        /** The upper lid: 0 wide open, 1 shut. */
        LIDS,
        /** The lower lid, up: a squint, a smile, pain. */
        SQUINT,
        /** -1 down on the eyes, 1 high. */
        BROWS,
        /** -1 the inner ends up (grief, fear), 1 down (anger). */
        SLANT,
        /** -1 to their left, 1 to their right; and -1 down, 1 up. Besides where the head's look takes them. */
        EYES_X, EYES_Y,
        /** 0 shut, 1 a shout. */
        MOUTH,
        /** -1 to 1. */
        SMILE,
        /** 0 none, a half: they stand in the eyes, 1 they run. */
        TEARS
    }

    private static final Part[] ALL = Part.values();
    /** At rest. */
    public static final float[] REST = {0.12F, 0, 0, 0, 0, 0, 0, 0, 0};

    private Face() {}

    public static int count() { return ALL.length; }

    /** Expressions by name: every part of each, so that one replaces another. */
    public static final Map<String, float[]> NAMED = new LinkedHashMap<>();

    static {
        NAMED.put("calm", REST);
        NAMED.put("sad", new float[]{0.38F, 0.1F, 0.1F, -0.8F, 0, -0.35F, 0, -0.5F, 0});
        NAMED.put("crying", new float[]{0.5F, 0.3F, 0.15F, -1, 0, -0.3F, 0.12F, -0.8F, 1});
        NAMED.put("afraid", new float[]{0, 0, 0.8F, -0.8F, 0, 0, 0.18F, -0.5F, 0});
        NAMED.put("shocked", new float[]{0, 0, 1, -0.2F, 0, 0, 0.5F, 0, 0});
        NAMED.put("angry", new float[]{0.3F, 0.25F, -0.7F, 1, 0, 0, 0, -0.5F, 0});
        NAMED.put("shouting", new float[]{0.15F, 0.3F, -0.5F, 1, 0, 0, 0.9F, -0.4F, 0});
        NAMED.put("determined", new float[]{0.25F, 0.12F, -0.5F, 0.6F, 0, 0, 0, 0, 0});
        NAMED.put("pain", new float[]{0.8F, 0.5F, -0.4F, -0.5F, 0, 0, 0.35F, -0.7F, 0});
        NAMED.put("tired", new float[]{0.55F, 0.05F, -0.1F, -0.25F, 0, -0.3F, 0, -0.1F, 0});
        NAMED.put("suspicious", new float[]{0.45F, 0.35F, -0.35F, 0.35F, 0, 0, 0, -0.15F, 0});
        NAMED.put("happy", new float[]{0.15F, 0.35F, 0.35F, 0, 0, 0, 0.1F, 0.9F, 0});
        NAMED.put("smirk", new float[]{0.35F, 0.15F, 0.1F, 0.3F, 0.3F, 0, 0, 0.5F, 0});
        NAMED.put("shut", new float[]{1, 0, -0.1F, 0, 0, 0, 0, 0, 0});
    }

    public static List<String> names() { return List.copyOf(NAMED.keySet()); }

    /**
     * Where a skin's face has its features, in the skin's own pixels of the 8 by 8 face, from its top left as it is looked at.
     *
     * @param eyes  the top left pixel of each eye: theirs on the right (our left), then the other
     * @param brow  its colour; 0: none of its own
     * @param lid   the lids' colour; 0: the skin's own between the eyes
     * @param mouth its left pixel, its row and how wide; null: none is drawn (a scarf, a beard, a mask)
     */
    public record Features(float[][] eyes, float wide, float high, int white, int iris, int brow, int lid, @org.jetbrains.annotations.Nullable float[] mouth) {}

    /** The lids' own business: shut for a moment every few seconds, 0..1; the same on every screen. */
    public static float blink(float time, long seed) {
        float beat = 62 + 46 * Gaze.unit(seed, 11);
        int n = (int) Math.floor(time / beat);
        float at = Gaze.unit(seed + n * 31L, 12) * (beat - 12), u = time - n * beat - at;
        // (now and then twice)
        if (u > 6 && Gaze.unit(seed + n, 13) > 0.75F) u -= 6.5F;
        return u < 0 || u > 5 ? 0 : u < 1.5F ? u / 1.5F : u < 2.5F ? 1 : 1 - (u - 2.5F) / 2.5F;
    }

    /** A mouth going as its words do, 0..1. */
    public static float talking(float time, long seed) {
        return Math.max(0, 0.42F + 0.6F * Noise.value(time / 20 * 7.5, seed ^ 0x77L)) * (0.75F + 0.25F * Noise.value(time / 20 * 1.7, seed));
    }
}
