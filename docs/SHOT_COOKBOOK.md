# Shot cookbook

What to film, by what the moment is. Each recipe is the `shots` of a film (docs/SCENE_FILES.md) as tested: paste it, change the names, then
`cine.py check` and `frames`, since your bodies and your ground are not these. In all of them `hero` and `foe` are two people facing each other about four
blocks apart, and `giant` is something twice their size behind `foe`.

Pick by the feeling first, and the shot second (docs/DIRECTING.md, 1). A good scene is mostly plain shots, well held, and **one** that nobody forgets.

| The moment | The one shot | Why it works | What ruins it |
|---|---|---|---|
| Somebody powerful arrives | `hero` or `loom`, from the height of those below | we look up at them | starting on the face: keep it back, feet or back first |
| Somebody is beaten | `small`, held, still | the ground is all round them | moving; music over it |
| It is bigger than we thought | a person `over` whose shoulder it stands, then `wide` with both | size needs something to be measured by | the big thing alone in the frame: it has no size |
| Two about to fight | `showdown`, then faces closer and closer, then wide | sizes step in, like breath held | both faces at the same side and height: keep the angles' signs opposite |
| A decision | `portrait`, nothing else moving | the eyes are the event | cutting before it is made |
| A blow lands | `punch` and `shake` on the tick, a flash at most | one thing for the eye, one for the body | shaking all the time: then nothing is a blow |
| The last blow | a `replay` in a live scene; then the one who struck it, quiet | we see what was too quick to see | more than one replay in a fight |
| Something is behind them | `rack` from the face to it | we know before they do | the two at the same distance: focus has nothing to do |
| Something was there all along | `reveal_left`, or `pull_out` from the face | the frame gives it away, not a cut | showing it in the shot before |
| Panic | `handheld` 0.3, `lead`, short shots | the camera is as lost as they are | handheld in a calm scene |
| A place | `epic`, a person small in it | we are going somewhere | an empty landscape for five seconds |
| Somebody breaks | one `close`, five to nine seconds, a hand, the eyes | we are let in, and not let out | cutting away when it gets hard |
| Somebody was watching | their head, huge and soft at the edge; her tiny, far off | she is alone, and she is not | showing their face |
| Alone, after | `wide` or `crane_up`, long, nothing happening | the scene breathes out | cutting to black on the last word |

## Somebody arrives

Kept back, then given whole, then the face. The name comes when we already want to know it.

```json
[
  { "on": "hero", "size": "wide", "angle": 150, "tilt": -6, "move": "push_in", "amount": 0.5, "for": "3.5s", "do": [ { "fade": "clear" } ] },
  { "on": "giant", "style": "hero", "for": "3s", "do": [ { "shake": 0.4, "for": 12, "at": 8 } ] },
  { "on": "hero", "size": "close", "angle": -24, "for": "1.6s", "tags": ["reaction"] },
  { "on": "giant", "size": "medium", "angle": 20, "tilt": 20, "move": "push_in", "for": "4s", "do": [ { "title": "The Gate Warden", "at": 16, "for": 56 } ] }
]
```

## The stare-down

The sizes step in and the shots get shorter; the wide at the end lets go. Their angles have opposite signs, so they look at each other across the cut.

```json
[
  { "on": "hero", "with": "foe", "style": "showdown", "for": "3.5s", "tags": ["establishing"] },
  { "on": "hero", "size": "medium", "angle": -32, "tilt": 14, "move": "push_in", "amount": 0.5, "for": "2.6s" },
  { "on": "foe", "size": "medium", "angle": 32, "tilt": 14, "move": "push_in", "amount": 0.5, "for": "2.2s" },
  { "on": "hero", "size": "extreme", "angle": -22, "for": "1.7s" },
  { "on": "foe", "size": "extreme", "angle": 22, "for": "1.5s" },
  { "on": "hero", "with": "foe", "size": "wide", "tilt": -8, "move": "push_in", "for": "3s" }
]
```

## Two people talk

The place, then over each shoulder, then nearer when it matters. The one who is told something gets the longest shot.

```json
[
  { "on": "hero", "with": "foe", "size": "full", "move": "push_in", "amount": 0.4, "for": "3.5s", "tags": ["establishing"] },
  { "on": "foe", "over": "hero", "size": "medium", "say": "You came back." },
  { "on": "hero", "over": "foe", "size": "medium", "say": "I said I would." },
  { "on": "foe", "size": "close", "angle": 26, "tilt": 4, "move": "push_in", "amount": 0.4, "for": "3.2s", "tags": ["reaction"] }
]
```

## The bad news

Nothing moves but the camera, and it hardly does. Then from far above.

```json
[
  { "on": "hero", "size": "full", "angle": 40, "for": "3s", "tags": ["establishing"] },
  { "on": "hero", "style": "portrait", "say": "All of them?", "for": "4s" },
  { "on": "hero", "style": "small", "move": "crane_up", "amount": 0.5, "for": "4.5s", "do": [ { "fade": "black", "at": 60, "over": 30 } ] }
]
```

## Something behind them

The focus tells us; they do not know yet.

```json
[
  { "on": "hero", "size": "full", "angle": -35, "for": "2.5s", "tags": ["establishing"] },
  { "on": "foe", "size": "medium", "angle": 22, "focus": "foe", "for": "3.5s", "do": [ { "rack": "giant", "at": 30, "over": 12 }, { "sound": "minecraft:entity.warden.heartbeat", "pitch": 0.6, "at": 30 } ] },
  { "on": "giant", "style": "loom", "for": "2.5s", "do": [ { "shake": 0.5, "at": 4 } ] },
  { "on": "hero", "with": "giant", "size": "wide", "tilt": 8, "for": "3s" }
]
```

## A voice on the radio

Two people who cannot see each other. Stay with the one who listens: the voice is `offscreen` and `through` the radio, and its lines land on her face. The
whole of it: `cine.py new <file> lost_signal`. Her and him with a `skin` (docs/SCENE_FILES.md, Actors who act), and in the film's `cues` a `grade`, `air`, a near `fog`.

```json
[
  { "on": "hero", "size": "close", "angle": -24, "tilt": 12, "lens": 34, "move": "push_in", "amount": 0.25, "tags": ["establishing"], "say": "Are you there?" },
  { "on": "hero", "part": "right_hand", "size": 0.85, "angle": -48, "tilt": -24, "lens": 36, "say": [ { "say": "Keep walking.", "by": "foe", "offscreen": true, "through": "radio" } ] },
  { "on": "hero", "size": "wide", "angle": -62, "place": [-0.6, -0.3], "move": "push_in", "amount": 0.3, "say": "Not without you." },
  { "on": "hero", "size": "close", "angle": -16, "tilt": 6, "lens": 30, "move": "push_in", "amount": 0.4, "for": "6s", "do": [ { "sound": "minecraft:block.sculk_sensor.clicking", "through": "radio", "at": 20 } ] }
]
```

## Somebody was watching

Boots first, then over their shoulder. The camera is put by `eye` off their head, so it stays at the edge; `focus` keeps her sharp and them soft.

```json
[
  { "on": "foe", "part": "feet", "size": 0.95, "angle": 40, "tilt": 4, "lens": 40, "for": "2.5s", "tags": ["establishing"] },
  { "on": "hero", "eye": { "from": "foe.head", "front": -0.6, "right": 0.62, "up": 0.05 }, "look": "hero.head", "focus": "hero", "lens": 40, "for": "3s", "tags": ["dominant", "see:foe"] }
]
```

## The whip

For a surprise or a joke: the camera is thrown from one to the other, as if it too had only just noticed.

```json
[
  { "on": "hero", "size": "full", "angle": -35, "move": "push_in", "amount": 0.4, "for": "2.5s", "tags": ["establishing"] },
  { "on": "foe", "size": "medium", "angle": 30, "move": "whip_right", "for": "2.2s", "do": [ { "sound": "minecraft:entity.player.attack.sweep", "pitch": 0.7 } ] },
  { "on": "hero", "size": "close", "angle": -26, "for": "1.8s", "tags": ["reaction"] }
]
```

# Filming what really happens

A live scene is not storyboarded; it is **staffed**. You give the director a camera team, and it sends one when something happens.

**The pool.** Think of five jobs, and write one or two shots for each:

1. **Where are we** (no `when`): `with` the other, `full` or `wide`. Without it nobody can follow a fight.
2. **Who are we with** (no `when`): `chase` or `over` the hero. The shot the player lives in; give it `weight` 1.5.
3. **What are they up against** (no `when`): the foe from below.
4. **What just happened** (`when` `hurt`, `low`, your signals): short, the result of it on a body.
5. **The one we waited for** (`when` `death`, `end`): `full` or wider, moving out, long.

**Two or three shots for the time between are too few, and ten are too many**: they are never seen twice and the scene has no face of its own. Five to ten in all.

**What makes it good**
- Write shots that are right **wherever** people stand: `full` and wider for anything that moves, `medium` for a stagger, `close` (and so `loom`, unless you give it a `size`) only for somebody who stands still.
- Leave `angle` out of `with` and `over` shots: the side is worked out from where they are.
- Not everything that happens deserves a cut. `hurt` in a fast fight comes twice a second: give its shots a `weight` under 1, or let only the hero's count.
- A mod knows what the engine cannot see (a second phase, a parry, a stolen crown). Tell it: `Films.signal(...)`. One signal filmed well is worth ten hits.
- `once` on anything that is a surprise. The second time it is a habit.
- Slowness is a `replay`, and a replay is an ending. One in a scene, on the blow that mattered, then hold on who is left.

**Watch or play?** Under `watch` the players are spectators of themselves: right for under about ten seconds, or where nobody is being fought (a talk, an arrival, the
moment after a death). Under `play` they must still win: keep the hero in the frame and the foe findable, `full` or wider, cuts three seconds apart, and never
a face for its own sake. A whole fight under the camera tires people; use it for a phase, a last stand, twenty seconds.

**Players are not actors.** They stand with their backs to each other, jump, and look at the floor. For a meeting or a face-off, have your mod or a command put them on
their marks first (`tp` with a rotation) and film them with `watch`. A player's part may be empty: `optional`. Never make a joke of a real player who did not
ask for it, and give whoever is not in the scene the choice: `"audience": "listed"`.

**How to know that it is good**
1. `cine.py check`: PASS, and look at how often each shot was taken and at what share of great moments was seen.
2. `cine.py frames --seed 0`, `1`, `2`, and the worst: could you tell somebody what happened from the pictures alone?
3. `cine.py clip`: does it cut like a heartbeat, or like a fan? Longer `for` and `least`, fewer `when`.
4. `/cine record` a real fight and `check --take` it: real players are ruder than any rehearsal.
