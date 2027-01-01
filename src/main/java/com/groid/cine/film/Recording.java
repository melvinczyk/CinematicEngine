package com.groid.cine.film;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.groid.cine.CinematicEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

/**
 * A real fight written down as it is fought ({@code /cine record}), for a live scene to be rehearsed on with no game: {@code cine.py check <film> --take
 * <file>}. Where each was, a tick at a time, what was done to them, and the blocks round about; the film's cast are the recorded, in their order.
 */
@Mod.EventBusSubscriber(modid = CinematicEngine.MOD_ID)
public final class Recording {
    private static final List<Recording> RUNNING = new ArrayList<>();
    /** How far round the blocks are taken down. */
    private static final int ROUND = 20, UNDER = 2, OVER = 12;

    private final ServerLevel level;
    private final List<LivingEntity> who;
    private final int length;
    private final Path to;
    private final Consumer<String> told;
    private final Vec3 anchor;
    private final JsonArray ticks = new JsonArray(), events = new JsonArray();
    private final int[] hurt;
    private final boolean[] swinging, dead;
    private int t;

    private Recording(ServerLevel level, List<LivingEntity> who, int length, Path to, Consumer<String> told) {
        this.level = level;
        this.who = who;
        this.length = length;
        this.to = to;
        this.told = told;
        anchor = LiveTicker.middle(who);
        hurt = new int[who.size()];
        swinging = new boolean[who.size()];
        dead = new boolean[who.size()];
    }

    /** Takes down what these do for so many ticks; {@code told}: where it was written, or why not. */
    public static void start(ServerLevel level, List<LivingEntity> who, int length, String name, Consumer<String> told) {
        RUNNING.add(new Recording(level, List.copyOf(who), length, level.getServer().getServerDirectory().toPath().resolve("cine_takes").resolve(name.replaceAll("[^a-zA-Z0-9_-]", "_") + ".json"), told));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || RUNNING.isEmpty()) return;
        for (Iterator<Recording> i = RUNNING.iterator(); i.hasNext(); ) {
            Recording r = i.next();
            if (r.level == e.level && r.tick()) i.remove();
        }
    }

    private boolean tick() {
        JsonArray now = new JsonArray();
        for (int i = 0; i < who.size(); i++) {
            LivingEntity e = who.get(i);
            JsonArray p = new JsonArray();
            Vec3 d = e.position().subtract(anchor);
            for (double v : new double[]{d.x, d.y, d.z, e.yBodyRot}) p.add(Math.round(v * 1000) / 1000.0);
            now.add(p);
            if (e.hurtTime > hurt[i] && !e.isDeadOrDying()) event("hurt", i);
            if (e.swinging && !swinging[i]) event("strike", i);
            if (e.isDeadOrDying() && !dead[i]) event("death", i);
            hurt[i] = e.hurtTime;
            swinging[i] = e.swinging;
            dead[i] = e.isDeadOrDying();
        }
        ticks.add(now);
        if (++t < length) return false;
        write();
        return true;
    }

    private void event(String what, int i) {
        JsonArray a = new JsonArray();
        a.add(t);
        a.add(what);
        a.add(i);
        events.add(a);
    }

    private void write() {
        JsonObject o = new JsonObject();
        JsonArray cast = new JsonArray();
        for (Entity e : who) {
            JsonObject c = new JsonObject();
            c.addProperty("is", net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
            c.addProperty("height", e.getBbHeight());
            c.addProperty("eyes", e.getEyeHeight());
            c.addProperty("width", e.getBbWidth());
            cast.add(c);
        }
        o.add("cast", cast);
        o.add("ticks", ticks);
        o.add("events", events);
        o.add("blocks", blocks());
        try {
            Files.createDirectories(to.getParent());
            Files.writeString(to, o.toString());
            told.accept("Recorded: " + to.toAbsolutePath().normalize());
        } catch (IOException e) {
            told.accept("It could not be written: " + e.getMessage());
        }
    }

    /** What stands round them, whole blocks side by side as one. */
    private JsonArray blocks() {
        JsonArray all = new JsonArray();
        BlockPos mid = BlockPos.containing(anchor);
        for (int y = -UNDER; y <= OVER; y++) for (int z = -ROUND; z <= ROUND; z++) {
            int from = Integer.MIN_VALUE;
            for (int x = -ROUND; x <= ROUND + 1; x++) {
                BlockPos at = mid.offset(x, y, z);
                var shape = x > ROUND || !level.isLoaded(at) ? net.minecraft.world.phys.shapes.Shapes.empty() : level.getBlockState(at).getCollisionShape(level, at);
                boolean whole = net.minecraft.world.level.block.Block.isShapeFullBlock(shape);
                if (whole && from == Integer.MIN_VALUE) from = x;
                if (!whole && from != Integer.MIN_VALUE) {
                    box(all, mid.getX() + from, at.getY(), at.getZ(), mid.getX() + x, at.getY() + 1, at.getZ() + 1);
                    from = Integer.MIN_VALUE;
                }
                if (!whole && !shape.isEmpty()) {
                    var b = shape.bounds().move(at);
                    box(all, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
                }
            }
        }
        return all;
    }

    private void box(JsonArray all, double x0, double y0, double z0, double x1, double y1, double z1) {
        JsonArray a = new JsonArray();
        for (double v : new double[]{x0 - anchor.x, y0 - anchor.y, z0 - anchor.z, x1 - anchor.x, y1 - anchor.y, z1 - anchor.z}) a.add(Math.round(v * 1000) / 1000.0);
        all.add(a);
    }
}
