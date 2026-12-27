package com.groid.cine.film;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.groid.cine.perform.Ease;
import com.groid.cine.scene.SceneSpec;
import com.groid.cine.sim.Take;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A cutscene as data: its cast, its shots one after another, and what happens in them. Read from a file ({@code data/<namespace>/cine/<name>.json}) or
 * written in Java ({@link #of}); both are the same thing, checked by the same reader and filmed by the same camera. A shot says what it is of and how
 * big, not where the camera stands; {@link Staging} works that out from where the cast are. The fields: docs/SCENE_FILES.md.
 */
public final class Film {
    /** Who somebody in the cast is. */
    enum Kind { SUBJECT, VIEWER, NEAREST, ACTOR }

    /** One of the cast: a real body of the world, or an actor that only this scene has. */
    static final class Role {
        String name = "";
        Kind kind = Kind.ACTOR;
        /** The mob's id (ACTOR, NEAREST), or the player's name in a registered cast (ACTOR). */
        @Nullable String entity, player, nbt, holding;
        List<String> wearing = List.of();
        Place at = Place.at(0, 0, 0);
        /** Which way it faces at first: a place, or degrees from the scene's front. */
        @Nullable Place facing;
        double face;
        @Nullable JsonElement label;
        int color = 0xFFB040;
        /** 0: its own. */
        double height, eyes, width, head;
        double scale = 1;
        int light;
        /** Drawn as light in this colour (0: as itself). */
        int ghost;
        boolean ground = true, thing, hidden;
    }

    /** How a shot frames its subject, or what it changes to: null is unsaid. */
    static final class Framing {
        /** Blocks of the world in the frame's height, or the size's name. */
        @Nullable Double height;
        @Nullable Take.Size size;
        @Nullable Double angle, tilt, x, y, lens, roll;
        @Nullable Place eye, look;
    }

    /** A key of a path. */
    record Key(int at, Place eye, Place look, double lens, double roll, Ease ease) {}

    /** A shot. */
    static final class Cut {
        String name = "";
        int from, to;
        @Nullable String on, with, over, pov;
        Framing first = new Framing();
        @Nullable Framing last;
        @Nullable String move;
        double amount = 1;
        Ease ease = Ease.INOUT;
        /** Side of the over-the-shoulder camera: + the right shoulder; 0 the side the scene's front is on. */
        int shoulder;
        double drift = 1, handheld;
        int blend;
        boolean free;
        List<Key> path = List.of();
        boolean even;
        Set<String> tags = Set.of();

        /** It has a place of its own for the camera, instead of being composed. */
        boolean placed() { return !path.isEmpty() || first.eye != null || pov != null; }

        int ticks() { return to - from; }

        /** Its subject is a thing, framed by its middle: it has no eyes to look into. */
        boolean thingOn(Film f) { return on != null && f.cast.get(on).thing; }
    }

    enum Act { SAY, SOUND, LOOP, FADE, FLASH, TINT, VIGNETTE, FOG, SHAKE, PUNCH, TITLE, CARD, CAPTION, PARTICLES, WALK, TURN, LOOK, SWING, HURT, FALL, HIDE, SHOW, COMMAND, EVENT }

    /** Something that happens. Which of the fields mean anything is up to the act. */
    static final class Cue {
        Act act = Act.EVENT;
        String path = "";
        int at, ticks;
        /** Whose it is (the speaker, the walker), or "". */
        String who = "";
        /** A sound, a particle, a command, an event, a voice line ({@code bank.line}). */
        String id = "";
        @Nullable JsonElement text, small;
        @Nullable Place where;
        int color, color2;
        double amount = 1, pitch = 1, near = -1, spread, speed;
        int count, every, in, out;
        boolean flag, given;

        int end() { return at + ticks; }
    }

    public final String id;
    final JsonObject json;
    final List<Node.Problem> problems;
    final Map<String, Role> cast;
    final List<Cut> cuts;
    /** In the order they happen. */
    final List<Cue> cues;
    int length;
    SceneSpec.Audience audience = SceneSpec.Audience.NEARBY;
    double range;
    @Nullable Boolean ferry;
    boolean hideMobs, showViewer, quiet, music, skippable = true;
    /** Solid parts of the set, for the checker: {@code {front, right, up, front2, right2, up2}}. */
    final List<double[]> set = new ArrayList<>();

    Film(String id, JsonObject json, List<Node.Problem> problems, Map<String, Role> cast, List<Cut> cuts, List<Cue> cues) {
        this.id = id;
        this.json = json;
        this.problems = problems;
        this.cast = cast;
        this.cuts = cuts;
        this.cues = cues;
    }

    /** A new film in Java; see {@link FilmBuilder}. */
    public static FilmBuilder of(String id) { return new FilmBuilder(id); }

    /** Reads a film; whatever is wrong with it is in {@link #problems}, never thrown. */
    public static Film read(String id, JsonObject json) { return new FilmReader(id, json).read(); }

    /** Reads a file's text (comments are allowed); one that is not JSON is a film with that one problem. */
    public static Film read(String id, String text) {
        try {
            JsonElement e = com.google.gson.JsonParser.parseString(text);
            if (e instanceof JsonObject o) return read(id, o);
            return broken(id, "the file is not an object { }");
        } catch (com.google.gson.JsonParseException e) {
            Throwable why = e.getCause() == null ? e : e.getCause();
            return broken(id, "not JSON: " + String.valueOf(why.getMessage()).replace("\n", " "));
        }
    }

    private static Film broken(String id, String what) {
        List<Node.Problem> p = new ArrayList<>(List.of(new Node.Problem(true, "", what)));
        return new Film(id, new JsonObject(), p, Map.of(), List.of(), List.of());
    }

    /** How long it runs, in ticks. */
    public int length() { return length; }

    /** The tick the shot of this name begins at: what a mod draws or does in it hangs on the film's own clock. */
    public int shot(String name) {
        for (Cut c : cuts) if (c.name.equals(name)) return c.from;
        throw new IllegalArgumentException("film '" + id + "' has no shot \"" + name + "\"");
    }

    /** The tick the recorded line {@code "bank.line"} begins at. */
    public int line(String voice) {
        for (Cue c : cues) if (c.act == Act.SAY && c.id.equals(voice)) return c.at;
        throw new IllegalArgumentException("film '" + id + "' has no line \"" + voice + "\"");
    }

    /** It can be shown: nothing in it is wrong enough to stop it. */
    public boolean ok() { return problems.stream().noneMatch(Node.Problem::error); }

    /** What is wrong with it, a line each, the errors first; empty when nothing is. */
    public List<String> problems() {
        List<String> l = new ArrayList<>();
        for (Node.Problem p : problems) if (p.error()) l.add(p.toString());
        for (Node.Problem p : problems) if (!p.error()) l.add(p.toString());
        return l;
    }

    /** The film as its file. */
    public JsonObject json() { return json; }

    Cut cut(float t) {
        for (Cut c : cuts) if (t < c.to) return c;
        return cuts.get(cuts.size() - 1);
    }

    // ------------------------------------------------------------------ what is on the screen, as sums of the time alone: a viewer who joins late sees the same

    private float held(Act act, float t, float start) {
        float v = start;
        for (Cue c : cues) {
            if (c.act != act) continue;
            if (t < c.at) break;
            float k = c.ticks <= 0 ? 1 : Math.min(1, (t - c.at) / c.ticks);
            v += ((float) c.amount - v) * k;
        }
        return v;
    }

    /** How black the screen is. A film whose first fade is up from black starts in it. */
    float black(float t) {
        float start = 0;
        for (Cue c : cues) {
            if (c.act != Act.FADE) continue;
            if (c.amount == 0) start = 1;
            break;
        }
        return held(Act.FADE, t, start);
    }

    float vignette(float t) { return held(Act.VIGNETTE, t, 0); }

    float tint(float t) { return held(Act.TINT, t, 0); }

    /** The colour of the last wash that was on. */
    int tintColor(float t) {
        int rgb = 0;
        for (Cue c : cues) if (c.act == Act.TINT && c.at <= t && c.amount > 0) rgb = c.color;
        return rgb;
    }

    /** The fog now: how much of it there is, and the cue it is as (null: none yet). */
    @Nullable
    Cue fog(float t) {
        Cue now = null;
        for (Cue c : cues) if (c.act == Act.FOG && c.at <= t && (c.amount > 0 || now == null)) now = c;
        return now;
    }

    float fogginess(float t) { return held(Act.FOG, t, 0); }
}
