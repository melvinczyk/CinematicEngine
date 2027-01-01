package com.groid.cine.client;

import com.groid.cine.CinematicEngine;
import com.groid.cine.film.Film;
import com.groid.cine.net.CineNet;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * A film made into a video file out of the game itself ({@code /cine video}): the scene is run on this client alone, and the game's clock is moved by one picture's
 * worth each frame, however long the frame took to draw. Nothing is dropped, and a heavy shader pack only makes it take longer. ffmpeg writes it. It is silent:
 * what is heard in it is written beside it, and {@code cine.py sound} lays that under it from the sound files.
 */
public final class Video {
    /** Scenes the server runs are numbered from 1. */
    private static final int ID = -7;
    /** Pictures drawn before the first that is kept: shaders are built and textures read in them. */
    private static final int WARM = 40;

    @Nullable private static Film film;
    private static int fps, drawn, width, height;
    private static double ticks;
    private static Path to;
    private static Process ffmpeg;
    private static BlockingQueue<byte[]> queue;
    private static Thread writer;
    private static volatile String failed;
    private static boolean paused;
    private static final byte[] END = {};

    private Video() {}

    public static boolean on() { return film != null; }

    /** The time the game goes by while it is filmed: so many pictures in. */
    static long nanos() { return (long) (ticks * 5e7); }

    /** The game's own timer is asked how far to go on ({@link com.groid.cine.mixin.TimerMixin}): one picture. */
    public static float step() {
        ticks += 20.0 / fps;
        return 20F / fps;
    }

    public static void start(CineNet.Video m) {
        Minecraft mc = Minecraft.getInstance();
        if (on()) return;
        Film f = Film.read(m.key(), m.json());
        if (!f.ok() || f.live() || mc.level == null) {
            tell("\"" + m.key() + "\" cannot be filmed: " + (f.live() ? "a live scene is of what happens, not of a script" : String.join("; ", f.problems())), true);
            return;
        }
        String with = ffmpeg();
        if (with == null) {
            tell("ffmpeg is needed to write a video, and is not on this computer (macOS: brew install ffmpeg).", true);
            return;
        }
        width = mc.getMainRenderTarget().width & ~1;
        height = mc.getMainRenderTarget().height & ~1;
        fps = m.fps();
        try {
            to = mc.gameDirectory.toPath().toAbsolutePath().normalize().resolve("cine_videos").resolve(m.key().replace(':', '_').replace('/', '_') + ".mp4");
            Files.createDirectories(to.getParent());
            ffmpeg = new ProcessBuilder(with, "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", width + "x" + height, "-r", "" + fps, "-i", "-", "-vf", "vflip", "-pix_fmt", "yuv420p", "-c:v", "libx264",
                    "-preset", "veryfast", "-crf", "15", to.toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            tell("The video could not be begun: " + e.getMessage(), true);
            return;
        }
        film = f;
        drawn = 0;
        ticks = 0;
        failed = null;
        queue = new ArrayBlockingQueue<>(8);
        writer = new Thread(Video::write, "cine video");
        writer.setDaemon(true);
        writer.start();
        paused = mc.options.pauseOnLostFocus;
        mc.options.pauseOnLostFocus = false;
        mc.setScreen(null);
        GameClock.reset();
        ClientScenes.film(m.key(), m.json());
        ClientScenes.start(new CineNet.Start(ID, m.key(), m.subject(), m.anchor(), m.yaw(), 0, f.length(), 0, 0, true));
        ClientScenes.cast(ID, m.parts());
    }

    /** A picture has been drawn, all of it. */
    static void frame() {
        if (film == null) return;
        Minecraft mc = Minecraft.getInstance();
        SceneCtx c = ClientScenes.ctx();
        if (mc.level == null || c == null || c.id != ID) {
            finish("The scene was broken off.");
            return;
        }
        if (++drawn <= WARM) {
            if (drawn == WARM) {
                // the clock begins on a whole tick, with this picture the last before the first
                ticks = Math.ceil(ticks);
                ClientScenes.clock(ID, 0, false, false);
                // (what the first tick gives is given again, now that time passes)
                c.lastTick = Integer.MIN_VALUE;
            }
            return;
        }
        if (failed != null || mc.getMainRenderTarget().width / 2 * 2 != width || mc.getMainRenderTarget().height / 2 * 2 != height) {
            finish(failed != null ? failed : "The window changed its size.");
            return;
        }
        if (drawn - WARM > film.length() * (long) fps / 20) {
            finish(null);
            return;
        }
        // (straight from the picture, whole rows from the bottom up: ffmpeg turns it over)
        ByteBuffer px = MemoryUtil.memAlloc(width * height * 4);
        mc.getMainRenderTarget().bindWrite(false);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, px);
        byte[] out = new byte[width * height * 4];
        px.get(out);
        MemoryUtil.memFree(px);
        put(out);
    }

    private static void put(byte[] what) {
        try {
            while (failed == null && !queue.offer(what, 200, java.util.concurrent.TimeUnit.MILLISECONDS)) { /* ffmpeg is behind: it is waited for */ }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void write() {
        try (OutputStream pipe = ffmpeg.getOutputStream()) {
            for (byte[] b = queue.take(); b != END; b = queue.take()) pipe.write(b);
        } catch (IOException | InterruptedException e) {
            failed = "ffmpeg stopped: " + e.getMessage();
        }
    }

    private static void finish(@Nullable String wrong) {
        Film f = film;
        film = null;
        GameClock.reset();
        Minecraft mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = paused;
        ClientScenes.stop(ID, true);
        Path at = to;
        put(END);
        Process p = ffmpeg;
        Thread w = writer;
        Thread last = new Thread(() -> {
            String bad = wrong;
            try {
                w.join(60_000);
                if (!p.waitFor(120, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0) bad = bad == null ? "ffmpeg could not write it." : bad;
                Files.writeString(Path.of(at + ".sounds.json"), f.heard().toString(), StandardCharsets.UTF_8);
            } catch (IOException | InterruptedException e) {
                bad = e.getMessage();
            }
            String why = bad;
            CinematicEngine.LOG.info("[cine] video {}: {}", at, why == null ? "written" : why);
            mc.execute(() -> {
                if (why != null) tell("No video: " + why, true);
                else tell("Filmed. Its sounds: cine.py sound \"" + at + "\"", false);
            });
        }, "cine video end");
        last.setDaemon(true);
        last.start();
    }

    @Nullable
    private static String ffmpeg() {
        for (String s : new String[]{"ffmpeg", "/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg"}) try {
            Process p = new ProcessBuilder(s, "-version").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (p.waitFor() == 0) return s;
        } catch (IOException e) {
            // not there: the next
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        return null;
    }

    private static void tell(String s, boolean bad) {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        var line = Component.literal(s).withStyle(bad ? ChatFormatting.RED : ChatFormatting.GREEN);
        if (!bad) line = line.withStyle(x -> x.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, to.getParent().toString())));
        p.displayClientMessage(line, false);
    }
}
