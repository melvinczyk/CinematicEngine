#!/usr/bin/env python3
"""Scene files, checked and pictured without the game (about a second a run).

  cine.py check  <file or folder>...   what is wrong with them, and which field puts it right
                 --brief               findings only;  --strict: warnings fail it too
  cine.py frames <file or folder>...   a picture of every shot (its start, middle and end); --out DIR (default build/cine)
  cine.py track  <file or folder>...   every tick's camera, places and cues as JSON, for a mod's own drawer; --out DIR
  cine.py new    <file> [example]      starts one from an example: boss_intro (default), conversation, place

Recorded lines ("voice") take their lengths from the voice banks beside the file (.../resources/assets/<ns>/voice); --assets DIR adds another
resources folder. It ends with 0 when all is well, 1 when something is not. Needs Java 17. The fields: docs/SCENE_FILES.md.
"""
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
    if len(args) < 2 or args[0] not in ("check", "frames", "track", "new"):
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
    sys.exit(subprocess.run(cmd, env=env).returncode)


if __name__ == "__main__":
    main()
