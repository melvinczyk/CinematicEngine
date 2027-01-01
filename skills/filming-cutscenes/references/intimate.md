# A scene carried by a face

What a well-made Minecraft short does (learned from one watched frame by frame: 49 s, one girl, a radio, snow), and the fields that do it here. Fields: `docs/SCENE_FILES.md`
(Actors who act). A whole one to start from: `cine.py new <file> lost_signal`.

## What it is made of

1. **Nearly all of it is one face, and it is held.** Takes of 3 to 9 s, close, a little from below, a long lens (30 to 36). The longest is on the worst line. Nobody cuts away to help.
2. **The eyes act, then the head, then the hand.** In a nine-second take: eyes drop, lids half shut, the head sinks, a hand comes to the mouth, the eyes come back up. One change at a time, each 0.4 to
   1 s apart. Write them as four or five `face` and `pose` cues at different ticks; never all on one tick.
3. **Hands have something to do.** A radio held near the mouth (`right_hand` to `{"from": "mira.mouth", ...}`), lowered when there is no answer, gripped. The prop is the other person.
4. **The other one is a voice** (`offscreen`, `through: "radio"`, another `color`). We watch who hears it. We see boots, a shoulder, never the face.
5. **One wide, first**, her small at the edge with a great deal of nothing beside her; and **one reveal, late**: a big soft head in the foreground and her tiny between the trees.
6. **Inserts are the punctuation**: the hand, the radio, the boots; 1.5 to 3 s (`part`).
7. **It ends on a cut, not a fade**: her last move, hard cut to black on a sound, the name (`words`, `image`), silence, and only the name fades.

## The look

`grade: "winter"` (or `night`, `memory`), `air: "snow"`, a `fog` of the sky's colour from 3 to about 30 blocks, `ratio` 2.2, `subtitles: "film"`, `hour: "afternoon"` (at dusk the faces go dark under an orange sky), a light `vignette`. Overcast: no
sun on the face. **The camera stands still**, or pushes in so slowly that nobody sees it (`amount` 0.25 to 0.5). No `handheld`, no `roll`, no `stepped`: the first version of this scene had all three, and was called laggy and "swaying all over the place". Keep the face the brightest thing in the frame.

## Poses

- Start from a name, then break its symmetry: one arm lower, the head leant 4 to 12 degrees, one knee out. A mirrored pose is a doll.
- `over` 8 to 14 for grief, 3 to 5 with `"ease": "out"` for a shock. `tremble` 0.4 to 0.8 in cold and sobs, 0 when they decide something.
- A hand brought to a face covers it from some angles. `frames` shows it: turn the camera to the other side, or lower the hand 0.2.
- `eye_size` 1.6 high and a `brow` a shade darker than the hair read at any size; one-pixel eyes do not show a lid.
- `crying` with `tears` 0.5 first, 1 only after the line that breaks them.

## As a video

`/cine video <film> 30` writes an .mp4 out of the game at the window's size, no frame dropped, shaders or not; `cine.py sound <file>` lays the sound under it. Judge the
acting in `cine.py clip` first, which draws the same bodies, faces, snow and grade in seconds.
