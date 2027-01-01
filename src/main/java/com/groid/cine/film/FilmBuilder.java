package com.groid.cine.film;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.function.Consumer;

/**
 * A scene file written in Java: every call puts down the field of the same name (docs/SCENE_FILES.md), and {@link #build} has the file's own reader read
 * it, so the two make the same film and are told the same mistakes. {@link Shot#put} and {@link #put} write any field there is no call for.
 *
 * <pre>
 * Film WAKES = Films.register(Film.of("mymod:golem_wakes")
 *     .subject("golem", c -> c.name("The Warden of the Gate").height(4))
 *     .shot("golem").size("wide").move("push_in").seconds(4).card("The Old Gate", "Third watch")
 *     .shot("golem").size("close").say("Who wakes me?").shake(0.6, 20)
 *     .shot("golem").size("medium").tilt(18).move("orbit_left").title("The Warden", "Keeper of the Gate")
 *     .build());
 * </pre>
 */
public final class FilmBuilder {
    private final String id;
    private final JsonObject json = new JsonObject(), cast = new JsonObject();
    private final JsonArray shots = new JsonArray();

    FilmBuilder(String id) {
        this.id = id;
        json.add("cast", cast);
        json.add("shots", shots);
    }

    static JsonElement value(Object v) {
        if (v instanceof JsonElement e) return e;
        if (v instanceof Number n) return new JsonPrimitive(n);
        if (v instanceof Boolean b) return new JsonPrimitive(b);
        if (v instanceof double[] a) {
            JsonArray l = new JsonArray();
            for (double d : a) l.add(d);
            return l;
        }
        if (v instanceof String[] a) {
            JsonArray l = new JsonArray();
            for (String s : a) l.add(s);
            return l;
        }
        return new JsonPrimitive(String.valueOf(v));
    }

    /** A field of the scene itself: {@code put("quiet", true)}. Numbers, booleans, words, {@code double[]}, or JSON. */
    public FilmBuilder put(String field, Object v) {
        json.add(field, value(v));
        return this;
    }

    /** Somebody in the cast, however the fields say. */
    public FilmBuilder cast(String name, Consumer<Role> who) {
        Role r = new Role();
        who.accept(r);
        cast.add(name, r.json);
        return this;
    }

    /** The mob the scene is started on. */
    public FilmBuilder subject(String name, Consumer<Role> who) { return cast(name, who.andThen(r -> r.put("is", "subject"))); }

    /** Whoever is watching. */
    public FilmBuilder viewer(String name) { return cast(name, r -> r.put("is", "viewer")); }

    /** A real player, named as it starts ({@link Films#play(String, net.minecraft.world.entity.Entity...)}). */
    public FilmBuilder player(String name) { return cast(name, r -> r.put("is", "player")); }

    /** Anybody real, named as it starts. */
    public FilmBuilder given(String name) { return cast(name, r -> r.put("is", "given")); }

    /**
     * It films what happens, as it happens: {@code live("play", "death:boss")} goes on until the boss dies, the players playing; {@code "watch"} holds
     * them. Its shots are then a pool: {@link Shot#when} says what each is for.
     */
    public FilmBuilder live(String control, String... until) {
        JsonObject o = new JsonObject();
        o.addProperty("control", control);
        JsonArray l = new JsonArray();
        for (String s : until) l.add(s);
        if (until.length > 0) o.add("until", l);
        json.add("live", o);
        return this;
    }

    /** An actor made from a player skin, who can be posed and has a face. */
    public FilmBuilder puppet(String name, String skin, Consumer<Role> who) { return cast(name, who.andThen(r -> r.put("skin", skin))); }

    /** An actor this scene alone has. */
    public FilmBuilder actor(String name, String entity, Consumer<Role> who) { return cast(name, who.andThen(r -> r.put("entity", entity))); }

    /** The next shot, of somebody in the cast. */
    public Shot shot(String on) { return shot().put("on", on); }

    /** The next shot, the camera placed by {@link Shot#eye} or {@code put("path", ...)}. */
    public Shot shot() {
        JsonObject o = new JsonObject();
        shots.add(o);
        return new Shot(o);
    }

    /** The film. What is wrong with it is in {@link Film#problems} (and in the log, once registered). */
    public Film build() { return Film.read(id, JsonParser.parseString(json.toString()).getAsJsonObject()); }

    /** One of the cast. */
    public static final class Role {
        final JsonObject json = new JsonObject();

        public Role put(String field, Object v) {
            json.add(field, value(v));
            return this;
        }

        public Role name(String s) { return put("name", s); }

        public Role at(double front, double right, double up) { return put("at", new double[]{front, right, up}); }

        /** Degrees from the scene's front, or somebody's name. */
        public Role face(Object to) { return put("face", to); }

        public Role height(double blocks) { return put("height", blocks); }

        public Role scale(double times) { return put("scale", times); }
    }

    /** A shot, and what happens in it; {@link #shot} and {@link #build} go on from it. */
    public final class Shot {
        private final JsonObject json;
        private Integer at;

        private Shot(JsonObject json) { this.json = json; }

        public Shot put(String field, Object v) {
            json.add(field, value(v));
            return this;
        }

        /** In a live scene: what it is a shot of when ({@code "hurt:boss"}, {@code "death"}, a signal of your own). */
        public Shot when(String... moments) {
            JsonArray l = new JsonArray();
            for (String s : moments) l.add(s);
            return put("when", l);
        }

        public Shot style(String s) { return put("style", s); }

        public Shot size(Object s) { return put("size", s); }

        public Shot angle(Object a) { return put("angle", a); }

        public Shot tilt(double degrees) { return put("tilt", degrees); }

        public Shot lens(double degrees) { return put("lens", degrees); }

        public Shot with(String other) { return put("with", other); }

        public Shot over(String shoulder) { return put("over", shoulder); }

        public Shot move(String m) { return put("move", m); }

        public Shot move(String m, double amount) { return put("move", m).put("amount", amount); }

        public Shot eye(double front, double right, double up) { return put("eye", new double[]{front, right, up}); }

        public Shot look(Object at) { return put("look", at); }

        public Shot ticks(int t) { return put("for", t); }

        public Shot seconds(double s) { return put("for", s + "s"); }

        public Shot blend(int ticks) { return put("blend", ticks); }

        /** When in the shot the calls after this happen, in ticks from its start (each of them, until told otherwise). */
        public Shot at(int tick) {
            at = tick;
            return this;
        }

        /** Something that happens: {@code cue("flash", "#FFFFFF", "over", 6)}: the field that says what, then any others in pairs. */
        public Shot cue(Object... fields) {
            JsonObject o = new JsonObject();
            if (fields.length % 2 != 0) throw new IllegalArgumentException("fields come in pairs: name, value");
            if (at != null) o.addProperty("at", at);
            for (int i = 0; i < fields.length; i += 2) o.add((String) fields[i], value(fields[i + 1]));
            if (!json.has("do")) json.add("do", new JsonArray());
            json.getAsJsonArray("do").add(o);
            return this;
        }

        /** Said by whoever the shot is on, after the line before it. */
        public Shot say(String words) { return cue("say", words); }

        public Shot say(String who, String words) { return cue("say", words, "by", who); }

        /** A recorded line, {@code bank.line}. */
        public Shot voice(String line) { return cue("voice", line); }

        public Shot sound(String id) { return cue("sound", id); }

        public Shot sound(String id, double volume, double pitch) { return cue("sound", id, "volume", volume, "pitch", pitch); }

        public Shot shake(double strength, int ticks) { return cue("shake", strength, "for", ticks); }

        public Shot title(String name, String under) { return cue("title", name, "under", under); }

        public Shot card(String place, String small) { return cue("card", place, "small", small); }

        public Shot fadeIn(int ticks) { return cue("fade", "clear", "over", ticks); }

        public Shot fadeOut(int ticks) { return cue("fade", "black", "over", ticks); }

        public Shot command(String line) { return cue("command", line); }

        public Shot event(String name) { return cue("event", name); }

        /** An actor with a skin takes a pose, or a few laid on each other. */
        public Shot pose(String who, int over, String... as) { return cue("pose", who, "as", as, "over", over); }

        public Shot face(String who, String as, int over) { return cue("face", who, "as", as, "over", over); }

        public Shot grade(String name) { return cue("grade", name); }

        public Shot air(String what, double amount) { return cue("air", what, "amount", amount); }

        public Shot words(String said, double size, int ticks) { return cue("words", said, "size", size, "for", ticks); }

        public Shot shot(String on) { return FilmBuilder.this.shot(on); }

        public Shot shot() { return FilmBuilder.this.shot(); }

        public Film build() { return FilmBuilder.this.build(); }
    }
}
