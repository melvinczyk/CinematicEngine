package com.groid.cine.film;

import com.groid.cine.CinematicEngine;
import com.groid.cine.client.CineFx;
import com.groid.cine.client.CineHud;
import com.groid.cine.client.CinePreload;
import com.groid.cine.client.CineScript;
import com.groid.cine.client.CineSound;
import com.groid.cine.client.SceneCtx;
import com.groid.cine.client.Shot;
import com.groid.cine.fx.Actor;
import com.groid.cine.fx.Ghost;
import com.groid.cine.fx.PlayerActor;
import com.groid.cine.perform.Talk;
import com.google.gson.JsonElement;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.brigadier.StringReader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Shows a {@link Film} on this client: the camera from {@link Staging}, its actors drawn, its cues given. */
public final class FilmScript implements CineScript {
    private static final Map<String, Consumer<SceneCtx>> EVENTS = new ConcurrentHashMap<>();
    /** What could not be done is said once a film, not every tick. */
    private final Set<String> said = new HashSet<>();

    private final Film film;
    private final Map<String, Entity> actors = new HashMap<>();
    /** The last seen of each real body: one that dies or unloads mid-scene is filmed where it was. */
    private final Map<String, Stage.Body> seen = new HashMap<>();
    private final Map<String, Integer> found = new HashMap<>();
    @Nullable private Staging staging;
    private int stagedWith = -1;
    @Nullable private Film.Cut tickCut, frameCut;
    private boolean begun;

    public FilmScript(Film film) { this.film = film; }

    /** This side's half of a film's {@code {"event": name}} cue; the server's is {@link Films#onEvent}. */
    public static void onEvent(String name, Consumer<SceneCtx> does) { EVENTS.put(name, does); }

    private void warn(String what) {
        if (said.add(what)) CinematicEngine.LOG.warn("[cine] '{}': {}", film.id, what);
    }

    // ------------------------------------------------------------------ the stage: this world

    private final class World implements Stage {
        private final SceneCtx c;

        World(SceneCtx c) { this.c = c; }

        @Override
        public Vec3 anchor() { return c.anchor; }

        @Override
        public float yaw() { return c.yaw; }

        @Override
        @Nullable
        public Body real(Film.Role r, float time) {
            Entity e = entity(c, r);
            if (e == null) return seen.get(r.name);
            float pt = c.mc().getFrameTime();
            double h = r.height > 0 ? r.height : e.getBbHeight();
            Body b = new Body(e.getPosition(pt), e instanceof LivingEntity l ? Mth.rotLerp(pt, l.yBodyRotO, l.yBodyRot) : e.getViewYRot(pt), h, r.eyes > 0 ? r.eyes : e.getEyeHeight() * h / e.getBbHeight(),
                    r.width > 0 ? r.width : e.getBbWidth(), r.head > 0 ? r.head : h / com.groid.cine.sim.Subject.HEADS);
            seen.put(r.name, b);
            return b;
        }

        @Override
        public double[] size(Film.Role r) {
            Entity e = r.kind == Film.Kind.ACTOR ? actor(r) : null;
            return e == null ? new double[]{1.8, 1.62, 0.6} : new double[]{e.getBbHeight(), e.getEyeHeight(), e.getBbWidth()};
        }

        @Override
        public Vec3 ground(Vec3 p) {
            var level = c.mc().level;
            if (level == null) return p;
            int x = Mth.floor(p.x), z = Mth.floor(p.z);
            for (int y = Mth.floor(p.y + 1.5); y >= Mth.floor(p.y) - 6; y--) {
                BlockPos at = new BlockPos(x, y, z);
                var shape = level.getBlockState(at).getCollisionShape(level, at);
                if (!shape.isEmpty()) return new Vec3(p.x, y + shape.max(net.minecraft.core.Direction.Axis.Y), p.z);
            }
            return p;
        }
    }

    /** The real body a role names, or null while there is none. */
    @Nullable
    private Entity entity(SceneCtx c, Film.Role r) {
        ClientLevel level = c.mc().level;
        if (level == null) return null;
        return switch (r.kind) {
            case SUBJECT -> c.subject();
            case VIEWER -> c.mc().player;
            case NEAREST -> {
                Integer id = found.get(r.name);
                Entity was = id == null ? null : level.getEntity(id);
                if (was != null || id != null) yield was;
                Entity best = null;
                for (Entity e : level.entitiesForRendering()) {
                    if (!BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).equals(new ResourceLocation(r.entity)) || e.distanceToSqr(c.anchor) > 64 * 64) continue;
                    if (best == null || e.distanceToSqr(c.anchor) < best.distanceToSqr(c.anchor)) best = e;
                }
                if (best != null) found.put(r.name, best.getId());
                yield best;
            }
            case GIVEN -> c.cast(r.name);
            case ACTOR -> null;
        };
    }

    /** The film on this world; laid out again once the ground under it has loaded, or a body it is placed by has turned up. */
    private Staging staging(SceneCtx c) {
        var level = c.mc().level;
        int with = level != null && level.hasChunkAt(BlockPos.containing(c.anchor)) ? 1 : 0;
        for (Film.Role r : film.cast.values()) if (r.kind != Film.Kind.ACTOR && (seen.containsKey(r.name) || entity(c, r) != null)) with++;
        if (staging == null || with > stagedWith) {
            staging = new Staging(film, new World(c));
            stagedWith = with;
        }
        return staging;
    }

    @Nullable
    private Entity actor(Film.Role r) {
        Entity e = actors.get(r.name);
        if (e != null && e.level() == Minecraft.getInstance().level) return e;
        e = r.player != null ? PlayerActor.get(r.player) : Ghost.actor(r.entity.contains(":") ? r.entity : "minecraft:" + r.entity, film.id + "/" + r.name);
        if (e == null) {
            warn("no actor for \"" + r.name + "\": there is no " + (r.player != null ? "player \"" + r.player + "\" in any registered cast" : "mob \"" + r.entity + "\" (is its mod here?)"));
            return null;
        }
        if (r.nbt != null) try {
            e.load(TagParser.parseTag(r.nbt));
        } catch (Exception bad) {
            warn("the nbt of \"" + r.name + "\" could not be read: " + bad.getMessage());
        }
        if (e instanceof LivingEntity l) {
            if (r.holding != null) l.setItemSlot(EquipmentSlot.MAINHAND, item(r.holding));
            for (String w : r.wearing) {
                ItemStack s = item(w);
                l.setItemSlot(Mob.getEquipmentSlotForItem(s), s);
            }
        }
        actors.put(r.name, e);
        return e;
    }

    private ItemStack item(String id) {
        ResourceLocation at = ResourceLocation.tryParse(id);
        if (at == null || !BuiltInRegistries.ITEM.containsKey(at)) {
            warn("there is no item \"" + id + "\"");
            return ItemStack.EMPTY;
        }
        return new ItemStack(BuiltInRegistries.ITEM.get(at));
    }

    // ------------------------------------------------------------------ the camera

    @Override
    @Nullable
    public Shot shot(SceneCtx c) {
        Film.Cut now = film.cut(c.t());
        Shot s = staging(c).camera(c.t(), true);
        boolean cut = now != tickCut && now.blend == 0;
        tickCut = now;
        return s == null ? null : s.withCut(cut);
    }

    @Override
    @Nullable
    public Shot frameShot(SceneCtx c, float partial) {
        float t = c.time(partial);
        Film.Cut now = film.cut(t);
        Shot s = staging(c).camera(t, true);
        boolean cut = now != frameCut && now.blend == 0;
        frameCut = now;
        return s == null ? null : s.withCut(cut);
    }

    @Override
    @Nullable
    public Shot preview(SceneCtx c, float time) { return staging(c).camera(time, false); }

    @Override
    public String shotName(SceneCtx c) { return film.cut(c.t()).name; }

    // ------------------------------------------------------------------ the world round it

    @Override
    public boolean hideMobs(SceneCtx c) { return film.hideMobs; }

    @Override
    public boolean hides(SceneCtx c, Entity e) {
        if (!film.hideMobs) return false;
        for (Film.Role r : film.cast.values()) if (r.kind != Film.Kind.ACTOR && entity(c, r) == e) return false;
        return true;
    }

    @Override
    public boolean showSelf(SceneCtx c) { return film.showViewer; }

    @Override
    public boolean hushWorld(SceneCtx c) { return film.quiet; }

    @Override
    public boolean keepsMusic(SceneCtx c) { return film.music; }

    @Override
    public boolean skippable(SceneCtx c) { return film.skippable; }

    @Override
    @Nullable
    public Fog fog(SceneCtx c, float partial) {
        float t = c.time(partial), k = film.fogginess(t);
        Film.Cue f = film.fog(t);
        if (f == null || k <= 0) return null;
        return new Fog(k, (float) f.spread, (f.color >> 16 & 255) / 255F, (f.color >> 8 & 255) / 255F, (f.color & 255) / 255F, (float) f.near);
    }

    // ------------------------------------------------------------------ the cues

    @Override
    public void preload(@Nullable SceneCtx c, CinePreload p) {
        for (Film.Cue q : film.cues) {
            if (q.act == Film.Act.SOUND || q.act == Film.Act.LOOP) p.sound(q.id);
            else if (q.act == Film.Act.SAY && !q.id.isEmpty()) p.voice(q.id.substring(0, q.id.lastIndexOf('.')), q.id.substring(q.id.lastIndexOf('.') + 1));
        }
        if (Minecraft.getInstance().level != null) for (Film.Role r : film.cast.values()) if (r.kind == Film.Kind.ACTOR) actor(r);
    }

    @Override
    public void catchUp(SceneCtx c, int from, int to) {
        // the screen, the actors and the fog are worked out from the time: only a held sound has to be taken up
        for (Film.Cue q : film.cues) if (q.act == Film.Act.LOOP && q.at >= from && q.at <= to && q.end() > to) give(c, q);
    }

    @Override
    public void tick(SceneCtx c, int t) {
        CineFx.hold(film.black(t), film.tintColor(t), film.tint(t), film.vignette(t), !begun);
        begun = true;
        for (Film.Cue q : film.cues) {
            if (q.at > t) break;
            if (q.act == Film.Act.PARTICLES ? t < q.end() && (t - q.at) % q.every == 0 : q.at == t) {
                try {
                    give(c, q);
                } catch (Exception e) {
                    if (said.add(q.path)) CinematicEngine.LOG.error("[cine] '{}': {} failed", film.id, q.path, e);
                }
            }
        }
    }

    private void give(SceneCtx c, Film.Cue q) {
        Staging s = staging(c);
        int t = c.t();
        switch (q.act) {
            case SAY -> {
                String bank = q.id.isEmpty() ? "" : q.id.substring(0, q.id.lastIndexOf('.')), line = q.id.substring(q.id.lastIndexOf('.') + 1);
                if (!bank.isEmpty()) CineSound.voice(bank, line, CineSound.VOICE_COPIES);
                Component words = q.text != null ? text(q.text) : CineSound.text(bank, line);
                Film.Role r = film.cast.get(q.who);
                CineHud.say(r == null ? null : name(c, r), r == null ? 0xFFFFFF : r.color, words, q.ticks);
            }
            case SOUND -> {
                if (q.where == null) CineSound.flat(q.id, (float) q.amount, (float) q.pitch);
                else CineSound.at(q.id, s.place(q.where, t, "eyes"), (float) q.amount, (float) q.pitch);
            }
            case LOOP -> CineSound.ramp(q.id, q.where == null ? null : s.place(q.where, t, "eyes"),
                    x -> (float) q.amount * Mth.clamp(Math.min((x - q.at + 1) / Math.max(1, q.in), (q.end() - x) / Math.max(1, q.out)), 0, 1), x -> (float) q.pitch);
            case FLASH -> CineFx.flash(q.color, (float) q.amount, (float) q.amount / q.ticks);
            case TITLE -> {
                int in = Math.min(14, q.ticks / 4), out = Math.min(24, q.ticks / 3);
                CineHud.title(new CineHud.Title(text(q.text), q.small == null ? Component.empty() : text(q.small), q.color, q.color2, in, q.ticks - in - out, out));
                if (q.flag) CineSound.sting();
            }
            case CARD -> CineHud.card(q.small == null ? Component.empty() : text(q.small), text(q.text), q.ticks);
            case CAPTION -> CineHud.caption(text(q.text), s.place(q.where, t, "top"), q.ticks);
            case PARTICLES -> particles(c, q, q.where == null ? c.anchor : s.place(q.where, t, "middle"));
            case EVENT -> {
                Consumer<SceneCtx> does = EVENTS.get(q.id);
                if (does != null) does.accept(c);
            }
            default -> { }
        }
    }

    private void particles(SceneCtx c, Film.Cue q, Vec3 at) {
        var level = c.mc().level;
        if (level == null) return;
        ParticleOptions what;
        try {
            what = ParticleArgument.readParticle(new StringReader(q.id), BuiltInRegistries.PARTICLE_TYPE.asLookup());
        } catch (Exception bad) {
            warn("no such particle: " + q.id + " (" + bad.getMessage() + ")");
            return;
        }
        var r = c.random(q.at * 7919L + c.t());
        for (int i = 0; i < q.count; i++)
            level.addParticle(what, true, at.x + r.nextGaussian() * q.spread, at.y + r.nextGaussian() * q.spread, at.z + r.nextGaussian() * q.spread, r.nextGaussian() * q.speed,
                    r.nextGaussian() * q.speed, r.nextGaussian() * q.speed);
    }

    private static Component text(JsonElement e) {
        Component c = Component.Serializer.fromJson(e);
        return c == null ? Component.empty() : c;
    }

    private Component name(SceneCtx c, Film.Role r) {
        if (r.label != null) return text(r.label);
        Entity e = r.kind == Film.Kind.ACTOR ? actor(r) : entity(c, r);
        return e == null ? Component.literal(r.name) : e.getDisplayName();
    }

    // ------------------------------------------------------------------ the actors

    @Override
    public void render(SceneCtx c, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, float partial) {
        Staging s = staging(c);
        float t = c.time(partial);
        for (Film.Role r : film.cast.values()) {
            if (r.kind != Film.Kind.ACTOR || !s.shown(r.name, t)) continue;
            Entity e = actor(r);
            Stage.Body b = s.body(r.name, t);
            if (e == null || b == null || !CineFx.seen(b.part("middle"), Math.max(b.height(), b.width()) * 1.5 + 1)) continue;
            float time = t + (r.name.hashCode() & 1023), frac = time - Mth.floor(time), tilt = s.tilt(r.name, t);
            Consumer<Entity> setup = x -> pose(s, r, x, t, frac);
            if (r.ghost != 0) {
                Ghost.draw(e, b.feet(), b.yaw(), (float) r.scale, r.ghost, pose, buffers, cam, frac, x -> {
                    x.tickCount = Mth.floor(time);
                    setup.accept(x);
                }, false, false, tilt, true);
            } else Actor.draw(e, b.feet(), b.yaw(), (float) r.scale, time, r.light > 0 ? Actor.lit(b.feet(), r.light) : Actor.light(b.feet()), tilt, pose, buffers, cam, setup);
        }
    }

    private void pose(Staging s, Film.Role r, Entity e, float t, float frac) {
        float[] walked = s.walked(r.name, t), head = s.gaze(r.name, t).clone();
        // the limb clock runs four to the block, as a mob's own does, and a big one takes longer steps
        Actor.walk(e, walked[0] * 4 / (float) r.scale, Math.min(1, walked[1] * 4 / (float) r.scale), frac);
        for (Film.Cue q : film.cues) {
            if (q.act != Film.Act.SAY || !q.who.equals(r.name) || t < q.at || t > q.end()) continue;
            float[] nod = Talk.head(t, r.name.hashCode(), Math.min(1, Math.min(t - q.at, q.end() - t) / 6F));
            head[0] += nod[1];
            head[1] += nod[0];
        }
        Actor.look(e, head[0], head[1]);
        float swung = s.since(Film.Act.SWING, r.name, t), hurt = s.since(Film.Act.HURT, r.name, t);
        Actor.swing(e, swung >= 0 && swung < 6 ? swung / 6 : -1);
        Actor.hurt(e, hurt >= 0 && hurt < 10 ? 10 - (int) hurt : 0);
    }
}
