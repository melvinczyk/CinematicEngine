package com.groid.cine.client.dev;

import com.groid.cine.CinematicEngine;
import com.groid.cine.client.CineHud;
import com.groid.cine.client.ClientScenes;
import com.groid.cine.client.SceneCtx;
import com.groid.cine.film.Film;
import com.groid.cine.film.FilmScript;
import com.groid.cine.film.Films;
import com.groid.cine.scene.SceneManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * {@code -Pcinebench=films}: plays the example films by command in the bench's flat world and says whether each part of a film works in the game
 * ({@code [bench] ok / WRONG ...}): sent to the client, its shots cut in turn, its commands and events given, joined part way, skipped. A picture is
 * taken in the middle of every shot ({@code run/screenshots/film_*.png}).
 */
final class FilmBench {
    private static final Deque<BooleanSupplier> STEPS = new ArrayDeque<>();
    private static final Set<String> SHOTS = new HashSet<>();
    private static boolean laid;
    private static int waited, wrong, serverEvent, clientEvent;

    private FilmBench() {}

    private static Void say(boolean ok, String what) {
        if (!ok) wrong++;
        CinematicEngine.LOG.info("[bench] {} {}", ok ? "ok" : "WRONG", what);
        return null;
    }

    private static int run(MinecraftServer s, String line) {
        return s.submit(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withPosition(new Vec3(8.5, -60, 72.5)), line)).join();
    }

    /** One tick; true when all is done. */
    static boolean tick(Minecraft mc, MinecraftServer server, boolean posed) {
        if (!laid) lay(mc, server, posed);
        BooleanSupplier now = STEPS.peek();
        if (now == null) {
            CinematicEngine.LOG.info("[bench] films: {}", wrong == 0 ? "all ok" : wrong + " WRONG");
            return true;
        }
        waited++;
        if (now.getAsBoolean() || waited > 1200) {
            if (waited > 1200) say(false, "a step never ended (" + STEPS.size() + " left)");
            STEPS.poll();
            waited = 0;
        }
        return false;
    }

    private static boolean ended() { return waited > 5 && !ClientScenes.running() && SceneManager.active().isEmpty(); }

    private static void play(Minecraft mc, MinecraftServer server, String id, String more) {
        String key = "cinematicengine:example/" + id;
        STEPS.add(() -> {
            say(run(server, "cine check " + key + (more.isEmpty() ? "" : " @e[type=iron_golem,limit=1]")) == 1, "check " + id + " on this ground");
            say(run(server, "cine play " + key + more) == 1, "play " + id);
            SHOTS.clear();
            return true;
        });
        STEPS.add(() -> {
            SceneCtx c = ClientScenes.ctx();
            if (c != null && ClientScenes.script() instanceof FilmScript f) {
                String shot = f.shotName(c);
                if (waited % 10 == 0 && f.preview(c, c.t()) == null) say(false, id + ": no camera at " + c.t());
                if (SHOTS.add(shot)) taken = c.t();
                if (c.t() == taken + 24) Screenshot.grab(mc.gameDirectory, "film_" + id + "_" + SHOTS.size() + ".png", mc.getMainRenderTarget(), m -> { });
            }
            if (!ended()) return false;
            say(SHOTS.size() == shots(key), id + ": " + SHOTS.size() + " of " + shots(key) + " shots seen");
            return true;
        });
    }

    private static int taken;

    /** A live example, its players' parts given to anybody (there is one player here): that it cuts, follows, and ends when it should. */
    private static void live(Minecraft mc, MinecraftServer server, String id, String set, String how, java.util.function.Consumer<Integer> during, int least) {
        String key = "bench:" + id.replace('/', '_');
        STEPS.add(() -> {
            run(server, "difficulty easy");
            run(server, "kill @e[type=!player]");
            for (String line : set.split(";")) if (!line.isBlank()) run(server, line.trim());
            Films.register(Film.read(key, Films.get("cinematicengine:example/" + id).json().toString().replace("\"is\":\"player\"", "\"is\":\"given\"")));
            return true;
        });
        STEPS.add(() -> waited > 25);
        STEPS.add(() -> {
            say(run(server, "cine play " + key + how) == 1, "play " + id);
            SHOTS.clear();
            return true;
        });
        int[] last = {-1, 0, 0, 0};
        STEPS.add(() -> {
            SceneCtx c = ClientScenes.ctx();
            if (c != null && ClientScenes.script() instanceof FilmScript f) {
                String shot = f.shotName(c);
                if (c.t() != last[0]) during.accept(c.t());
                last[0] = c.t();
                if (shot != null) {
                    last[1]++;
                    if (SHOTS.add(shot)) taken = c.t();
                    if (c.t() == taken + 14) Screenshot.grab(mc.gameDirectory, "film_" + id + "_" + SHOTS.size() + ".png", mc.getMainRenderTarget(), m -> { });
                    var s = f.preview(c, c.t());
                    if (s == null) last[2]++;
                    else if (!mc.level.getBlockState(BlockPos.containing(s.eye())).isAir()) last[3]++;
                }
            }
            if (!ended()) return false;
            say(SHOTS.size() >= least, id + ": " + SHOTS.size() + " shots in " + last[0] + " ticks: " + SHOTS);
            say(last[1] > 0 && last[2] == 0 && last[3] * 50 <= last[1], id + ": a camera all through (" + last[2] + " without, " + last[3] + " in a block, of " + last[1] + ")");
            return true;
        });
    }

    private static int shots(String key) { return Films.get(key).json().getAsJsonArray("shots").size(); }

    /** The trees the scene is set among (its "set"), in the snow; then it is played, and made into a video. */
    private static void posed(Minecraft mc, MinecraftServer server) {
        STEPS.add(() -> {
            run(server, "kill @e[type=!player]");
            run(server, "fill -18 -61 46 34 -61 100 minecraft:snow_block");
            // (front, right) of each: the scene's front is south, its right west
            for (int[] t : new int[][]{{-1, 0}, {6, -8}, {-7, 5}, {-8, -6}, {14, 1}, {16, -7}, {13, 8}, {20, -3}, {19, 5}, {9, 11}, {-4, -11}, {-5, 11}, {-12, 2}, {-13, -5}, {-12, 9}, {-9, -12}, {-16, 6}, {-17, -2}, {-11, 15}, {-3, 16}, {3, 15}, {-15, -10}, {3, -14}, {-2, -17}, {-18, 13}}) {
                int x = 8 - t[1], z = 72 + t[0];
                run(server, "fill " + (x - 2) + " -54 " + (z - 2) + " " + (x + 2) + " -53 " + (z + 2) + " minecraft:spruce_leaves[persistent=true]");
                run(server, "fill " + (x - 1) + " -52 " + (z - 1) + " " + (x + 1) + " -50 " + (z + 1) + " minecraft:spruce_leaves[persistent=true]");
                run(server, "fill " + x + " -60 " + z + " " + x + " -51 " + z + " minecraft:spruce_log");
            }
            run(server, "gamemode spectator @a");
            run(server, "tp @a 8.5 -40 72.5");
            return true;
        });
        STEPS.add(() -> waited > 40);
        STEPS.add(() -> say(run(server, "cine check cinematicengine:example/lost_signal") == 1, "check lost_signal among the trees") == null);
        STEPS.add(() -> run(server, "cine play cinematicengine:example/lost_signal") == 1);
        int[] last = {-1};
        STEPS.add(() -> {
            SceneCtx c = ClientScenes.ctx();
            if (c != null) last[0] = c.t();
            return ended() && last[0] > 900;
        });
        java.io.File made = new java.io.File(mc.gameDirectory, "cine_videos/cinematicengine_example_lost_signal.mp4"), heard = new java.io.File(made.getPath() + ".sounds.json");
        STEPS.add(() -> {
            heard.delete();
            return run(server, "cine video cinematicengine:example/lost_signal 60") == 1;
        });
        STEPS.add(() -> {
            if (waited % 200 == 0) waited = 6;
            if (waited < 5 || com.groid.cine.client.Video.on() || !heard.exists()) return false;
            say(made.length() > 500_000, "a video of it: " + made.length() / 1024 + " kB");
            say(ClientScenes.ctx() == null, "and the game goes on after it");
            return true;
        });
    }

    private static void lay(Minecraft mc, MinecraftServer server, boolean posed) {
        laid = true;
        mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
        if (posed) {
            // (what a plain scene costs here, to hold it against)
            STEPS.add(() -> {
                run(server, "tp @a 8.5 -60 84.5");
                return true;
            });
            STEPS.add(() -> waited > 20);
            play(mc, server, "place", "");
            posed(mc, server);
            return;
        }
        Films.onEvent("bench", (s, t) -> serverEvent++);
        FilmScript.onEvent("bench", c -> clientEvent++);
        Films.register(Film.of("bench:cues").actor("cow", "minecraft:cow", r -> r.at(0, 0, 0))
                .shot("cow").size("full").seconds(4).at(5).event("bench").command("setblock ~ ~3 ~ minecraft:gold_block").at(10).say("Moo.").title("The Cow", "")
                .shot("cow").size("close").angle(60).seconds(4).at(-1).build());
        Films.register(Film.of("bench:skipped").actor("cow", "minecraft:cow", r -> r.at(0, 0, 0))
                .shot("cow").size("full").seconds(20).at(5).say("Moo.").title("The Cow", "").at(390).command("setblock ~ ~3 ~ minecraft:diamond_block").build());
        STEPS.add(() -> {
            say(run(server, "cine reload") >= 3, "reload");
            run(server, "tp @a 8.5 -60 86.5 180 0");
            run(server, "summon minecraft:iron_golem ~ ~ ~ {NoAI:1b,Rotation:[0f,0f]}");
            return true;
        });
        STEPS.add(() -> waited > 20);
        play(mc, server, "boss_intro", " on @e[type=iron_golem,limit=1]");
        STEPS.add(() -> run(server, "kill @e[type=iron_golem]") >= 0);
        play(mc, server, "conversation", "");
        play(mc, server, "place", "");
        play(mc, server, "angles", "");
        posed(mc, server);
        STEPS.add(() -> run(server, "gamemode creative @a") >= 0);
        String golem = "summon minecraft:iron_golem ~ ~ ~-3 {Tags:[a]}", zombie = "summon minecraft:zombie ~ ~ ~3 {Tags:[b],Health:60f,Attributes:[{Name:'generic.max_health',Base:60}],ArmorItems:[{},{},{},{id:'minecraft:iron_helmet',Count:1b}]}";
        live(mc, server, "live_fight", golem + ";" + zombie, " on @e[tag=a,limit=1] with @e[tag=b,limit=1]", t -> {
            if (t == 60) say(run(server, "cine signal phase @e[tag=a,limit=1]") == 1, "a live scene is told of a phase");
            if (t == 5) say(run(server, "cine record bench 8 @e[tag=a,limit=1] @e[tag=b,limit=1]") == 1, "a fight is recorded");
            if (t == 200) run(server, "kill @e[tag=a]");
        }, 4);
        live(mc, server, "finishing_blow", golem + ";" + zombie.replace("60", "20"), " with @e[tag=a,limit=1] @e[tag=b,limit=1]", t -> { }, 2);
        live(mc, server, "meeting", "summon minecraft:villager ~-1.3 ~ ~ {Tags:[a],NoAI:1b,Rotation:[-90f,0f]};summon minecraft:villager ~1.3 ~ ~ {Tags:[b],NoAI:1b,Rotation:[90f,0f]}", " with @e[tag=a,limit=1] @e[tag=b,limit=1]", t -> { }, 2);
        live(mc, server, "party", "summon minecraft:villager ~-1.7 ~ ~ {Tags:[a]};summon minecraft:villager ~ ~ ~ {Tags:[b]};summon minecraft:villager ~1.7 ~ ~ {Tags:[c]}", " with @e[tag=a,limit=1] @e[tag=!a,type=villager]", t -> { }, 3);
        // the real player, playing: the keys move them, into the picture
        STEPS.add(() -> {
            run(server, "kill @e[type=!player]");
            run(server, "summon minecraft:iron_golem ~ ~ ~ {Tags:[a],NoAI:1b}");
            run(server, "tp @a 8.5 -60 84.5 180 0");
            return true;
        });
        STEPS.add(() -> waited > 20);
        STEPS.add(() -> run(server, "cine play cinematicengine:example/live_fight on @e[tag=a,limit=1] with @a[limit=1]") >= 0);
        Vec3[] stood = {null};
        STEPS.add(() -> {
            SceneCtx c = ClientScenes.ctx();
            if (c == null || c.t() < 10) return false;
            mc.setScreen(null);
            if (stood[0] == null) {
                say(com.groid.cine.client.Playing.on(), "the player plays under it");
                stood[0] = server.getPlayerList().getPlayers().get(0).position();
                mc.options.keyUp.setDown(true);
            }
            if (c.t() < 40) return false;
            mc.options.keyUp.setDown(false);
            double went = server.getPlayerList().getPlayers().get(0).position().distanceTo(stood[0]);
            say(went > 2, String.format(java.util.Locale.ROOT, "the server sees them walk: %.1f blocks", went));
            run(server, "tp @a 8.5 -60 75 0 0");
            return true;
        });
        // back to back with it, and the camera anywhere: a click is a blow at it
        STEPS.add(() -> {
            mc.setScreen(null);
            if (waited == 25) net.minecraft.client.KeyMapping.click(mc.options.keyAttack.getKey());
            if (waited < 40) return false;
            say(server.submit(() -> server.overworld().getEntities(net.minecraft.world.entity.EntityType.IRON_GOLEM, g -> g.getHealth() < g.getMaxHealth()).size()).join() == 1,
                    "the player's blow finds the boss before them");
            run(server, "cine stop");
            return true;
        });
        STEPS.add(FilmBench::ended);
        BlockPos gold = BlockPos.containing(8.5, -57, 72.5);
        STEPS.add(() -> run(server, "cine play bench:cues") >= 0);
        STEPS.add(() -> {
            if (!ended()) return false;
            say(serverEvent == 1 && clientEvent == 1, "an event is given once on each side (" + serverEvent + ", " + clientEvent + ")");
            say(server.overworld().getBlockState(gold).is(Blocks.GOLD_BLOCK), "a command is run at the anchor");
            run(server, "cine play cinematicengine:example/conversation from 200");
            return true;
        });
        STEPS.add(() -> {
            SceneCtx c = ClientScenes.ctx();
            if (c == null || waited < 10) return false;
            say(c.t() >= 200 && c.t() < 260, "joined from tick 200: at " + c.t());
            run(server, "cine stop");
            return true;
        });
        STEPS.add(FilmBench::ended);
        STEPS.add(() -> run(server, "cine play bench:skipped") >= 0);
        STEPS.add(() -> {
            if (ClientScenes.ctx() == null || ClientScenes.ctx().t() < 30) return false;
            say(CineHud.hasTitle(), "a title is up");
            server.execute(() -> SceneManager.active().forEach(s -> server.getPlayerList().getPlayers().forEach(p -> SceneManager.vote(p, s.id, true))));
            return true;
        });
        STEPS.add(() -> {
            if (!ended()) return false;
            say(!CineHud.hasTitle(), "a skip takes the title down");
            say(server.overworld().getBlockState(gold).is(Blocks.DIAMOND_BLOCK), "a skip still runs the commands left");
            return true;
        });
    }
}
