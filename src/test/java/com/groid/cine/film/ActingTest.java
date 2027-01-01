package com.groid.cine.film;

import com.groid.cine.perform.Posture;
import com.groid.cine.perform.Rig;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Posed actors without the game: on the ground in every pose, their hands where they are sent, the same however a tick is come to. */
class ActingTest {
    private static Film film(String cast, String cues) {
        return Film.read("t:t", ("{'cast':{'a':{'skin':'minecraft:entity/player/wide/alex','features':{}" + cast + "}},'shots':[{'on':'a','for':100,'do':[" + cues + "]}]}").replace('\'', '"'));
    }

    private static Rig rig(Film f, float t) {
        assertEquals(List.of(), f.problems());
        return FilmCheck.staging(f).acting.rig(f.cast.get("a"), t, Acting.How.STILL, true);
    }

    private static double lowest(Rig r) {
        double low = 1e9;
        for (Rig.Quad q : r.quads(null, null, null, 0)) for (var v : q.at()) low = Math.min(low, v.y);
        return low;
    }

    @Test
    void everyPoseStandsOnTheGround() {
        List<String> wrong = new java.util.ArrayList<>();
        for (String p : Posture.NAMED.keySet()) {
            double low = lowest(rig(film("", "{'pose':'a','as':['stand','" + p + "'],'over':0}"), 20));
            if (Math.abs(low) > 0.08) wrong.add(p + " is " + low + " off the ground");
        }
        assertEquals(List.of(), wrong);
    }

    @Test
    void aHandGoesWhereItIsSent() {
        Film f = film("", "{'pose':'a','as':'sit','over':0},{'pose':'a','right_hand':{'from':'a.mouth','front':0.2,'right':0.1,'up':-0.15},'over':10}");
        Rig r = rig(f, 40);
        double off = r.at("right_hand").distanceTo(r.at("mouth"));
        assertTrue(off > 0.1 && off < 0.45, "the hand is " + off + " from the mouth");
        Staging s = FilmCheck.staging(f);
        assertTrue(s.body("a", 40).part("right_hand").y > s.body("a", 40).part("middle").y, "a shot of the hand is of it where it is");
    }

    @Test
    void aTickIsTheSameHoweverItIsComeTo() {
        Film f = film("", "{'pose':'a','as':'kneel','over':12},{'face':'a','as':'crying','at':5},{'pose':'a','as':'cover_face','at':30,'over':10}");
        Staging one = FilmCheck.staging(f), two = FilmCheck.staging(f);
        for (int t = 0; t < 60; t++) one.acting.rig(f.cast.get("a"), t, Acting.How.WHOLE, true);
        Vec3 a = one.acting.rig(f.cast.get("a"), 60, Acting.How.WHOLE, true).at("left_hand"), b = two.acting.rig(f.cast.get("a"), 60, Acting.How.WHOLE, true).at("left_hand");
        assertTrue(a.distanceTo(b) < 1e-6);
        assertEquals(1, one.acting.face(f.cast.get("a"), 60)[com.groid.cine.perform.Face.Part.TEARS.ordinal()], 1e-3);
    }

    @Test
    void mistakesInActingAreNamed() {
        String all = String.join("\n", film("", "{'pose':'a','as':'sitt'},{'face':'a','as':'cryng'},{'pose':'a'},{'grade':'wintr'},{'air':'sno'}").problems());
        for (String s : List.of("is no pose", "crying", "how do they hold themselves", "winter", "snow")) assertTrue(all.contains(s), () -> "\"" + s + "\" is not in:\n" + all);
        Film mob = Film.read("t:t", "{\"cast\":{\"a\":{\"entity\":\"minecraft:zombie\"}},\"shots\":[{\"on\":\"a\",\"do\":[{\"face\":\"a\",\"as\":\"sad\"},{\"pose\":\"a\",\"right_hand\":\"a.eyes\"}]}]}");
        assertEquals(2, mob.problems().size(), mob.problems()::toString);
        assertFalse(film(",'wearing':['minecraft:iron_helmet']", "{'flash':'#ffffff'}").problems().isEmpty());
    }
}
