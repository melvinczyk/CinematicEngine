package com.groid.cine.film;

import com.groid.cine.perform.Face;
import com.groid.cine.perform.Gaze;
import com.groid.cine.perform.Life;
import com.groid.cine.perform.Noise;
import com.groid.cine.perform.Posture;
import com.groid.cine.perform.Posture.Joint;
import com.groid.cine.perform.Rig;
import com.groid.cine.perform.Talk;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How an actor holds itself at a time: what its {@code pose} and {@code face} cues have asked of it by then, over what a body does by itself (walks, breathes,
 * looks, nods as it talks, blinks). Sums of the time alone, as all of a film is.
 */
final class Acting {
    /** How much of itself a body is asked for. */
    enum How {
        /** As it is drawn. */
        WHOLE,
        /** Without the shivers, the nods and the breath: what a camera follows. */
        CALM,
        /** And not looking anywhere: where its eyes are, for working out where it looks. */
        STILL
    }

    private final Staging s;

    Acting(Staging s) { this.s = s; }

    /** It is drawn from a skin, with joints that bend. */
    static boolean puppet(Film.Role r) { return r.skin != null; }

    /** It has a posture of its own to be framed by. */
    boolean posed(Film.Role r) {
        if (r.kind != Film.Kind.ACTOR) return false;
        if (puppet(r)) return true;
        for (Film.Cue c : s.film.cues) if (c.act == Film.Act.POSE && c.who.equals(r.name)) return true;
        return false;
    }

    /** What has been asked of it by {@code t}, without what it does by itself. */
    private Posture asked(String name, float t) {
        Posture p = new Posture();
        for (Film.Cue c : s.film.cues) {
            if (c.at > t) break;
            if (c.act != Film.Act.POSE || !c.who.equals(name)) continue;
            // (long over: it is as it was told)
            if (t - c.at >= c.ticks + 6) p.toward(c.joints, 1);
            else p.toward(c.joints, j -> c.ease.shape(c.ticks <= 0 ? 1 : (t - c.at - late(j, c.ticks)) / c.ticks));
        }
        return p;
    }

    /** No two parts of a body start and stop together: the head goes first, the chest after it, the arms, and the elbows last. */
    private static float late(Joint j, int ticks) {
        float whole = Math.min(6, ticks * 0.4F);
        return whole * switch (j) {
            case HEAD, BODY, LIFT, TREMBLE -> 0;
            case CHEST, RIGHT_LEG, LEFT_LEG, RIGHT_KNEE, LEFT_KNEE -> 0.3F;
            case RIGHT_ARM -> 0.55F;
            case LEFT_ARM -> 0.75F;
            case RIGHT_ELBOW -> 0.8F;
            case LEFT_ELBOW -> 1;
        };
    }

    Posture posture(Film.Role r, float t, How how) {
        Posture own = new Posture(), asked = asked(r.name, t);
        long seed = r.name.hashCode();
        float[] walked = s.walked(r.name, t);
        float go = (float) Math.min(1, walked[1] * 14 / r.scale), turn = (float) (walked[0] / (1.5 * r.scale) * Math.PI * 2);
        float swing = Mth.sin(turn) * 32 * go;
        own.set(Joint.RIGHT_LEG, swing, 0, 0).set(Joint.LEFT_LEG, -swing, 0, 0);
        own.set(Joint.RIGHT_KNEE, (4 + 42 * Math.max(0, Mth.cos(turn))) * go).set(Joint.LEFT_KNEE, (4 + 42 * Math.max(0, -Mth.cos(turn))) * go);
        own.set(Joint.RIGHT_ARM, -swing * 0.8F, 4, 0).set(Joint.LEFT_ARM, swing * 0.8F, 4, 0).set(Joint.RIGHT_ELBOW, 7 + 16 * go).set(Joint.LEFT_ELBOW, 7 + 16 * go);
        own.set(Joint.CHEST, 5 * go, -Mth.sin(turn) * 5 * go, 0);
        Posture p = asked.over(own);
        if (how != How.STILL) {
            float[] look = s.gaze(r.name, t);
            p.add(Joint.HEAD, look[1], look[0], 0);
        }
        if (how != How.WHOLE) return p;

        // alive: the breath lifts the chest and the shoulders, the weight shifts
        float fear = Mth.clamp(p.get(Joint.TREMBLE)[0], 0, 1), breath = Life.breath(t, seed, 14 + 20 * fear);
        float[] sway = Life.sway(t, seed, 0.7F);
        p.add(Joint.CHEST, -1.3F * breath * (1 + fear) + sway[0], sway[1], sway[2]).add(Joint.RIGHT_ARM, 0.6F * breath, 1.1F * breath, 0).add(Joint.LEFT_ARM, 0.6F * breath, 1.1F * breath, 0);
        p.add(Joint.HEAD, 0.9F * breath + sway[0] * 0.5F, 0, sway[2]);
        if (fear > 0) {
            // it comes in waves, and is never in step from one joint to the next
            float k = fear * (0.55F + 0.45F * Noise.value(t / 20 * 0.6, seed + 5));
            p.add(Joint.HEAD, 0.8F * k * Noise.value(t * 0.46, seed + 6), 0.6F * k * Noise.value(t * 0.52, seed + 7), 0.4F * k * Noise.value(t * 0.4, seed + 8));
            p.add(Joint.CHEST, 0.7F * k * Noise.value(t * 0.5, seed + 9), 0, 0.4F * k * Noise.value(t * 0.43, seed + 10));
            p.add(Joint.RIGHT_ARM, 1.0F * k * Noise.value(t * 0.55, seed + 11), 0.5F * k * Noise.value(t * 0.48, seed + 12), 0);
            p.add(Joint.LEFT_ARM, 1.0F * k * Noise.value(t * 0.53, seed + 13), 0.5F * k * Noise.value(t * 0.47, seed + 14), 0);
        }
        for (Film.Cue q : s.film.cues) {
            if (q.act != Film.Act.SAY || !q.who.equals(r.name) || t < q.at || t > q.end()) continue;
            float level = 0.6F * Math.min(1, Math.min(t - q.at, q.end() - t) / 6F);
            float[] nod = Talk.head(t, seed, level), chest = Talk.chest(t, seed, level);
            p.add(Joint.HEAD, nod[0], nod[1], nod[2]).add(Joint.CHEST, chest[0], chest[1], chest[2]);
        }
        float swung = s.since(Film.Act.SWING, r.name, t) / 9, hurt = s.since(Film.Act.HURT, r.name, t);
        if (swung >= 0 && swung < 1) {
            float up = swung < 0.3F ? Cam(swung / 0.3F) : 1, down = Cam((swung - 0.3F) / 0.22F), back = Cam((swung - 0.55F) / 0.45F);
            float arm = Mth.lerp(back, Mth.lerp(down, Mth.lerp(up, p.get(Joint.RIGHT_ARM)[0], 158), 38), p.get(Joint.RIGHT_ARM)[0]), twist = (up * 18 - down * 40) * (1 - back);
            p.get(Joint.RIGHT_ARM)[0] = arm;
            p.add(Joint.CHEST, (down * 14 - up * 5) * (1 - back), twist, 0);
        }
        if (hurt >= 0 && hurt < 12) {
            float k = (float) (Math.exp(-hurt / 4) * Math.min(1, hurt / 1.5));
            p.add(Joint.CHEST, -20 * k, 8 * k, 0).add(Joint.HEAD, -16 * k, 0, 10 * k).add(Joint.RIGHT_ARM, 12 * k, 22 * k, 0).add(Joint.LEFT_ARM, 12 * k, 22 * k, 0);
        }
        return p;
    }

    private static float Cam(float u) { return com.groid.cine.client.Cam.ease(Mth.clamp(u, 0, 1)); }

    /** A hand is being reached for: what it reaches for is not to ask where a hand is in its turn. */
    private boolean reaching;

    private record Asked(String name, float t, How how, boolean hands) {}

    /** The last few bodies worked out: one frame asks for the same ones many times (its eyes, its hands, what it reaches for). */
    private final Map<Asked, Rig> lately = new LinkedHashMap<>(32, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Asked, Rig> e) { return size() > 16; }
    };

    Rig rig(Film.Role r, float t, How how, boolean hands) {
        // (a live film's cast and cues are different from one tick to the next)
        if (s.film.live != null) return made(r, t, how, hands);
        Asked k = new Asked(r.name, t, how, hands && !reaching && puppet(r));
        Rig g = lately.get(k);
        if (g == null) lately.put(k, g = made(r, t, how, hands));
        return g;
    }

    private Rig made(Film.Role r, float t, How how, boolean hands) {
        float yaw = s.facing(r.name, t);
        double scale = puppet(r) ? r.scale : s.size(r.name) / 1.8;
        Rig.Reach right = null, left = null;
        if (hands && !reaching && puppet(r)) {
            reaching = true;
            try {
                right = reach(r, t, true);
                left = reach(r, t, false);
            } finally {
                reaching = false;
            }
        }
        return new Rig(posture(r, t, how), yaw, scale, r.slim, right, left);
    }

    /** Where a hand has been told to be by now, or null. */
    @Nullable
    private Rig.Reach reach(Film.Role r, float t, boolean right) {
        Vec3 to = null;
        float w = 0;
        Joint arm = right ? Joint.RIGHT_ARM : Joint.LEFT_ARM;
        // (what was asked before something that is done with is no matter)
        int from = 0;
        for (int i = 0; i < s.film.cues.size(); i++) {
            Film.Cue c = s.film.cues.get(i);
            if (c.at > t) break;
            if (c.act == Film.Act.POSE && c.who.equals(r.name) && t - c.at >= c.ticks + 6 && ((right ? c.rightHand : c.leftHand) != null || c.joints.containsKey(arm))) from = i;
        }
        for (Film.Cue c : s.film.cues.subList(from, s.film.cues.size())) {
            if (c.at > t) break;
            if (c.act != Film.Act.POSE || !c.who.equals(r.name)) continue;
            Place p = right ? c.rightHand : c.leftHand;
            float k = Mth.clamp(c.ease.shape(c.ticks <= 0 ? 1 : (t - c.at - late(arm, c.ticks)) / c.ticks), 0, 1);
            if (p != null) {
                Vec3 at = s.place(p, t, "middle");
                float was = w * (1 - k), now = was + k;
                to = to == null || now < 1e-4 ? at : to.lerp(at, k / now);
                w = now;
            } else if (c.joints.containsKey(arm)) w *= 1 - k;
        }
        return to == null || w <= 0.001F ? null : new Rig.Reach(to.subtract(s.feet(r.name, t)), w);
    }

    /** What the face shows ({@link Face.Part}). */
    float[] face(Film.Role r, float t) {
        float[] f = Face.REST.clone();
        long seed = r.name.hashCode();
        for (Film.Cue c : s.film.cues) {
            if (c.at > t) break;
            if (c.act != Film.Act.FACE || !c.who.equals(r.name)) continue;
            float k = t - c.at >= c.ticks ? 1 : c.ease.shape((t - c.at) / c.ticks);
            for (int i = 0; i < f.length; i++) if (!Float.isNaN(c.numbers[i])) f[i] = Mth.lerp(k, f[i], c.numbers[i]);
        }
        int lids = Face.Part.LIDS.ordinal(), x = Face.Part.EYES_X.ordinal(), y = Face.Part.EYES_Y.ordinal(), mouth = Face.Part.MOUTH.ordinal();
        // the eyes go before the head, and dart about what they look at
        float[] now = s.gaze(r.name, t), soon = s.gaze(r.name, t + 4);
        int n = (int) Math.floor(t / 23);
        f[x] += Mth.clamp((soon[0] - now[0]) / 16, -1, 1) + (Gaze.unit(seed + n, 21) - 0.5F) * 0.3F;
        f[y] += Mth.clamp((now[1] - soon[1]) / 16, -1, 1) + (Gaze.unit(seed + n, 22) - 0.5F) * 0.16F;
        f[x] = Mth.clamp(f[x], -1, 1);
        f[y] = Mth.clamp(f[y], -1, 1);
        f[lids] = Math.max(f[lids], Face.blink(t, seed));
        for (Film.Cue q : s.film.cues) if (q.act == Film.Act.SAY && q.who.equals(r.name) && !q.flag && t >= q.at && t < q.end())
            f[mouth] = Math.max(f[mouth], Face.talking(t, seed) * Math.min(1, Math.min(t - q.at, q.end() - t) / 3F));
        return f;
    }
}
