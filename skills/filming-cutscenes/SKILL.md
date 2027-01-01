---
name: filming-cutscenes
description: Use when making, changing, reviewing or testing a cutscene, boss intro, transformation, death scene, music number, credits or any staged character moment in a Minecraft mod or on the Cinematic Engine, or when a scene is called stiff, rushed, bland, underwhelming, badly acted, too loud, too dark, or looks different in the game than in its preview.
---

# Filming cutscenes

A scene is judged as a film: from one clip, moving, with its sound. It is good when each beat causes the next, the actors are alive, the big moments
are given time, and the game shows the same picture that was approved.

Read with it, in the Cinematic Engine's repository (this skill lives in its `skills/`): `docs/SCENE_FILES.md` (writing a scene), `docs/DIRECTING.md` (shots,
cuts, camera moves, what the checker measures). This skill is what neither of them can check.

- `docs/SHOT_COOKBOOK.md` (the engine's repository): what to film for a given moment, ready to paste. **Look the moment up before inventing a shot.**
- `references/live.md`: a scene of what really happens: a running fight, a finishing blow, players talking. **Read it before writing one.**
- `references/intimate.md`: a scene carried by a face: grief, a call, a confession, a teaser. Poses, eyes, hands, snow, grade. **Read it before writing one.**
- `references/craft.md`: pace, acting, faces, voices, captions, music, sound, crowds, light, effects. **Read it before writing the beats.**
- `references/building.md`: starting from nothing, film or Java, rigs, voices, songs, a scene in the middle of a fight. **Read it before the first asset or class.**
- `references/preview-and-game.md`: the offline preview, the checks, and every way the game has differed from it. **Read it before building the preview, and
  again before the first run in the game.**

## Script or live?

| | |
|---|---|
| The words, the acting or the timing matter; it is the same every time | A script (a film, or Java) |
| It is a fight, real players, or anything nobody can foresee | A live scene: a film with `"live"`, `references/live.md` |
| Real players on their marks, doing nothing of their own (a face-off, an arrival) | A script with `"is": "player"` parts |
| A boss's phase change in the middle of a fight | A script if the boss has an animation for it; else a live scene that is told of it (`signals`) |

## The order of work

1. **Read what is there**: every line, every state, the props that exist, the story notes. Never guess what a remark of the user's refers to.
2. **Beats on paper**, one line each: what we feel, what causes it, who reacts. Propose, with a pick for every open question. Build after the yes.
3. **One clock.** Lines are recorded first; beats are worked out from their real lengths; server, camera, clips, faces, captions, sounds and the preview all
   read those beats. No part has a number of its own.
4. **The offline preview**: the game's own camera, pose, face and effect code run on stand-ins and drawn to a video with the real sound.
5. **Check**: the engine's critic passes, the body and face checks pass, and you have looked at contact sheets of the whole scene and a strip of every action.
6. **Send one clip with sound.** Whatever plays back to back is one clip, its joins included. Say what was not checked.
7. **Notes**: change what was named, everything else stays as it was. Redraw, check, send. Repeat until the user says it is locked.
8. **Lock, then the game**: enter the scene the way a player does, film it, put its frames beside the preview's, fix every difference, film again.
9. **Write down** what was locked, what was rejected and why, and what only the game showed.

Steps 1 to 7 need no game. Stills are for you; the user gets the clip, whole, even while parts are rough. The one exception is looks: a new character, creature or costume is
shown as one sheet (front, side, face, beside a player for size) before it is animated.
The clip starts and ends with a second or two of what is on either side of the scene, so its joins are judged too.

## What each beat has

Fill this in for every beat before building it. An empty field is a beat that will be sent back.

| Field | |
|---|---|
| Feeling | one word |
| Cause | what somebody **does** that makes it happen (a transformation comes out of his playing, not out of the air) |
| Shot | who it is of, how big, what new thing it shows |
| Face | lids, brows, mouth, where the eyes look; what changes, and on which word |
| Body | wind-up, action, what is still moving after; what the hands touch |
| Answer | who or what reacts, and in which shot we see it |
| Sound | the one thing heard for each thing seen to touch, land or appear; what goes quiet |
| Pause | how long nothing new happens after it lands |
| Carries on | what is different from here to the end (a lost hat, blood, broken walls, the hour) |

## Finished means

- [ ] The feeling of every beat can be told with the sound off, and the story with the picture off
- [ ] Every big line and every big event has its pause and its reaction
- [ ] Nobody on screen is a statue, in the back rows too
- [ ] Lips, word, caption and cut fall on the same tick
- [ ] No arm or prop through a body, none over a face, nothing sliding, nothing snapping into a hand
- [ ] What was lost, broken or spilled is still so in every later shot and scene
- [ ] Locked parts are the same as when they were locked
- [ ] The game's frames match the preview's, shot by shot, in place, light and colour, after coming in the real way
