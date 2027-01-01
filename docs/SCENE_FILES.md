# Scene files

A cutscene as one JSON file: who is in it, its shots one after another, what happens in them. No Java, no build, no resource pack: the server sends
it to the viewers as it starts, and `/cine reload` reads an edited one at once.

## Five minutes

```bash
python3 tools/cine.py new   mypack/data/mymod/cine/golem_wakes.json          # from an example: boss_intro, conversation, place, faceoff, angles, lost_signal,
                                                                            # or a live one: live_fight, finishing_blow, meeting, party
python3 tools/cine.py check mypack/data/mymod/cine/golem_wakes.json          # what is wrong, and which field puts it right
python3 tools/cine.py frames mypack/data/mymod/cine/golem_wakes.json         # a picture of every shot
python3 tools/cine.py clip mypack/data/mymod/cine/golem_wakes.json           # all of it moving, with its sounds (.mp4)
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
| `ratio` | The picture's width to its height between the black bars: 2.2 is a cinema's, 1.78 none on most screens. Left out: the engine's own bars. |
| `subtitles` | `"named"` (default), or `"film"`: lines alone in the lower bar, leaning, in the speaker's `color`, with no name. |
| `font` | The font of its subtitles and `words`, from a resource pack (`"mymod:type"`). |
| `hour` | The hour its sky shows, whatever the world's: `dawn`, `morning`, `noon`, `afternoon`, `dusk`, `night`, `midnight`, or 0 to 24000. |
| `weather` | The same for the weather: `clear`, `rain`, `thunder`. |
| `stepped` | Its posed actors move in this many poses a second: stop motion. Under 20 it looks like lag to most people: only for a film that is about that look. |
| `live` | It films what really happens instead of playing a script: **A live scene**, below. |
| `set` | Solid parts the checker should know of: `[{"box": [front, right, up, front, right, up]}]`. Not drawn. |

## The cast

Each is one of:

| | |
|---|---|
| `"is": "subject"` | The real mob the scene is started on (`/cine play ... on <entity>`, `Films.play(entity, id)`). |
| `"is": "viewer"` | Whoever is watching. |
| `"is": "player"` | A real player, named as the scene starts (`/cine play ... with <player> <player>`, `Films.play(id, one, other)`): the parts are given in the file's order. |
| `"is": "given"` | The same, for anybody: a player or a mob. |
| `"nearest": "minecraft:villager"` | The real one nearest the anchor. |
| `"entity": "minecraft:pillager"` | An actor only this scene has. It can walk, look, fall; real bodies are moved by a `command` or their mod. |
| `"skin": "minecraft:entity/player/wide/alex"` | An actor made from a player skin, who can be posed and has a face: **Actors who act**, below. |
| `"player": "Name"` | An actor with a player's skin, from a cast a mod has registered (`PlayerActor.cast`). |

| Field | |
|---|---|
| `at` | Where it stands (a place, below). For a real body: where the checker should take it to be. |
| `face` | Somebody's name, a place, or degrees from the scene's front (0). |
| `name`, `color` | Over its subtitles. Without a name, the mob's own. |
| `height`, `width`, `eyes`, `head` | Its size in blocks, eyes above its feet, chin to crown. Known for vanilla mobs and, in the game, for all; give `height` and `width` for a subject or a modded mob so the checker knows it. `head` for one not built like a person (shots are sized by the face). |
| `thing` | It has no face: framed by its middle. |
| `optional` | A `player` or `given` part that may be left empty (live scenes only): shots of nobody are not taken, and a shot `with` several frames whoever is there. |

Actors only: `scale`; `nbt` (`"{Size:3}"`); `holding` (an item id); `wearing` (item ids); `light` (0 to 15, at least so lit); `ghost` (a colour: see-through and
glowing); `ground` (set down on the ground under it: default true unless it is placed `up` off it); `hidden` (until a `show`).

## Actors who act

An actor with a `skin` is a whole small puppet: elbows and knees bend, hands go where they are told, and, with `features`, eyes, lids, brows and mouth
move. It breathes, blinks, sways, walks and talks by itself; a `pose` or a `face` lays over that.
The camera knows where they will go in the whole shot: it does not follow a nod or a head that drops, and goes slowly after who really moves.

`skin` is a texture (`"mymod:textures/actors/mira.png"`, `"minecraft:entity/player/slim/kai"`) or `"@hero"`: the own skin of the real player in that part.
`slim`: three-pixel arms (known by itself for the game's own). `holding` and `off_hand`: item ids; `held_size` (1 as players hold it: 0.4 for something like a radio) and
`held_turn` (`[x, y, z]` degrees in the hand). What they wear is painted on the skin.

```json
"mira": { "skin": "minecraft:entity/player/slim/kai", "name": "Mira", "color": "#F4F1EA", "holding": "minecraft:echo_shard",
          "features": { "eyes": [[1, 3.7], [5, 3.7]], "eye_size": [2, 1.6], "iris": "#3F7F6A", "brow": "#8A6A30", "mouth": [3, 6, 2] } }
```

`features`, on the face's 8 by 8 pixels, from its top left: `eyes` (the corner of each, default `[[1, 4], [5, 4]]`), `eye_size` (default `[2, 1]`; 1.6 high
acts better), `white`, `iris`, `brow` (colours; `"brow": "none"`), `lid` (default: the skin's own), `mouth` (`[x, y, width]`; without one the skin's stays).

**`pose`**: `{ "pose": "mira", "as": "sit", "over": 10, "ease": "out" }`. `as` is a name, or a list laid one on the other (`["sit", "phone"]`). Each says only
the joints that make it, and the rest stay as they were; `stand` lets go of everything.
- Whole body: `stand`, `sit`, `sit_up`, `huddle`, `slump`, `kneel`, `kneel_one`, `crouch`, `lie`, `lie_face_down`, `hunch`, `proud`, `brace`.
- Arms: `arms_down`, `phone`, `radio`, `hand_to_mouth`, `cover_face`, `hug_self`, `arms_crossed`, `hands_on_hips`, `point`, `reach`, `wave`, `raise`, `cheer`, `plead`, `aim`, `shrug`.
- Joints, in degrees: `head`, `chest`, `body` are `[down or forward, turned to their right, leant to their right]`; `right_arm`, `left_arm`, `right_leg`, `left_leg` are
  `[raised forward, out to the side, turned in]`; `right_elbow`, `left_elbow`, `right_knee`, `left_knee` how far they bend; `lift`, blocks off the ground; `tremble`, 0 to 1 (cold, fear, sobs).
  `"free"` lets one go.
- `right_hand`, `left_hand`: a place the hand is brought to and kept at, whatever the body does: `"mira.mouth"`, `{"from": "mira.mouth", "front": 0.2}`, `"jun.right_hand"`.

Mob and `player` actors take the joints their model has (no elbows, knees or hands to a place).

**`face`**: `{ "face": "mira", "as": "crying", "over": 12 }`: `calm`, `sad`, `crying`, `afraid`, `shocked`, `angry`, `shouting`, `determined`, `pain`, `tired`,
`suspicious`, `happy`, `smirk`, `shut`; or, besides or instead: `lids` (1 shut), `squint`, `brows` (-1 down, 1 high), `slant` (-1 grief, 1 anger), `eyes_x`, `eyes_y`, `mouth`
(1 a shout), `smile` (-1 to 1), `tears` (0.5 they stand, 1 they run). The mouth moves by itself while they have a line.

## Places

- `[front, right, up]`: blocks from the anchor, on the scene's own axes. The front is the way the subject faces, or the command's `rotated`.
- `"golem"`, or a part of them: `golem.eyes`, `golem.middle`, `golem.feet`, `golem.top` (`eyes`, `middle`, `feet`, `top`, and `head`, `mouth`, `chest`, `right_hand`, `left_hand`: a posed actor's are where the pose has put them). `"anchor"` is the anchor.
- `{"from": "golem", "front": 2, "right": 0, "up": 1}`: off somebody, on their own facing.
- `{"world": [120, 64, -30]}`: a place in the world.

## Shots

| Field | |
|---|---|
| `on` | Who it is of. |
| `size` | `establishing`, `wide`, `full` (head to foot), `medium` (the default), `close`, `extreme`, `insert` (a thing), or the frame's height in blocks. |
| `part` | The shot is of this part of them (`right_hand`, `feet`, `mouth`...), as an insert: a hand on a radio, boots in the snow. `size` in blocks if the default is not it. |
| `angle` | Where the camera stands round them: `front` 0, `front_right` 35, `right` 90, `back_right` 145, `back` 180, `back_left` -145, `left` -90, `front_left` -35, or degrees (+ their right). Default 30. **Keep its sign from shot to shot**, or they turn round on the screen. |
| `tilt` | Degrees: + from below (power), - from above (small). |
| `place` | Where on the screen: `left`, `center`, `right`, or `[x, y]` from -1 to 1. Default: on a third, looking into the open side. |
| `lens` | Degrees of view; small is long. |
| `roll` | Degrees the horizon leans. |
| `with` | Somebody else, both in one frame, seen across; a list of names, or `"all"` the rest of the cast, for a group. |
| `over` | Over this one's shoulder at `on`. The side keeps itself through a conversation; `shoulder`: `left` or `right` to choose. |
| `pov` | Through this one's eyes, at `on` or `look`. |
| `eye`, `look` | The camera put at a place, looking at one (or at `on`). |
| `path` | Keys the camera flies through: `[{"at": 0, "eye": place, "look": place, "lens": 50, "roll": 0, "ease": "..."}, ...]`, times from the shot's start, smooth unless a key has an `ease`. `even`: one speed all the way. |
| `move` | `still`, `push_in`, `pull_out`, `orbit_left`, `orbit_right`, `rise`, `sink`, `truck_left`, `truck_right`, `zoom_in`, `zoom_out`, `dolly_zoom`; `crane_up`, `crane_down` (high and back, still looking at them); `spiral_in`, `spiral_out` (round and nearer, or farther); `reveal_left`, `reveal_right` (from beside them, where they are not yet seen, onto them); `whip_left`, `whip_right` (thrown onto them in a few ticks, then held). `amount` 1 is a plain one. |
| `style` | A kind of shot by name, for the fields you leave out: **Styles**, below. |
| `follow` | The camera keeps its side of them as they turn (behind a runner, before a walker) instead of its side of the scene. |
| `focus` | Who is sharp: what is nearer or farther goes soft. A `rack` passes it on. Not under a shader pack; the pictures do not show it. |
| `to` | Instead of a `move`: any of `size`, `angle`, `tilt`, `place`, `lens`, `roll` (or `eye`, `look`) as they are at the end of the shot. |
| `ease` | How the move goes: `inout` (default), `linear`, `in`, `out`, and the others of `Ease`. |
| `float` | The breath in every shot: 1; 0 is locked off. `handheld`: 0.1 a little, 0.5 a run, 1 a panic, as much of the picture in a close-up as in a wide. **Leave it out** unless the moment is a chase or a blow: a face is filmed from a tripod. |
| `blend` | Ticks to ease in from the shot before, instead of a cut. |
| `free` | Let through walls and floors (an overhead, a crane). |
| `for` | How long. Left out: as long as its lines (or three seconds). |
| `name` | For the overlay and the checker. |
| `say` | A line, or a list of them, one after another: by whoever the shot is `on`. |
| `do` | What else happens in it. |
| `tags` | For the critic: `establishing`, `insert`, `reaction`, `dutch`, `dominant`, `locked`, `travel`, `see:<name>`, `break:<rule>` (docs/DIRECTING.md). |

## Styles

`"style": "chase"` and the rest is filled in; any field you give wins. `{"on": "boss", "style": "loom"}` is a whole shot.

| | |
|---|---|
| `chase` | Behind and a little above, going where they go. |
| `lead` | Before them as they come, backing away. |
| `profile` | Side on, long lens: a walk, a stare. |
| `hero` | The whole body from below, edging in. |
| `loom` | Close and from far below on a wide lens: it is over us. |
| `small` | From high above: alone, beaten. |
| `overhead` | Straight down, turning. |
| `dutch` | The horizon leans: something is wrong. |
| `portrait` | A long lens close on the face, the world behind flattened. |
| `reveal` | Slides out from beside them. |
| `epic` | From behind and high, rising: them and where they are going. |
| `showdown` | For two (`with`): a long lens across both, pressed together. |

## A live scene

`"live": { }` makes the file a film of what **really happens**: a fight that is being fought, two players talking, a party walking in. Nobody knows what
will happen or how long it takes, so the shots are not in order: they are a **pool**, and the director picks. It takes a shot, holds it as long as it
is good, and cuts when something matters more; it turns a shot round when a wall, a tree or a body is in the way, keeps to its side of the line, does
not take the same one twice running, and comes back to the faces.

```json
{
  "live": { "control": "play", "until": ["death:boss"], "signals": ["phase"] },
  "cast": { "boss": { "is": "subject", "height": 2.7, "width": 1.4 }, "hero": { "is": "player" } },
  "shots": [
    { "on": "hero", "with": "boss", "size": "full", "for": "4s" },
    { "on": "hero", "style": "chase", "for": "4s" },
    { "when": "hurt:hero", "on": "hero", "size": "full", "tilt": -14, "for": "2.5s", "do": [ { "shake": 0.5 } ] },
    { "when": "phase", "on": "boss", "style": "loom", "for": "3s" },
    { "when": "death:boss", "on": "boss", "size": "full", "move": "pull_out", "for": "3s" }
  ]
}
```

| `live` | |
|---|---|
| `control` | `watch` (default): the players are held and cannot be hurt, and the world goes on. `play`: they go on moving and fighting, under the camera: they walk the way the picture faces, turn to what they fight, and see their health. |
| `until` | The moments that end it: `"death:boss"`, or a list. Without any, it ends when all has been `calm` for a while. |
| `at_least`, `at_most` | It is never shorter (3 s) or longer (20 s) than this. |
| `linger` | How long it goes on after what ended it (1.5 s): time for the last shot. |
| `calm` | How long nothing must happen for it to be calm (3 s). |
| `signals` | Moments of your own, told by a mod (`Films.signal(level, "phase", boss)`) or a command (`/cine signal phase <entity>`). |
| `chat` | What the cast type is said in the scene, as their lines. |
| `rehearse` | What the checker plays out: `fight`, `duel`, `talk`, `arrive`, `chase`. Left out, it is guessed from the moments. |

| A shot of it | |
|---|---|
| `when` | The moment it is for (or a list). `hurt` is anybody hurt, `hurt:boss` the boss. **Without a `when` it is for the time between**, and a live scene needs two or more of those. |
| `for` | The longest it is held. `least`: the shortest, whatever happens (default: by its size). |
| `weight` | How much it is liked beside the others (1). |
| `once` | It is taken once at most. |
| `replay` | It shows the last so many seconds again (up to 5), from its own angle, at a `speed` (0.4). Only in `watch`: what is happening now cannot be slowed. |

Moments, the greatest first: `death`, `end` (what ended it has happened: for the last shot), your own signals, `start`, `low` (under a third of their
health), `speaks`, `hurt`, `leap`, `near` (the first two of the cast come together), `strike`, `apart`, `calm`.

- **Shots have no clock of each other.** A `do` runs from the start of its shot, each time it is taken. A `command` or an `event` goes in the scene's `cues`,
  since each viewer has shots of their own; a cue `"at": "end"` comes when the action ends, and what is there has the `linger` to play out.
- **Real bodies only**: no actors.
- Viewers see the same cuts when they see the same fight; a slow connection may put one a little later.
- In `play`, leave them room to see: `full` and wider, from behind or the side, no fades, no title over the middle.

`/cine play mymod:fight on <boss> with <player>`. In Java, `Films.play("mymod:blow", victor, fallen)`, or with everything a `SceneSpec` has,
`Films.cast(Films.spec(level, id, pos, yaw, boss), id, List.of(player)).start()`.

### Rehearsing it

`cine.py check` plays a live scene out 40 times (`--runs`): other fighters' luck, open ground, pillars, a low room, trees. Each run is filmed by the same
director the game has, and the critic looks at all of it. It says for how much of the time something was wrong and in how many runs, how often each
shot was taken, whether the great moments were seen, and which run was worst; `frames` and `clip` show that one (`--seed N`: another).

- `--as chase`, `--ground trees`: only such runs.
- A shot taken `0.0 a run` is never used: its moment never comes, or others are always better (raise its `weight`).
- `/cine record <name> <seconds> <boss> <player>` writes a real fight down, with the blocks round it (`cine_takes/<name>.json` in the game's folder);
  `cine.py check <file> --take <that>` films it. This is the surest test of all: do it once the scene is nearly done.

## What happens

Each is `{ "<what>": ..., "at": time }`, from the start of its shot (default 0; `"end"`: its end). One thing to each `{ }`.

| | |
|---|---|
| `say` | Words in the subtitle bar. `by` somebody else of the cast; `offscreen` if they are not meant to be seen; `for` (default: as long as it takes to read). Without an `at` it waits for the line before it. |
| `through` | On a `say`, a `voice` or a `sound`: heard through a `radio`, a `phone`, a `wall`, `water`, or from `far`. |
| `voice` | A recorded line, `"bank.line"`: heard, subtitled from the lang file (or by its `say`), as long as the recording. |
| `sound` | A sound event. `volume` (over 1 carries farther), `pitch`; `through` (as for `say`); `where` (a place; without one it is heard everywhere). |
| `loop` | A sound held `for` a time: `volume`, `pitch`, `where`, faded `in` and `out`. |
| `title` | The boss card: the name, `under` it, `for` 90, `colors` `["#..", "#.."]` across the letters, `sting` (the thunder; default true). |
| `card` | A place's name, low left, with `small` over it. |
| `caption` | Words that float in the world at `where`. |
| `fade` | To `"black"` or `"clear"` (or 0 to 1), `over` 20. A scene whose first fade is `"clear"` starts black. |
| `flash` | A colour, `strength`, gone `over` 12. |
| `tint` | A wash of colour at a `strength`, `over` 20; `"none"` takes it off. |
| `vignette` | The dark edge, 0 to 1, `over` 20. |
| `fog` | A colour, closing in to `far` blocks (from `near`), at a `strength`, `over` 20; `"none"` lifts it. |
| `grade` | The picture's colours: `winter`, `night`, `dread`, `memory`, `golden`, `dream`, `noir`, `hell`, or `none`, at a `strength` (0 to 1), `over` 0. Or its parts: `saturation`, `contrast`, `exposure` (1 as it is), `warmth` (-1 blue, 1 amber), `lift` (raised blacks), `glow`, `grain`. |
| `air` | What falls or hangs in it: `snow`, `blizzard`, `ash`, `embers`, `dust`, `rain`, or `none`; `amount` 1, `wind` `[front, right]` in blocks a second, `over` 20. Where the camera is, in any biome. |
| `words` | Words in the middle of the screen, over a black one too: `size` (1 a subtitle's), `height` (-1 to 1), `color`, `in` 10, `out` 14, `for`. |
| `image` | A picture from a resource pack (a logo): `size` its share of the screen's height, and as `words`. |
| `pose`, `face` | How an actor holds themselves, and what their face shows: **Actors who act**. |
| `shake` | How hard (0.3 a step, 1 a blow), `for` 20. |
| `punch` | The lens jumps in this many degrees and settles: on a blow, a word. |
| `particles` | A particle, as `/particle` takes it. `where`, `count`, `spread`, `speed`; `for` a time, `every` so many ticks. |
| `walk` | An actor walks `to` a place (up to somebody, if it is somebody), `for` a time or at a stroll. |
| `turn` | An actor turns `to` a place, somebody, or degrees, `for` 10. |
| `look` | An actor's head follows this `to`; without a `to`, ahead. Until told, heads follow whoever speaks. |
| `rack` | The focus passes to this one of the cast, `over` 10 (the shot has a `focus` to begin with). |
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
/cine play <film> [on <entity>] with <entity> [<entities>]   its "player" and "given" parts, in the file's order
/cine signal <name> [<entity>]               a live scene here is told of it
/cine record <name> <seconds> <entity> [<entities>]   a real fight written down, for cine.py --take
/cine check <film> [<entity>]                the checker, here, against the blocks that are really there
/cine video <film> [on <entity>] [<fps>]     made into an .mp4 on your computer (run/cine_videos), picture by picture: no frame is dropped, whatever the shaders cost
/cine reload | films
/cine list | stop | pause | resume | step [ticks] | seek <tick> | view <id> | debug overlay|director|off
```

Operators (level 2), command blocks and datapack functions.

`/cine video` needs ffmpeg, the picture's size is the window's, and it runs at its own pace, silent; the film's `command`s are not run. Then
`python3 tools/cine.py sound <the .mp4>` lays its voices and sounds under it (`--assets DIR` for a mod's own).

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

Posed actors: `.puppet("mira", "minecraft:entity/player/slim/kai", r -> ...)`, and on a shot `.pose("mira", 10, "sit")`, `.face("mira", "crying", 12)`, `.grade("winter")`, `.air("snow", 1)`, `.words("LOST SIGNAL", 3, 60)`.
Real players and live scenes: `.player("hero")`, `.given("boss")`, `.live("play", "death:boss")`, and on a shot `.when("hurt:boss")`, `.style("loom")`.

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

It sees posed actors, their faces, the snow, the fog and the grade (in `frames` and `clip`) much as the game draws them, the skin too if the game or `--assets DIR` has it.
It cannot see light, other textures, animation or the world's blocks (`/cine check` in the game sees the blocks).
