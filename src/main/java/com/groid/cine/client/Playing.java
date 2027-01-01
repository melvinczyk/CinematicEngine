package com.groid.cine.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Playing on under a film camera (a live scene whose {@code "control"} is {@code "play"}). Forward is into the picture, and stays the same way through a cut
 * for as long as the key is held; the player turns to whoever of the cast is near, or the way they go, until the mouse is moved; a blow goes where they
 * face, and finds the one of the cast before them.
 */
public final class Playing {
    private static final double NEAR = 7;
    /** The camera's heading the keys go by, kept while one is held. */
    private static float ahead;
    private static boolean going;
    private static float turned;
    private static int byHand;

    private Playing() {}

    /** The player is playing now, and the camera is not their eyes. */
    public static boolean on() {
        SceneCtx c = ClientScenes.ctx();
        CineScript s = ClientScenes.guarded();
        return c != null && s != null && CineCamera.isActive() && s.playable(c);
    }

    static void steer(Input in) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        boolean now = in.forwardImpulse != 0 || in.leftImpulse != 0;
        if (!now || !going) ahead = CineCamera.heading();
        going = now;
        if (!now) return;
        float d = (ahead - p.getYRot()) * Mth.DEG_TO_RAD, l = in.leftImpulse, f = in.forwardImpulse;
        in.leftImpulse = l * Mth.cos(d) - f * Mth.sin(d);
        in.forwardImpulse = f * Mth.cos(d) + l * Mth.sin(d);
    }

    /** Before the player's tick: they face whom they fight, or where they go. */
    static void tick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !on()) {
            going = false;
            byHand = 0;
            return;
        }
        if (Math.abs(Mth.wrapDegrees(p.getYRot() - turned)) > 1.5F) byHand = 20;
        if (byHand > 0) byHand--;
        else {
            Entity foe = foe(p, NEAR, 180);
            Vec3 to = foe != null ? foe.getBoundingBox().getCenter().subtract(p.getEyePosition()) : p.input.forwardImpulse == 0 && p.input.leftImpulse == 0 ? null : walk(p);
            if (to != null && to.horizontalDistanceSqr() > 1e-3) {
                float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z)), pitch = (float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance()));
                p.setYRot(p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()) * 0.4F);
                p.setXRot(Mth.lerp(0.4F, p.getXRot(), foe == null ? 0 : pitch));
            }
        }
        turned = p.getYRot();
    }

    private static Vec3 walk(LocalPlayer p) {
        Vec3 f = Vec3.directionFromRotation(0, p.getYRot()), left = new Vec3(f.z, 0, -f.x);
        return f.scale(p.input.forwardImpulse).add(left.scale(p.input.leftImpulse));
    }

    /** The nearest living one of the cast, within so many degrees of the way they face. */
    @Nullable
    private static Entity foe(LocalPlayer p, double within, float degrees) {
        SceneCtx c = ClientScenes.ctx();
        if (c == null) return null;
        Entity best = null;
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        for (Entity e : c.everyone()) {
            if (e == p || !(e instanceof LivingEntity l) || !l.isAlive()) continue;
            double d = p.distanceTo(e) - e.getBbWidth() / 2;
            Vec3 to = e.position().subtract(p.position()).multiply(1, 0, 1).normalize();
            if (d > within || to.dot(look) < Math.cos(Math.toRadians(degrees)) || best != null && d > p.distanceTo(best) - best.getBbWidth() / 2) continue;
            best = e;
        }
        return best;
    }

    /** What the player's hand would meet, looked for from their own eyes: the game looks from the camera's. */
    public static void pick(float partial) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.level == null || !on()) return;
        double blocks = p.getBlockReach(), bodies = p.getEntityReach();
        HitResult hit = p.pick(blocks, partial, false);
        Vec3 eye = p.getEyePosition(partial), look = p.getViewVector(partial).scale(bodies);
        double most = Math.min(bodies * bodies, hit.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : hit.getLocation().distanceToSqr(eye));
        EntityHitResult body = ProjectileUtil.getEntityHitResult(p, eye, eye.add(look), p.getBoundingBox().expandTowards(look).inflate(1), e -> !e.isSpectator() && e.isPickable(), most);
        if (body == null) {
            // the camera is no place to aim from: one before them and in reach is the one they mean
            Entity foe = foe(p, bodies - 0.3, 60);
            if (foe != null && p.hasLineOfSight(foe)) body = new EntityHitResult(foe);
        }
        mc.hitResult = body != null ? body : hit;
        mc.crosshairPickEntity = body != null ? body.getEntity() : null;
    }

    /** The hearts are not drawn for a camera that is nobody: their own, small, under the picture. */
    static void hud(GuiGraphics g, int w, int h) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || p.getAbilities().instabuild || !on()) return;
        int wide = 90, x = (w - wide) / 2, y = h - 30;
        float k = Mth.clamp(p.getHealth() / p.getMaxHealth(), 0, 1);
        g.fill(x - 1, y - 1, x + wide + 1, y + 4, 0x90000000);
        g.fill(x, y, x + Math.round(wide * k), y + 3, k < 0.34F ? 0xFFE04038 : 0xFFD8D0C4);
    }
}
