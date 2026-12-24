package com.groid.cine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * A scene written as a list of beats instead of a class of {@code if (t < 40) ... else if}: shots laid end to end on the scene's clock, and
 * cues at ticks. It is a {@link CineScript}, so it registers like any other; a script class can also build one and hand its calls to it.
 * Every shot cuts in on its first tick unless {@link #blend} says to ease in; a {@link #path} and a {@link #move} are placed every frame. The overlay
 * ({@code /groid scene debug}) names the shot playing, and the director's view draws where the camera will go.
 *
 * <pre>
 * Storyboard.of()
 *     .shot(0, 40, "wide", (c, k, t) -> Cam.orbit(c.anchor, 22, 6, -30, 10, k, 60))
 *     .shot(40, 90, "push in", (c, k, t) -> Cam.dolly(c.at(14, 3, 2), c.at(6, 1, 2), c.anchor.add(0, 2, 0), Ease.INOUT.shape(k), 50))
 *     .path(90, 150, "whip", CamPath.of().key(0, a, look, 50).key(20, b, look, 40).key(60, c2, look, 30, 0, Ease.OUT))
 *     .line(45, "ignis", "intro_1", NAME, 0xFF6020)
 *     .at(90, (c, t) -> CineFx.flash(0xFFF2D0, 0.8F, 0.08F))
 *     .every(90, 150, 10, (c, t) -> CineSound.flat("minecraft:entity.warden.heartbeat", 1, 0.6F))
 *     .title(120, new CineHud.Title(...));
 * </pre>
 */
public class Storyboard implements CineScript {
    /** The camera through one shot: {@code k} 0..1 through it, {@code time} the scene's time (between ticks included). Use them, not the clock. */
    @FunctionalInterface
    public interface ShotFn {
        @Nullable
        Shot at(SceneCtx c, float k, float time);
    }

    /** Something that happens at a tick. */
    @FunctionalInterface
    public interface Cue {
        void run(SceneCtx c, int t);
    }

    private record Seg(int from, int to, String name, @Nullable ShotFn fn, @Nullable CamPath path, int blend, boolean live) {
        /** Placed every frame, not eased after from tick to tick. */
        boolean framed() { return path != null || live; }
    }

    private record Span(int from, int to, int every, Cue cue, boolean state) {}

    private final List<Seg> shots = new ArrayList<>();
    private final List<Span> cues = new ArrayList<>();
    @Nullable private BiFunction<SceneCtx, Float, Fog> fog;
    @Nullable private Predicate<SceneCtx> hideMobs;
    @Nullable private BiPredicate<SceneCtx, Entity> hides;
    @Nullable private Predicate<SceneCtx> showSelf;
    @Nullable private Hud hud;
    @Nullable private Render render;
    @Nullable private Cue end;
    private boolean hush;
    private final List<String[]> lines = new ArrayList<>();
    @Nullable private java.util.function.Consumer<CinePreload> preload;

    @FunctionalInterface
    public interface Hud {
        void draw(SceneCtx c, GuiGraphics g, int w, int h, float partial);
    }

    @FunctionalInterface
    public interface Render {
        void draw(SceneCtx c, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, float partial);
    }

    protected Storyboard() {}

    public static Storyboard of() {
        return new Storyboard();
    }

    // ------------------------------------------------------------------ the camera

    /** A shot from tick {@code from} until {@code to}, worked out each tick and eased between ticks; it cuts in. */
    public Storyboard shot(int from, int to, String name, ShotFn fn) {
        shots.add(new Seg(from, to, name, fn, null, 0, false));
        return this;
    }

    /** As {@link #shot}, placed exactly every frame ({@code k} and {@code time} run between ticks): for a fast move, or one that must be as smooth as the screen. */
    public Storyboard move(int from, int to, String name, ShotFn fn) {
        shots.add(new Seg(from, to, name, fn, null, 0, true));
        return this;
    }

    /** A keyframed move placed exactly every frame ({@link CamPath}; its key times count from {@code from}). */
    public Storyboard path(int from, int to, String name, CamPath path) {
        shots.add(new Seg(from, to, name, null, path, 0, true));
        return this;
    }

    /** The shot added last eases in from the one before instead of cutting (a {@link #path} or a {@link #move} over a second). */
    public Storyboard blend() {
        return blend(20);
    }

    /** As {@link #blend()}, over {@code ticks} (a {@link #shot} always eases at the camera's own pace). */
    public Storyboard blend(int ticks) {
        if (!shots.isEmpty()) {
            Seg s = shots.remove(shots.size() - 1);
            shots.add(new Seg(s.from, s.to, s.name, s.fn, s.path, Math.max(1, ticks), s.live));
        }
        return this;
    }

    // ------------------------------------------------------------------ cues

    public Storyboard at(int t, Cue cue) {
        cues.add(new Span(t, t, 1, cue, false));
        return this;
    }

    /**
     * A cue that leaves something on (a fade, a tint, a vignette, a held sound): as {@link #at}, and given too to a viewer who joins after it or is moved
     * past it, so they see the scene as it is then.
     */
    public Storyboard state(int t, Cue cue) {
        cues.add(new Span(t, t, 1, cue, true));
        return this;
    }

    /** Every tick from {@code from} until {@code to} (exclusive). */
    public Storyboard during(int from, int to, Cue cue) {
        cues.add(new Span(from, to - 1, 1, cue, false));
        return this;
    }

    /** Every {@code period} ticks from {@code from} until {@code to} (exclusive), the first at {@code from}. */
    public Storyboard every(int from, int to, int period, Cue cue) {
        cues.add(new Span(from, to - 1, Math.max(1, period), cue, false));
        return this;
    }

    /** A voiced, subtitled line ({@link CineSound#line}). */
    public Storyboard line(int t, String bank, String line, Component who, int color) {
        lines.add(new String[]{bank, line});
        return at(t, (c, u) -> CineSound.line(bank, line, c.anchor, who, color));
    }

    /** A voiced line whose subtitle is typed out as it is spoken. */
    public Storyboard lineTyped(int t, String bank, String line, Component who, int color) {
        lines.add(new String[]{bank, line});
        return at(t, (c, u) -> CineSound.lineTyped(bank, line, who, color));
    }

    /** A title card, with the sting under it. */
    public Storyboard title(int t, CineHud.Title title) {
        return at(t, (c, u) -> {
            CineHud.title(title);
            CineSound.sting();
        });
    }

    /** A place card in the corner ({@link CineHud#card}): where we are now. */
    public Storyboard card(int t, Component small, Component big, int ticks) {
        return at(t, (c, u) -> CineHud.card(small, big, ticks));
    }

    /** Words floating in the world at a point of the scene's own axes ({@link CineHud#caption}). */
    public Storyboard caption(int t, double front, double right, double up, Component text, int ticks) {
        return at(t, (c, u) -> CineHud.caption(text, c.at(front, right, up), ticks));
    }

    /** To black ({@code 1}) or back ({@code 0}), {@code speed} a tick. */
    public Storyboard fade(int t, float target, float speed) {
        return state(t, (c, u) -> CineFx.fade(target, speed));
    }

    /** The frame washed in {@code rgb} at {@code strength} from here on (0: off again), eased ({@link CineFx#tint}). */
    public Storyboard tint(int t, int rgb, float strength) {
        return state(t, (c, u) -> CineFx.tint(rgb, strength));
    }

    /** The dark edge of the frame from here on, 0..1, eased. */
    public Storyboard vignette(int t, float strength) {
        return state(t, (c, u) -> CineFx.vignette(strength));
    }

    /**
     * What is wrong with the board for a scene of {@code duration} ticks: stretches nothing films, shots never seen, cues past the end. Logged as the scene
     * starts in a development run; empty when all is well.
     */
    public List<String> problems(int duration) {
        List<String> out = new ArrayList<>();
        if (!shots.isEmpty()) {
            int gap = -1;
            for (int t = 0; t <= duration; t++) {
                boolean filmed = t == duration || seg(t) != null;
                if (!filmed && gap < 0) gap = t;
                if (filmed && gap >= 0) {
                    out.add("nothing films ticks " + gap + "-" + t + ": the camera goes back to the player");
                    gap = -1;
                }
            }
        }
        for (Seg s : shots) {
            boolean seen = false;
            for (int t = s.from; t < s.to && !seen; t++) seen = seg(t) == s;
            if (!seen) out.add("the shot '" + s.name + "' [" + s.from + "-" + s.to + "] is never seen" + (s.to <= s.from ? " (it is empty)" : " (others lie over all of it)"));
            else if (s.from >= duration) out.add("the shot '" + s.name + "' starts at " + s.from + ", after the scene's end at " + duration);
        }
        for (Span s : cues) if (s.from > duration) out.add("a cue at " + s.from + " comes after the scene's end at " + duration);
        return out;
    }

    /** The tick the last shot ends on: the scene's length, for a board that is filmed to its end. */
    public int length() {
        int n = 0;
        for (Seg s : shots) n = Math.max(n, s.to);
        return n;
    }

    // ------------------------------------------------------------------ the rest of a script

    public Storyboard fog(BiFunction<SceneCtx, Float, Fog> fog) {
        this.fog = fog;
        return this;
    }

    public Storyboard hideMobs(Predicate<SceneCtx> when) {
        this.hideMobs = when;
        return this;
    }

    public Storyboard hides(BiPredicate<SceneCtx, Entity> which) {
        this.hides = which;
        return this;
    }

    public Storyboard showSelf(Predicate<SceneCtx> when) {
        this.showSelf = when;
        return this;
    }

    public Storyboard hud(Hud hud) {
        this.hud = hud;
        return this;
    }

    public Storyboard render(Render render) {
        this.render = render;
        return this;
    }

    public Storyboard onEnd(Cue end) {
        this.end = end;
        return this;
    }

    /** The sounds and textures its cues use, made ready as it starts (its {@link #line lines} are already). */
    public Storyboard preload(java.util.function.Consumer<CinePreload> p) {
        this.preload = p;
        return this;
    }

    /** The world's own sounds are silenced through it (only the scene's are heard). */
    public Storyboard hush() {
        this.hush = true;
        return this;
    }

    // ------------------------------------------------------------------ as a CineScript

    @Nullable
    private Seg seg(float time) {
        Seg found = null;
        // the last one starting at or before the time wins, so a shot may be laid over another
        for (Seg s : shots) if (time >= s.from && time < s.to) found = s;
        return found;
    }

    @Nullable
    private Shot sample(SceneCtx c, Seg s, float time) {
        if (s.path != null) return s.path.at(time - s.from);
        float k = (time - s.from) / Math.max(1F, s.to - s.from);
        return s.fn == null ? null : s.fn.at(c, Math.min(1F, Math.max(0F, k)), time);
    }

    /** The shot {@code s} at {@code time}, still easing out of the one before if it was told to. */
    @Nullable
    private Shot blended(SceneCtx c, Seg s, float time) {
        Shot shot = sample(c, s, time);
        if (shot == null || !s.framed() || s.blend <= 0 || time >= s.from + s.blend) return shot;
        Seg before = seg(s.from - 1);
        Shot last = before == null ? null : sample(c, before, time);
        return last == null ? shot : Cam.between(last, shot, (time - s.from) / s.blend).withCut(false);
    }

    @Override
    public @Nullable Shot shot(SceneCtx c) {
        int t = c.t();
        Seg s = seg(t);
        if (s == null) return null;
        Shot shot = blended(c, s, t);
        if (shot == null) return null;
        return t == s.from && s.blend == 0 ? shot.withCut(true) : shot;
    }

    @Override
    public @Nullable Shot frameShot(SceneCtx c, float partial) {
        Seg s = seg(c.t());
        if (s == null || !s.framed()) return null;
        Shot shot = blended(c, s, c.time(partial));
        return shot != null && c.t() == s.from && s.blend == 0 ? shot.withCut(true) : shot;
    }

    @Override
    public @Nullable Shot preview(SceneCtx c, float time) {
        Seg s = seg(time);
        return s == null ? null : blended(c, s, time);
    }

    @Override
    public @Nullable String shotName(SceneCtx c) {
        Seg s = seg(c.t());
        if (s == null) return null;
        return (shots.indexOf(s) + 1) + "/" + shots.size() + " " + s.name + " [" + s.from + "-" + s.to + "]";
    }

    @Override
    public void preload(@Nullable SceneCtx c, CinePreload p) {
        for (String[] l : lines) p.voice(l[0], l[1]);
        if (preload != null) preload.accept(p);
    }

    @Override
    public void tick(SceneCtx c, int t) {
        RuntimeException first = null;
        for (Span s : cues) {
            if (t < s.from || t > s.to || (t - s.from) % s.every != 0) continue;
            // one cue that fails does not take the others of its tick with it
            try {
                s.cue.run(c, t);
            } catch (RuntimeException e) {
                if (first == null) first = e;
                else first.addSuppressed(e);
            }
        }
        if (first != null) throw first;
    }

    @Override
    public void catchUp(SceneCtx c, int from, int to) {
        for (Span s : cues) if (s.state && s.from >= from && s.from <= to) s.cue.run(c, s.from);
    }

    @Override
    public @Nullable Fog fog(SceneCtx c, float partial) {
        return fog == null ? null : fog.apply(c, partial);
    }

    @Override
    public boolean hideMobs(SceneCtx c) {
        return hideMobs != null && hideMobs.test(c);
    }

    @Override
    public boolean hides(SceneCtx c, Entity e) {
        return hides != null ? hides.test(c, e) : hideMobs(c);
    }

    @Override
    public boolean showSelf(SceneCtx c) {
        return showSelf != null && showSelf.test(c);
    }

    @Override
    public boolean hushWorld(SceneCtx c) {
        return hush;
    }

    @Override
    public void hud(SceneCtx c, GuiGraphics g, int w, int h, float partial) {
        if (hud != null) hud.draw(c, g, w, h, partial);
    }

    @Override
    public void render(SceneCtx c, PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, float partial) {
        if (render != null) render.draw(c, pose, buffers, cam, partial);
    }

    @Override
    public void end(SceneCtx c) {
        if (end != null) end.run(c, c.t());
    }
}
