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
    enum Kind { SUBJECT, VIEWER, NEAREST, ACTOR,
        /** A real body whoever starts the scene names for the part: a player ({@code "is": "player"}) or anybody ({@code "is": "given"}). */
        GIVEN }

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
        /** ACTOR: a texture it is drawn from, as a player whose limbs bend; or {@code @} and somebody in the cast, a player whose skin it has. */
        @Nullable String skin;
        boolean slim;
        @Nullable String offHand;
        /** What it holds: how big (1 as players hold it), and turned how in the hand. */
        double heldSize = 1;
        float[] heldTurn = new float[3];
        /** Of a {@link #skin}: where its face is, for one that acts. */
        @Nullable com.groid.cine.perform.Face.Features features;
        /** GIVEN: it has to be a player; and the scene can do without them. */
        boolean person, optional;
    }

    /** How a shot frames its subject, or what it changes to: null is unsaid. */
    static final class Framing implements Cloneable {
        /** Blocks of the world in the frame's height, or the size's name. */
        @Nullable Double height;
        @Nullable Take.Size size;
        @Nullable Double angle, tilt, x, y, lens, roll;
        @Nullable Place eye, look;

        Framing copy() {
            try {
                return (Framing) clone();
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }

    /** Something a live scene waits for: {@code "hurt"} (anybody's) or {@code "hurt:boss"}. */
    record Moment(String what, @Nullable String who) {
        boolean is(String happened, String to) { return what.equals(happened) && (who == null || who.equals(to)); }

        @Override
        public String toString() { return who == null ? what : what + ":" + who; }
    }

    /** What makes a film live: it is of what really happens, its shots a pool the {@link Director} takes from, and it is over when the action is. */
    static final class Live {
        /** Players go on playing under it; else they are held and safe, and the world goes on. */
        boolean play;
        int least, most, calm, linger;
        List<Moment> until = List.of();
        /** Moments a mod or a command tells of. */
        Set<String> signals = Set.of();
        /** What is typed in the chat is said in the scene. */
        boolean chat;
        @Nullable String rehearse;
        List<Cut> pool = List.of();
        /** Given as the action ends. */
        List<Cue> ending = new ArrayList<>();
    }

    /** A key of a path. */
    record Key(int at, Place eye, Place look, double lens, double roll, Ease ease) {}

    /** A shot. */
    static final class Cut implements Cloneable {
        String name = "";
        int from, to;
        @Nullable String on, with, over, pov;
        /** The part of its subject it is of (a hand, the feet); null: them. */
        @Nullable String part;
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
        /** More who are in the frame, besides {@link #with}: a group. */
        List<String> also = List.of();
        /** The angle goes on being measured from the way they face as they turn (a chase), not from the way they faced as the shot began. */
        boolean follow;
        /** Who is sharp, the rest of the depth soft; null: everything is. */
        @Nullable String focus;

        // ---- a live scene's: what it is a shot of when, and how the director may use it
        /** The moments it is for; empty: any time nothing else asks. */
        List<Moment> when = List.of();
        /** It runs at least so long, unless something much bigger happens. */
        int least;
        double weight = 1;
        boolean once;
        /** Ticks of what has just happened that it shows again, and how fast (1: as it was). */
        int replay;
        double speed = 1;
        /** Taken: the stage's tick its replay begins at. */
        double past;
        /** Taken: how long its move was to last (it may be cut short, or held). 0: as long as it is. */
        int span;
        /** Its own cues, from its start. */
        List<Cue> cues = List.of();
        /** Taken: the shot of the pool it is. */
        @Nullable Cut of;

        float through(float t) { return Math.max(0, Math.min(1, (t - from) / Math.max(1F, span > 0 ? span : ticks()))); }

        boolean group() { return !also.isEmpty(); }

        /** A copy whose framing can be changed by itself. */
        Cut copy() {
            try {
                Cut c = (Cut) clone();
                c.first = first.copy();
                c.last = last == null ? null : last.copy();
                return c;
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }

        /** It has a place of its own for the camera, instead of being composed. */
        boolean placed() { return !path.isEmpty() || first.eye != null || pov != null; }

        int ticks() { return to - from; }

        /** Its subject is a thing, framed by its middle: it has no eyes to look into. */
        boolean thingOn(Film f) { return on != null && f.cast.get(on).thing; }
    }

    enum Act { SAY, SOUND, LOOP, FADE, FLASH, TINT, VIGNETTE, FOG, SHAKE, PUNCH, TITLE, CARD, CAPTION, PARTICLES, WALK, TURN, LOOK, SWING, HURT, FALL, HIDE, SHOW, COMMAND, EVENT, RACK,
        POSE, FACE, GRADE, AIR, WORDS, IMAGE }

    /** Something that happens. Which of the fields mean anything is up to the act. */
    static final class Cue implements Cloneable {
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
        /** POSE: the joints it speaks of; null for one: let go. And where a hand is to be. */
        Map<com.groid.cine.perform.Posture.Joint, float[]> joints = Map.of();
        @Nullable Place rightHand, leftHand;
        Ease ease = Ease.INOUT;
        /** FACE ({@link com.groid.cine.perform.Face.Part}; NaN: unsaid), GRADE ({@link Look.Grade}). */
        float[] numbers = {};
        /** SAY, SOUND: what it is heard through (a radio, a wall), or null. */
        @Nullable String through;
        /** In a live scene: the shot taken that it came with. */
        @Nullable Cut owner;

        Cue copy(int at, Cut owner) {
            try {
                Cue c = (Cue) clone();
                c.at = at;
                c.owner = owner;
                return c;
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }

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
    /** How the picture is shown: {@link Look}. */
    final Look look = new Look();
    /** Solid parts of the set, for the checker: {@code {front, right, up, front2, right2, up2}}. */
    final List<double[]> set = new ArrayList<>();
    /** Null: a film with a script. A live one's {@link #cuts} are written as it happens: none until it runs. */
    @Nullable Live live;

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

    /** It films what really happens, as it happens. */
    public boolean live() { return live != null; }

    /** Live, and the players go on playing under it. */
    public boolean plays() { return live != null && live.play; }

    /** The parts whoever starts it must name somebody for ({@code optional} ones too, if asked), in the file's order. */
    public List<String> parts(boolean optional) {
        return cast.values().stream().filter(r -> r.kind == Kind.GIVEN && (optional || !r.optional)).map(r -> r.name).toList();
    }

    /** The part is a player's alone. */
    public boolean playerOnly(String part) { return cast.containsKey(part) && cast.get(part).person; }

    /** What is heard in it, and when: for laying under a picture of it ({@code cine.py}). */
    public com.google.gson.JsonArray heard() {
        com.google.gson.JsonArray heard = new com.google.gson.JsonArray();
        for (Cue q : cues) {
            if (q.id.isEmpty() || q.act != Act.SAY && q.act != Act.SOUND && q.act != Act.LOOP) continue;
            JsonObject o = new JsonObject();
            o.addProperty("voice", q.act == Act.SAY);
            o.addProperty("id", q.id);
            o.addProperty("at", q.at);
            o.addProperty("ticks", q.act == Act.LOOP ? q.ticks : 0);
            o.addProperty("volume", q.act == Act.SAY ? 1 : Math.min(1, q.amount));
            o.addProperty("pitch", q.act == Act.SAY ? 1 : q.pitch);
            if (q.through != null) o.addProperty("through", q.through);
            heard.add(o);
        }
        return heard;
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

    /** The grade now ({@link Look.Grade}). */
    float[] grade(float t) {
        float[] g = Look.PLAIN.clone();
        for (Cue c : cues) {
            if (c.act != Act.GRADE) continue;
            if (t < c.at) break;
            float k = c.ticks <= 0 ? 1 : Math.min(1, (t - c.at) / c.ticks);
            for (int i = 0; i < g.length; i++) g[i] += (c.numbers[i] - g[i]) * k;
        }
        return g;
    }

    /** What falls through the air now: its cue, or null. */
    @Nullable
    Cue air(float t) {
        Cue now = null;
        for (Cue c : cues) if (c.act == Act.AIR && c.at <= t && (c.amount > 0 || now == null)) now = c;
        return now;
    }

    float airiness(float t) { return held(Act.AIR, t, 0); }
}
