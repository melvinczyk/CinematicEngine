# Scene files

A cutscene as one JSON file: who is in it, its shots one after another, what happens in them. No Java, no build, no resource pack: the server sends
it to the viewers as it starts, and `/cine reload` reads an edited one at once.

## Five minutes

```bash
python3 tools/cine.py new   mypack/data/mymod/cine/golem_wakes.json          # from an example: boss_intro, conversation or place
python3 tools/cine.py check mypack/data/mymod/cine/golem_wakes.json          # what is wrong, and which field puts it right
python3 tools/cine.py frames mypack/data/mymod/cine/golem_wakes.json         # a picture of every shot
```
```
/cine reload
/cine play mymod:golem_wakes on @e[type=iron_golem,limit=1]
```

`data/<namespace>/cine/<path>.json`, in a mod or a datapack, is the scene `<namespace>:<path>`. A datapack's file replaces a mod's of the same name.

```json
{
  "cast": { "golem": { "is": "subject", "name": "The Gate Warden", "height": 2.7, "width": 1.4 } },
  "shots": [
    { "on": "golem", "size": "wide", "move": "push_in", "for": "4s", "do": [ { "fade": "clear" }, { "card": "The Old Gate" } ] },
    { "on": "golem", "size": "close", "say": "Who wakes me?" },
    { "on": "golem", "size": "full", "angle": -65, "tilt": 18, "move": "orbit_left", "for": "5s", "do": [ { "title": "The Gate Warden", "at": 20 } ] }
  ]
}
```

Say what a shot is **of** and how **big**. The camera is worked out: the lens, the distance, the eyes on the upper third, room in front of the face,
never under the floor, off the walls, never dead still. Every number below is only for when you want something else.

**Times** are ticks (20 a second) as whole numbers, or seconds as `"2.5s"`. **Colours** are `"#RRGGBB"`. **Text** is plain words or the game's own JSON text
(`{"translate": "..."}`). A field that starts with `_` is a note to yourself. Comments (`//`) are allowed.

## The scene

| Field | What it is |
|---|---|
| `about` | A note on what it is. |
| `cast` | Who is in it, by name. |
| `shots` | The shots, in order, end to end. |
| `cues` | Things that happen at a tick of the whole scene (`"at": "end"` is its end), as in a shot's `do`. |
| `audience` | `nearby` (default), `level`, `server`, or `listed` (only those the command or code names). |
| `range` | How near `nearby` is, in blocks. |
| `ferry` | Viewers out of reach are taken there and brought back (default: for `server` and `listed`). |
| `hide_mobs` | The world's own mobs are not drawn (default: when the scene has actors). The cast always is. |
| `show_viewer` | The viewer's own body is drawn (default: when a shot is of them). |
| `quiet` | The world's own sounds are silent. |
| `music` | Music playing goes on under it (default: it stops). |
| `skippable` | Viewers may hold the key to skip (default true). |
| `set` | Solid parts the checker should know of: `[{"box": [front, right, up, front, right, up]}]`. Not drawn. |

## The cast

Each is one of:

| | |
|---|---|
| `"is": "subject"` | The real mob the scene is started on (`/cine play ... on <entity>`, `Films.play(entity, id)`). |
| `"is": "viewer"` | Whoever is watching. |
| `"nearest": "minecraft:villager"` | The real one nearest the anchor. |
| `"entity": "minecraft:pillager"` | An actor only this scene has. It can walk, look, fall; real bodies are moved by a `command` or their mod. |
| `"player": "Name"` | An actor with a player's skin, from a cast a mod has registered (`PlayerActor.cast`). |

| Field | |
|---|---|
| `at` | Where it stands (a place, below). For a real body: where the checker should take it to be. |
| `face` | Somebody's name, a place, or degrees from the scene's front (0). |
| `name`, `color` | Over its subtitles. Without a name, the mob's own. |
| `height`, `width`, `eyes`, `head` | Its size in blocks, eyes above its feet, chin to crown. Known for vanilla mobs and, in the game, for all; give `height` and `width` for a subject or a modded mob so the checker knows it. `head` for one not built like a person (shots are sized by the face). |
| `thing` | It has no face: framed by its middle. |

Actors only: `scale`; `nbt` (`"{Size:3}"`); `holding` (an item id); `wearing` (item ids); `light` (0 to 15, at least so lit); `ghost` (a colour: see-through and
glowing); `ground` (set down on the ground under it: default true unless it is placed `up` off it); `hidden` (until a `show`).

## Places

- `[front, right, up]`: blocks from the anchor, on the scene's own axes. The front is the way the subject faces, or the command's `rotated`.
- `"golem"`, or a part of them: `golem.eyes`, `golem.middle`, `golem.feet`, `golem.top` (`eyes`, `middle`, `feet`, `top`). `"anchor"` is the anchor.
- `{"from": "golem", "front": 2, "right": 0, "up": 1}`: off somebody, on their own facing.
- `{"world": [120, 64, -30]}`: a place in the world.

## Shots

| Field | |
|---|---|
| `on` | Who it is of. |
| `size` | `establishing`, `wide`, `full` (head to foot), `medium` (the default), `close`, `extreme`, `insert` (a thing), or the frame's height in blocks. |
| `angle` | Where the camera stands round them: `front` 0, `front_right` 35, `right` 90, `back_right` 145, `back` 180, `back_left` -145, `left` -90, `front_left` -35, or degrees (+ their right). Default 30. **Keep its sign from shot to shot**, or they turn round on the screen. |
| `tilt` | Degrees: + from below (power), - from above (small). |
| `place` | Where on the screen: `left`, `center`, `right`, or `[x, y]` from -1 to 1. Default: on a third, looking into the open side. |
| `lens` | Degrees of view; small is long. |
| `roll` | Degrees the horizon leans. |
| `with` | Somebody else, both in one frame, seen across. |
| `over` | Over this one's shoulder at `on`. The side keeps itself through a conversation; `shoulder`: `left` or `right` to choose. |
| `pov` | Through this one's eyes, at `on` or `look`. |
| `eye`, `look` | The camera put at a place, looking at one (or at `on`). |
| `path` | Keys the camera flies through: `[{"at": 0, "eye": place, "look": place, "lens": 50, "roll": 0, "ease": "..."}, ...]`, times from the shot's start, smooth unless a key has an `ease`. `even`: one speed all the way. |
| `move` | `still`, `push_in`, `pull_out`, `orbit_left`, `orbit_right`, `rise`, `sink`, `truck_left`, `truck_right`, `zoom_in`, `zoom_out`, `dolly_zoom`. `amount` 1 is a plain one. |
| `to` | Instead of a `move`: any of `size`, `angle`, `tilt`, `place`, `lens`, `roll` (or `eye`, `look`) as they are at the end of the shot. |
| `ease` | How the move goes: `inout` (default), `linear`, `in`, `out`, and the others of `Ease`. |
| `float` | The breath in every shot: 1; 0 is locked off. `handheld`: 0.1 a little, 0.5 a run. |
| `blend` | Ticks to ease in from the shot before, instead of a cut. |
| `free` | Let through walls and floors (an overhead, a crane). |
| `for` | How long. Left out: as long as its lines (or three seconds). |
| `name` | For the overlay and the checker. |
| `say` | A line, or a list of them, one after another: by whoever the shot is `on`. |
| `do` | What else happens in it. |
| `tags` | For the critic: `establishing`, `insert`, `reaction`, `dutch`, `dominant`, `locked`, `travel`, `see:<name>`, `break:<rule>` (docs/DIRECTING.md). |

## What happens

Each is `{ "<what>": ..., "at": time }`, from the start of its shot (default 0; `"end"`: its end). One thing to each `{ }`.

| | |
|---|---|
| `say` | Words in the subtitle bar. `by` somebody else of the cast; `offscreen` if they are not meant to be seen; `for` (default: as long as it takes to read). Without an `at` it waits for the line before it. |
| `voice` | A recorded line, `"bank.line"`: heard, subtitled from the lang file (or by its `say`), as long as the recording. |
| `sound` | A sound event. `volume` (over 1 carries farther), `pitch`; `where` (a place; without one it is heard everywhere). |
| `loop` | A sound held `for` a time: `volume`, `pitch`, `where`, faded `in` and `out`. |
| `title` | The boss card: the name, `under` it, `for` 90, `colors` `["#..", "#.."]` across the letters, `sting` (the thunder; default true). |
| `card` | A place's name, low left, with `small` over it. |
| `caption` | Words that float in the world at `where`. |
| `fade` | To `"black"` or `"clear"` (or 0 to 1), `over` 20. A scene whose first fade is `"clear"` starts black. |
| `flash` | A colour, `strength`, gone `over` 12. |
| `tint` | A wash of colour at a `strength`, `over` 20; `"none"` takes it off. |
| `vignette` | The dark edge, 0 to 1, `over` 20. |
| `fog` | A colour, closing in to `far` blocks (from `near`), at a `strength`, `over` 20; `"none"` lifts it. |
| `shake` | How hard (0.3 a step, 1 a blow), `for` 20. |
| `punch` | The lens jumps in this many degrees and settles: on a blow, a word. |
| `particles` | A particle, as `/particle` takes it. `where`, `count`, `spread`, `speed`; `for` a time, `every` so many ticks. |
| `walk` | An actor walks `to` a place (up to somebody, if it is somebody), `for` a time or at a stroll. |
| `turn` | An actor turns `to` a place, somebody, or degrees, `for` 10. |
| `look` | An actor's head follows this `to`; without a `to`, ahead. Until told, heads follow whoever speaks. |
| `swing`, `hurt` | An actor strikes; is struck. |
| `fall` | An actor goes down: `degrees` 90 (back; - forward), `over` 14. |
| `hide`, `show` | An actor is gone; is there. |
| `command` | A command, run once by the server at the anchor, `@s` the subject. On a skip too: what the scene does to the world is always done. |
| `event` | A name mods listen for: `Films.onEvent(name, ...)` on the server, `FilmScript.onEvent(name, ...)` on the client. |

## In the game

```
/cine play <film> [from <tick>]              where the command is run, its front the way it faces (execute positioned ... rotated ... run cine play)
/cine play <film> on <entity> [<players>]    about somebody, where they stand; to these players alone
/cine play <film> for <players>
/cine check <film> [<entity>]                the checker, here, against the blocks that are really there
/cine reload | films
/cine list | stop | pause | resume | step [ticks] | seek <tick> | view <id> | debug overlay|director|off
```

Operators (level 2), command blocks and datapack functions.

## In Java

The same scene, the same reader, the same mistakes told. `put` and `cue` write any field there is no call for.

```java
public static final Film WAKES = Films.register(Film.of("mymod:golem_wakes")
    .subject("golem", c -> c.name("The Gate Warden").height(2.7))
    .shot("golem").size("wide").move("push_in").seconds(4).fadeIn(20).card("The Old Gate", "Third watch")
    .shot("golem").size("close").say("Who wakes me?")
    .shot("golem").size("full").angle(-65).tilt(18).move("orbit_left").seconds(5).at(20).title("The Gate Warden", "").shake(0.7, 30)
    .build());

Films.play(golem, "mymod:golem_wakes");                                                       // about him, where he stands
Films.spec(level, "mymod:golem_wakes", pos, yaw, golem).ticker(...).onEnd(this::release).start();   // all a SceneSpec can do
```

`onEnd` always runs, a skip, a broken film and a stopping server included. For what a film cannot do (an effect of your own, a set piece), hang it on an
`event`, or write a `CineScript` or `Storyboard` (docs/CINEMATIC_ENGINE.md).

## A film's clock, and a drawer of your own

A `CineScript` that draws a film's set pieces asks it for its times: `film.shot("name")` and `film.line("bank.line")` are the ticks they begin at.
`python3 tools/cine.py track <file>` writes every tick's camera, places, washes and cues as JSON (`build/cine/<film>.track.json`), for a mod's own preview with
its real models, set and sounds. Groid World's: `GroidWorld/tools/film_preview.py`.

## What the checker does

It films the scene on a bare floor and has the critic look at every half tick: is the subject in the frame, is anything in front of them, do cuts jump, do
people change sides, are lines cut off, are shots too short, too long, all alike (docs/DIRECTING.md). Each finding names its shot, its tick and the field
that puts it right. `FAIL` is wrong; `WARN` is worth a look (`--strict` fails on it). A pass is not a good scene: **look at the pictures** (`frames`).

It cannot see light, textures, animation or the world's blocks (`/cine check` in the game sees the blocks).
