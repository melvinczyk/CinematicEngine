package com.groid.cine.fx;

import com.groid.cine.CinematicEngine;
import com.groid.cine.perform.Face;
import com.groid.cine.perform.Rig;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Draws a {@link Rig} in the world: a player's body that bends, in a skin, with a face that moves and things in its hands, lit as the world is. */
public final class Puppet {
    private static final ResourceLocation WHITE = CinematicEngine.id("textures/white.png");
    /** Skins read so far (empty: it has no pixels here to read: a player's own, from the network). */
    private static final Map<ResourceLocation, Optional<Rig.Skin>> SKINS = new HashMap<>();

    private Puppet() {}

    /** {@code minecraft:entity/player/wide/alex} or a whole path: the texture a scene file means. */
    public static ResourceLocation texture(String id) {
        ResourceLocation at = new ResourceLocation(id);
        return id.endsWith(".png") ? at : new ResourceLocation(at.getNamespace(), "textures/" + at.getPath() + ".png");
    }

    /** The skins' pixels are read again (the resource packs changed). */
    public static void forget() { SKINS.clear(); }

    @Nullable
    private static Rig.Skin pixels(ResourceLocation at) {
        return SKINS.computeIfAbsent(at, k -> {
            try {
                var res = Minecraft.getInstance().getResourceManager().getResource(k);
                if (res.isEmpty()) return Optional.empty();
                try (var in = res.get().open(); NativeImage img = NativeImage.read(in)) {
                    int w = img.getWidth(), h = img.getHeight(), by = Math.max(1, w / 64);
                    int[] argb = new int[64 * 64];
                    for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
                        int c = y * by < h ? img.getPixelRGBA(x * by, y * by) : 0;
                        argb[y * 64 + x] = c & 0xFF00FF00 | (c & 0xFF) << 16 | c >> 16 & 0xFF;
                    }
                    return Optional.of((x, y) -> argb[(y & 63) * 64 + (x & 63)]);
                }
            } catch (Exception e) {
                CinematicEngine.LOG.warn("[cine] the skin {} could not be read: {}", k, e.toString());
                return Optional.empty();
            }
        }).orElse(null);
    }

    /**
     * @param feet where it stands; {@code tilt}: degrees it has fallen over backwards about them
     * @param hurt it has just been struck
     */
    public static void draw(Rig rig, ResourceLocation skin, @Nullable Face.Features features, @Nullable float[] face, Vec3 feet, float yaw, float tilt, boolean hurt, int light, float time,
                            ItemStack right, ItemStack left, double heldSize, float[] heldTurn, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam) {
        List<Rig.Quad> all = rig.quads(pixels(skin), features, face, time);
        int overlay = hurt ? OverlayTexture.pack(OverlayTexture.u(0), OverlayTexture.v(true)) : OverlayTexture.NO_OVERLAY;
        pose.pushPose();
        pose.translate(feet.x - cam.x, feet.y - cam.y, feet.z - cam.z);
        if (tilt != 0) {
            double ry = Math.toRadians(yaw);
            pose.mulPose(new org.joml.Quaternionf().fromAxisAngleDeg((float) Math.cos(ry), 0F, (float) Math.sin(ry), tilt));
        }
        for (int plain = 0; plain < 2; plain++) {
            RenderType type = RenderType.entityCutoutNoCull(plain == 1 ? WHITE : skin);
            VertexConsumer vc = buffers.getBuffer(type);
            var at = pose.last();
            for (Rig.Quad q : all) {
                if (q.uv() == null != (plain == 1)) continue;
                float[] uv = q.uv() == null ? new float[]{0, 0, 64, 64} : q.uv();
                for (int i = 0; i < 4; i++) {
                    Vector3f p = q.at()[i], n = q.normal();
                    vc.vertex(at.pose(), p.x, p.y, p.z).color(q.argb() >> 16 & 255, q.argb() >> 8 & 255, q.argb() & 255, 255)
                            .uv((i == 1 || i == 2 ? uv[2] : uv[0]) / 64, (i > 1 ? uv[3] : uv[1]) / 64).overlayCoords(overlay).uv2(light).normal(at.normal(), n.x, n.y, n.z).endVertex();
                }
            }
            buffers.endBatch(type);
        }
        held(rig.held(true, heldSize, heldTurn), right, true, light, pose, buffers);
        held(rig.held(false, heldSize, heldTurn), left, false, light, pose, buffers);
        pose.popPose();
    }

    /** As the game's own players hold what they hold. */
    private static void held(Matrix4f hand, ItemStack what, boolean right, int light, PoseStack pose, MultiBufferSource.BufferSource buffers) {
        if (what.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        pose.pushPose();
        pose.mulPoseMatrix(hand);
        pose.last().normal().mul(new org.joml.Matrix3f(hand).normal());
        mc.getItemRenderer().renderStatic(what, right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND, light, OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
        pose.popPose();
    }

    /** Draws what is in the air ({@link Air}); what is under a roof, or in a wall, is not. */
    public static void air(List<Air.Flake> flakes, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, boolean sheltered) {
        if (flakes.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        RenderType type = RenderType.entityTranslucent(WHITE);
        VertexConsumer vc = buffers.getBuffer(type);
        var rot = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        Vector3f side = rot.transform(new Vector3f(1, 0, 0)), up = rot.transform(new Vector3f(0, 1, 0)), to = rot.transform(new Vector3f(0, 0, -1)), q = new Vector3f(), s = new Vector3f(), u = new Vector3f();
        Matrix4f m = pose.last().pose();
        int sky = Actor.light(cam);
        for (Air.Flake f : flakes) {
            if (sheltered && level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, net.minecraft.util.Mth.floor(f.at().x), net.minecraft.util.Mth.floor(f.at().z)) > f.at().y) continue;
            float x = (float) (f.at().x - cam.x), y = (float) (f.at().y - cam.y), z = (float) (f.at().z - cam.z);
            int light = f.glows() ? LightTexture.FULL_BRIGHT : sky;
            if (f.tail() != null) {
                // (half its length each way from its middle, and across it)
                u.set((float) (f.tail().x - f.at().x), (float) (f.tail().y - f.at().y), (float) (f.tail().z - f.at().z)).mul(0.5F);
                if (u.cross(to, s).lengthSquared() < 1e-9F) continue;
                flake(vc, m, light, f.argb(), q.set(x, y, z).add(u), s.normalize(f.size() * 0.5F), u);
            } else {
                // a cross, as the game's own snow is
                boolean cross = f.size() > 0.03F;
                flake(vc, m, light, f.argb(), q.set(x, y, z), side.mul(f.size(), s), up.mul(f.size() * (cross ? 0.36F : 1), u));
                if (cross) flake(vc, m, light, f.argb(), q.set(x, y, z), side.mul(f.size() * 0.36F, s), up.mul(f.size(), u));
            }
        }
        buffers.endBatch(type);
    }

    private static void flake(VertexConsumer vc, Matrix4f m, int light, int argb, Vector3f at, Vector3f side, Vector3f up) {
        for (int i = 0; i < 4; i++) {
            float a = i == 1 || i == 2 ? 1 : -1, b = i > 1 ? 1 : -1;
            vc.vertex(m, at.x + side.x * a + up.x * b, at.y + side.y * a + up.y * b, at.z + side.z * a + up.z * b).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24)
                    .uv(0.5F, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 1, 0).endVertex();
        }
    }
}
