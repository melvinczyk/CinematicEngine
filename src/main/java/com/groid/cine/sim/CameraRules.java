package com.groid.cine.sim;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The camera as a physical thing: never in a wall, never spinning, moving like an operated camera (docs/DIRECTING.md §5). */
final class CameraRules implements Rule {
    private double lastStep = -1;
    private float stillFrom = -1;

    @Override
    public List<String> describe() {
        return List.of(
                "cam.inside: the eye never inside or within 0.2 of a block or a body (bodies tagged see: excepted)",
                "cam.vertical: never looking straight up or down (over 88 degrees: the view spins)",
                "cam.roll: a horizon rolled over 3 degrees only in a take tagged dutch",
                "cam.speed / cam.turn: within a take the eye moves <= 0.7 a tick and the view turns <= 8 degrees a tick",
                "cam.jerk: no sudden start or stop mid-shot (the eye's speed changing over 0.08 a tick in a tick): ease every move",
                "cam.sway: the picture does not wander: what it does not move for turns back over once a second and wastes over 3% of its height a second",
                "cam.dead: a camera locked dead still over 3 s in a take not tagged locked (a note: give it a float)");
    }

    @Override
    public void sample(Critic c, Sample s, @Nullable Sample prev) {
        Take k = s.take();
        float t = s.t();
        Set<String> see = new HashSet<>();
        for (String tag : k.tags()) if (tag.startsWith("see:")) see.add(tag.substring(4));
        String in = set.camera(s.view().eye(), c.style.clearance, s.bodies(), see);
        if (in != null) c.fail("cam.inside", k, t, "eye in/near " + in);
        double pitch = s.view().pitch();
        if (Math.abs(pitch) > 88) c.fail("cam.vertical", k, t, "looking straight up or down");
        if (Math.abs(s.view().roll()) > 3 && !k.tagged("dutch")) c.warn("cam.roll", k, t, String.format(Locale.ROOT, "horizon rolled %.0f degrees", s.view().roll()));
        if (prev == null || s.cut()) {
            Sample.Seen of = s.primary();
            double far = of == null || of.behind() ? 4 : Math.max(0.5, of.depth());
            still = s.view().eye().add(s.view().f().scale(far));
            swayed = new double[6];
            lastStep = -1;
            stillFrom = t;
            return;
        }
        sway(s, prev);
        double dt = Math.max(1e-3, t - prev.t());
        double step = prev.view().eye().distanceTo(s.view().eye()) / dt;
        double turn = prev.view().turnTo(s.view()) / dt;
        if (step > c.style.speed) c.fail("cam.speed", k, t, String.format(Locale.ROOT, "the eye moves %.2f a tick", step));
        if (turn > c.style.turn) c.fail("cam.turn", k, t, String.format(Locale.ROOT, "the view turns %.1f degrees a tick", turn));
        if (lastStep >= 0 && Math.abs(step - lastStep) / dt > c.style.jerk)
            c.warn("cam.jerk", k, t, String.format(Locale.ROOT, "the eye jolts (%.2f -> %.2f a tick)", lastStep, step));
        lastStep = step;
        if (step > 1e-3 || turn > 0.02 || prev.shot().fov() != s.shot().fov()) stillFrom = t;
        else if (t - stillFrom > 60 && !k.tagged("locked")) c.note("cam.dead", k, t, "the camera is locked dead still");
    }

    /** A still thing where the take began to look; and in hundredths of the picture's height: where it was last seen, how far it has gone in all, and its turns. */
    private net.minecraft.world.phys.Vec3 still;
    private double[] swayed = new double[6];
    private double first, second, way, turns;

    private void sway(Sample s, Sample prev) {
        if (prev.view().turnTo(s.view()) / Math.max(1e-3, s.t() - prev.t()) > 2) {
            // thrown round on purpose (a whip): it is felt again from where it lands
            still = s.view().eye().add(s.view().f().scale(4));
            way = turns = lastX = lastY = first = second = 0;
            swayed = new double[6];
            return;
        }
        double[] a = prev.view().project(still), b = s.view().project(still);
        if (a == null || b == null) return;
        double wide = s.view().tanH() / s.view().tanV(), x = b[0] * 50 * wide, y = b[1] * 50, px = a[0] * 50 * prev.view().tanH() / prev.view().tanV(), py = a[1] * 50;
        if (way == 0 && turns == 0 && swayed[4] == 0) {
            first = px;
            second = py;
            swayed = new double[]{px, py, 0, 0, 1, 0};
        }
        way += Math.hypot(x - px, y - py);
        double[] now = {x, y};
        for (int i = 0; i < 2; i++) {
            double v = now[i] - swayed[i], dir = swayed[2 + i];
            if (dir == 0 ? Math.abs(v) > 0.6 : v * dir > 0) {
                swayed[2 + i] = Math.signum(v);
                swayed[i] = now[i];
            } else if (dir != 0 && Math.abs(v) > 0.6) {
                turns++;
                swayed[2 + i] = -dir;
                swayed[i] = now[i];
            }
        }
        lastX = x;
        lastY = y;
    }

    private double lastX, lastY;

    @Override
    public void take(Critic c, ShotStats st, @Nullable ShotStats prev) {
        Take k = st.take;
        double secs = (k.to() - k.from()) / 20.0, waste = (way - Math.hypot(lastX - first, lastY - second)) / secs;
        if (secs > 1 && turns / secs > 1 && waste > 3)
            c.warn("cam.sway", k, k.from(), String.format(Locale.ROOT, "the picture sways: %.0f%% of its height a second to no purpose, turning back %.1f times a second", waste, turns / secs));
        way = turns = first = second = lastX = lastY = 0;
        swayed = new double[6];
    }

    private Solid set;

    @Override
    public void begin(Critic c, SimScene scene) {
        this.set = scene.set();
        lastStep = -1;
    }
}
