# Cinematic Engine

Cutscenes for Forge 1.20.1: a mod of its own (modid `cinematicengine`, package `com.groid.cine`) that knows nothing of any other. Groid World needs it;
Papon films with it when it is there.

**Three ways to make a scene, simplest first:**

1. **A film**: a JSON file, or the same in Java. Say what each shot is of; the camera is worked out, checked without the game, edited while it runs.
   `docs/SCENE_FILES.md`. Start here.
2. **A `Storyboard`**: Java, shots laid end to end, the camera placed by you. For cameras or effects a film has no word for.
3. **A `CineScript`**: the whole interface.

The rest of this page is what is under all three. How to make a scene good: `docs/DIRECTING.md`.

## How a scene runs

1. **Server** (`scene/`): a director starts a scene, `SceneManager.start(level, key, anchor, yaw, duration, ticker, onEnd)` or
   `SceneSpec.of(...)...start()`. The `ticker` runs every server tick (spawn, hold and release the boss); `onEnd` always runs once.
2. Every viewer is sent `CineNet.Start` once (key, anchor, front, seed, the scene's tick now). Late joiners get it mid-way.
3. **Client** (`client/`): `ClientScenes` makes the script registered for the key, runs its `tick(c, t)` cues on the scene's clock, and
   `CineCamera` films `shot(c)` (or `frameShot(c, partial)` every frame). `CineHud`, `CineFx`, `CineSound` draw and play what the cues ask.

## A scene in Java: the Storyboard

Shots laid end to end and cues at ticks, no `if (t < 40) ... else if` chains. (A `CineScript` is the full interface: shot, tick, render, hud, fog, hideMobs, end.)

```java
ClientScenes.register("mymod_reveal", () -> Storyboard.of()
    .shot(0, 60, "wide", (c, k, t) -> Cam.orbit(c.anchor, 22, 6, -30, 10, k, 60))
    .shot(60, 110, "push in", (c, k, t) -> Cam.dolly(c.at(14, 3, 2), c.at(6, 1, 2), c.anchor.add(0, 2, 0), Ease.INOUT.shape(k), 50))
    .path(110, 170, "whip", CamPath.of().key(0, a, look, 50).key(20, b, look, 40).key(60, d, look, 30, 0, Ease.OUT))
    .line(65, "boss", "reveal_1", NAME, 0xFF6020)
    .card(0, Component.literal("The Nether"), Component.literal("Burning Arena"), 100)
    .every(110, 170, 10, (c, t) -> CineSound.flat("minecraft:entity.warden.heartbeat", 1, 0.6F))
    .title(150, new CineHud.Title(...))
    .fog((c, pt) -> new CineScript.Fog(Cam.window(c.time(pt), 0, 20, 150, 170), 40, 0, 0, 0)));
```

- Each `shot` cuts in on its first tick (`.blend()` after it eases in instead). A `ShotFn` gets `k` (0..1 through the shot) and `time`: use
  them, not `c.t()`, so the director's view can draw the path ahead.
- `.move(from, to, name, fn)` is a `shot` placed every frame; `.blend(ticks)` eases in over that many ticks.
- `.fade`, `.tint`, `.vignette` and `.state(t, cue)` leave something on the screen: a viewer who joins late gets what they left. `.at` is for what passes.
  A `CineScript` of your own does it in `catchUp(c, from, to)`.
- In a dev run the log says what is wrong with a storyboard as it starts (gaps, overlaps, cues after its end: `problems(duration)`).
- What fails in a script is logged once with its tick, and the scene goes on without it: it never crashes the game or leaves anyone held.
- `Cam`: `look`, `dolly`, `crane`, `orbit` (round a point or an entity's facing), `dollyZoom` (subject stays, world rushes), `overShoulder`,
  `track` (ride along), `handheld` (smooth, same on every screen), `dutch`; envelopes `ramp`, `window`, `k`.
- `CamPath`: ReplayMod-style keyframes (centripetal Catmull-Rom eye and aim, monotone fov and roll), placed every frame.
- `SceneCtx`: `c.at(front, right, up)` places anything on the scene's own axes; `c.random(salt)` is the same on every screen.

## Sound, speech and text

- `CineSound.at` (a point, or `at(id, c, f, r, u, ...)` on the scene's axes), `follow` (carried with an entity), `flat` (in your head),
  `ramp(id, at|null, volumeCurve, pitchCurve)` (a held sound shaped by the scene's clock, stopped with the scene), `sting`.
- Voices: `assets/<ns>/voice/<bank>.json` (lengths and loudness per tick) + sound `<ns>:voice.<bank>.<line>` + lang `cine.<ns>.<bank>.<line>`.
  A mod registers its namespace (`VoiceBank.register("groidcinematics")`); a bank is found by name (`"ignis"`) or named fully (`"mymod:ignis"`).
  `CineSound.line` (in your head, subtitled), `lineAt` (heard from where it is said), `lineTyped` (subtitle typed out at the voice's pace),
  `voice` (no subtitle), `bark` (in a fight, above the hotbar; `CineSound.speakerKey(bank, key)` for a speaker named otherwise).
  `VoiceBank.level(bank, line, t)` is how loud a line is at a tick (mouths, eyes, glows).
- `CineHud.title` (the boss card), `say` / `sayTyped` (the letterbox subtitle), `card` (a place card, low left), `caption` (words at a point in
  the world, a fixed size on screen), `speech` (words over an entity's head, carried with it).
- `CineFx`: `shake`, `flash`, `fade`, `tint`, `vignette`, `blur`.

## Even playback: what the engine does, what a scene can do (1.7.0)

- **After a hang** the scene is level with its sound again in the same frame. The game runs at most ten ticks a frame and forgets the rest, so
  half a second and more used to put the picture behind the voices for good. `GameClock` counts what was lost, `ClientScenes` makes it up and runs
  every cue missed (200 ticks at most), and a sound whose cue comes late starts that far in, or not at all if it would be over. `CineSound.late()`
  is how late the cue running now is, for a scene that starts sounds of its own making. A streamed sound (music) starts from its beginning.
- **Behind or ahead of the server** without a hang: a client more than 3 ticks behind runs 1.1x, one more than 10 ahead 0.5x, until level.
- **Sounds before their cue**: the game decodes a sound the first time it is played, so it was heard 16 to 410 ms late. A `Storyboard` has its
  `line`s decoded as it starts. Name the rest: `.preload(p -> p.sounds("mymod:boom").voice("ignis", "roar").textures(SKIN))`, or
  `CineScript.preload` in a script of your own. `ClientScenes.prepare(key)` does it before the scene (the boss is near): a cue in the first
  half second needs that.
- **A place nobody is at**: `SceneSpec.of(...).prepare()` a few seconds before `start()` has the server load it (held 20 s).
- **What is behind the camera** is still drawn if the scene draws it: `if (CineFx.seen(at, radius)) Actor.draw(...)`. Give the radius room. Not
  for a GeckoLib actor whose clip starts when it is first drawn, unless it may start late.
- **Zoom and roll** move every frame as the camera does. A shot marked exact is still put in place tick by tick: give it a `frameShot`.

## A scene a client runs by itself (1.8.0)

A fight whose cutscenes follow a synced state (Papon's) starts its own on each client: `ClientScenes.start(new CineNet.Start(id, key, ...))` with a
negative id, `ClientScenes.stop(id)` when the state is over. Its script answers `skippable` false (there is no server scene to vote on),
`keepsMusic` true if the song on stage plays on through it, and `untouched` true if its free, exact shots are to stand exactly where it says.

## Live scenes (1.11.0)

A film with a `live` block films what really happens (docs/SCENE_FILES.md, **A live scene**; how to write a good one: docs/SHOT_COOKBOOK.md). Under it:

- **The server** (`film/LiveTicker`) watches the cast, a tick at a time: hurt, strikes, deaths, leaps, who is near. It decides when it is over, gives the `cues`' commands and
  events, and tells the viewers what happened (`CineNet.Signal`).
- **Each viewer's director** (`film/Director`) picks the shots. It has no script: it **writes the film as it goes**, putting taken copies of the pool's shots
  into `Film.cuts`, which the camera, the washes and the critic then read as they read any film. The dice are seeded by the scene.
- **The simulator** (`film/Rehearsal`) has the same director film fights it makes up, or one recorded in the game (`film/Recording`).

From a mod:

```java
SceneSpec s = Films.cast(Films.spec(level, "mymod:last_stand", boss.position(), boss.getYRot(), boss), "mymod:last_stand", List.of(player));
ActiveScene live = s.onEnd(boss::release).start();
Films.signal(level, "phase", boss);      // told to every live scene with the boss in it
```

The last blow shown again, as somebody dies (the replay is of the seconds before the scene began, so start it at once):

```java
@SubscribeEvent
public static void onDeath(LivingDeathEvent e) {
    if (e.getEntity() instanceof MyBoss boss && e.getSource().getEntity() instanceof ServerPlayer p) Films.play("mymod:finishing_blow", p, boss);
}
```

Good to know:

- **A replay** draws the cast where they were (`client/Replay`: place, facing, limbs, swing, hurt and death, 130 ticks back, kept for bodies within sight of the viewer). Models that
  run an animation of their own by the clock (GeckoLib) are put where they were, but go on moving as now; arrows, particles and blocks are not replayed.
- **`control: play`** (`client/Playing`): movement is turned to the picture, the body faces what it fights, clicks reach from the player and not from the lens. Mobs are not frozen
  and nobody is made safe: it is a fight.
- **`control: watch`** holds everybody in the audience, as any scene does. For a scene about two players among many, `"audience": "listed"`: its cast always watch.
- **Focus** (`client/FocusFx`) is a pass over the finished world: it is off under a shader pack.
- A live film may not be checked by `/cine check` (there is no script to lay on the blocks): `/cine record`, then `cine.py check --take`.

## Actors who act, the look, and a video (1.12.0)

Fields: docs/SCENE_FILES.md (**Actors who act**; `ratio`, `grade`, `air`, `through`). Under it:

- **The body** is `perform/Rig`, worked out from a `perform/Posture` (joints, each with how far it is posed) and reaches for the hands. It is pure: `fx/Puppet` draws its quads in the
  game, `film/Pictures` offline, and the camera asks it where a hand or a mouth is. `film/Acting` says who is how at a time, as a sum of the cues, so late viewers and seeks see the same.
- A script in Java uses them as they are: `new Rig(posture, yaw, scale, slim, null, null)`, then `Puppet.draw(...)` in `render`.
- **The grade** (`client/GradeFx`) is one pass after the world and before the HUD; subtitles and bars stay as they are. Under a shader pack it comes after the pack's own.
- **A voice `through` a radio** is an OpenAL filter on its own channel; without EFX it is heard plain.
- **A video** (`client/Video`): the client runs the film alone, `TimerMixin` moves the game's clock one picture at a time, and the frames go to ffmpeg. `CineNet` is version 4 for it: the
  engine on the server and on the clients must be of one version.

## Who watches: audiences and ferrying

`SceneSpec.audience(NEARBY | LEVEL | SERVER | LISTED)`, `.range(blocks)`, `.players(list)`. A scene with `.ferry(true)` (on by default for
SERVER and LISTED) takes viewers who are out of reach (another dimension, or farther than `ferryBeyond`) to its `viewPoint` as spectators
and puts them back exactly after (level, place, facing, game mode, flight). Their way home is saved on the player the moment they leave,
so a disconnect, crash or stop mid-scene still brings them back (at logout, or their next login). Example: a Nether boss's death shown to
everyone on the server:

```java
SceneSpec.of(nether, "ignis_death", altar, yaw, 400).ticker(beats::tick).onEnd(release)
    .audience(SceneSpec.Audience.SERVER).viewPoint(altar.add(0, 6, 0)).start();
```

Config `config/cinematicengine-common.toml`: `range`, `ferry`, `ferryBeyond`. Groid World keeps its own `scenes.range`
(`SceneManager.defaultRange`).

Spectators watch scenes like anyone else in the audience (and vote on the skip), but are never ferried. A mod can name *followers*:
`SceneManager.followers(player -> list)` gives, for a viewer, the players who see what they see; they join every scene that viewer
watches, mid-way if need be, from wherever they are, and count toward its skip like any viewer. `SceneManager.drop(player)` takes one out
of their scene at once (a following that ended). The scene camera hands the view back to whatever it was on before (Groid World's battle
view: the viewed player), unless the server has moved it since. Groid World's battle view (`/view`) uses this.

## The camera and walls

Non-free shots whose subject is walled off are turned round it, craned, then drawn in (`CineCamera.unblock`). New: every shot, free and exact
ones included, and every eased step between two shots, is kept 0.2 blocks clear of any block face (`CineCamera.clearOf`): an eye inside a
block or so close that the near plane cuts it open is moved forward along its aim, or lifted, until it has room. A shot that still clips is
logged: `[cine] clip: '<scene>' tick N (<shot>): camera inside a block ...` (a warning) or `... subject hidden from ...` (info), once per shot.
Search an autoshot run's log for them.

## Seeing and fixing a scene

- `/cine debug` (or the unbound "Scene debug" key): the overlay names the scene, its tick, the shot (`CineScript.shotName`; every
  `Storyboard` names its own), the camera's place, aim, lens and roll, whether the view is clear, and the last cues fired with their ticks.
- `/cine debug director`: the scene plays but the camera is not taken; walk the set while the camera is drawn (frustum, aim), with its
  trail and the path ahead (`CineScript.preview`), and the scene's anchor and axes (front red, right green, up blue).
- **How evenly it plays**: the overlay's frame line (fps, average, slowest 1 in 100, worst, and the scene's own share). In the log, every scene ends with
  `[cine] '<scene>' played: ... fps, slowest 1% ..., worst ... at tick N (<shot>)`, and a frame over 100 ms is named with its shot: `[cine] slow: ...`.
- `./gradlew runClient -Pcinebench` (or `=stall,crowd`; `=films` plays the example films and says what works): films small scenes in a flat world, measures all of the above, logs `[bench] ...`
  and quits; about a minute after the game is up (`client/dev/CineBench`).
- `/cine pause|resume|step [ticks]|seek <tick>`: hold the clock on the server and every screen, run it on a few ticks, jump ahead.
- `/cine view <id> [players]`: watch a running scene from anywhere.

## Other mods using it

Depend on `cinematicengine`; films need nothing more. For Java scenes: register scripts in client setup (`ClientScenes.register`), your voice namespace
(`VoiceBank.register(modid)`), and start scenes with `SceneSpec`. `/cine` has the controls; `SceneCommands.scene()` mounts them under your own command too.
Put `cinematicengine.mixins.json` in your dev runs' `-mixin.config` args. `./gradlew install` builds the jar and puts it in the `libs/` of the mods next door
(`-Pto=<folder>` for others). Client and server must have the same network version (`CineNet.VERSION`): ship the engine and what uses it together.
