package com.groid.cine.client;

import com.groid.cine.CinematicEngine;
import com.groid.cine.net.CineNet;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** The scene on this client's screen (one at a time: a newer one replaces it) and the scripts that film each kind. */
public final class ClientScenes {
    private static final Map<String, Supplier<CineScript>> SCRIPTS = new HashMap<>();
    /** Scene keys a mod wants played in silence (besides scripts that say so themselves, {@link CineScript#hushWorld}). */
    private static final List<Predicate<String>> HUSHED = new ArrayList<>();
    /** Ticks a scene may overrun its length before it is put away without a Stop (a lost packet must not hold you forever). */
    private static final int OVERRUN = 40;

    @Nullable private static SceneCtx ctx;
    @Nullable private static CineScript script;
    /** The script as the engine calls it: a failure in it is a line in the log, never a crash ({@link Guarded}). */
    @Nullable private static CineScript guarded;

    private ClientScenes() {}

    public static void register(String key, Supplier<CineScript> script) {
        SCRIPTS.put(key, script);
    }

    /** A film the server is about to show ({@link com.groid.cine.film.Films}). */
    public static void film(String key, String json) {
        var film = com.groid.cine.film.Film.read(key, json);
        if (!film.ok()) CinematicEngine.LOG.error("[cine] film '{}' cannot be shown here: {}", key, String.join("; ", film.problems()));
        // (a live one is written in as it runs: each showing has its own)
        else register(key, () -> new com.groid.cine.film.FilmScript(film.live() ? com.groid.cine.film.Film.read(key, json) : film));
    }

    /** Scenes whose key passes {@code keys} silence the world's own sounds while they play. */
    public static void hush(Predicate<String> keys) {
        HUSHED.add(keys);
    }

    /** The scene playing now silences the world. */
    public static boolean hushed() {
        if (ctx == null || guarded == null) return false;
        if (guarded.hushWorld(ctx)) return true;
        for (Predicate<String> p : HUSHED) if (p.test(ctx.key)) return true;
        return false;
    }

    /** The scene playing now has music of its own ({@link CineScript#keepsMusic}). */
    static boolean keepsMusic() {
        return ctx != null && guarded != null && guarded.keepsMusic(ctx);
    }

    /** There is a scene, and its viewers may skip it ({@link CineScript#skippable}). */
    static boolean skippable() {
        return ctx != null && guarded != null && guarded.skippable(ctx);
    }

    /** The keys of every registered script, sorted (for commands and the overlay). */
    public static List<String> keys() {
        List<String> k = new ArrayList<>(SCRIPTS.keySet());
        k.sort(null);
        return k;
    }

    @Nullable
    public static SceneCtx ctx() {
        return ctx;
    }

    @Nullable
    public static CineScript script() {
        return script;
    }

    /** The script playing as it may be called from anywhere: what fails in it is logged once and answered with nothing. */
    @Nullable
    public static CineScript guarded() {
        return guarded;
    }

    public static boolean running() {
        return ctx != null;
    }

    public static boolean running(String key) {
        return ctx != null && ctx.key.equals(key);
    }

    public static void start(CineNet.Start m) {
        Supplier<CineScript> make = SCRIPTS.get(m.key());
        if (make == null) {
            CinematicEngine.LOG.warn("[cine] no script for scene '{}'", m.key());
            return;
        }
        if (ctx != null) finish();
        ctx = new SceneCtx(m);
        try {
            script = make.get();
        } catch (Throwable e) {
            CinematicEngine.LOG.error("[cine] '{}' could not be made: it is not shown", m.key(), e);
            ctx = null;
            return;
        }
        guarded = new Guarded(m.key(), script);
        guarded.preload(ctx, CinePreload.INSTANCE);
        if (script instanceof Storyboard sb && !net.minecraftforge.fml.loading.FMLEnvironment.production)
            for (String p : sb.problems(ctx.duration)) CinematicEngine.LOG.warn("[cine] '{}': {}", m.key(), p);
        // joined part way (or started there): what an earlier cue left on the screen is put there
        if (ctx.t() > 0) guarded.catchUp(ctx, 0, ctx.t() - 1);
        FrameTimes.started();
        hideNightVision();
        CineDebug.started(ctx);
        CinematicEngine.LOG.info("[cine] watching '{}' from tick {}", m.key(), ctx.t());
    }

    /** A scene of this kind is about to be shown (its boss is near, its door is opening): what it plays and shows is made ready now ({@link CineScript#preload}). */
    public static void prepare(String key) {
        Supplier<CineScript> make = SCRIPTS.get(key);
        if (make == null) return;
        try {
            make.get().preload(null, CinePreload.INSTANCE);
        } catch (Throwable e) {
            CinematicEngine.LOG.error("[cine] '{}' could not be made ready", key, e);
        }
    }

    public static void stop(int id) {
        stop(id, false);
    }

    /** {@code skipped}: its viewers skipped it, so the line being said, the title and its sounds are cut off with it. */
    public static void stop(int id, boolean skipped) {
        if (ctx == null || ctx.id != id) return;
        finish();
        if (!skipped) return;
        CineHud.clear();
        CineSound.stopAll();
    }

    /** The server moved or held the scene's clock: cues run on from the new tick (a seek forward catches up at most two seconds of them). */
    public static void clock(int id, int tick, boolean paused, boolean sync) {
        if (ctx == null || ctx.id != id) return;
        if (sync) {
            // (a live scene goes by what it sees, a tick of it to a tick of the world)
            if (!(script instanceof com.groid.cine.film.FilmScript f && f.live())) ctx.sync(tick);
            return;
        }
        if (tick < ctx.t()) ctx.lastTick = tick - 1;
        // too far ahead for every cue between to be given: at least what they left on the screen is
        else if (guarded != null && ctx.lastTick != Integer.MIN_VALUE && tick - ctx.lastTick > CATCH_UP) guarded.catchUp(ctx, ctx.lastTick + 1, tick - CATCH_UP - 1);
        ctx.set(tick, paused);
        CineDebug.note((paused ? "held at " : "running from ") + tick);
    }

    /** Who has the film's parts. */
    public static void cast(int id, Map<String, Integer> parts) {
        if (ctx != null && ctx.id == id) ctx.cast.putAll(parts);
    }

    /** Something has happened in the live scene playing. */
    public static void signal(int id, String what, String who, @Nullable net.minecraft.network.chat.Component words) {
        if (ctx == null || ctx.id != id || guarded == null) return;
        guarded.signal(ctx, what, who, words);
        CineDebug.note(who.isEmpty() ? what : what + ": " + who);
    }

    public static void subject(int id, int entity) {
        if (ctx != null && ctx.id == id) ctx.subjectId = entity;
    }

    /** The local player's night vision, set aside while a scene plays: it lifts the whole lightmap and washes the graded scenes out. */
    @Nullable private static net.minecraft.world.effect.MobEffectInstance nightVision;
    /** When it was last taken off ({@link GameClock#time}): it runs on, on the server, while it is set aside. */
    private static long nightVisionAt;

    private static void hideNightVision() {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        var fx = p.getEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        if (fx == null) return;
        nightVision = new net.minecraft.world.effect.MobEffectInstance(fx);
        nightVisionAt = GameClock.time();
        p.removeEffectNoUpdate(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
    }

    private static void restoreNightVision() {
        var fx = nightVision;
        nightVision = null;
        var p = Minecraft.getInstance().player;
        if (fx == null || p == null || p.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION)) return;
        // only what is left of it: given back whole, one that ran out during the scene would never go (the server has already said it is over)
        int left = fx.isInfiniteDuration() ? fx.getDuration() : (int) (fx.getDuration() - (GameClock.time() - nightVisionAt));
        if (!fx.isInfiniteDuration() && left <= 0) return;
        p.forceAddEffect(new net.minecraft.world.effect.MobEffectInstance(fx.getEffect(), left, fx.getAmplifier(), fx.isAmbient(), fx.isVisible(), fx.showIcon()), null);
    }

    private static void finish() {
        if (ctx != null && guarded != null) {
            FrameTimes.ended(ctx);
            guarded.end(ctx);
        }
        ctx = null;
        script = guarded = null;
        CineFx.over();
        FocusFx.off();
        GradeFx.off();
        CineSound.stopRamps();
        CineHud.clearCaptions();
        restoreNightVision();
    }

    /** The most ticks of cues given at once after a seek. */
    private static final int CATCH_UP = 40;
    /** The longest hang whose cues are all still given, in ticks: a fade back from black must not be lost with it. */
    private static final int HANG = 200;

    /** Client tick: the script's cues for every scene tick since the last (caught up after a seek, at most two seconds' worth; after a hang, all of them). */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (ctx == null) return;
        if (mc.level == null || mc.player == null) {
            finish();
            return;
        }
        ctx.advance();
        int lost = GameClock.lost();
        if (lost > 0 && !ctx.paused()) {
            CinematicEngine.LOG.info("[cine] '{}': the game hung at tick {}; {} ticks made up", ctx.key, ctx.t(), lost);
            ctx.lost(lost);
        }
        hideNightVision();
        int now = ctx.t();
        if (now > ctx.duration + OVERRUN) {
            finish();
            return;
        }
        if (ctx.lastTick == Integer.MIN_VALUE) ctx.lastTick = now - 1;
        int from = Math.max(ctx.lastTick + 1, now - (lost > 0 ? HANG : CATCH_UP));
        try {
            for (int t = from; t <= now; t++) {
                CineSound.late(lost > 0 ? now - t : GameClock.late());
                guarded.tick(ctx, t);
            }
        } finally {
            CineSound.late(0);
        }
        ctx.lastTick = now;
    }
}
