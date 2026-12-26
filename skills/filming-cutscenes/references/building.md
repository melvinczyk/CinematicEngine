# Building it

## Film or Java

Block every scene as a **film** (JSON) first: shots, sizes, times, lines, checked in a second a run. It stays a film if that is all it needs. Move it to Java (`Storyboard` or `CineScript`, started by a
`SceneSpec`) when it needs any of: faces by the word, GeckoLib clips on a clock, a lamp on the actors, slow or stopped time, a crowd or a band that plays. (A film can caption by the phrase, hold an item, and call
code with `event`.) A scene with a performance needs it.

In Java, one class holds the scene as pure functions of its time: `beat(name)`, `pose/mark(who, t)`, `light(t)`, `props(t)`, and the cue list. The server ticker, the client script, the preview and the critic ask it. Nothing on screen
is left behind by a cue. Slow motion is a second clock for bodies, fire and debris; lines, music and camera stay on the scene's.

`cine.py` rebuilds inside the engine's folder when its sources are newer: with a read-only engine, run it from a copy.

## From nothing, in this order

1. The beats, agreed.
2. The mod, the engine's jar in `libs/`, and an empty scene that plays (the only game run before the lock: it proves the wiring, not the scene).
3. Lines and song, because every time comes from them. Until they exist, use guessed lengths under the same beat names.
4. The film, blocked with boxes; cutting fixed there, where it is cheap.
5. Rigs that can act (below), shown as a sheet. Look first for props and characters that exist.
6. The preview, proven on one short beat before the rest is animated.
7. Clips, faces, light, crowd and band, beat by beat, the crowd alongside, not at the end.

## A rig that can act

Upper and lower lids, brows that move in height and tilt, pupils, mouth corners, an opening mouth with an inside, on everybody who gets a close shot, and on the crowd (simpler, the same parts). Hands as bones of their own, with a bone in
each for what is held; arms split at the shoulder so that props do not shear. Every thrown or dropped thing has its own bone or is its own entity. Every clip keys every bone, and starts from the last pose of the one before.
Second forms share the skeleton and the face bones; the new parts wait at scale 0.

## Voices

- Needs a voice the user supplies or says yes to; generation that costs money is asked for once.
- `VoiceBank`: `assets/<ns>/voice/<bank>.json`, each line's `ticks` and `env` (loudness per tick, a digit 0 to 9) under `lines`, after `VoiceBank.register(modid)`; sound `<ns>:voice.<bank>.<line>`, caption `cine.<ns>.<bank>.<line>`. Beside it, your own file with each word's time and the mouth shapes (Rhubarb), for captions, faces and lips: loudness alone is not lip sync.
- Cloned voices tend to cut the last syllable: have a word said after the line and cut it off again in the silence; then listen for that word's remains.
- Keep every take and the reason for the pick, outside the jar.

## Songs

- From the user's own file, or written for the scene; never downloaded.
- Beat map and strokes from the recording (demucs, librosa): players' hands, breaths and lips are driven by it.
- Play it through `CineSound` or a film's `sound`/`loop`. Only a song in the MUSIC or RECORDS category needs `keepsMusic` / `music`.
- `CineSound` stops with the scene. A song that goes on into the fight belongs to the fight, which starts it on the scene's beat and keeps it.

## In the middle of a fight

- The blow that crosses the line cannot do more than reach it, however big. Then, on the first tick: his move, every layer of attacks, hazards, projectiles, adds and leftover beams stop; viewers are put out, unhurt, and moved to marks.
- He takes no damage while it plays: the engine guards the viewers, not him.
- Everything the scene does to the world and to him is applied when it ends, however it ends (watched, skipped, stopped, everybody gone):
  in the `SceneSpec`'s `onEnd`, since cues after the end are run only on a skip; and in his saved state, for a server that dies in the middle.
- Test: overkill, mid-leap, on fire, one heart, two players, one joining late, one leaving, skip early and late, leave the world and come back, day, night and rain.

## What the engine does, and what is yours

| | The engine (a scene its server runs) | Yours |
|---|---|---|
| Harm | Attacks on viewers are cancelled | Damage by `setHealth`, viewers in another level, the boss himself |
| Clicks, keys | Cancelled | |
| Late viewers | Films: everything. `Storyboard`: `.fade .tint .vignette .state` | A `CineScript`: `catchUp` |
| Mobs near viewers | AI off, targets dropped, except the scene's `subject` and `Staged` | Set the subject; stage a real band or crowd, or it goes limp |
| World's mobs | Hidden when asked, and by default in a film with actors | The cast named, or a real crowd vanishes (`hide_mobs`, `hideMobs`/`hides`) |
| Vanilla culling | | `CineVisible.always(type, scenes)` for every type filmed |
| Entity Culling, Sodium Extras | | `CullingCompat.protect(type)` at client setup, for the same types |
| The viewer's body | | `showSelf` (Java), `show_viewer` (film); keep it from being culled if drawn on a mark away from where they stand |
| Vanilla music | Stopped (the MUSIC and RECORDS categories) | With `keepsMusic` / `music` on, muting it is yours again |
| Subtitles | | `CineHud.say` stays 50 ticks past the length it is given: cue the next line, or allow for it, so none hangs into the next shot |
| The lamp by the camera | | Build it: `RenderSystem.setShaderLights` before the actor's batch, `Lighting.setupLevel` after |

A scene run only on the client (a negative id) has none of the server's half.
