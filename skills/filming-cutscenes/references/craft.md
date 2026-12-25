# Craft: what makes a scene land

Learned scene by scene from a user who rejected scenes that had passed every automatic check. `docs/DIRECTING.md` has shots, cuts and camera moves; this is the rest.

## Pace

- **The pause is the drama.** After a line or an event that matters, hold 1 to 2.5 s in which nothing new starts: a face, a breath, the wind. "Too fast, no
  dramatic effect" always meant missing pauses, never slow shots. A long scene can still cut every 4 s on average: the pauses are filled with reactions.
- **Build-up in proportion.** The bigger the thing, the longer before we see it: a rumble, a shadow, heads turning, then it. Huge things arrive huge.
- **The climax is the slowest part**: slow motion, cutaways to those who love him, then the hit, then nothing new for a while (people still
  breathe and look). Only when the story stops time does everything stand.
- **Escalate by steps**: day for a second, night, then faster, then a flicker. One voice, then a few, then everybody.
- **Endings are gradual**: petals a few at a time, a note uncovered in two gusts, music that ends on a finished phrase with the band fading under the last picture.
- **Say a thing once.** A line about what we have been looking at for a minute is cut. Two pictures that look alike are one picture.

## Acting

- **Decide who he is and never break it.** A leader in control has few gestures, held long, half-closed lids, one brow, half a smile. Fidgeting, sweat, glances
  and quick arms read as nerves. Save the loss of control for the one moment it means something.
- **A power is caused by an act**: each strum turns more of him gold; the souls come because he asked. What simply appears "makes no sense".
- **Turns are acted**: weight, a heave, a hand that helps; never the whole body rotated on the spot. People walk, with steps; they do not slide.
- **Handing over**: seen coming, reached for, caught, weighed, reacted to. Nothing snaps into a hand. A hand holds what it holds through the whole clip.
- **Limbs keep their length.** Reach with the shoulder and the body, never by stretching. Instruments come off the face when the player is not playing.
- **Places hold across cuts**: same mark, same facing, unless we see him move. A character we left kneeling is still kneeling.
- **Follow-through on everything** (`DIRECTING.md` 8). Sync clips and actors so that no two people do the same thing on the same tick.

## Faces

- Emotion is **the features the face already has, moved**: lids, brows (height and tilt), eyes, mouth corners and opening. Never a repainted face or a new texture.
- The face is half of the line: a furious line on a smiling mouth is not furious. Look at a still of the face on the stressed word of every line.
- Eyes open on big lines, look at whoever is spoken to, close on grief. Lips follow the recorded words, on everybody who speaks or sings.
- Tears, sweat and blood move: they well up, run, drop. A still line on a cheek looks like paint.
- A background face needs a feeling as well, each its own, in the same direction.

## Voices

- Write for the ear: short, plain, how that person talks. Poetic and long gets "stupid"; "Don't cry. We'll be fine." stayed.
- Direct a take as an actor: the feeling, who to, which word carries it, where the breath is. Take many, choose by **delivery**: stressed word loud and long,
  phrases **falling at the end** (a rise sounds unsure), pauses where the thought turns. Then check the words by transcription, and the ending on the built file: the last
  syllable decays into silence, no added "hmm", nothing cut.
- Do not make a cloned voice do what it does badly (screams, spoken laughs, "no no no no"). Give the beat to a face, an action or a crowd.
- Names and foreign words said by somebody who speaks the language, in one piece.
- Trim the breath before the word, or mouth and cut come early. A line the user loves is never recorded again; to mend part of one, patch that part.

## Captions

- A caption appears as the words are said, phrase by phrase, never ahead: it must not give away a pause, a name or a joke.
- `CineSound.lineTyped` types at one even pace, through the pauses: for a line with a pause play the voice (`CineSound.voice`) and
  give each phrase its own `CineHud.say` at its word's time.
- Never over the eyes, never still up in the next shot, never beside a speech bubble that says the same.

## Music

- When music plays, somebody is seen playing it: strokes, breaths and lips on the recording's own beats; explain where it comes from (he asks for it).
- It starts and stops because of the story, on the beat (a count-in that is the song's own tempo). It never drops out under a climax or loops with a seam.
- Cut on phrases, fade under a finished phrase. Order, loudest first: the line, the music, the crowd or effects; test it on the mix, not on the files. Under a line the music comes down a little and is still
  clearly there (about a fifth; half was too much).
- The game's own background music is off for the scene.

## Sound

- **One sound for each thing seen to touch, land, break or appear**, and none for what does not: no whoosh on arms, no layered heartbeats, no footsteps for their own sake.
  180 effects in a scene made each worthless; nine left it dead.
- The big things get weight and length: a tail, a rumble before, the room answering after.
- A close sound far away is silent: a camera 170 blocks up hears nothing with a normal range. Set it by where the camera is.
- Silence is a sound: take the crowd and the wind away for the moment that needs it, and let one thing be heard. If a song is running, the song itself thins to one held
  note there; it is not switched off.
- How many: about one effect every 3 to 6 s outside a battle, bunched where things happen.

## Crowds

- The stands are full in every shot, and everybody moves: hopping, swaying, waving, each on a phase of their own. Never by stretching arms.
- They answer what he does, a moment late, spreading from the nearest. They roar **after** the word, never on it, and are quiet while he performs or speaks.
- Give one of them a shot: the first to stand up and call his name, then a few, then all.
- Sound follows the camera: close on frightened people, we hear them; on him, we do not.

## Light and effects

- The face is readable in every shot: a soft lamp by the camera on whoever the shot is of, **and on everybody beside them**, or the one without it looks like mud.
- An effect never hides what the shot is of. Rain, snow, smoke and glow are thinned until the actor reads. Light adds: it writes no depth.
- **Consequences stay**: broken walls, blood, scorched ground are there in every later shot. Damage nobody can see afterwards did not happen.
- When time stops, everything stops: fire, smoke, particles, animated blocks, cloth, sound. Check it as numbers: two frames apart, no pixel changed.
- A flash or a vision keeps the exact frame: only the world in it changes.
- Blood without gore: a clean cut, a whole face, blood that runs and stays.

## Comedy

- Played completely straight, simple beats elaborate, and it comes from what happens. No line explains it. Glasses out of nowhere beat a built-up gag.
