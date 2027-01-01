package com.groid.cine.fx;

import com.groid.cine.perform.Gaze;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What falls or drifts through the air of a scene: each flake where the time says it is, the same on every screen, and standing in the world as the camera goes
 * through it. Pure: the offline pictures have the same snow.
 */
public final class Air {
    /** One flake: {@code tail}, where its streak ends (null: it is a dot). {@code glows}: it is light itself. */
    public record Flake(Vec3 at, Vec3 tail, float size, int argb, boolean glows) {}

    /**
     * @param many  how many are about the camera, {@code reach} blocks each way
     * @param falls blocks a tick down (below 0: up); {@code drifts} sideways by itself; {@code blown} by the wind, when the scene says none
     */
    private record Kind(int many, double reach, double falls, double drifts, double blown, float small, float large, int[] colors, double streak, boolean glows) {}

    private static final Map<String, Kind> KINDS = Map.of(
            "snow", new Kind(900, 13, 0.05, 0.35, 0.012, 0.022F, 0.055F, new int[]{0xF4F8FF, 0xDCE6F4}, 0, false),
            "blizzard", new Kind(2200, 13, 0.1, 0.5, 0.34, 0.018F, 0.045F, new int[]{0xF4F8FF, 0xDCE6F4}, 0.9, false),
            "ash", new Kind(600, 12, 0.02, 0.5, 0.008, 0.018F, 0.05F, new int[]{0x6A6668, 0x3C3A3C, 0x8C8688}, 0, false),
            "embers", new Kind(260, 11, -0.035, 0.6, 0.01, 0.012F, 0.034F, new int[]{0xFFB040, 0xFF7020, 0xFFD890}, 0, true),
            "dust", new Kind(420, 8, 0.0015, 0.5, 0.002, 0.007F, 0.016F, new int[]{0xE8DCC0, 0xC8BCA0}, 0, false),
            "rain", new Kind(1500, 12, 0.75, 0, 0.02, 0.008F, 0.013F, new int[]{0xA8BCD8, 0x8CA4C8}, 1, false));

    private Air() {}

    /** The flakes round {@code eye} at {@code t}; {@code amount} 1: as many as the kind has. {@code wind}: blocks a tick, or null for its own, toward {@code front}. */
    public static List<Flake> flakes(String kind, float t, float amount, Vec3 eye, Vec3 wind, Vec3 front, long seed) {
        Kind k = KINDS.get(kind);
        List<Flake> out = new ArrayList<>();
        if (k == null || amount <= 0) return out;
        Vec3 blow = wind != null ? wind : new Vec3(-front.z, 0, front.x).scale(k.blown);
        int n = (int) (k.many * amount);
        double two = k.reach * 2;
        float[] own = own(seed, n);
        double bx = blow.x * t, by = blow.y * t, bz = blow.z * t, sway = k.drifts * 0.5, lx = eye.x - k.reach, ly = eye.y - k.reach, lz = eye.z - k.reach, reach2 = k.reach * k.reach;
        for (int i = 0; i < n; i++) {
            float a = own[i * 4], b = own[i * 4 + 1], c = own[i * 4 + 2], pace = 0.7F + 0.6F * own[i * 4 + 3], w = t * 0.045F * (0.6F + a);
            // (the same flake again wherever the camera goes: the box it is in goes with the eye, the flake does not)
            double x = lx + mod(a * two + bx * pace + Mth.sin(w + b * 6.3F) * sway - lx, two), y = ly + mod(b * two + by - k.falls * pace * t - ly, two),
                    z = lz + mod(c * two + bz * pace + Mth.cos(w * 0.83F + c * 6.3F) * sway - lz, two), dx = x - eye.x, dy = y - eye.y, dz = z - eye.z, far = dx * dx + dy * dy + dz * dz;
            if (far > reach2 || far < 0.0625) continue;
            far = Math.sqrt(far);
            Vec3 at = new Vec3(x, y, z);
            float alpha = (float) (Mth.clamp((k.reach - far) / (k.reach * 0.35), 0, 1) * Mth.clamp((far - 0.25) / 0.6, 0, 1)) * (k.streak == 1 ? 0.45F : 0.9F);
            if (k.glows) alpha *= 0.5F + 0.5F * Mth.sin(t * 0.3F * pace + a * 40);
            if (alpha < 0.03F) continue;
            Vec3 tail = k.streak == 0 ? null : at.subtract(blow.add(0, -k.falls, 0).scale(pace * k.streak));
            out.add(new Flake(at, tail, Mth.lerp(c * c, k.small, k.large), (int) (Math.min(1, alpha) * 255) << 24 | k.colors[i % k.colors.length], k.glows));
        }
        return out;
    }

    /** What each flake has of its own, worked out once: four numbers, 0 to 1. */
    private record Own(long seed, float[] of) {}

    private static volatile Own last = new Own(0, new float[0]);

    private static float[] own(long seed, int n) {
        Own o = last;
        if (o.seed == seed && o.of.length >= n * 4) return o.of;
        float[] of = new float[n * 4];
        for (int i = 0; i < of.length; i++) of[i] = Gaze.unit(seed + i / 4 * 0x9E37L, i % 4 + 1);
        last = new Own(seed, of);
        return of;
    }

    private static double mod(double a, double b) { return a - Math.floor(a / b) * b; }
}
