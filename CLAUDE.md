# Cinematic Engine

Forge 1.20.1 (47.4.10), Java 17, modid `cinematicengine`, package `com.groid.cine`. Its own repository; Groid World (`../GroidCinematics`, needs it) and
Papon (`../Papon`, optional) take its jar from their `libs/`. It knows nothing of either: nothing of theirs goes in here.

## Making a scene (in any mod or datapack)

**Use the `filming-cutscenes` skill** (`skills/filming-cutscenes/`): the order of work, what makes a scene land (pace, acting, voices, music, crowds, light), and every way
the game has differed from its preview. On a new machine: `ln -s "$PWD/skills/filming-cutscenes" ~/.claude/skills/`. A lesson that holds for any project goes there; a project's own stays in it.

1. Read `docs/SCENE_FILES.md`. Write a **film** (JSON, or `Film.of` in Java), not a `CineScript`, unless it needs something a film has no field for.
2. `python3 tools/cine.py new <file> [boss_intro|conversation|place]`, then edit.
3. `python3 tools/cine.py check <file>`: put right every ERROR and FAIL (each names its field), then the WARNs. About a second a run.
   A scene of a real fight or of real players is a **live** film (`"live": { }`): `docs/SHOT_COOKBOOK.md`, second half. Shots for a given moment, ready to paste: its first half.
4. `python3 tools/cine.py frames <file>` and **look at the pictures**. A pass is not a good scene: is it clear who it is about, does each cut show something
   new, is anybody cut off or hidden? `docs/DIRECTING.md`.
5. In the game: `/cine reload`, `/cine check <film> <entity>` (against the real blocks), `/cine play <film> on <entity>`.

## Changing the engine

- Branch `claude/<task>` from `main`; `./gradlew build` (tests included) before merging; bump `mod_version` in `gradle.properties`, never reuse one.
- `./gradlew install` after: both mods compile against the jar in their `libs/`. Then build them (Papon's finale simulator is the widest test of the camera).
- Many scripts in those mods use `client/`, `scene/`, `sim/`, `perform/`, `fx/`: add, do not rename. A changed packet: bump `CineNet.VERSION`, ship all three.
- Films (`film/`): `FilmReader` (fields, errors) → `Film` (the model; screen state as sums of the time) → `Staging` (bodies and camera; the game and the checker
  both ask it) → `FilmScript` (client), `Films` (server, files, commands and events), `FilmCheck` + `Pictures` + `CineTool` (offline). A new field: read it in
  `FilmReader`, use it, put it in `docs/SCENE_FILES.md` (a test fails until it is there) and in `FilmCheck.FIXES` if it puts a finding right.
- Posed actors: `perform/Posture` (joints, named poses) + `perform/Face` → `perform/Rig` (the body: quads, hands, parts; pure maths) ← `film/Acting` (who is how at a time). `fx/Puppet` draws it in the
  game and `Pictures` offline, from the same quads. The same for `fx/Air` (flakes), and `grade.fsh` and `Pictures.grade`: change one, change the other. `client/Video` films to a file; `TimerMixin` gives it its clock.
- Live films: `LiveTicker` (server: what happened, when it is over) → `Director` (each client: writes `Film.cuts` as it goes) → `Staging`; `Rehearsal` plays made-up or recorded
  fights through the same director. Framing that scripted scenes share is locked by scenes already approved: a change for live ones goes behind `film.live != null`.
- Anything on the screen that lasts must be worked out from the scene's time, not left by a cue: viewers join late, and scenes are seeked and skipped.
- In the game: `./gradlew runClient -Pcinebench=films` (`=posed`: only the scene of posed actors, and a video made of it) plays the examples and logs `[bench] ok` / `WRONG`; `-Pcinebench` measures how evenly scenes play.
- `src/main/resources/data/cinematicengine/mob_sizes.json`: the vanilla mobs' height and width, for the checker.
