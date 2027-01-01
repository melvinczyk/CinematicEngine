# Live scenes

A live scene films what really happens, while it happens. You do not write what comes after what: you write the shots a good camera team would have ready,
and say what each is for. Fields: `docs/SCENE_FILES.md` (A live scene). Shots and pools: `docs/SHOT_COOKBOOK.md`, second half.

## The order of work

1. **One sentence**: whose scene is it, and what moment is everybody waiting for? That moment is the `until` and has the best shot. Everything else serves it.
2. **Watch or play?** Under ten seconds, or nobody is fighting: `watch`. Otherwise `play`, and then the player must be able to win with this camera.
3. Start from the nearest example: `cine.py new <file> live_fight | finishing_blow | meeting | party`.
4. The pool: where we are, who we are with, what they face, what just happened, the one we waited for. Five to ten shots.
5. `check` (40 runs). Put right the FAILs; then read the table of how often each shot was taken: 0.0 is a shot nobody will see.
6. `frames` of the worst run and of three others, then `clip` one of them. Look.
7. In the game with real opponents: `/cine play <film> on <boss> with <player>`; `/cine record` the fight, and `check --take` it. Then once with somebody who has not seen it.

## What goes wrong, and what to change

| Seen | Change |
|---|---|
| It cuts like a fan | fewer shots with `when: hurt` or `strike`, or their `weight` under 1; a longer `least` |
| It never cuts to the big moment | the signal is not told (`/cine signal` by hand proves the shot), or its name is not in `signals` |
| One shot over and over | the others are worse on this ground: a size up, or no fixed `angle` |
| People run out of the frame | a size up; `follow` or `chase`; no long lens on anybody who runs |
| The player cannot fight | `wide` and `full` only, `over` and `chase` weighted up, faces out |
| It ends before anything is felt | a longer `linger`, and a shot for `end` |
| The death shot is of empty ground | the game takes a body away a second after it dies: `pull_out` to who is left, or film the victor; a boss with a death of its own stays |
| It never ends | an `until` that can fail to come: `at_most` is the net; give it a shot for `end` that fits both endings |
| The replay shows nothing | it was started late: start the scene in the death event itself, not a second after |
| The replay slides or its animation is wrong | a model that animates itself by the clock: keep that replay short and wide, or film the victor instead |
| Two players, one of them held against their will | `"audience": "listed"`, and ask first |

## What a pass does not tell

The rehearsal's fighters are boxes that run, strike and fall. It knows nothing of how your boss's attacks look, how big its wings are, or what its arena has on the walls. Give `height` and `width`
that take in the whole body, and always finish with a recorded fight and with your eyes.
