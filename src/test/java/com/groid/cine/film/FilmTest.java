package com.groid.cine.film;

import com.google.gson.JsonParser;
import com.groid.cine.client.Shot;
import com.groid.cine.sim.View;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Films without the game: how a file is read and laid out, what is said of its mistakes, and where it puts the camera. */
class FilmTest {
    private static final String CAST = "'cast':{'a':{'entity':'minecraft:zombie','at':[0,-1.5,0],'face':'b'},'b':{'entity':'minecraft:zombie','at':[0,1.5,0],'face':'a'}}";

    private static Film film(String shots) { return Film.read("t:t", "{" + CAST.replace('\'', '"') + ",\"shots\":[" + shots.replace('\'', '"') + "]}"); }

    private static Film good(String shots) {
        Film f = film(shots);
        assertEquals(List.of(), f.problems());
        return f;
    }

    private static void says(String shots, String... parts) {
        String all = String.join("\n", film(shots).problems());
        for (String p : parts) assertTrue(all.contains(p), () -> "\"" + p + "\" is not in:\n" + all);
    }

    private static double[] onScreen(Film f, String who, float t) {
        Staging s = FilmCheck.staging(f);
        return View.of(s.camera(t, false)).project(s.body(who, t).eyesAt());
    }

    @Test
    void aShotLastsAsLongAsItsLines() {
        Film f = good("{'on':'a','say':['One line.','And one more after it.']},{'on':'b','for':'2.5s'},{'on':'a','for':30}");
        Film.Cue one = f.cues.get(0), two = f.cues.get(1);
        assertEquals("a", one.who);
        assertTrue(two.at >= one.end() + 5, "the second waits for the first");
        assertTrue(f.cuts.get(0).to >= two.end() + 10, "and the shot for the second");
        assertEquals(50, f.cuts.get(1).ticks());
        assertEquals(f.cuts.get(2).to, f.length());
    }

    @Test
    void timesAreFromTheShotOrTheScene() {
        Film f = Film.read("t:t", JsonParser.parseString("{" + CAST.replace('\'', '"') + ",\"shots\":[{\"on\":\"a\",\"for\":40},{\"on\":\"b\",\"for\":40,\"do\":[{\"shake\":1,\"at\":\"0.5s\"},{\"punch\":3,\"at\":\"end\"}]}],"
                + "\"cues\":[{\"flash\":\"#ffffff\",\"at\":20}]}").getAsJsonObject());
        assertEquals(List.of(), f.problems());
        assertEquals(List.of(20, 50, 79), f.cues.stream().map(c -> c.at).toList());
    }

    @Test
    void mistakesAreNamedWithWhereAndWhat() {
        says("{'on':'c'}", "shots[0].on", "nobody in the cast is called \"c\"", "a, b");
        says("{'on':'a','sise':'close'}", "shots[0].sise", "did you mean \"size\"?");
        says("{'on':'a','size':'closeup'}", "\"closeup\" is none of", "did you mean \"close\"?");
        says("{'on':'a','for':2.5}", "shots[0].for", "\"2.5s\"");
        says("{'on':'a','do':[{'at':3},{'shke':1}]}", "shots[0].do[0]", "does nothing", "did you mean \"shake\"?");
        says("{'on':'a','for':20,'do':[{'shake':1,'at':50}]}", "shots[0].do[0].at", "outside its shot");
        says("{'on':'a','tilt':200}", "out of range");
        says("{}", "what is it a shot of?");
        says("{'on':'a','move':'push_in','to':{'size':'close'}}", "not both");
        says("{'on':'a','for':10,'say':'This takes a good deal longer than half a second to read.'}", "warning", "before what is said in it");
        assertFalse(Film.read("t:t", "{\"shots\": [").ok());
        assertFalse(Film.read("t:t", "[]").ok());
        assertTrue(film("{'on':'a','for':10,'say':'This takes a good deal longer than half a second to read.'}").ok(), "a warning does not stop it");
    }

    @Test
    void someoneIsSomething() {
        Film f = Film.read("t:t", "{\"cast\":{\"x\":{\"at\":[0,0,0]}},\"shots\":[{\"on\":\"x\"}]}");
        assertFalse(f.ok());
        assertTrue(f.problems().get(0).contains("who is \"x\"?"));
    }

    @Test
    void sizesFillTheFrameAsTheySay() {
        double was = 0;
        for (String size : new String[]{"establishing", "wide", "full", "medium", "close", "extreme"}) {
            Film f = good("{'on':'a','size':'" + size + "'}");
            Staging s = FilmCheck.staging(f);
            Stage.Body b = s.body("a", 10);
            Shot shot = s.camera(10, false);
            double fill = View.of(shot).fill(b.eyesAt(), b.frame());
            assertEquals(FilmReader.SIZES.get(size), com.groid.cine.sim.Take.Size.of(fill), size + " fills " + fill);
            assertTrue(fill > was);
            was = fill;
            assertTrue(shot.eye().y > b.feet().y, "never under the floor");
        }
    }

    @Test
    void overAShoulderBothFacesAreClear() {
        for (String size : new String[]{"medium", "close"}) for (String[] two : new String[][]{{"a", "b"}, {"b", "a"}}) {
            Film f = good("{'on':'" + two[0] + "','over':'" + two[1] + "','size':'" + size + "'}");
            Staging s = FilmCheck.staging(f);
            View v = View.of(s.camera(20, false));
            Stage.Body near = s.body(two[1], 20);
            double face = v.project(s.body(two[0], 20).eyesAt())[0], inner = 9;
            // the near one's shoulder, on the side the face is
            for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) {
                double x = v.project(near.eyesAt().add(near.width() / 2 * i, 0, near.width() / 2 * j))[0];
                if (Math.abs(x - face) < Math.abs(inner - face)) inner = x;
            }
            assertTrue(Math.abs(face - inner) > 0.4, size + ": the face at " + face + ", the shoulder at " + inner);
            assertTrue(Math.abs(inner) < 1, "the shoulder is in the frame");
        }
    }

    @Test
    void twoWhoTalkKeepTheirSides() {
        Film f = good("{'on':'a','with':'b','for':40},{'on':'a','over':'b','for':40},{'on':'b','over':'a','for':40}");
        assertTrue(onScreen(f, "a", 10)[0] > onScreen(f, "b", 10)[0] == onScreen(f, "a", 50)[0] > 0, "a stays on its side");
        assertTrue(onScreen(f, "b", 10)[0] > onScreen(f, "a", 10)[0] == onScreen(f, "b", 90)[0] > 0, "b stays on its side");
    }

    @Test
    void anActorWalksUpToSomebodyAndStops() {
        Film f = good("{'on':'a','for':'6s','do':[{'walk':'b','to':'a'}]}");
        Staging s = FilmCheck.staging(f);
        Vec3 a = s.body("a", 0).feet();
        assertEquals(3, s.body("b", 0).feet().distanceTo(a), 1e-6);
        assertEquals(1.6, s.body("b", 119).feet().distanceTo(a), 0.05);
        double was = 3;
        for (float t = 0; t < 119; t += 0.5F) {
            double now = s.body("b", t).feet().distanceTo(a);
            assertTrue(now <= was + 1e-6 && was - now < 0.12, "evenly: " + was + " to " + now + " at " + t);
            was = now;
        }
    }

    @Test
    void theScreenIsTheSameHoweverYouCameToIt() {
        Film f = good("{'on':'a','for':100,'do':[{'fade':'clear','over':20},{'tint':'#400000','strength':0.4,'at':30,'over':10},{'tint':'none','at':60,'over':10},{'fade':'black','at':80,'over':20}]}");
        assertEquals(1, f.black(0), 1e-6);
        assertEquals(0.5, f.black(10), 1e-6);
        assertEquals(0, f.black(50), 1e-6);
        assertEquals(1, f.black(100), 1e-6);
        assertEquals(0.4, f.tint(50), 1e-6);
        assertEquals(0x400000, f.tintColor(65));
        assertEquals(0, f.tint(75), 1e-6);
    }

    @Test
    void blendsStartWhereTheLastShotStood() {
        Film f = good("{'on':'a','size':'wide','for':40},{'on':'b','size':'close','for':60,'blend':20}");
        Staging s = FilmCheck.staging(f);
        assertTrue(s.camera(39.9F, false).eye().distanceTo(s.camera(40.1F, false).eye()) < 0.1);
        for (float t = 40; t < 62; t += 0.5F) assertTrue(s.camera(t, false).eye().distanceTo(s.camera(t + 0.5F, false).eye()) < 1, "no jump at " + t);
    }

    @Test
    void placedByEachOtherIsNoEndlessRound() {
        Film f = Film.read("t:t", "{\"cast\":{\"x\":{\"is\":\"subject\",\"at\":{\"from\":\"y\",\"front\":2},\"face\":\"y\"},\"y\":{\"is\":\"viewer\",\"at\":{\"from\":\"x\",\"front\":2},\"face\":\"x\"}},\"shots\":[{\"on\":\"x\"}]}");
        assertTrue(f.ok(), () -> f.problems().toString());
        assertTrue(Double.isFinite(FilmCheck.staging(f).camera(5, false).eye().x));
    }

    @Test
    void javaMakesTheSameFilm() {
        Film java = Film.of("t:t").actor("a", "minecraft:zombie", r -> r.at(0, 0, 0)).shot("a").size("wide").move("push_in").seconds(3).at(10).shake(0.5, 20)
                .shot("a").size("close").angle(-30).say("Hm.").build();
        Film file = Film.read("t:t", ("{'cast':{'a':{'at':[0.0,0.0,0.0],'entity':'minecraft:zombie'}},'shots':[{'on':'a','size':'wide','move':'push_in','for':'3.0s','do':[{'at':10,'shake':0.5,'for':20}]},"
                + "{'on':'a','size':'close','angle':-30,'do':[{'say':'Hm.'}]}]}").replace('\'', '"'));
        assertEquals(List.of(), java.problems());
        assertEquals(file.json().toString(), java.json().toString());
        assertEquals(file.length(), java.length());
        assertEquals(FilmCheck.staging(file).camera(30, false), FilmCheck.staging(java).camera(30, false));
    }

    @Test
    void theExamplesPass() throws Exception {
        List<Path> files = new ArrayList<>();
        try (var l = Files.list(Path.of("src/main/resources/data/cinematicengine/cine/example"))) { l.forEach(files::add); }
        assertTrue(files.size() >= 3);
        for (Path p : files) {
            Film f = Film.read(CineTool.id(p), Files.readString(p));
            assertEquals(List.of(), f.problems(), f.id);
            if (f.live()) {
                FilmCheck.Runs all = FilmCheck.rehearse(f, 12, null, null, null);
                assertTrue(all.passes(), () -> f.id + ": " + all.lines());
                continue;
            }
            FilmCheck.Result r = FilmCheck.bare(f);
            assertTrue(r.passes() && r.lines().stream().noneMatch(s -> s.startsWith("WARN")), () -> f.id + ": " + r.lines());
        }
    }

    /** What the reader reads, the reference tells of: a field added to the one is added to the other. */
    @Test
    void everyFieldIsInTheReference() throws Exception {
        try (var l = Files.list(Path.of("src/main/resources/data/cinematicengine/cine/example"))) { for (Path p : l.toList()) Film.read(CineTool.id(p), Files.readString(p)); }
        String doc = Files.readString(Path.of("docs/SCENE_FILES.md"));
        StringBuilder every = new StringBuilder("{'on':'a','for':200,'path':[{'at':0,'eye':[1,1,1],'look':'a'}],'do':[");
        for (String act : FilmReader.ACTS.keySet()) every.append("{'").append(act).append("':'a'},");
        film(every.substring(0, every.length() - 1) + "]}");
        film("{'on':'a','to':{'size':'close'}}");
        List<String> missing = new ArrayList<>();
        for (String k : Node.KNOWN) if (k.length() > 1 && !doc.contains("`" + k + "`") && !doc.contains("\"" + k + "\"")) missing.add(k);
        assertEquals(List.of(), missing);
        for (var words : List.of(FilmReader.MOVES, List.copyOf(FilmReader.SIZES.keySet()), List.copyOf(FilmReader.ANGLES.keySet()), List.copyOf(FilmReader.ACTS.keySet()), List.copyOf(FilmReader.STYLES.keySet()), List.copyOf(FilmReader.MOMENTS.keySet()), FilmReader.REHEARSALS, Place.PARTS))
            for (String w : words) assertTrue(doc.contains("`" + w + "`"), w + " is not in docs/SCENE_FILES.md");
        for (Map.Entry<String, String> e : FilmCheck.FIXES.entrySet()) assertFalse(e.getValue().isBlank());
    }
}
