package com.groid.cine.film;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** The world a film is shown in, as {@link Staging} needs to know it: the game's own, or the checker's bare floor. */
interface Stage {
    Vec3 anchor();

    /** The scene's front, Minecraft degrees. */
    float yaw();

    /** A real body of the cast as it is now (between ticks included), or null while it is not there. */
    @Nullable
    Body real(Film.Role r, float time);

    /** How big an actor is, at scale 1: height, eyes, width. */
    double[] size(Film.Role r);

    /** The ground at or near a place an actor is to stand. */
    default Vec3 ground(Vec3 p) { return p; }

    /** They are there to be filmed (a live scene leaves out the shots of who is not). */
    default boolean here(Film.Role r) { return true; }

    /** They were here, and are not any more: dead, and what was left of them gone. */
    default boolean gone(Film.Role r) { return false; }

    /**
     * A real body as an operator follows it: the hops and the knocks taken out. A live scene's camera hangs on this; what is drawn is {@link #real}.
     */
    @Nullable
    default Body steady(Film.Role r, float time) { return real(r, time); }

    /** A real body as it was at {@code tick} of the stage's own count ({@link #now}), or null if nobody remembers. */
    @Nullable
    default Body past(Film.Role r, double tick) { return null; }

    /** The stage's own count of ticks, which {@link #past} is asked by. */
    default double now() { return 0; }

    /** A camera has room here: no block touches the lens. */
    default boolean roomy(Vec3 eye) { return true; }

    /** How much of the way from {@code from} to {@code to} is clear of blocks: 1 all of it. */
    default double reach(Vec3 from, Vec3 to) { return 1; }

    /** Somebody at a moment. {@code head}: chin to crown, which a shot's size is measured by. */
    record Body(Vec3 feet, float yaw, double height, double eyes, double width, double head) {
        Vec3 eyesAt() { return feet.add(0, eyes, 0); }

        Vec3 part(@Nullable String part) {
            return switch (part == null ? "eyes" : part) {
                case "feet" -> feet;
                case "middle" -> feet.add(0, height / 2, 0);
                case "top" -> feet.add(0, height, 0);
                default -> eyesAt();
            };
        }

        /** As they are {@code ticks} after they died: going down, then lying there. */
        Body fallen(double ticks) {
            double k = 1 - 0.7 * Math.min(1, Math.max(0, ticks) / 14);
            return new Body(feet, yaw, height * k, eyes * k, width, head);
        }

        /** Lying where they fell. */
        boolean down() { return height < head * 4; }

        /** What a shot's size is of: the whole height of a person with this face. */
        double frame() { return head * com.groid.cine.sim.Subject.HEADS; }
    }
}
