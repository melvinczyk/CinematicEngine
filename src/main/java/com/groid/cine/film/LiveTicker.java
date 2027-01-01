package com.groid.cine.film;

import com.groid.cine.net.CineNet;
import com.groid.cine.scene.ActiveScene;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The server's half of a live scene: it watches the cast, tells the viewers what happens to them ({@link CineNet.Signal}), gives the scene's commands and
 * events, and ends it when the action is over.
 */
public final class LiveTicker implements ActiveScene.Ticker {
    /** One of the cast as they were a tick ago. */
    private static final class Seen {
        int hurt;
        boolean swinging, dead, low, ground;
        double y;
    }

    private final Film film;
    @Nullable private final ActiveScene.Ticker next;
    private final Map<String, Seen> seen = new HashMap<>();
    private final Set<Film.Cue> given = new HashSet<>();
    private int quiet, endAt = -1;
    private boolean close;

    LiveTicker(Film film, @Nullable ActiveScene.Ticker next) {
        this.film = film;
        this.next = next;
    }

    @Override
    public void tick(ActiveScene s, int t) {
        if (next != null) next.tick(s, t);
        for (Film.Cue q : film.cues) if (q.at <= t && given.add(q)) Films.give(s, t, q);
        if (endAt >= 0) {
            if (t >= endAt) s.stop();
            return;
        }
        // (skipped: what it does as it ends is done all the same)
        if (s.skipping()) {
            if (t >= s.duration()) finish(s, t);
            return;
        }
        if (seen.isEmpty()) happened(s, t, "start", "", null);
        LivingEntity one = null, two = null;
        for (Film.Role r : film.cast.values()) {
            Entity e = r.kind == Film.Kind.SUBJECT ? s.subject() : r.kind == Film.Kind.GIVEN ? s.cast(r.name) : null;
            if (e instanceof LivingEntity l) {
                watch(s, t, r.name, l);
                if (one == null) one = l;
                else if (two == null) two = l;
            } else if (e == null && seen.containsKey(r.name) && !seen.get(r.name).dead && !r.person) {
                // gone without a death of its own (a boss its mod takes away): it is over for them
                seen.get(r.name).dead = true;
                happened(s, t, "death", r.name, null);
            }
        }
        if (one != null && two != null) {
            double d = one.distanceTo(two) - (one.getBbWidth() + two.getBbWidth()) / 2;
            String who = film.cast.keySet().iterator().next();
            if (!close && d < 2.5) happened(s, t, "near", who, null);
            if (close && d > 7) happened(s, t, "apart", who, null);
            close = close ? d <= 7 : d < 2.5;
        }
        if (++quiet == film.live.calm) happened(s, t, "calm", "", null);
        if (endAt < 0 && (t >= film.live.most - film.live.linger || film.live.until.isEmpty() && quiet >= film.live.calm && t >= film.live.least)) finish(s, t);
    }

    private void watch(ActiveScene s, int t, String name, LivingEntity e) {
        Seen was = seen.get(name);
        boolean first = was == null;
        if (first) seen.put(name, was = new Seen());
        boolean dead = e.isDeadOrDying(), low = e.getHealth() < e.getMaxHealth() / 3;
        if (!first) {
            if (dead && !was.dead) happened(s, t, "death", name, null);
            else if (e.hurtTime > was.hurt) happened(s, t, "hurt", name, null);
            if (low && !was.low && !dead) happened(s, t, "low", name, null);
            if (e.swinging && !was.swinging) happened(s, t, "strike", name, null);
            if (was.ground && e.getY() - was.y > 0.25 && !dead) happened(s, t, "leap", name, null);
        }
        was.hurt = e.hurtTime;
        was.swinging = e.swinging;
        was.dead = dead;
        was.low = low;
        was.ground = e.onGround();
        was.y = e.getY();
    }

    /** Something happened to somebody (by their name in the cast), or that a mod, a command or the chat told of. */
    public void happened(ActiveScene s, int t, String what, String who, @Nullable Component words) {
        s.tell(new CineNet.Signal(s.id, what, who, words));
        if (!what.equals("calm") && !what.equals("apart") && !what.equals("start") && !what.equals("end")) quiet = 0;
        if (endAt >= 0 || t < film.live.least) return;
        for (Film.Moment m : film.live.until) if (m.is(what, who)) {
            finish(s, t);
            return;
        }
    }

    private void finish(ActiveScene s, int t) {
        if (endAt >= 0) return;
        endAt = t + film.live.linger;
        s.tell(new CineNet.Signal(s.id, "end", "", null));
        for (Film.Cue q : film.live.ending) if (given.add(q)) Films.give(s, t, q);
    }

    /** What the chat is to this scene: a line of one of its cast. True if it was. */
    boolean said(ActiveScene s, Entity by, Component words) {
        if (!film.live.chat || endAt >= 0) return false;
        String who = part(s, by);
        if (who == null) return false;
        happened(s, s.tick(), "speaks", who, words);
        return true;
    }

    /** The part somebody has, or null. */
    @Nullable
    String part(ActiveScene s, Entity e) {
        for (Film.Role r : film.cast.values()) if ((r.kind == Film.Kind.SUBJECT ? s.subject() : s.cast(r.name)) == e) return r.name;
        return null;
    }

    static Vec3 middle(java.util.Collection<? extends Entity> all) {
        Vec3 m = Vec3.ZERO;
        for (Entity e : all) m = m.add(e.position());
        return m.scale(1.0 / Math.max(1, all.size()));
    }
}
