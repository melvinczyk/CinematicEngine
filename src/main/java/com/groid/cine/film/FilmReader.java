package com.groid.cine.film;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.groid.cine.perform.Ease;
import com.groid.cine.scene.SceneSpec;
import com.groid.cine.scene.VoiceBank;
import com.groid.cine.sim.Take;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads a scene file into a {@link Film}, laying its shots and lines end to end, and says everything that is wrong with it. */
final class FilmReader {
    static final Map<String, Double> ANGLES = new LinkedHashMap<>();
    static final List<String> MOVES = List.of("still", "push_in", "pull_out", "orbit_left", "orbit_right", "rise", "sink", "truck_left", "truck_right", "zoom_in", "zoom_out", "dolly_zoom",
            "crane_up", "crane_down", "spiral_in", "spiral_out", "reveal_left", "reveal_right", "whip_left", "whip_right");
    /** Shots with a name of their own: what each says for the fields a shot leaves unsaid. */
    static final Map<String, JsonObject> STYLES = new LinkedHashMap<>();
    /** The moments a live scene sees by itself, and how much each matters. */
    static final Map<String, Integer> MOMENTS = new LinkedHashMap<>();
    static final List<String> REHEARSALS = List.of("fight", "duel", "talk", "arrive", "chase");
    static final Map<String, Take.Size> SIZES = new LinkedHashMap<>();
    static final Map<String, Double> SIDES = Map.of("left", -0.33, "right", 0.33, "center", 0.0, "centre", 0.0);
    private static final List<String> EASES = new ArrayList<>();
    /** The field that says what a cue is, and what it does. */
    static final Map<String, Film.Act> ACTS = new LinkedHashMap<>();

    static {
        String[] names = {"front", "front_right", "right", "back_right", "back", "back_left", "left", "front_left"};
        double[] degrees = {0, 35, 90, 145, 180, -145, -90, -35};
        for (int i = 0; i < names.length; i++) ANGLES.put(names[i], degrees[i]);
        SIZES.put("establishing", Take.Size.ESTABLISHING);
        SIZES.put("wide", Take.Size.WIDE);
        SIZES.put("full", Take.Size.FULL);
        SIZES.put("medium", Take.Size.MEDIUM);
        SIZES.put("close", Take.Size.CLOSE);
        SIZES.put("extreme", Take.Size.EXTREME);
        SIZES.put("insert", Take.Size.INSERT);
        for (Ease e : Ease.values()) if (e != Ease.HOLD && e != Ease.SPLINE) EASES.add(e.name().toLowerCase(Locale.ROOT));
        for (Film.Act a : Film.Act.values()) ACTS.put(a.name().toLowerCase(Locale.ROOT), a);
        ACTS.put("voice", Film.Act.SAY);
        style("chase", "{'size':'full','angle':168,'tilt':-10,'lens':62,'follow':true,'handheld':0.06,'place':'center'}");
        style("lead", "{'size':'medium','angle':18,'tilt':3,'lens':50,'follow':true,'handheld':0.05}");
        style("profile", "{'size':'full','angle':90,'lens':34}");
        style("hero", "{'size':'full','angle':28,'tilt':24,'lens':40,'move':'push_in','amount':0.5}");
        style("loom", "{'size':'close','angle':16,'tilt':30,'lens':68}");
        style("small", "{'size':'full','angle':30,'tilt':-38,'lens':42}");
        style("overhead", "{'size':'wide','angle':0,'tilt':-78,'lens':48,'place':'center','move':'spiral_out','amount':0.35}");
        style("dutch", "{'size':'medium','angle':34,'tilt':12,'roll':11,'tags':['dutch']}");
        style("portrait", "{'size':'close','angle':24,'lens':22,'move':'push_in','amount':0.35}");
        style("reveal", "{'size':'medium','angle':24,'move':'reveal_left'}");
        style("epic", "{'size':'establishing','angle':150,'tilt':-14,'lens':58,'move':'crane_up','amount':0.6}");
        style("showdown", "{'size':'full','lens':26,'tilt':5,'move':'push_in','amount':0.4}");
        Object[] m = {"start", 7, "end", 9, "death", 10, "low", 6, "speaks", 5, "hurt", 4, "leap", 3, "near", 3, "strike", 2, "apart", 2, "calm", 1};
        for (int i = 0; i < m.length; i += 2) MOMENTS.put((String) m[i], (Integer) m[i + 1]);
    }

    private static void style(String name, String fields) {
        STYLES.put(name, com.google.gson.JsonParser.parseString(fields.replace('\'', '"')).getAsJsonObject());
    }

    /** How much a moment matters: one a mod tells of, nearly as much as a death. */
    static int rank(String moment) { return MOMENTS.getOrDefault(moment, 8); }

    /** Ticks between one line and the next, before the first, and after the last. */
    private static final int BREATH = 8, LEAD = 6, TAIL = 14;

    private final String id;
    private final List<Node.Problem> problems = new ArrayList<>();
    private final Node root;
    private final Map<String, Film.Role> cast = new LinkedHashMap<>();
    private final List<Film.Cut> cuts = new ArrayList<>();
    private final List<Film.Cue> cues = new ArrayList<>();
    @Nullable private Film.Live live;

    FilmReader(String id, JsonObject json) {
        this.id = id;
        this.root = new Node(json, "", problems);
    }

    Film read() {
        Film f = new Film(id, root.o, problems, cast, cuts, cues);
        root.str("about", null);
        cast();
        live();
        f.live = live;
        List<Node> shots = root.list("shots");
        if (!root.has("shots")) root.error("shots", "a scene needs a list of shots");
        else if (shots.isEmpty()) root.error("shots", "there are none");
        int t = 0;
        for (int i = 0; i < shots.size(); i++) t = shot(shots.get(i), i, live != null ? 0 : t);
        if (live != null) {
            live.pool = new ArrayList<>(cuts);
            cuts.clear();
            t = live.most;
            if (!live.pool.isEmpty() && live.pool.stream().allMatch(c -> !c.when.isEmpty() || c.once || c.replay > 0))
                root.error("shots", "every shot waits for something: a live scene needs one or two with no \"when\" (nor \"once\"), for the time between");
        }
        f.length = t;
        for (Node n : root.list("cues")) {
            Film.Cue c = cue(n, "");
            if (c == null) continue;
            if (live != null && c.at < 0) {
                live.ending.add(c);
                continue;
            }
            if (c.at < 0) c.at += t;
            if (c.at < 0 || c.at > t) n.error("at", "is outside the scene, which runs " + t + " ticks");
            cues.add(c);
        }
        // (a stable sort: those of one tick keep the file's order)
        cues.sort(Comparator.comparingInt(c -> c.at));

        String who = root.word("audience", "nearby", List.of("nearby", "level", "server", "listed"));
        f.audience = SceneSpec.Audience.valueOf(who.toUpperCase(Locale.ROOT));
        f.range = root.num("range", 0, 0, 512);
        if (root.has("ferry")) f.ferry = root.flag("ferry", false);
        boolean actors = cast.values().stream().anyMatch(r -> r.kind == Film.Kind.ACTOR);
        f.hideMobs = root.flag("hide_mobs", actors);
        boolean seen = live != null && live.play;
        if (live != null) for (Film.Role r : cast.values()) seen |= r.kind == Film.Kind.VIEWER;
        for (Film.Cut c : cuts) for (String s : new String[]{c.on, c.with, c.over}) seen |= s != null && cast.containsKey(s) && cast.get(s).kind == Film.Kind.VIEWER;
        f.showViewer = root.flag("show_viewer", seen);
        f.quiet = root.flag("quiet", false);
        f.music = root.flag("music", false);
        f.skippable = root.flag("skippable", live == null || !live.play);
        look(f.look);
        for (Node n : root.list("set")) {
            JsonElement b = n.get("box");
            double[] v = new double[6];
            boolean good = b instanceof JsonArray a && a.size() == 6;
            for (int i = 0; good && i < 6; i++) {
                good = ((JsonArray) b).get(i) instanceof JsonPrimitive p && p.isNumber();
                if (good) v[i] = ((JsonArray) b).get(i).getAsDouble();
            }
            if (good) f.set.add(v);
            else n.error("box", "wants [front, right, up, front, right, up]: two opposite corners");
            n.done();
        }
        root.done();
        return f;
    }

    // ------------------------------------------------------------------ the cast

    private void cast() {
        Node all = root.child("cast");
        if (all == null) return;
        // the names first: they may be placed and turned by one another
        for (String name : all.o.keySet()) {
            Film.Role r = new Film.Role();
            r.name = name;
            cast.put(name, r);
        }
        for (Film.Role r : cast.values()) {
            Node n = all.child(r.name);
            if (n != null) role(n, r);
        }
    }

    private void role(Node n, Film.Role r) {
        String is = n.word("is", null, List.of("subject", "viewer", "player", "given"));
        String near = n.str("nearest", null);
        r.entity = n.str("entity", near);
        r.player = n.str("player", null);
        r.skin = n.str("skin", null);
        int ways = (r.skin != null ? 1 : 0) + (is != null ? 1 : 0) + (near != null ? 1 : 0) + (near == null && r.entity != null ? 1 : 0) + (r.player != null ? 1 : 0);
        if (ways != 1) n.error("", "who is \"" + r.name + "\"? Give one of: \"is\": \"subject\" (the mob the scene is started on), \"is\": \"viewer\" (whoever watches), \"is\": \"player\" (a real player, named as it starts), \"is\": \"given\" (anybody real, named as it starts), "
                + "\"entity\": \"minecraft:iron_golem\" (an actor made for the scene), \"skin\": \"minecraft:entity/player/wide/alex\" (an actor made from a player skin, who can be posed), \"player\": name (an actor from a registered cast), \"nearest\": mob id (a real one near the anchor)");
        r.kind = is != null ? is.equals("subject") ? Film.Kind.SUBJECT : is.equals("viewer") ? Film.Kind.VIEWER : Film.Kind.GIVEN : near != null ? Film.Kind.NEAREST : Film.Kind.ACTOR;
        if (r.entity != null && !r.entity.matches("([a-z0-9_.-]+:)?[a-z0-9_./-]+")) n.error(near != null ? "nearest" : "entity", "\"" + r.entity + "\" is not an id like \"minecraft:iron_golem\"");
        if (r.kind == Film.Kind.GIVEN) {
            r.person = is.equals("player");
            r.optional = n.flag("optional", false);
        }
        boolean viewer = r.kind == Film.Kind.VIEWER;
        // a real body is where it is: these say where the checker should take it to be
        r.at = viewer ? Place.at(5, 0, 0) : Place.at(0, 0, 0);
        Place at = Place.read(n, "at", cast.keySet());
        if (at != null) r.at = at;
        if (at != null && r.name.equals(at.who())) n.error("at", "is placed by itself");
        r.face = viewer ? 180 : 0;
        JsonElement f = n.get("face");
        if (f instanceof JsonPrimitive p && p.isNumber()) r.face = p.getAsDouble();
        else if (f != null) r.facing = Place.read(n, "face", f, cast.keySet());
        r.label = n.get("name");
        r.color = n.color("color", r.color);
        r.height = n.num("height", 0, 0.05, 200);
        r.eyes = n.num("eyes", 0, 0.01, 200);
        r.width = n.num("width", 0, 0.05, 200);
        r.head = n.num("head", 0, 0.01, 200);
        r.thing = n.flag("thing", false);
        if (r.kind == Film.Kind.ACTOR) {
            r.scale = n.num("scale", 1, 0.05, 32);
            r.light = (int) n.num("light", 0, 0, 15);
            r.nbt = n.str("nbt", null);
            if (r.skin != null) skin(n, r);
            else for (String k : new String[]{"slim", "off_hand", "features", "held_size", "held_turn"}) if (n.has(k)) n.error(k, "is for an actor with a \"skin\"");
            r.holding = n.str("holding", null);
            r.ground = n.flag("ground", r.at.up() == 0);
            r.hidden = n.flag("hidden", false);
            String g = n.str("ghost", null);
            if (g != null) r.ghost = g.length() == 7 ? n.color("ghost", g, 0) | 0xB0000000 : n.color("ghost", g, 0);
            JsonElement w = n.get("wearing");
            if (w instanceof JsonArray a) {
                r.wearing = new ArrayList<>();
                for (JsonElement e : a) r.wearing.add(e.getAsString());
            } else if (w != null) n.error("wearing", "wants a list of item ids");
        }
        n.done();
    }

    /** One who is drawn from a player skin. */
    private void skin(Node n, Film.Role r) {
        if (r.skin.startsWith("@") ? !cast.containsKey(r.skin.substring(1)) : !r.skin.matches("([a-z0-9_.-]+:)?[a-z0-9_./-]+"))
            n.error("skin", "\"" + r.skin + "\" is neither a texture (\"mymod:textures/actors/mira.png\", \"minecraft:entity/player/wide/alex\") nor \"@\" and a player in the cast (\"@hero\": their own skin)");
        r.slim = n.flag("slim", r.skin.contains("/slim/"));
        r.offHand = n.str("off_hand", null);
        r.heldSize = n.num("held_size", 1, 0.05, 8);
        if (n.has("held_turn")) r.heldTurn = numbers(n, "held_turn", n.get("held_turn"), 3, 3, new float[3]);
        for (String k : new String[]{"nbt", "wearing"}) if (n.has(k)) n.error(k, "is not for an actor with a \"skin\": what they wear is painted on it");
        Node f = n.child("features");
        if (f == null) return;
        float[][] eyes = {{1, 4}, {5, 4}};
        if (f.get("eyes") instanceof JsonArray a && a.size() == 2) {
            for (int i = 0; i < 2; i++) eyes[i] = numbers(f, "eyes", a.get(i), 2, 2, eyes[i]);
        } else if (f.has("eyes")) f.error("eyes", "wants the top left pixel of each on the 8 by 8 face: [[1, 4], [5, 4]]");
        float[] size = f.has("eye_size") ? numbers(f, "eye_size", f.get("eye_size"), 2, 2, new float[]{2, 1}) : new float[]{2, 1};
        float[] mouth = null;
        if (f.has("mouth")) mouth = numbers(f, "mouth", f.get("mouth"), 3, 3, new float[]{3, 6, 2});
        boolean bald = f.get("brow") instanceof JsonPrimitive p && p.isString() && p.getAsString().equals("none");
        r.features = new com.groid.cine.perform.Face.Features(eyes, size[0], size[1], f.color("white", 0xE9E9F0) | 0xFF000000, f.color("iris", 0x4A6FA5) | 0xFF000000,
                bald ? 0 : f.color("brow", 0x3B2A20) | 0xFF000000, f.has("lid") ? f.color("lid", 0) | 0xFF000000 : 0, mouth);
        f.done();
    }

    /** So many numbers: a list of them, or a number by itself for the first. What is left out is 0. */
    private static float[] numbers(Node n, String key, @Nullable JsonElement e, int least, int most, float[] otherwise) {
        if (e instanceof JsonPrimitive p && p.isNumber() && least <= 1) {
            float[] v = new float[most];
            v[0] = p.getAsFloat();
            return v;
        }
        if (e instanceof JsonArray a && a.size() >= least && a.size() <= most) {
            float[] v = new float[most];
            boolean good = true;
            for (int i = 0; i < a.size(); i++) {
                good &= a.get(i) instanceof JsonPrimitive p && p.isNumber();
                if (good) v[i] = a.get(i).getAsFloat();
            }
            if (good) return v;
        }
        n.error(key, "wants " + (most == 1 ? "a number" : least == most ? "a list of " + most + " numbers" : "up to " + most + " numbers") + ", not " + e);
        return otherwise;
    }

    /** The picture's own fields, of the scene as a whole. */
    private void look(Look l) {
        l.ratio = root.num("ratio", 0, 1, 4);
        l.film = root.word("subtitles", "named", List.of("named", "film")).equals("film");
        l.font = root.str("font", null);
        JsonElement h = root.get("hour");
        if (h instanceof JsonPrimitive p && p.isNumber()) l.hour = (int) root.num("hour", 0, 0, 24000);
        else if (h != null) {
            String w = root.word("hour", null, Look.HOURS.keySet());
            if (w != null) l.hour = Look.HOURS.get(w);
        }
        l.weather = root.word("weather", null, List.of("clear", "rain", "thunder"));
        l.stepped = (int) root.num("stepped", 0, 0, 20);
    }

    @Nullable
    private String member(Node n, String key) {
        String s = n.str(key, null);
        if (s == null || cast.containsKey(s)) return s;
        n.error(key, "nobody in the cast is called \"" + s + "\"" + Node.hint(s, cast.keySet()) + ". The cast: " + (cast.isEmpty() ? "nobody yet" : String.join(", ", cast.keySet())));
        return null;
    }

    // ------------------------------------------------------------------ the shots

    /** The shot with what its style says for the fields it leaves unsaid. */
    private Node styled(Node n) {
        String s = n.word("style", null, STYLES.keySet());
        if (s == null) return n;
        JsonObject o = new JsonObject();
        for (var e : n.o.entrySet()) o.add(e.getKey(), e.getValue());
        for (var e : STYLES.get(s).entrySet()) {
            boolean moved = (e.getKey().equals("move") || e.getKey().equals("amount")) && (o.has("to") || e.getKey().equals("amount") && n.o.has("move"));
            // two or more across: the side is worked out from where they stand
            boolean sided = e.getKey().equals("angle") && (o.has("with") || o.has("over"));
            if (!o.has(e.getKey()) && !moved && !sided) o.add(e.getKey(), e.getValue());
        }
        for (String k : new String[]{"eye", "path", "pov"}) if (n.o.has(k)) n.error("style", "is for a composed shot: this one's camera is placed by its \"" + k + "\"");
        Node m = new Node(o, n.path, problems);
        m.get("style");
        return m;
    }

    /** One other, a list of them, or {@code "all"} the rest of the cast. */
    private void with(Node n, Film.Cut c) {
        JsonElement w = n.get("with");
        if (w == null) return;
        List<String> who = new ArrayList<>();
        if (w instanceof JsonPrimitive p && p.isString() && p.getAsString().equals("all") && !cast.containsKey("all")) {
            for (String s : cast.keySet()) if (!s.equals(c.on)) who.add(s);
            if (who.isEmpty()) n.error("with", "there is nobody else in the cast");
        } else if (w instanceof JsonArray a) {
            for (JsonElement e : a) {
                String s = e instanceof JsonPrimitive p && p.isString() ? p.getAsString() : e.toString();
                if (cast.containsKey(s)) who.add(s);
                else n.error("with", "nobody in the cast is called \"" + s + "\"" + Node.hint(s, cast.keySet()));
            }
        } else {
            String s = member(n, "with");
            if (s != null) who.add(s);
        }
        who.remove(c.on);
        if (who.isEmpty()) return;
        c.with = who.get(0);
        // a part that may be empty makes it a group: whoever is there is framed
        if (who.size() > 1 || cast.get(c.with).optional) c.also = who.size() > 1 ? who.subList(1, who.size()) : List.of(c.with);
    }

    // ------------------------------------------------------------------ a live scene

    private void live() {
        Node n = root.child("live");
        if (n == null) return;
        live = new Film.Live();
        live.play = "play".equals(n.word("control", "watch", List.of("watch", "play")));
        live.signals = new LinkedHashSet<>();
        if (n.get("signals") instanceof JsonArray a) for (JsonElement e : a) live.signals.add(e.getAsString());
        else if (n.has("signals")) n.error("signals", "wants a list of names: [\"phase\"]");
        live.until = when(n, "until");
        live.calm = n.time("calm", 60, 5);
        live.least = n.time("at_least", 60, 1);
        live.most = n.time("at_most", 400, 20);
        live.linger = n.time("linger", 30, 0);
        live.chat = n.flag("chat", false);
        live.rehearse = n.word("rehearse", null, REHEARSALS);
        if (live.least + live.linger > live.most) n.error("at_most", "is shorter than \"at_least\" and \"linger\" together (" + (live.least + live.linger) + " ticks)");
        for (Film.Role r : cast.values()) if (r.kind == Film.Kind.ACTOR)
            problems.add(new Node.Problem(true, "cast." + r.name, "a live scene is of real bodies: \"is\": \"subject\", \"viewer\", \"player\" or \"given\", or \"nearest\" (an actor does only what a script says)"));
        if (cast.isEmpty()) root.error("cast", "a live scene needs somebody to film");
        n.done();
    }

    private List<Film.Moment> when(Node n, String key) {
        JsonElement w = n.get(key);
        if (w == null) return List.of();
        JsonArray a = new JsonArray();
        if (w instanceof JsonArray l) a = l;
        else a.add(w);
        List<Film.Moment> out = new ArrayList<>();
        for (JsonElement e : a) {
            if (!(e instanceof JsonPrimitive p) || !p.isString()) {
                n.error(key, "wants a moment (\"hurt\", \"death:boss\") or a list of them, not " + e);
                continue;
            }
            String s = p.getAsString(), what = s.contains(":") ? s.substring(0, s.indexOf(':')) : s, who = s.contains(":") ? s.substring(s.indexOf(':') + 1) : null;
            if (!MOMENTS.containsKey(what) && !live.signals.contains(what))
                n.error(key, "\"" + what + "\" is no moment the engine sees" + Node.hint(what, MOMENTS.keySet()) + ": " + String.join(", ", MOMENTS.keySet()) + ". One that a mod or a command tells of goes in \"live\": {\"signals\": [\"" + what + "\"]}");
            if (who != null && !cast.containsKey(who)) n.error(key, "nobody in the cast is called \"" + who + "\"" + Node.hint(who, cast.keySet()));
            out.add(new Film.Moment(what, who));
        }
        return out;
    }

    /** What the director needs to know of a shot. */
    private void moments(Node n, Film.Cut c, List<Film.Cue> mine, @Nullable Take.Size size, int talk, int ticks) {
        c.when = when(n, "when");
        c.cues = mine;
        c.weight = n.num("weight", 1, 0, 10);
        c.once = n.flag("once", false);
        c.replay = n.time("replay", 0, 2);
        c.speed = n.num("speed", c.replay > 0 ? 0.4 : 1, 0.05, 1);
        if (c.replay == 0 && n.has("speed")) n.error("speed", "what is happening now cannot be slowed: give the shot a \"replay\", which shows it again");
        if (c.replay > 100) n.error("replay", "no more than five seconds are kept");
        if (c.replay > 0 && c.when.isEmpty()) n.error("replay", "of what? Give it a \"when\"");
        if (c.replay > 0 && c.blend > 0) n.error("blend", "a replay is cut to: it is another time");
        if (c.replay > 0 && live.play) n.error("replay", "the players are playing (\"control\": \"play\"): they must see what is happening now");
        int least = (int) Math.round((size == null ? 1.5 : size.shortest) * 25);
        c.least = Math.min(ticks, n.time("least", Math.max(least, talk), 1));
    }

    /** Reads a shot that starts at {@code from}; gives the tick it ends on. */
    private int shot(Node given0, int index, int from) {
        Node n = styled(given0);
        Film.Cut c = new Film.Cut();
        c.from = from;
        c.on = member(n, "on");
        with(n, c);
        c.over = member(n, "over");
        c.pov = member(n, "pov");
        c.part = n.word("part", null, com.groid.cine.perform.Rig.PARTS);
        c.name = n.str("name", null);
        if (c.name == null) c.name = (index + 1) + (c.on == null ? "" : " " + c.on);
        for (Film.Cut o : cuts) if (o.name.equals(c.name)) c.name += " (" + (index + 1) + ")";
        framing(n, c.first);
        c.move = n.word("move", null, MOVES);
        c.amount = n.num("amount", 1, 0.05, 5);
        Node to = n.child("to");
        if (to != null) {
            c.last = new Film.Framing();
            framing(to, c.last);
            to.done();
            if (c.move != null) n.error("move", "a shot has a \"move\" or a \"to\", not both");
        }
        String e = n.word("ease", "inout", EASES);
        c.ease = Ease.valueOf(e.toUpperCase(Locale.ROOT));
        String side = n.word("shoulder", null, List.of("left", "right"));
        c.shoulder = side == null ? 0 : side.equals("right") ? 1 : -1;
        c.drift = n.num("float", 1, 0, 10);
        c.handheld = n.num("handheld", 0, 0, 2);
        c.blend = n.time("blend", 0, 1);
        if (index == 0 && c.blend > 0) n.error("blend", "the first shot has none before it to ease out of");
        c.free = n.flag("free", false);
        c.follow = n.flag("follow", false);
        c.focus = member(n, "focus");
        path(n, c);
        JsonElement tags = n.get("tags");
        if (tags instanceof JsonArray a) {
            c.tags = new LinkedHashSet<>();
            for (JsonElement t : a) c.tags.add(t.getAsString());
        } else if (tags != null) n.error("tags", "wants a list of words");

        int ways = (c.path.isEmpty() ? 0 : 1) + (c.first.eye != null ? 1 : 0) + (c.pov != null ? 1 : 0) + (c.over != null ? 1 : 0);
        if (ways > 1) n.error("", "the camera is placed more than one way: use one of \"over\", \"pov\", \"eye\", \"path\"");
        if (ways == 0 && c.on == null && !n.has("on")) n.error("", "what is it a shot of? Give \"on\": one of the cast (and a \"size\"), or place the camera with \"eye\" and \"look\", or with a \"path\"");
        if (c.over != null && c.on == null && !n.has("on")) n.error("over", "over " + c.over + "'s shoulder at whom? Give \"on\"");
        if (c.over != null && c.over.equals(c.on)) n.error("over", c.over + " cannot look over their own shoulder at themselves");
        if (c.pov != null && c.on == null && c.first.look == null) n.error("pov", "what does " + c.pov + " see? Give \"on\" or \"look\"");
        if (c.first.eye != null && c.first.look == null && c.on == null) n.error("eye", "looking at what? Give \"look\" (a place) or \"on\" (one of the cast)");
        if (c.first.eye == null && c.pov == null && c.first.look != null) n.error("look", "is for a camera placed by \"eye\" or \"pov\"; a composed shot looks at what it is \"on\"");
        if (c.with != null && (c.on == null || ways > 0)) n.error("with", "is for a composed shot \"on\" somebody: the two of them in one frame");
        if (c.part != null && (c.on == null && !n.has("on") || ways > 0 || c.with != null)) n.error("part", "is for a composed shot \"on\" somebody alone: their hand, their feet");
        if (c.placed() && c.move != null && !c.move.equals("still")) n.error("move", "is for a composed shot; give a placed camera a \"to\" with another \"eye\"");

        if (live == null) for (String s : new String[]{c.on, c.with, c.over, c.pov}) if (s != null && cast.get(s).optional)
            n.error("", "\"" + s + "\" is \"optional\" and may not be there: only a live scene can leave a shot out");

        // what happens in it, one line after another
        List<Film.Cue> mine = new ArrayList<>();
        JsonElement say = n.get("say");
        if (say != null) {
            JsonArray lines = new JsonArray();
            if (say instanceof JsonArray a) lines = a;
            else lines.add(say);
            for (int i = 0; i < lines.size(); i++) {
                JsonObject o;
                if (lines.get(i) instanceof JsonObject l && (l.has("say") || l.has("voice"))) o = l;
                else {
                    o = new JsonObject();
                    o.add("say", lines.get(i));
                }
                Film.Cue q = cue(new Node(o, n.at("say") + (say instanceof JsonArray ? "[" + i + "]" : ""), problems), c.on == null ? "" : c.on);
                if (q != null) mine.add(q);
            }
        }
        for (Node d : n.list("do")) {
            Film.Cue q = cue(d, c.on == null ? "" : c.on);
            if (q != null) mine.add(q);
        }
        int cursor = LEAD, talk = 0;
        for (Film.Cue q : mine) {
            if (q.act != Film.Act.SAY) continue;
            if (!q.given) q.at = cursor;
            if (q.at < 0) continue;
            cursor = q.end() + BREATH;
            talk = Math.max(talk, q.end());
        }
        Take.Size size = c.first.size;
        int least = (int) Math.round((size == null ? 2 : size.shortest) * 20);
        Integer given = n.time("for");
        int ticks;
        if (given != null) {
            ticks = Math.max(1, given);
            if (given < 1) n.error("for", "a shot lasts a tick at least");
            if (talk > ticks) n.warn("for", "the shot is over " + (talk - ticks) + " ticks before what is said in it: leave out \"for\" and it lasts as long as its lines");
        } else {
            ticks = talk > 0 ? Math.max(least, talk + TAIL) : Math.max(least, 60);
            for (Film.Cue q : mine) if (q.act == Film.Act.WALK && q.ticks > 0) ticks = Math.max(ticks, q.end() + TAIL);
        }
        for (Film.Cue q : mine) {
            if (q.at < 0) q.at += ticks;
            if (q.at < 0 || q.at > ticks) problems.add(new Node.Problem(true, q.path + ".at", "is outside its shot, which runs " + ticks + " ticks"));
            q.at += from;
            if (live == null) cues.add(q);
            else if (q.act == Film.Act.COMMAND || q.act == Film.Act.EVENT) problems.add(new Node.Problem(true, q.path, "a live scene's shots are each viewer's own: a \"command\" or an \"event\" goes in the scene's \"cues\""));
        }
        if (live != null) moments(n, c, mine, size, talk, ticks);
        else for (String k : new String[]{"when", "least", "weight", "once", "replay", "speed"}) if (n.has(k)) n.error(k, "is for a live scene: give the file a \"live\": { }");
        if (c.blend >= ticks) n.error("blend", "is as long as the shot itself (" + ticks + " ticks)");
        c.to = from + ticks;
        if (live != null && c.replay > 0) c.to = (int) Math.ceil(c.replay / c.speed);
        n.done();
        cuts.add(c);
        return c.to;
    }

    private void framing(Node n, Film.Framing f) {
        JsonElement s = n.get("size");
        if (s instanceof JsonPrimitive p && p.isNumber()) f.height = n.num("size", 0, 0.05, 1000);
        else {
            String w = n.word("size", null, SIZES.keySet());
            f.size = w == null ? null : SIZES.get(w);
        }
        JsonElement a = n.get("angle");
        if (a instanceof JsonPrimitive p && p.isNumber()) f.angle = p.getAsDouble();
        else {
            String w = n.word("angle", null, ANGLES.keySet());
            if (w != null) f.angle = ANGLES.get(w);
        }
        if (n.has("tilt")) f.tilt = n.num("tilt", 0, -85, 85);
        if (n.has("lens")) f.lens = n.num("lens", 45, 5, 110);
        if (n.has("roll")) f.roll = n.num("roll", 0, -180, 180);
        JsonElement at = n.get("place");
        if (at instanceof JsonArray v && v.size() == 2 && v.get(0) instanceof JsonPrimitive x && x.isNumber() && v.get(1) instanceof JsonPrimitive y && y.isNumber()) {
            f.x = x.getAsDouble();
            f.y = y.getAsDouble();
            if (Math.abs(f.x) > 1 || Math.abs(f.y) > 1) n.error("place", "is off the screen: both run from -1 to 1");
        } else if (at instanceof JsonPrimitive p && p.isString()) {
            String w = n.word("place", null, SIDES.keySet());
            if (w != null) f.x = SIDES.get(w);
        } else if (at != null) n.error("place", "wants \"left\", \"center\", \"right\", or [x, y] from -1 to 1 (right and up)");
        f.eye = Place.read(n, "eye", cast.keySet());
        f.look = Place.read(n, "look", cast.keySet());
    }

    private void path(Node n, Film.Cut c) {
        List<Node> keys = n.list("path");
        c.even = n.flag("even", false);
        if (keys.isEmpty()) return;
        c.path = new ArrayList<>();
        int last = -1;
        double lens = 50, roll = 0;
        for (Node k : keys) {
            int at = k.time("at", c.path.isEmpty() ? 0 : last + 1, 0);
            if (!k.has("at") && !c.path.isEmpty()) k.error("at", "each key after the first needs a time, from the shot's start");
            if (at <= last) k.error("at", "comes no later than the key before it");
            last = at;
            Place eye = Place.read(k, "eye", cast.keySet()), look = Place.read(k, "look", cast.keySet());
            lens = k.num("lens", lens, 5, 110);
            roll = k.num("roll", roll, -720, 720);
            String e = k.word("ease", null, EASES);
            if (eye == null && !k.has("eye")) k.error("eye", "each key says where the camera is");
            if (look == null && !k.has("look") && c.on == null) k.error("look", "each key says what it looks at (or give the shot \"on\")");
            if (eye != null) c.path.add(new Film.Key(at, eye, look == null ? new Place(c.on, null, 0, 0, 0, null) : look, lens, roll, e == null ? Ease.SPLINE : Ease.valueOf(e.toUpperCase(Locale.ROOT))));
            k.done();
        }
    }

    // ------------------------------------------------------------------ what happens

    @Nullable
    private Film.Cue cue(Node n, String speaker) {
        Set<String> does = new LinkedHashSet<>();
        for (String k : n.o.keySet()) if (ACTS.containsKey(k)) does.add(k);
        // a recorded line may give its words too
        if (does.contains("voice")) does.remove("say");
        if (does.size() != 1) {
            Set<String> near = new HashSet<>();
            for (String k : n.o.keySet()) if (!k.equals("at") && !Node.hint(k, ACTS.keySet()).isEmpty()) near.add("\"" + k + "\"" + Node.hint(k, ACTS.keySet()));
            n.error("", (does.isEmpty() ? "does nothing" : "does several things at once (" + String.join(", ", does) + "): give each its own { }")
                    + (does.isEmpty() ? (near.isEmpty() ? "" : ": " + String.join(", ", near)) + ". It needs one of: " + String.join(", ", ACTS.keySet()) : ""));
            return null;
        }
        String what = does.iterator().next();
        Film.Cue c = new Film.Cue();
        c.act = ACTS.get(what);
        c.path = n.path;
        c.given = n.has("at");
        if (n.get("at") instanceof JsonPrimitive p && p.isString() && p.getAsString().equals("end")) c.at = -1;
        else {
            Integer at = n.time("at");
            c.at = at == null ? 0 : at;
        }
        switch (c.act) {
            case SAY -> say(n, c, speaker);
            case SOUND, LOOP -> {
                c.id = id(n, what);
                c.amount = n.num("volume", 1, 0, 16);
                c.pitch = n.num("pitch", 1, 0.5, 2);
                c.where = Place.read(n, "where", cast.keySet());
                if (c.act == Film.Act.SOUND) c.through = n.word("through", null, Look.THROUGH);
                if (c.act == Film.Act.LOOP) {
                    c.ticks = n.time("for", 0, 1);
                    if (!n.has("for")) n.error("for", "how long is it held?");
                    c.in = n.time("in", 10, 0);
                    c.out = n.time("out", 20, 0);
                }
            }
            case FADE -> {
                JsonElement v = n.get("fade");
                if (v instanceof JsonPrimitive p && p.isNumber()) c.amount = n.num("fade", 1, 0, 1);
                else c.amount = "clear".equals(n.word("fade", "black", List.of("black", "clear"))) ? 0 : 1;
                c.ticks = n.time("over", 20, 0);
            }
            case FLASH -> {
                c.color = n.color("flash", 0xFFF2D0);
                c.amount = n.num("strength", 0.8, 0, 1);
                c.ticks = n.time("over", 12, 1);
            }
            case TINT, FOG -> {
                String s = n.str(what, "none");
                c.amount = s.equals("none") ? 0 : n.num("strength", c.act == Film.Act.TINT ? 0.2 : 1, 0, 1);
                if (!s.equals("none")) c.color = n.color(what, s, 0);
                c.ticks = n.time("over", 20, 0);
                if (c.act == Film.Act.FOG) {
                    c.spread = n.num("far", 24, 1, 1024);
                    c.near = n.num("near", -1, 0, 1024);
                }
            }
            case VIGNETTE -> {
                c.amount = n.num("vignette", 0.4, 0, 1);
                c.ticks = n.time("over", 20, 0);
            }
            case SHAKE -> {
                c.amount = n.num("shake", 0.5, 0, 3);
                c.ticks = n.time("for", 20, 1);
            }
            case PUNCH -> c.amount = n.num("punch", 6, 0, 40);
            case TITLE -> {
                c.text = text(n, "title");
                c.small = text(n, "under");
                c.ticks = n.time("for", 90, 20);
                c.color = 0xFFE3A8;
                c.color2 = 0xC8501E;
                if (n.get("colors") instanceof JsonArray a && a.size() == 2) {
                    c.color = n.color("colors", a.get(0).getAsString(), c.color);
                    c.color2 = n.color("colors", a.get(1).getAsString(), c.color2);
                } else if (n.has("colors")) n.error("colors", "wants two: [\"#FFE3A8\", \"#C8501E\"], across the letters");
                c.flag = n.flag("sting", true);
            }
            case CARD -> {
                c.text = text(n, "card");
                c.small = text(n, "small");
                c.ticks = n.time("for", 80, 20);
            }
            case CAPTION -> {
                c.text = text(n, "caption");
                c.where = Place.read(n, "where", cast.keySet());
                if (!n.has("where")) n.error("where", "where in the world do the words float?");
                c.ticks = n.time("for", ticksToRead(plain(c.text)), 10);
            }
            case PARTICLES -> {
                c.id = n.str("particles", "minecraft:poof");
                c.where = Place.read(n, "where", cast.keySet());
                c.count = (int) n.num("count", 8, 1, 500);
                c.spread = n.num("spread", 0.3, 0, 64);
                c.speed = n.num("speed", 0.02, 0, 10);
                c.ticks = n.time("for", 1, 1);
                c.every = n.time("every", 1, 1);
            }
            case WALK -> {
                c.who = actor(n, what);
                c.where = Place.read(n, "to", cast.keySet());
                if (!n.has("to")) n.error("to", "where do they walk to?");
                c.ticks = n.time("for", 0, 1);
            }
            case TURN -> {
                c.who = actor(n, what);
                JsonElement v = n.get("to");
                if (v instanceof JsonPrimitive p && p.isNumber()) c.amount = p.getAsDouble();
                else c.where = Place.read(n, "to", cast.keySet());
                if (v == null) n.error("to", "to whom, or to where? (or degrees from the scene's front)");
                c.ticks = n.time("for", 10, 1);
            }
            case LOOK -> {
                c.who = actor(n, what);
                c.where = Place.read(n, "to", cast.keySet());
            }
            case SWING, HURT, HIDE, SHOW -> c.who = actor(n, what);
            case FALL -> {
                c.who = actor(n, what);
                c.amount = n.num("degrees", 90, -90, 90);
                c.ticks = n.time("over", 14, 1);
            }
            case COMMAND, EVENT -> c.id = n.str(what, "");
            case POSE -> pose(n, c);
            case FACE -> {
                c.who = actor(n, what);
                if (!c.who.isEmpty() && cast.get(c.who).features == null) n.error(what, "\"" + c.who + "\" has no face to move: give them a \"skin\" and \"features\" (where its eyes are)");
                c.numbers = new float[com.groid.cine.perform.Face.count()];
                java.util.Arrays.fill(c.numbers, Float.NaN);
                String as = n.word("as", null, com.groid.cine.perform.Face.NAMED.keySet());
                if (as != null) c.numbers = com.groid.cine.perform.Face.NAMED.get(as).clone();
                boolean said = as != null;
                for (var part : com.groid.cine.perform.Face.Part.values()) {
                    String k = part.name().toLowerCase(Locale.ROOT);
                    if (!n.has(k)) continue;
                    c.numbers[part.ordinal()] = (float) n.num(k, 0, part.ordinal() >= 2 && part != com.groid.cine.perform.Face.Part.MOUTH && part != com.groid.cine.perform.Face.Part.TEARS ? -1 : 0, 1);
                    said = true;
                }
                if (!said && !n.has("as")) n.error("as", "what does it show? One of " + String.join(", ", com.groid.cine.perform.Face.names()) + ", or its parts");
                c.ticks = n.time("over", 5, 0);
                c.ease = ease(n);
            }
            case GRADE -> {
                String g = n.word("grade", "none", grades());
                float[] v = Look.GRADES.getOrDefault(g, Look.PLAIN).clone();
                double k = n.num("strength", 1, 0, 1);
                for (Look.Grade part : Look.Grade.values()) {
                    int i = part.ordinal();
                    v[i] = (float) (Look.PLAIN[i] + (v[i] - Look.PLAIN[i]) * k);
                    String f = part.name().toLowerCase(Locale.ROOT);
                    if (n.has(f)) v[i] = (float) n.num(f, v[i], part == Look.Grade.WARMTH ? -1 : 0, i < 3 ? 3 : 1);
                }
                c.numbers = v;
                c.ticks = n.time("over", 0, 0);
            }
            case AIR -> {
                c.id = n.word("air", "none", Look.AIRS);
                c.amount = "none".equals(c.id) ? 0 : n.num("amount", 1, 0, 4);
                c.numbers = n.has("wind") ? numbers(n, "wind", n.get("wind"), 2, 2, new float[2]) : new float[]{Float.NaN, 0};
                c.ticks = n.time("over", 20, 0);
            }
            case WORDS, IMAGE -> {
                if (c.act == Film.Act.WORDS) c.text = text(n, what);
                else c.id = id(n, what);
                c.amount = n.num("size", c.act == Film.Act.WORDS ? 1 : 0.16, 0.01, 8);
                c.near = n.num("height", 0, -1, 1);
                c.color = n.color("color", 0xFFFFFF);
                c.in = n.time("in", c.act == Film.Act.WORDS ? 10 : 0, 0);
                c.out = n.time("out", 14, 0);
                c.ticks = n.time("for", c.act == Film.Act.WORDS ? ticksToRead(plain(c.text)) + 10 : 60, 1);
            }
            case RACK -> {
                String to = member(n, what);
                c.who = to == null ? "" : to;
                c.ticks = n.time("over", 10, 1);
            }
        }
        n.done();
        return c;
    }

    private static Set<String> grades() {
        Set<String> g = new LinkedHashSet<>(Look.GRADES.keySet());
        g.add("none");
        return g;
    }

    private static Ease ease(Node n) { return Ease.valueOf(n.word("ease", "inout", EASES).toUpperCase(Locale.ROOT)); }

    /** Joints by the names of poses, by themselves, and hands by where they are to be. */
    private void pose(Node n, Film.Cue c) {
        c.who = actor(n, "pose");
        Map<com.groid.cine.perform.Posture.Joint, float[]> to = new LinkedHashMap<>();
        JsonArray names = new JsonArray();
        if (n.get("as") instanceof JsonArray a) names = a;
        else if (n.has("as")) names.add(n.get("as"));
        for (JsonElement e : names) {
            String w = Node.norm(e instanceof JsonPrimitive p && p.isString() ? p.getAsString() : e.toString());
            if (w.equals(com.groid.cine.perform.Posture.FREE)) for (var j : com.groid.cine.perform.Posture.Joint.values()) to.put(j, null);
            else if (com.groid.cine.perform.Posture.NAMED.containsKey(w)) to.putAll(com.groid.cine.perform.Posture.NAMED.get(w));
            else n.error("as", "\"" + w + "\" is no pose" + Node.hint(w, com.groid.cine.perform.Posture.names()) + ": " + String.join(", ", com.groid.cine.perform.Posture.names()));
        }
        boolean bends = false;
        for (var j : com.groid.cine.perform.Posture.Joint.values()) {
            JsonElement e = n.get(j.field());
            if (e == null) continue;
            to.put(j, e instanceof JsonPrimitive p && p.isString() && p.getAsString().equals("free") ? null : numbers(n, j.field(), e, 1, j.n, new float[j.n]));
            bends |= j.field().endsWith("elbow") || j.field().endsWith("knee");
        }
        c.joints = to;
        c.rightHand = Place.read(n, "right_hand", cast.keySet());
        c.leftHand = Place.read(n, "left_hand", cast.keySet());
        if (to.isEmpty() && c.rightHand == null && c.leftHand == null && !n.has("as") && !n.has("right_hand") && !n.has("left_hand"))
            n.error("as", "how do they hold themselves? One of " + String.join(", ", com.groid.cine.perform.Posture.names()) + ", or joints (\"right_arm\": [80, 10, 0])");
        Film.Role r = cast.get(c.who);
        if (r != null && r.skin == null) {
            if (c.rightHand != null || c.leftHand != null) n.error("pose", "a hand can only be led to a place on an actor with a \"skin\": turn the arm itself (\"right_arm\")");
            if (bends) n.warn("pose", "the game's own models have no elbows or knees: only an actor with a \"skin\" bends them");
        }
        c.ticks = n.time("over", 8, 0);
        c.ease = ease(n);
    }

    private String id(Node n, String key) {
        String s = n.str(key, "");
        if (!s.matches("([a-z0-9_.-]+:)?[a-z0-9_./-]+")) n.error(key, "\"" + s + "\" is not an id like \"minecraft:entity.warden.heartbeat\"");
        return s;
    }

    private String actor(Node n, String key) {
        String s = member(n, key);
        if (s == null) return "";
        if (cast.get(s).kind != Film.Kind.ACTOR) n.error(key, "\"" + s + "\" is a real body of the world: only the scene's own actors (\"entity\", \"player\", \"skin\") can be told what to do. Move a real one with a \"command\" or its mod");
        return s;
    }

    private void say(Node n, Film.Cue c, String speaker) {
        String by = member(n, "by");
        c.who = by != null ? by : n.has("by") ? "" : speaker;
        c.text = text(n, "say");
        c.id = n.str("voice", "");
        c.flag = n.flag("offscreen", false);
        c.through = n.word("through", null, Look.THROUGH);
        int read = c.text == null ? 60 : ticksToRead(plain(c.text));
        if (!c.id.isEmpty()) {
            int dot = c.id.lastIndexOf('.');
            if (dot <= 0) n.error("voice", "wants bank.line, as \"ignis.intro_1\"");
            else {
                int ticks = VoiceBank.ticks(c.id.substring(0, dot), c.id.substring(dot + 1), -1);
                if (ticks < 0) n.warn("voice", "no recording of \"" + c.id + "\" is known here: " + read + " ticks taken for it");
                else read = ticks;
            }
        } else if (c.text == null) n.error("say", "what is said?");
        c.ticks = n.time("for", read, 1);
    }

    /** Words: plain text, or the game's own JSON text ({@code {"translate": "..."}}). */
    @Nullable
    private JsonElement text(Node n, String key) {
        JsonElement e = n.get(key);
        if (e == null || e instanceof JsonObject || e instanceof JsonArray || e instanceof JsonPrimitive p && p.isString()) return e;
        n.error(key, "wants words in quotes, or the game's JSON text { }, not " + e);
        return null;
    }

    /** The words of a text as well as they can be known without the game; empty for a translated one. */
    static String plain(@Nullable JsonElement e) {
        if (e == null) return "";
        if (e instanceof JsonPrimitive p) return p.getAsString();
        StringBuilder b = new StringBuilder();
        if (e instanceof JsonArray a) for (JsonElement x : a) b.append(plain(x));
        else if (e instanceof JsonObject o) {
            if (o.has("text")) b.append(plain(o.get("text")));
            if (o.has("extra")) b.append(plain(o.get("extra")));
            if (b.isEmpty() && o.has("translate")) b.append(o.has("fallback") ? plain(o.get("fallback")) : "");
        }
        return b.toString();
    }

    /** How long words take to be read (about 15 letters a second, and a moment to see them). */
    static int ticksToRead(String s) { return s.isEmpty() ? 60 : Math.max(30, 12 + Math.round(s.length() * 1.3F)); }
}
