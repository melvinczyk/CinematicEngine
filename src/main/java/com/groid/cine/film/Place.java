package com.groid.cine.film;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * A place in a scene file: {@code [front, right, up]} blocks from the anchor on the scene's own axes; one of the cast ({@code "golem"},
 * {@code "golem.feet"}); an offset from one, on its own facing ({@code {"from": "golem", "front": 2, "up": 1}}); or {@code {"world": [x, y, z]}}.
 *
 * @param who  the cast member it is measured from, or null for the anchor
 * @param part which part of them ({@code eyes}, {@code middle}, {@code feet}, {@code top}), or null for whatever suits its use
 */
record Place(@Nullable String who, @Nullable String part, double front, double right, double up, @Nullable Vec3 world) {
    static final List<String> PARTS = List.of("eyes", "middle", "feet", "top");

    static Place at(double front, double right, double up) { return new Place(null, null, front, right, up, null); }

    @Nullable
    static Place read(Node n, String key, Set<String> cast) {
        JsonElement e = n.get(key);
        return e == null ? null : read(n, key, e, cast);
    }

    @Nullable
    static Place read(Node n, String key, JsonElement e, Set<String> cast) {
        if (e instanceof JsonArray a) {
            double[] v = three(a);
            if (v != null) return at(v[0], v[1], v[2]);
        } else if (e instanceof JsonPrimitive p && p.isString()) {
            return named(n, key, p.getAsString(), cast);
        } else if (e instanceof JsonObject o) {
            Node c = new Node(o, n.at(key), n.problems);
            JsonElement w = c.get("world");
            Place from = null;
            String who = c.str("from", null);
            if (who != null) from = named(c, "from", who, cast);
            Vec3 world = null;
            if (w != null) {
                double[] v = w instanceof JsonArray a ? three(a) : null;
                if (v == null) c.error("world", "wants [x, y, z], not " + w);
                else world = new Vec3(v[0], v[1], v[2]);
            }
            double f = c.num("front", 0, -4096, 4096), r = c.num("right", 0, -4096, 4096), u = c.num("up", 0, -4096, 4096);
            c.done();
            return new Place(from == null ? null : from.who, from == null ? null : from.part, f, r, u, world);
        }
        n.error(key, "wants a place: [front, right, up] in blocks from the anchor, the name of one of the cast (\"" + (cast.isEmpty() ? "boss" : cast.iterator().next())
                + "\"), {\"from\": name, \"front\": 2} or {\"world\": [x, y, z]}; not " + e);
        return null;
    }

    @Nullable
    private static double[] three(JsonArray a) {
        if (a.size() != 3) return null;
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) {
            if (!(a.get(i) instanceof JsonPrimitive p) || !p.isNumber()) return null;
            v[i] = p.getAsDouble();
        }
        return v;
    }

    @Nullable
    private static Place named(Node n, String key, String s, Set<String> cast) {
        if (s.equals("anchor")) return at(0, 0, 0);
        int dot = s.lastIndexOf('.');
        String who = s, part = null;
        if (dot > 0 && !cast.contains(s)) {
            who = s.substring(0, dot);
            part = Node.norm(s.substring(dot + 1));
            if (!PARTS.contains(part)) {
                n.error(key, "\"" + part + "\" is no part of anyone: " + String.join(", ", PARTS));
                return null;
            }
        }
        if (cast.contains(who)) return new Place(who, part, 0, 0, 0, null);
        n.error(key, "nobody in the cast is called \"" + who + "\"" + Node.hint(who, cast) + ". The cast: " + (cast.isEmpty() ? "nobody yet" : String.join(", ", cast)));
        return null;
    }
}
