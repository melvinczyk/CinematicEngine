# The preview, the checks, and the game

## The preview

The user judges a clip, so the clip has to be cheap (a minute for a stretch, a few for a whole scene) and true.

- For a film (JSON): `python3 tools/cine.py check` and `frames` in the engine's repository. Enough for shots and timing, not for acting.
- For acting, light and sound: a test-side program that runs the **game's own** camera, animation, face, and effect code on stand-in entities, writes each tick's state, and
  a drawer that makes pictures of it, mixed with the real sounds by the game's own cue list and loudness rules. Never write the scene's sums a second time for the preview.
- Its three parts: (1) **state**: `com.groid.cine.sim.geo.GeoSim` and `PoseTrack` pose GeckoLib actors without the game (bones only); for each tick write as well, yourself, the camera, every actor's face, mark and light, the props, the glows, the caption; (2) **drawer**: textured boxes with
  the game's own shading and lightmap sums, solids, then smoke, then light; (3) **sound**: the cue list mixed at the loudness the game would give it at the camera, then one mp4. Start with 5 s of one beat.
- Make scenes pure functions of time (`state, tick -> pose, camera, light, sounds`). Then a stretch can be drawn alone, workers can share the frames, and a viewer who joins late sees the same.
- Draw on the GPU, one worker per core for the rest, and redraw only the states that changed.
- Working example, if the Papon repository is checked out beside the engine: `tools/fight_draw.sh`, `tools/fight_long.sh`, `tools/fight_gpu.py`, `src/test/java/com/groid/papon/fight/`, and
  `docs/FIGHT_CUTSCENES_HANDOFF.md`. Its checks: `tools/fight_body.py` (limbs and props through bodies), `fight_seen.py` (something over his face), `fight_strip.py` (an action as a page),
  `zfight.py` (faces in one plane), `band_lips.py`, `voice_clarity.py`.

## Checks, before anything is shown

1. The critic (`com.groid.cine.sim`, or `cine.py check`, which has no poses and so cannot see a statue): PASS. Waive a rule only on that shot, with the reason.
2. Bodies: no arm, prop or neighbour through a body; nothing between the camera and the face the shot is of.
3. Sync: word, lips, caption, cut on the same tick; every cue's sound exists and is loud enough where the camera is.
4. Your own eyes: contact sheets of the whole scene, a strip of every action, a close still of every line. A green critic has been rejected more than once.
5. The clip's sound by numbers: nothing clips, the line is above everything.

When the user finds something the checks missed, add the check.

## In the game, once it is locked

Come in **the real way** (the blow that starts it, in a running fight), not by forcing a state. One boss, everything else killed first, display awake. Save a frame every few ticks with state and tick in its name,
log each sound with its loudness, and have the run judge itself: every state played, everybody on their mark, drawn, heard. Then lay the game's frames **above the preview's at the same ticks** and
go through all of it. A PASS says it ran; only the pairs say it is the same scene. Stop your own test client when done.

### What has differed, and why

(What the engine already takes care of, and for which scenes: the table in `building.md`.)

| Seen in the game | Cause |
|---|---|
| Somebody is missing from a shot | Culled where the entity really stands, by vanilla or a culling mod: exempt the whole cast and the viewer while it plays. Or left off a list of who may be seen |
| The viewer is a black shape | Lit by where they really stand: take the light at their mark |
| Actors on the wrong mark | Their own AI or "go home" code puts them back each tick |
| An animation starts late | The animation library starts a clip only when the entity is drawn: draw the cast all through the scene |
| Every clip a few ticks behind the camera and the sounds | The library blends into a clip before it starts it: let a late clip run faster until it is on the scene's clock |
| A pose leaks from one actor to the next | Bones without a key keep their last value: key every bone in every clip, or reset it |
| Turned late, walking sideways | Position packets restart the vanilla turn: set the turn on the client |
| A turn right, but some ticks after its cut | Sent by the server and eased in: read it off the scene's clock on the client |
| Every tilt leans the other way | Rolling the picture and rolling the camera have opposite signs |
| Sides of faces brown by day | Vanilla lights come from above: the lamp by the camera, on everybody in the shot |
| Petals, blood, thin or many-angled props brown or black | The same two lights, and a flat sheet's far side: put the preview's own shade in the vertex colour (by the side that is seen), with a normal the lights fall full on |
| Things on the floor dark from some angles | Normals of the unseen side, or in world space: view space, flipped to the side that is seen |
| Glows half as bright | Fog fades them, one side is culled, the falloff is not the preview's |
| Light hidden behind something solid | Drawn before it: solid first, then smoke, then light |
| Round shadows with nobody over them | Whoever is kept out of a shot still casts the game's blob: switch the shadow off with them |
| A blank or half-blocked shot, a glow in the dark | Something the fight left on the set (a vehicle, a prop) stands in it, or the camera is inside it: keep all but the cast out of the picture |
| Flat wings, capes, leaves dull from the front | Both sides of the sheet have one normal: turn it to the eye |
| White flakes, steam, sparks over a face | The fight's own "cannot be hurt" or idle particles: off in every scene |
| People gone behind a glow | The glow wrote depth |
| Day and night late | Eased towards a value each tick: in a scene take the value itself |
| Blur weaker or stronger | Radius in pixels: scale it by the picture's height |
| Time stops, fire and particles do not | They run on the game's clock: hold particles, animated textures and block sounds |
| The viewer dies watching | The fight's attacks, burning or hazards go on: stop every layer, clear fire, no damage near the scene |
| Extra monsters, a leftover beam or bar | The fight's upkeep brings them back: stop it at the first tick of the scene |
| A click in the scene kicks the player | The camera is not the player: cancel attack, use and pick |
| A line or effect is silent | Range shorter than the distance to the camera, not registered, or the volume was asked for before the sound was resolved |
| Vanilla music or a mob's own voice under it | Mute both for the scene |
| Scene cut short or never plays | A watchdog or a fixed state length shorter than the lines: use the beats |
| Particles only near you | Vanilla sends them 32 blocks: send them far, or draw meshes |
