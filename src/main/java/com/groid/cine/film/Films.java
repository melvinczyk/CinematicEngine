package com.groid.cine.film;

import com.groid.cine.CinematicEngine;
import com.groid.cine.scene.ActiveScene;
import com.groid.cine.scene.SceneSpec;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The films the server knows: those in {@code data/<namespace>/cine/} of any mod or datapack, and those a mod registers in Java. A file of the same id
 * wins over Java's, so a pack can retake a mod's scene. Viewers need nothing: a film is sent to them as it starts.
 *
 * <pre>
 * Films.play(boss, "mymod:boss_wakes");                                                    // about him, where he stands
 * Films.spec(level, "mymod:gate_opens", gate, 90, null).onEnd(this::open).start();         // anything else a SceneSpec can do
 * </pre>
 */
@Mod.EventBusSubscriber(modid = CinematicEngine.MOD_ID)
public final class Films {
    private static final FileToIdConverter FILES = FileToIdConverter.json("cine");
    private static final Map<String, Film> CODE = new ConcurrentHashMap<>();
    private static volatile Map<String, Film> files = Map.of();
    private static final Map<String, ActiveScene.Ticker> EVENTS = new ConcurrentHashMap<>();

    private Films() {}

    /** A film made in Java ({@link Film#of}). */
    public static Film register(Film f) {
        for (String p : f.problems()) CinematicEngine.LOG.warn("[cine] film '{}': {}", f.id, p);
        CODE.put(f.id, f);
        return f;
    }

    @Nullable
    public static Film get(String id) {
        Film f = files.get(id);
        return f != null ? f : CODE.get(id);
    }

    public static List<String> ids() {
        TreeSet<String> l = new TreeSet<>(CODE.keySet());
        l.addAll(files.keySet());
        return List.copyOf(l);
    }

    /** The server's half of a film's {@code {"event": name}} cue (spawn him, open the gate); it is given on a skip too. */
    public static void onEvent(String name, ActiveScene.Ticker does) { EVENTS.put(name, does); }

    /** Shows a film about {@code subject}, where they stand, facing the way they face. */
    public static ActiveScene play(Entity subject, String id) {
        return spec((ServerLevel) subject.level(), id, subject.position(), subject.getYRot(), subject).start();
    }

    /**
     * A film ready to start. One that is missing or broken is said to be in the log and is a scene of no length that nobody sees, so that what waits on its
     * {@link SceneSpec#onEnd} (a boss held still) is let go all the same.
     */
    public static SceneSpec spec(ServerLevel level, String id, Vec3 anchor, float yaw, @Nullable Entity subject) {
        Film f = get(id);
        if (f == null || !f.ok()) {
            CinematicEngine.LOG.error("[cine] film '{}' cannot be shown: {}", id, f == null ? "there is none of that name" : String.join("; ", f.problems()));
            return SceneSpec.of(level, id, anchor, yaw, 0).players(List.of());
        }
        SceneSpec s = SceneSpec.of(level, id, anchor, yaw, f.length()).film(f).subject(subject).audience(f.audience);
        if (f.range > 0) s.range(f.range);
        if (f.ferry != null) s.ferry(f.ferry);
        return s;
    }

    /** The server's cues of a film (its commands and events), then {@code next}'s. */
    public static ActiveScene.Ticker ticker(Film film, @Nullable ActiveScene.Ticker next) {
        int[] done = {-1};
        return (s, t) -> {
            // (the first tick a level gives a scene may be its 0 or its 1)
            for (Film.Cue q : film.cues) {
                if (q.at <= done[0] || q.at > t) continue;
                if (q.act == Film.Act.COMMAND) command(s, q.id);
                else if (q.act == Film.Act.EVENT && EVENTS.containsKey(q.id)) EVENTS.get(q.id).tick(s, t);
            }
            done[0] = Math.max(done[0], t);
            if (next != null) next.tick(s, t);
        };
    }

    /** As a datapack function would run it: at the anchor, facing the scene's front, {@code @s} its subject. */
    private static void command(ActiveScene s, String line) {
        var server = s.level.getServer();
        CommandSourceStack as = server.createCommandSourceStack().withSuppressedOutput().withPermission(2).withLevel(s.level).withPosition(s.anchor).withRotation(new Vec2(0, s.yaw));
        if (s.subject() != null) as = as.withEntity(s.subject());
        server.getCommands().performPrefixedCommand(as, line);
    }

    /** Reads every film file again; gives how many there are. */
    public static int reload(ResourceManager from) {
        Map<String, Film> read = new TreeMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : FILES.listMatchingResources(from).entrySet()) {
            String id = FILES.fileToId(e.getKey()).toString();
            try (Reader r = e.getValue().openAsReader()) {
                Film f = Film.read(id, org.apache.commons.io.IOUtils.toString(r));
                for (Node.Problem p : f.problems) {
                    if (p.error()) CinematicEngine.LOG.error("[cine] film '{}': {}", id, p);
                    else CinematicEngine.LOG.warn("[cine] film '{}': {}", id, p);
                }
                read.put(id, f);
            } catch (Exception bad) {
                CinematicEngine.LOG.error("[cine] film '{}' could not be read", id, bad);
            }
        }
        files = read;
        return read.size();
    }

    @SubscribeEvent
    public static void onReload(AddReloadListenerEvent e) { e.addListener((ResourceManagerReloadListener) Films::reload); }
}
