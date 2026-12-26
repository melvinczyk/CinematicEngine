# Cinematic Engine

Cutscenes for Minecraft Forge 1.20.1: write a scene as one JSON file (or in Java), have it checked and pictured without the game, play it with a command.

```json
{
  "cast": { "golem": { "is": "subject", "name": "The Gate Warden" } },
  "shots": [
    { "on": "golem", "size": "wide", "move": "push_in", "for": "4s" },
    { "on": "golem", "size": "close", "say": "Who wakes me?" }
  ]
}
```

```
/cine play mymod:golem_wakes on @e[type=iron_golem,limit=1]
```

- [Scene files](docs/SCENE_FILES.md): every field, the commands, the checker. Start here.
- [The engine](docs/CINEMATIC_ENGINE.md): scenes in Java, sound, audiences, debugging.
- [Directing](docs/DIRECTING.md): how to make a scene good, and the rules the checker holds it to.
- [Filming cutscenes](skills/filming-cutscenes/SKILL.md): the whole way of working, as a Claude skill: beats, preview, checks, the game.

Build: `./gradlew build` (Java 17). `./gradlew install` also puts the jar in the `libs/` of the mods checked out beside it.
