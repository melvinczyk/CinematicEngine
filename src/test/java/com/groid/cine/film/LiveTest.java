package com.groid.cine.film;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Live scenes without the game: what is said of one's mistakes, and what the director makes of a fight nobody wrote. */
class LiveTest {
    private static final String CAST = "'cast':{'boss':{'is':'given','height':2.7,'width':1.4},'hero':{'is':'player'}}";

    private static Film film(String live, String shots) { return Film.read("t:live", ("{'live':" + live + "," + CAST + ",'shots':[" + shots + "]}").replace('\'', '"')); }

    private static void says(String live, String shots, String... parts) {
        String all = String.join("\n", film(live, shots).problems());
        for (String p : parts) assertTrue(all.contains(p), () -> "\"" + p + "\" is not in:\n" + all);
    }

    private static Film example(String name) throws Exception {
        Film f = Film.read("t:" + name, Files.readString(Path.of("src/main/resources/data/cinematicengine/cine/example/" + name + ".json")));
        assertEquals(List.of(), f.problems());
        return f;
    }

    private static List<String> cuts(Rehearsal r) { return r.film.cuts.stream().map(c -> c.name + "@" + c.from + "-" + c.to).toList(); }

    @Test
    void itsMistakesAreNamed() {
        assertEquals(List.of(), film("{}", "{'on':'boss','with':'hero'}").problems());
        assertFalse(film("{}", "{'on':'boss','when':'hurt'}").ok(), "a live scene has a shot for when nothing happens");
        says("{'until':'death:nobody'}", "{'on':'boss'}", "nobody");
        says("{'control':'dance'}", "{'on':'boss'}", "control");
        says("{'control':'play'}", "{'on':'boss'},{'when':'death','on':'boss','replay':'1s'}", "replay");
        says("{}", "{'on':'boss'},{'when':'sneezes','on':'boss'}", "sneezes");
    }

    @Test
    void thePartsAreGivenInOrder() {
        Film f = film("{}", "{'on':'boss'}");
        assertEquals(List.of("boss", "hero"), f.parts(false));
        assertTrue(f.playerOnly("hero") && !f.playerOnly("boss"));
    }

    /** Every viewer's director is given the same seed, and makes the same scene of the same fight. */
    @Test
    void theSameFightIsFilmedTheSame() throws Exception {
        Film f = example("live_fight");
        List<String> one = cuts(Rehearsal.run(f, 3, null, null, null));
        assertEquals(one, cuts(Rehearsal.run(f, 3, null, null, null)));
        assertNotEquals(one, cuts(Rehearsal.run(f, 4, null, null, null)));
        assertTrue(f.cuts.isEmpty(), "the film itself is not written in");
    }

    @Test
    void theShotsFollowOnWithNoGap() throws Exception {
        for (String name : List.of("live_fight", "finishing_blow", "meeting", "party")) for (int seed = 0; seed < 6; seed++) {
            Rehearsal r = Rehearsal.run(example(name), seed, null, null, null);
            int at = 0;
            for (Film.Cut c : r.film.cuts) {
                assertEquals(at, c.from, name + " " + seed);
                assertTrue(c.to > c.from);
                at = c.to;
            }
            assertEquals(r.film.length(), at, name + " " + seed);
        }
    }

    /** What ends it is seen, and it goes on a while after. */
    @Test
    void itEndsOnTheDeath() throws Exception {
        for (int seed = 0; seed < 8; seed++) {
            Rehearsal r = Rehearsal.run(example("live_fight"), seed, "fight", "open", null);
            assertTrue(r.film.length() <= 25 * 20 + 2 * 20 + 1, "no longer than at_most and linger");
            if (r.film.length() < 25 * 20) assertTrue(r.film.cuts.stream().anyMatch(c -> c.name.startsWith("he falls")), () -> cuts(r).toString());
        }
    }

    /** A scene that begins on the last blow begins with somebody dead, and they stay so. */
    @Test
    void theFallenStayDown() throws Exception {
        for (int seed = 0; seed < 8; seed++) {
            Rehearsal r = Rehearsal.run(example("finishing_blow"), seed, null, null, null);
            Film.Role fallen = r.film.cast.get("fallen"), victor = r.film.cast.get("victor");
            for (float t = 30; t < r.film.length(); t += 20) assertTrue(r.real(fallen, t).down() && !r.real(victor, t).down(), "run " + seed + " at " + t);
            assertTrue(r.gone(fallen));
        }
    }

    @Test
    void aRecordedFightIsFilmed() throws Exception {
        StringBuilder ticks = new StringBuilder();
        for (int i = 0; i < 200; i++) ticks.append(i == 0 ? "" : ",").append("[[").append(-3 + i * 0.01).append(",0,0,-90],[").append(3 - i * 0.01).append(",0,0,90]]");
        JsonObject take = JsonParser.parseString("{\"cast\":[{\"height\":2.7,\"eyes\":2.4,\"width\":1.4},{\"height\":1.8,\"eyes\":1.62,\"width\":0.6}],\"ticks\":[" + ticks
                + "],\"events\":[[60,\"hurt\",0],[150,\"death\",0]],\"blocks\":[[-9,0,-9,9,3,-8]]}").getAsJsonObject();
        Rehearsal r = Rehearsal.run(example("live_fight"), 1, null, null, take);
        assertTrue(r.film.cuts.stream().anyMatch(c -> c.name.startsWith("he falls")), () -> cuts(r).toString());
        assertTrue(r.film.length() >= 150 && r.film.length() <= 200, "it ends after the death: " + r.film.length());
    }

    /** The builder writes what the file does. */
    @Test
    void oneMadeInJavaReadsTheSame() {
        Film f = Film.of("t:java").given("boss").player("hero").live("play", "death:boss")
                .shot("boss").size("full").seconds(3)
                .shot("boss").when("hurt:boss", "phase2").style("loom").seconds(2).build();
        assertFalse(f.ok(), "phase2 is no signal of it");
        Film g = Film.of("t:java").given("boss").player("hero").live("play", "death:boss").shot("boss").size("full").seconds(3).shot("boss").when("hurt:boss").style("loom").seconds(2).build();
        assertEquals(List.of(), g.problems());
        assertTrue(g.live() && g.plays());
    }

    /** What the cookbook tells people to paste is as good as it says. */
    @Test
    void theCookbookPasses() throws Exception {
        String cast = "{\"cast\":{\"hero\":{\"entity\":\"minecraft:zombie\",\"at\":[0,-2,0],\"face\":\"foe\"},\"foe\":{\"entity\":\"minecraft:zombie\",\"at\":[0,2,0],\"face\":\"hero\"},"
                + "\"giant\":{\"entity\":\"minecraft:iron_golem\",\"at\":[0,7,0],\"face\":\"hero\",\"scale\":1.4}},\"shots\":";
        String[] parts = Files.readString(Path.of("docs/SHOT_COOKBOOK.md")).split("```json\n");
        assertTrue(parts.length > 6);
        List<String> wrong = new java.util.ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            String title = parts[i - 1].substring(parts[i - 1].lastIndexOf("## ") + 3).lines().findFirst().orElse("");
            Film f = Film.read("t:cook" + i, cast + parts[i].substring(0, parts[i].indexOf("```")) + "}");
            f.problems().forEach(x -> wrong.add(title + ": " + x));
            if (f.ok()) FilmCheck.bare(f).lines().stream().filter(l -> l.startsWith("FAIL") || l.startsWith("WARN")).forEach(l -> wrong.add(title + ": " + l));
        }
        assertEquals("", String.join("\n", wrong));
    }
}
