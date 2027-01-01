package com.groid.cine.film;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A real body as a good operator follows it: it knows where the body is going, so it is not left behind in a run, and it takes no notice of a hop, a
 * knock or a glance aside. A tick at a time; what it was a tick ago is kept, for the frames between.
 */
final class Steady {
    private static final double CATCH = 0.18, LEARN = 0.018, LIFT = 0.1, TURN = 0.17;
    /** Farther than this in a tick is no run: they were moved, and the camera is where they are. */
    private static final double GONE = 5;

    Stage.Body was, now;
    private Vec3 going = Vec3.ZERO;
    private float turning;

    Steady(Stage.Body b) { was = now = b; }

    void tick(Stage.Body b) {
        was = now;
        Vec3 ahead = now.feet().add(going), off = b.feet().subtract(ahead);
        if (off.length() > GONE) {
            snap(b, b);
            return;
        }
        going = going.add(off.x * LEARN, 0, off.z * LEARN);
        // a jump is over before the camera has thought about it; a fall or a flight of stairs is gone with
        double up = off.y * Mth.clamp(LIFT * Math.abs(off.y) / 1.2, 0.03, 0.3);
        Vec3 at = ahead.add(off.x * CATCH, up, off.z * CATCH);
        // the way they face is taken up as a heavy thing turns: slowly begun, and never past it
        turning += (float) (Mth.wrapDegrees(b.yaw() - now.yaw()) * TURN * TURN - 2 * TURN * turning);
        now = new Stage.Body(at, now.yaw() + turning, b.height(), b.eyes(), b.width(), b.head());
    }

    /** A new shot begins on them as they are. */
    void snap(Stage.Body before, Stage.Body b) {
        going = b.feet().subtract(before.feet()).multiply(1, 0, 1);
        // (a knock is soon over: it is not run on with)
        if (going.length() > 0.3) going = going.normalize().scale(0.2);
        turning = 0;
        was = before;
        now = b;
    }

    static Stage.Body between(Stage.Body a, Stage.Body b, double k) {
        if (k <= 0) return a;
        if (k >= 1) return b;
        return new Stage.Body(a.feet().lerp(b.feet(), k), (float) (a.yaw() + Mth.wrapDegrees(b.yaw() - a.yaw()) * k), Mth.lerp(k, a.height(), b.height()), Mth.lerp(k, a.eyes(), b.eyes()),
                Mth.lerp(k, a.width(), b.width()), Mth.lerp(k, a.head(), b.head()));
    }
}
