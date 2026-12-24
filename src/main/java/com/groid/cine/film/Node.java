package com.groid.cine.film;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * One object of a scene file as it is read: each field is asked for by name and checked as it is taken, and {@link #done} says which fields nobody
 * asked for (a misspelt one must not be passed over in silence). Every complaint names where it is ({@code shots[2].do[0].at}) and what would be right.
 */
final class Node {
    /** What is wrong with a file. {@code error}: it cannot be shown; else it can, and is probably not what was meant. */
    record Problem(boolean error, String where, String what) {
        @Override
        public String toString() { return (error ? "ERROR " : "warning ") + (where.isEmpty() ? "" : where + ": ") + what; }
    }

    /** Every field any file has been read by, by the kind of object: what the reference (docs/SCENE_FILES.md) must tell of. */
    static final Set<String> KNOWN = new TreeSet<>();

    final JsonObject o;
    final String path;
    final List<Problem> problems;
    private final Set<String> asked = new LinkedHashSet<>();

    Node(JsonObject o, String path, List<Problem> problems) {
        this.o = o;
        this.path = path;
        this.problems = problems;
    }

    String at(String key) { return path.isEmpty() ? key : path + "." + key; }

    void error(String key, String what) { problems.add(new Problem(true, key.isEmpty() ? path : at(key), what)); }

    void warn(String key, String what) { problems.add(new Problem(false, key.isEmpty() ? path : at(key), what)); }

    @Nullable
    JsonElement get(String key) {
        asked.add(key);
        // (the names in a cast are its own)
        if (!path.equals("cast")) synchronized (KNOWN) { KNOWN.add(key); }
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? null : e;
    }

    boolean has(String key) { return get(key) != null; }

    @Nullable
    String str(String key, @Nullable String otherwise) {
        JsonElement e = get(key);
        if (e == null) return otherwise;
        if (e instanceof JsonPrimitive p && p.isString()) return p.getAsString();
        error(key, "wants text in quotes, not " + e);
        return otherwise;
    }

    /** One of {@code of}, any case, spaces and dashes as underscores. */
    @Nullable
    String word(String key, @Nullable String otherwise, Collection<String> of) {
        String s = str(key, null);
        if (s == null) return otherwise;
        String w = norm(s);
        if (of.contains(w)) return w;
        error(key, "\"" + s + "\" is none of " + String.join(", ", of) + hint(w, of));
        return otherwise;
    }

    static String norm(String s) { return s.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_'); }

    double num(String key, double otherwise, double min, double max) {
        JsonElement e = get(key);
        if (e == null) return otherwise;
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) {
            error(key, "wants a number, not " + e);
            return otherwise;
        }
        double v = p.getAsDouble();
        if (v < min || v > max || Double.isNaN(v)) {
            error(key, String.format(Locale.ROOT, "%s is out of range (%s to %s)", p, tidy(min), tidy(max)));
            return otherwise;
        }
        return v;
    }

    static String tidy(double v) { return v == Math.rint(v) ? Long.toString((long) v) : Double.toString(v); }

    boolean flag(String key, boolean otherwise) {
        JsonElement e = get(key);
        if (e == null) return otherwise;
        if (e instanceof JsonPrimitive p && p.isBoolean()) return p.getAsBoolean();
        error(key, "wants true or false, not " + e);
        return otherwise;
    }

    /** A colour, {@code "#RRGGBB"} ({@code "#AARRGGBB"} where it has a strength of its own). */
    int color(String key, int otherwise) {
        String s = str(key, null);
        return s == null ? otherwise : color(key, s, otherwise);
    }

    int color(String key, String s, int otherwise) {
        if (s.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) return (int) Long.parseLong(s.substring(1), 16);
        error(key, "\"" + s + "\" is not a colour: write it \"#RRGGBB\"");
        return otherwise;
    }

    /** A time: ticks (20 a second) as a whole number, or {@code "2.5s"}. Null when it is not given (or is wrong, and has been said to be). */
    @Nullable
    Integer time(String key) {
        JsonElement e = get(key);
        return e == null ? null : time(key, e);
    }

    @Nullable
    private Integer time(String key, JsonElement e) {
        if (e instanceof JsonPrimitive p && p.isNumber()) {
            double v = p.getAsDouble();
            if (v == Math.rint(v)) return (int) v;
            error(key, p + " is not a whole number of ticks: for seconds write \"" + p + "s\"");
            return null;
        }
        if (e instanceof JsonPrimitive p && p.isString()) {
            String s = p.getAsString().trim().toLowerCase(Locale.ROOT);
            try {
                if (s.endsWith("s")) return (int) Math.round(Double.parseDouble(s.substring(0, s.length() - 1).trim()) * 20);
                if (s.endsWith("t")) return Integer.parseInt(s.substring(0, s.length() - 1).trim());
                return Integer.parseInt(s);
            } catch (NumberFormatException bad) { /* said below */ }
        }
        error(key, "wants a time (\"2.5s\", or a whole number of ticks, 20 a second), not " + e);
        return null;
    }

    int time(String key, int otherwise, int min) {
        Integer t = time(key);
        if (t == null) return otherwise;
        if (t >= min) return t;
        error(key, t + " ticks is too short (" + min + " at least)");
        return otherwise;
    }

    @Nullable
    Node child(String key) {
        JsonElement e = get(key);
        if (e == null) return null;
        if (e instanceof JsonObject c) return new Node(c, at(key), problems);
        error(key, "wants an object { }, not " + e);
        return null;
    }

    /** The objects of a list. */
    List<Node> list(String key) {
        List<Node> out = new ArrayList<>();
        JsonElement e = get(key);
        if (e == null) return out;
        if (!(e instanceof JsonArray a)) {
            error(key, "wants a list [ ], not " + e);
            return out;
        }
        for (int i = 0; i < a.size(); i++) {
            String p = at(key) + "[" + i + "]";
            if (a.get(i) instanceof JsonObject c) out.add(new Node(c, p, problems));
            else problems.add(new Problem(true, p, "wants an object { }, not " + a.get(i)));
        }
        return out;
    }

    /** Fields nobody asked for: misspelt, or in the wrong place. */
    void done() {
        for (String k : o.keySet()) {
            if (asked.contains(k) || k.startsWith("_")) continue;
            error(k, "there is no such field here" + hint(k, asked) + ". It may have: " + String.join(", ", asked));
        }
    }

    /** " (did you mean x?)" for the nearest word, if one is near. */
    static String hint(String s, Collection<String> of) {
        String best = null;
        int least = Math.max(2, s.length() / 3) + 1;
        for (String w : of) {
            int d = distance(s, w);
            if (d < least) {
                least = d;
                best = w;
            }
        }
        return best == null ? "" : " (did you mean \"" + best + "\"?)";
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int was = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int up = row[j];
                row[j] = Math.min(Math.min(row[j], row[j - 1]) + 1, was + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                was = up;
            }
        }
        return row[b.length()];
    }
}
