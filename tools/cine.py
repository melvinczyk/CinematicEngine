#!/usr/bin/env python3
"""Scene files, checked and pictured without the game (about a second a run).

  cine.py check  <file or folder>...   what is wrong with them, and which field puts it right
                 --brief               findings only;  --strict: warnings fail it too
  cine.py frames <file or folder>...   a picture of every shot (its start, middle and end); --out DIR (default build/cine)
  cine.py clip   <file or folder>...   the whole of it moving, with its sounds where they can be found (.mp4; needs ffmpeg); --out DIR
  cine.py sound  <video.mp4>...        lays a scene's sounds under a video made of it in the game (/cine video); --assets DIR for a mod's own
  cine.py track  <file or folder>...   every tick's camera, places and cues as JSON, for a mod's own drawer; --out DIR
  cine.py new    <file> [example]      starts one from an example: boss_intro (default), conversation, place, faceoff, angles,
                                       live_fight, finishing_blow, meeting, party, lost_signal

A live scene ("live": { }) is rehearsed: played out many times, each time differently, and every run is checked. What is pictured is the worst run.
                 --runs N              how many (40);  --seed N: picture this run;  --take FILE: a fight recorded in the game (/cine record)
                 --as fight|duel|talk|arrive|chase;  --ground open|pillars|room|trees

Recorded lines ("voice") take their lengths from the voice banks beside the file (.../resources/assets/<ns>/voice); --assets DIR adds another
resources folder. It ends with 0 when all is well, 1 when something is not. Needs Java 17. The fields: docs/SCENE_FILES.md.
"""
import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def java_home():
    if os.environ.get("JAVA_HOME"):
        return os.environ["JAVA_HOME"]
    if sys.platform == "darwin":
        r = subprocess.run(["/usr/libexec/java_home", "-v", "17"], capture_output=True, text=True)
        if r.returncode == 0:
            return r.stdout.strip()
    return None


def classpath(env):
    """The engine's classes, built again if its source is newer."""
    cp = ROOT / "build" / "cine.classpath"
    newest = max(p.stat().st_mtime for d in ("src/main/java", "src/main/resources") for p in (ROOT / d).rglob("*") if p.is_file())
    if not cp.exists() or cp.stat().st_mtime < newest:
        print("building the engine first...", file=sys.stderr)
        gradle = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
        r = subprocess.run([str(gradle), "-q", "cineClasspath"], cwd=ROOT, env=env, capture_output=True, text=True)
        if r.returncode:
            sys.exit(r.stdout + r.stderr)
        cp.touch()
    return cp.read_text()


def main():
    args = sys.argv[1:]
    if len(args) < 2 or args[0] not in ("check", "frames", "clip", "track", "new", "sound"):
        sys.exit(__doc__)
    roots = []
    while "--assets" in args:
        i = args.index("--assets")
        roots.append(Path(args[i + 1]).resolve())
        del args[i:i + 2]
    for a in args[1:]:
        for p in [Path(a).resolve(), *Path(a).resolve().parents]:
            if (p / "assets").is_dir() and p not in roots:
                roots.append(p)
    if args[0] == "sound":
        for a in args[1:]:
            score(Path(a).resolve(), roots)
            print(a)
        return
    voices = sorted({v.parent.name for r in roots for v in r.glob("assets/*/voice")})
    env = dict(os.environ)
    home = java_home()
    if home:
        env["JAVA_HOME"] = home
    java = str(Path(home) / "bin" / "java") if home else "java"
    cp = os.pathsep.join([classpath(env), *map(str, roots)])
    cmd = [java, "-Xshare:auto", "-XX:TieredStopAtLevel=1", "-Dlog4j2.level=ERROR", "-Dterminal.jline=false", "-Dterminal.ansi=false", "-cp", cp, "com.groid.cine.film.CineTool", *args]
    if voices:
        cmd += ["--voices", ",".join(voices)]
    if args[0] != "clip":
        sys.exit(subprocess.run(cmd, env=env).returncode)
    r = subprocess.run(cmd, env=env, stdout=subprocess.PIPE, text=True)
    for line in r.stdout.splitlines():
        if line.startswith("clip "):
            line = line[5:]
            score(Path(line), roots)
        print(line)
    sys.exit(r.returncode)


def vanilla():
    """The game's own sounds, from the assets ForgeGradle or the launcher has downloaded: {event: file}."""
    for home in (Path.home() / ".gradle/caches/forge_gradle/assets", Path.home() / "Library/Application Support/minecraft/assets", Path.home() / ".minecraft/assets",
                 Path(os.environ.get("APPDATA", "-")) / ".minecraft/assets"):
        listed = home / "indexes" / "5.json"    # 1.20.1's
        if not listed.is_file():
            continue
        has = json.loads(listed.read_text())["objects"]
        where = lambda k: home / "objects" / has[k]["hash"][:2] / has[k]["hash"] if k in has else None
        table = where("minecraft/sounds.json")
        if not table or not table.is_file():
            continue
        events, found = json.loads(table.read_text()), {}
        for name, e in events.items():
            first = (e.get("sounds") or [None])[0]
            if isinstance(first, dict) and first.get("type") == "event":
                first = (events.get(first["name"].split(":")[-1], {}).get("sounds") or [None])[0]
            path = first.get("name") if isinstance(first, dict) else first
            file = where(f"minecraft/sounds/{path.split(':')[-1]}.ogg") if path else None
            if file:
                found["minecraft:" + name] = file
        return found
    return {}


# what the game's filters leave of a sound (CineSound.left), near enough
THROUGH = {"radio": ",highpass=f=500:p=2,lowpass=f=2800:p=2,acrusher=bits=9:mix=0.25", "phone": ",highpass=f=300:p=2,lowpass=f=3400:p=2", "wall": ",lowpass=f=420:p=2,volume=0.7",
           "water": ",lowpass=f=260:p=2", "far": ",lowpass=f=1200,volume=0.4"}


def score(clip, roots):
    """Lays the sounds of a clip under it: those whose files are in the resources known here (a voice bank's lines, a mod's own sounds) or are the game's."""
    listed = Path(str(clip) + ".sounds.json")
    heard = json.loads(listed.read_text())
    index = vanilla()
    for r in roots:
        for f in r.glob("assets/*/sounds.json"):
            ns = f.parent.name
            for name, e in json.loads(f.read_text()).items():
                first = (e.get("sounds") or [None])[0]
                path = first.get("name") if isinstance(first, dict) else first
                if path:
                    n, _, p = path.rpartition(":")
                    index[f"{ns}:{name}"] = r / "assets" / (n or ns) / "sounds" / (p + ".ogg")
    use, missing = [], set()
    for h in heard:
        ids = [h["id"]] if not h["voice"] else [k for k in index if k.split(":", 1)[1] == "voice." + h["id"].split(":")[-1]]
        file = next((index[i] for i in ids if i in index and index[i].is_file()), None)
        if file:
            use.append((h, file))
        else:
            missing.add(h["id"])
    if missing:
        print("not heard in the clip (their files are not here): " + ", ".join(sorted(missing)), file=sys.stderr)
    if not use:
        listed.unlink()
        return
    cmd, mix = ["ffmpeg", "-y", "-loglevel", "error", "-i", str(clip)], []
    for i, (h, file) in enumerate(use):
        cmd += ["-i", str(file)]
        long = THROUGH.get(h.get("through"), "") + (f",atrim=0:{h['ticks'] / 20}" if h["ticks"] else "")
        mix.append(f"[{i + 1}:a]aresample=44100,asetrate={int(44100 * h['pitch'])},aresample=44100{long},volume={h['volume']},adelay={h['at'] * 50}:all=1[s{i}]")
    mix.append("".join(f"[s{i}]" for i in range(len(use))) + f"amix=inputs={len(use)}:normalize=0,alimiter=limit=0.95,apad[a]")
    done = clip.with_suffix(".sound.mp4")
    if subprocess.run([*cmd, "-filter_complex", ";".join(mix), "-map", "0:v", "-map", "[a]", "-c:v", "copy", "-c:a", "aac", "-shortest", str(done)]).returncode == 0:
        done.replace(clip)
        listed.unlink()


if __name__ == "__main__":
    main()
