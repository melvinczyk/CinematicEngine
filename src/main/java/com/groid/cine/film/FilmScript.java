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
    /** A live film's director, and the world as it sees it. */
    @Nullable private Director director;
    @Nullable private LiveWorld live;

    public FilmScript(Film film) { this.film = film; }

    /** It films what happens, and is written as it does. */
    public boolean live() { return film.live != null; }

    private Director director(SceneCtx c) {
        if (director == null) {
            live = new LiveWorld(c, film, r -> entity(c, r));
            live.tick(c.t());
            director = new Director(film, new Staging(film, live), c.seed);
        }
        return director;
    }

    @Override
    public void signal(SceneCtx c, String what, String who, @Nullable Component words) {
        if (film.live == null) return;
        Director d = director(c);
        boolean began = d.ended();
        d.happened(what, who, c.t());
        Film.Role r = film.cast.get(who);
        if (words != null && r != null) CineHud.say(name(c, r), r.color, words, FilmReader.ticksToRead(words.getString()));
        // what it does as it ends is given on its own tick: that may be over already
        if (!began && d.ended()) for (Film.Cue q : film.cues) if (q.owner == null && q.at == c.t()) give(c, q);
    }

    @Override
    public boolean playable(SceneCtx c) { return film.live != null && film.live.play; }

    /** The viewer is one of those it is of. */
    private boolean ofSelf(SceneCtx c) {
        for (Film.Role r : film.cast.values()) if (r.kind != Film.Kind.ACTOR && entity(c, r) == c.mc().player) return true;
        return false;
    }

    /** The shot on now, if it shows what has been. */
    @Nullable
    private Film.Cut again(float t) {
        if (film.live == null || film.cuts.isEmpty()) return null;
        Film.Cut c = film.cut(t);
        return c.replay > 0 ? c : null;
    }

    private static double when(Film.Cut c, float t) { return c.past + Math.max(0, t - c.from) * c.speed; }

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
        if (film.live != null) return director(c).staging;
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
        if (r.skin != null) return null;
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
        if (film.live != null && film.cuts.isEmpty()) return null;
        Film.Cut now = film.cut(c.t());
        Shot s = film.live != null ? flown(director(c).shot(c.t(), true)) : staging(c).camera(c.t(), true);
        boolean cut = now != tickCut && now.blend == 0;
        tickCut = now;
        return s == null ? null : s.withCut(cut);
    }

    @Override
    @Nullable
    public Shot frameShot(SceneCtx c, float partial) {
        if (film.live != null && film.cuts.isEmpty()) return null;
        float t = c.time(partial);
        Film.Cut now = film.cut(t);
        Shot s = film.live != null ? flown(director(c).shot(t, true)) : staging(c).camera(t, true);
        if (s != null) focus(staging(c), s, t);
        com.groid.cine.client.GradeFx.set(film.grade(t));
        sky(c);
        boolean cut = now != frameCut && now.blend == 0;
        frameCut = now;
        return s == null ? null : s.withCut(cut);
    }

    @Override
    @Nullable
    public Shot preview(SceneCtx c, float time) { return film.live == null ? staging(c).camera(time, false) : film.cuts.isEmpty() || time > c.t() + 1 ? null : flown(director(c).shot(time, false)); }

    private float worldRain = -1, ourRain, worldThunder, ourThunder;
    private long worldTime = -1;

    /** The film's own hour and weather, put over the world's every frame (the server goes on telling of its own). */
    private void sky(SceneCtx c) {
        var level = c.mc().level;
        if (level == null) return;
        if (film.look.hour >= 0) {
            long now = level.getDayTime(), ours = now - Math.floorMod(now, 24000L) + film.look.hour;
            if (now != ours) {
                worldTime = now;
                level.getLevelData().setDayTime(ours);
            }
        }
        if (film.look.weather == null) return;
        float rain = level.getRainLevel(1), thunder = level.getThunderLevel(1);
        if (worldRain < 0 || rain != ourRain) worldRain = rain;
        if (worldRain == rain || thunder != ourThunder) worldThunder = thunder;
        level.setRainLevel(ourRain = film.look.weather.equals("clear") ? 0 : 1);
        level.setThunderLevel(film.look.weather.equals("thunder") ? 1 : 0);
        ourThunder = level.getThunderLevel(1);
    }

    @Override
    public void end(SceneCtx c) {
        var level = c.mc().level;
        if (level == null) return;
        if (worldTime >= 0) level.getLevelData().setDayTime(worldTime);
        if (worldRain >= 0) {
            level.setRainLevel(worldRain);
            level.setThunderLevel(worldThunder);
        }
    }

    /** The director has kept it off the walls: it is not to be turned round by them again. */
    @Nullable
    private static Shot flown(@Nullable Shot s) { return s == null ? null : new Shot(s.eye(), s.lookAt(), s.fov(), s.roll(), false, true, true); }

    /** What the lens is sharp on: whoever the shot says, or its racks since. */
    private void focus(Staging s, Shot shot, float t) {
        Film.Cut c = film.cut(t);
        Vec3 way = shot.lookAt().subtract(shot.eye()).normalize();
        double at = c.focus == null ? -1 : deep(s, c.focus, shot, way, t);
        for (Film.Cue q : film.cues) if (q.act == Film.Act.RACK && q.at >= c.from && q.at <= t && !q.who.isEmpty())
            at = Mth.lerp(com.groid.cine.client.Cam.ease(Mth.clamp((t - q.at) / Math.max(1, q.ticks), 0, 1)), at < 0 ? 60 : at, deep(s, q.who, shot, way, t));
        // (the longer the lens, the less of the depth it holds)
        com.groid.cine.client.FocusFx.at((float) Math.max(0.3, at), at < 0 ? 0 : Mth.clamp(38 / shot.fov(), 0.5F, 1.6F));
    }

    private static double deep(Staging s, String who, Shot shot, Vec3 way, float t) { return s.body(who, t).eyesAt().subtract(shot.eye()).dot(way); }

    @Override
    public String shotName(SceneCtx c) { return film.cuts.isEmpty() ? null : film.cut(c.t()).name; }

    // ------------------------------------------------------------------ the world round it

    @Override
    public boolean hideMobs(SceneCtx c) { return film.hideMobs; }

    @Override
    public boolean hides(SceneCtx c, Entity e) {
        Film.Cut was = again(c.t());
        if (was != null) return com.groid.cine.client.Replay.has(e, when(was, c.t()));
        if (!film.hideMobs) return false;
        for (Film.Role r : film.cast.values()) if (r.kind != Film.Kind.ACTOR && entity(c, r) == e) return false;
        return true;
    }

    @Override
    public boolean showSelf(SceneCtx c) { return again(c.t()) == null && (film.showViewer || ofSelf(c)); }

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
        for (Film.Role r : film.cast.values()) if (r.skin != null && !r.skin.startsWith("@")) p.textures(com.groid.cine.fx.Puppet.texture(r.skin));
        for (Film.Cue q : film.cues) {
            if (q.act == Film.Act.IMAGE) p.textures(com.groid.cine.fx.Puppet.texture(q.id));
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
        if (film.live != null) {
            Director d = director(c);
            live.tick(t);
            if (d.tick(t)) {
                live.cut();
                // (as it stands now that it has begun on them)
                Film.Cut n = d.now();
                CinematicEngine.LOG.debug("[cine] '{}' tick {}: {}", film.id, t, n == null ? "" : n.name);
            }
        }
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
                if (!bank.isEmpty()) CineSound.through(q.through, () -> CineSound.voice(bank, line, CineSound.VOICE_COPIES));
                Component words = q.text != null ? text(q.text) : CineSound.text(bank, line);
                Film.Role r = film.cast.get(q.who);
                if (film.look.film) CineHud.subtitle(words.copy().withStyle(x -> lettered(x.withItalic(true).withColor(r == null ? 0xF2EDE4 : r.color))), q.ticks);
                else CineHud.say(r == null ? null : name(c, r), r == null ? 0xFFFFFF : r.color, words, q.ticks);
            }
            case SOUND -> CineSound.through(q.through, () -> {
                if (q.where == null) CineSound.flat(q.id, (float) q.amount, (float) q.pitch);
                else CineSound.at(q.id, s.place(q.where, t, "eyes"), (float) q.amount, (float) q.pitch);
            });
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

    private net.minecraft.network.chat.Style lettered(net.minecraft.network.chat.Style s) {
        ResourceLocation font = film.look.font == null ? null : ResourceLocation.tryParse(film.look.font);
        return font == null ? s : s.withFont(font);
    }

    @Override
    public float bar(SceneCtx c, int w, int h) { return (float) film.look.bar(w, h); }

    /** Words and pictures in the middle of the screen, over the black as over the scene: worked out from the time, as the rest of it is. */
    @Override
    public void hudOver(SceneCtx c, net.minecraft.client.gui.GuiGraphics g, int w, int h, float partial) {
        float t = c.time(partial);
        for (Film.Cue q : film.cues) {
            if (q.act != Film.Act.WORDS && q.act != Film.Act.IMAGE || t < q.at || t >= q.end()) continue;
            float a = Mth.clamp(Math.min(q.in <= 0 ? 1 : (t - q.at) / q.in, q.out <= 0 ? 1 : (q.end() - t) / q.out), 0, 1);
            if (a < 0.02F) continue;
            float y = h * (0.5F - (float) q.near * 0.5F);
            if (q.act == Film.Act.IMAGE) {
                ResourceLocation at = com.groid.cine.fx.Puppet.texture(q.id);
                float high = (float) (h * q.amount), wide = high * wide(at);
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
                g.setColor((q.color >> 16 & 255) / 255F, (q.color >> 8 & 255) / 255F, (q.color & 255) / 255F, a);
                g.pose().pushPose();
                g.pose().translate(w / 2F - wide / 2, y - high / 2, 0);
                g.pose().scale(wide / 256, high / 256, 1);
                g.blit(at, 0, 0, 0, 0, 256, 256, 256, 256);
                g.pose().popPose();
                g.setColor(1, 1, 1, 1);
                continue;
            }
            var font = c.mc().font;
            float scale = (float) q.amount * Math.max(1F, h / 260F);
            var rows = font.split(text(q.text).copy().withStyle(x -> lettered(x.withItalic(film.look.film))), (int) (w * 0.8F / scale));
            g.pose().pushPose();
            g.pose().translate(w / 2F, y - rows.size() * 6 * scale, 0);
            g.pose().scale(scale, scale, 1);
            for (int i = 0; i < rows.size(); i++) g.drawString(font, rows.get(i), -font.width(rows.get(i)) / 2, i * 12, Math.max(8, (int) (a * 255)) << 24 | q.color & 0xFFFFFF, false);
            g.pose().popPose();
        }
    }

    /** A picture's width to its height. */
    private final Map<ResourceLocation, Float> shapes = new HashMap<>();

    private float wide(ResourceLocation at) {
        return shapes.computeIfAbsent(at, k -> {
            try (var in = Minecraft.getInstance().getResourceManager().open(k); var img = com.mojang.blaze3d.platform.NativeImage.read(in)) {
                return img.getWidth() / (float) img.getHeight();
            } catch (Exception e) {
                warn("there is no picture " + k);
                return 1F;
            }
        });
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
        Film.Cut was = again(t);
        if (was != null) com.groid.cine.client.Replay.draw(when(was, t), pose, buffers, cam);
        Film.Cue air = film.air(t);
        if (air != null && !air.id.equals("none")) {
            Vec3 wind = Float.isNaN(air.numbers[0]) ? null : s.place(Place.at(air.numbers[0], air.numbers[1], 0), t, "feet").subtract(c.anchor).scale(0.05);
            com.groid.cine.fx.Puppet.air(com.groid.cine.fx.Air.flakes(air.id, t, film.airiness(t), cam, wind, c.front, film.id.hashCode()), pose, buffers, cam, !air.id.equals("dust"));
        }
        for (Film.Role r : film.cast.values()) {
            if (r.kind != Film.Kind.ACTOR || !s.shown(r.name, t)) continue;
            if (r.skin != null) {
                puppet(c, s, r, t, pose, buffers, cam);
                continue;
            }
            Entity e = actor(r);
            Stage.Body b = s.body(r.name, t);
            if (b != null && s.acting.posed(r)) {
                posed(s, r, e, t, pose, buffers, cam);
                continue;
            }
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

    private void puppet(SceneCtx c, Staging s, Film.Role r, float at, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam) {
        float t = film.look.drawn(at);
        Vec3 feet = s.feet(r.name, t);
        if (!CineFx.seen(feet.add(0, r.scale, 0), 3 * r.scale)) return;
        ResourceLocation skin = null;
        if (r.skin.startsWith("@")) {
            if (entity(c, film.cast.get(r.skin.substring(1))) instanceof net.minecraft.client.player.AbstractClientPlayer p) skin = p.getSkinTextureLocation();
        } else skin = com.groid.cine.fx.Puppet.texture(r.skin);
        if (skin == null) return;
        var rig = s.acting.rig(r, t, Acting.How.WHOLE, true);
        float hurt = s.since(Film.Act.HURT, r.name, t);
        Vec3 lit = feet.add(rig.at("chest"));
        com.groid.cine.fx.Puppet.draw(rig, skin, r.features, r.features == null ? null : s.acting.face(r, t), feet, s.facing(r.name, t), s.tilt(r.name, t), hurt >= 0 && hurt < 9,
                r.light > 0 ? Actor.lit(lit, r.light) : Actor.light(lit), t, r.holding == null ? ItemStack.EMPTY : items.computeIfAbsent(r.holding, this::item),
                r.offHand == null ? ItemStack.EMPTY : items.computeIfAbsent(r.offHand, this::item), r.heldSize, r.heldTurn, pose, buffers, cam);
    }

    private final Map<String, ItemStack> items = new HashMap<>();

    /** One of the game's own models in a posture: its limbs turn whole, and it stands on what is lowest of it. */
    private void posed(Staging s, Film.Role r, @Nullable Entity e, float at, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam) {
        float t = film.look.drawn(at);
        Vec3 feet = s.feet(r.name, t);
        if (e == null || !CineFx.seen(feet.add(0, r.scale, 0), 3 * r.scale)) return;
        var p = s.acting.posture(r, t, Acting.How.WHOLE);
        for (var j : List.of(com.groid.cine.perform.Posture.Joint.RIGHT_KNEE, com.groid.cine.perform.Posture.Joint.LEFT_KNEE)) p.set(j, 0);
        // (the whole body turned over goes by the fall the drawer has; the rest by the model)
        float[] b = p.get(com.groid.cine.perform.Posture.Joint.BODY), c = p.get(com.groid.cine.perform.Posture.Joint.CHEST), h = p.get(com.groid.cine.perform.Posture.Joint.HEAD),
                ra = p.get(com.groid.cine.perform.Posture.Joint.RIGHT_ARM), la = p.get(com.groid.cine.perform.Posture.Joint.LEFT_ARM), rl = p.get(com.groid.cine.perform.Posture.Joint.RIGHT_LEG),
                ll = p.get(com.groid.cine.perform.Posture.Joint.LEFT_LEG);
        var rig = new com.groid.cine.perform.Rig(p, 0, 1, false, null, null);
        // (it is turned over about its feet, and is to come down on its hips)
        double px = 0.9375 / 16 * s.size(r.name) / 1.8, over = Math.toRadians(b[0]), up = (rig.hipsUp - 12 * Math.cos(over)) * px;
        Vec3 back = Vec3.directionFromRotation(0, s.facing(r.name, t)).scale(-12 * Math.sin(over) * px);
        var held = com.groid.cine.fx.ActorPose.of().head(h[0], h[1], h[2]).body(c[0] * 0.4F, c[1], c[2]).rightArm(-ra[0], -ra[2], ra[1]).leftArm(-la[0], la[2], -la[1]).rightLeg(-rl[0], -rl[2], rl[1]).leftLeg(-ll[0], ll[2], -ll[1]);
        float time = t + (r.name.hashCode() & 1023), frac = time - Mth.floor(time);
        com.groid.cine.fx.ActorPose.set(e, held);
        try {
            Actor.draw(e, feet.add(back).add(0, up, 0), s.facing(r.name, t) + b[1], (float) r.scale, time, r.light > 0 ? Actor.lit(feet, r.light) : Actor.light(feet), s.tilt(r.name, t) - b[0], pose, buffers, cam, x -> pose(s, r, x, t, frac));
        } finally {
            com.groid.cine.fx.ActorPose.clear();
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
