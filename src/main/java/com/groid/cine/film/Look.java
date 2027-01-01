package com.groid.cine.film;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** How a whole film is shown: the shape of its picture, its subtitles, its hour and weather, how many poses a second its actors are drawn in. */
final class Look {
    /** What a grade is made of. */
    enum Grade {
        /** 0 grey, 1 as it is. */
        SATURATION,
        CONTRAST,
        /** How much light: 1 as it is. */
        EXPOSURE,
        /** -1 blue, 1 amber. */
        WARMTH,
        /** The blacks raised: a haze, old film. */
        LIFT,
        /** Light that spills from what is bright. */
        GLOW,
        GRAIN
    }

    static final float[] PLAIN = {1, 1, 1, 0, 0, 0, 0};
    static final Map<String, float[]> GRADES = new LinkedHashMap<>();

    static {
        GRADES.put("winter", new float[]{0.55F, 0.92F, 0.9F, -0.38F, 0.045F, 0.4F, 0.1F});
        GRADES.put("night", new float[]{0.5F, 1.08F, 0.62F, -0.5F, 0.02F, 0.3F, 0.12F});
        GRADES.put("dread", new float[]{0.4F, 1.15F, 0.78F, -0.12F, 0, 0.15F, 0.22F});
        GRADES.put("memory", new float[]{0.7F, 0.84F, 1.08F, 0.35F, 0.07F, 0.65F, 0.12F});
        GRADES.put("golden", new float[]{1.1F, 1.04F, 1.04F, 0.45F, 0.02F, 0.5F, 0});
        GRADES.put("dream", new float[]{0.85F, 0.8F, 1.12F, -0.08F, 0.08F, 1, 0});
        GRADES.put("noir", new float[]{0, 1.3F, 0.92F, 0, 0, 0.3F, 0.3F});
        GRADES.put("hell", new float[]{0.9F, 1.2F, 0.85F, 0.8F, 0.01F, 0.6F, 0.15F});
    }

    static final List<String> AIRS = List.of("none", "snow", "blizzard", "ash", "embers", "dust", "rain");
    static final List<String> THROUGH = List.of("radio", "phone", "wall", "water", "far");
    static final Map<String, Integer> HOURS = new LinkedHashMap<>();

    static {
        Object[] h = {"dawn", 23200, "morning", 1000, "noon", 6000, "afternoon", 9500, "dusk", 12600, "night", 15000, "midnight", 18000};
        for (int i = 0; i < h.length; i += 2) HOURS.put((String) h[i], (Integer) h[i + 1]);
    }

    /** The picture's width to its height, between its bars; 0: the bars the engine always has. */
    double ratio;
    /** Lines alone in the lower bar, leaning, each in its speaker's colour, with no name. */
    boolean film;
    @org.jetbrains.annotations.Nullable String font;
    /** The hour the sky shows, 0 to 24000; -1: the world's. */
    int hour = -1;
    /** clear, rain, thunder; null: the world's. */
    @org.jetbrains.annotations.Nullable String weather;
    /** Poses a second the actors are drawn in; 0: as smooth as the game. */
    int stepped;

    /** The time actors are drawn at: held from one pose to the next. */
    float drawn(float t) {
        if (stepped <= 0) return t;
        float every = 20F / stepped;
        return (float) Math.floor(t / every + 1e-3) * every;
    }

    /** How much of the height each bar takes, in a window {@code w} by {@code h}. */
    double bar(double w, double h) { return ratio <= 0 ? 0.11 : Math.max(0, (1 - w / h / ratio) / 2); }
}
