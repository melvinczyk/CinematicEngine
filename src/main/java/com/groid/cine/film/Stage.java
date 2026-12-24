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

        /** What a shot's size is of: the whole height of a person with this face. */
        double frame() { return head * com.groid.cine.sim.Subject.HEADS; }
    }
}
