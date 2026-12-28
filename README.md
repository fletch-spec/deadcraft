# Deadcraft

Play as a Deadlock hero in a Minecraft city at night: Deadlock's movement, six heroes with their guns, melee and four abilities each, and a match of about 20 minutes against bots or up to five friends. Camps of mobs, four bosses, a soul urn, and items of both games. The last one standing wins.

**To play: the newest `Deadcraft-Setup.exe` is under [Releases](https://github.com/fletch-spec/deadcraft/releases); [docs/PLAYING.md](docs/PLAYING.md) says how to install, play and host.** To work on it: [docs/V1.md](docs/V1.md) for the plan to 1.0 and what came of each step, [docs/STATUS.md](docs/STATUS.md) for how it all works.

| | |
|---|---|
| **Heroes** | Celeste, Haze, Infernus, Abrams, Seven, Wraith: all 24 abilities, by the numbers in Deadlock's own files |
| **Maps** | The City, as large as Deadlock's map and our own layout; Floating Islands for a short match with one life |
| **Alone or together** | Bots that play heroes, in three strengths; 1 to 6 players on a world opened to friends or a dedicated server |
| **Tested** | By scripted players and bots, with two real clients and a made-up delay of 50 ms. Nobody has played 1.0 over a real distance yet |

Windows only. Players need Minecraft: Java Edition and their own Deadlock from Steam, which the looks and sounds are read from. Deadlock doesn't have to run.

## How it works

The server decides everything: it makes each hero's steps from the keys a player presses, flies the bullets, and counts what hits. A player's own game does the same steps at once, so moving feels immediate, and draws the heroes from files made on that PC from its own Deadlock.

```
 each player's PC                          host (a player's PC, or a server of its own)
┌──────────────────────────────┐        ┌──────────────────────────────────┐
│ Minecraft + fabric-client ◄──┼──TCP───┤ Minecraft server + fabric-server │
│   looks and sounds from the  │ keys → │   movement, fighting, the match, │
│   player's own Deadlock      │        │   creatures, bots                │
└──────────────────────────────┘        └──────────────────────────────────┘
```

There's an older way too, for one player: Deadlock itself moves Celeste in a Minecraft world, through [Deadworks](https://github.com/Deadworks-net/deadworks) and shared memory. It's paused, since Deadworks doesn't support the current Deadlock yet, and nothing above needs it.

Worlds stay plain Minecraft 26.3: no custom blocks, items, entities or dimensions.

## Layout

| Path | What |
|---|---|
| `fabric-client/` | Client mod, Minecraft 26.3: draws the heroes, the screen and the sounds; follows a Deadlock hero when there is one |
| `fabric-server/` | Server mod: the match, fighting, creatures, bots and maps (`/dhg`), on a dedicated server or a world opened to friends |
| `fabric-shared/` | The messages between the two mods, and Deadlock's movement, guns and abilities, compiled into both |
| `deadworks-plugin/` | C# Deadworks plugin: writes the hero's state and ability casts every tick |
| `protocol/` | The shared memory between the plugin and Minecraft: one schema, C# and Java made from it. [README](protocol/README.md) |
| `tools/setup/`, `make-release.ps1` | The players' installer, `Deadcraft-Setup.exe` |
| `tools/hero-export/` | A hero's model, animations and materials from your own Deadlock |
| `tools/play-together.ps1` | Several real clients play a match on one PC |
| `tools/play-build.ps1` | A build to play that stays as it is while work goes on |
| `tools/tune.py` | What came of matches bots played by themselves: length, winners, souls |
| `tools/arena-map/`, `make-arena-map.ps1` | A Minecraft arena into a Deadlock map |
| `tools/`, the rest | `get-deadworks.ps1` (pinned Deadworks), `run-server.ps1` (local Deadlock server), `compile-map.ps1` (empty map), `nbt-to-colliders.py`, `make-shortcuts.ps1` |
| `maps/`, `courses/`, `spikes/` | The empty Deadlock map, feel-test courses, a throwaway experiment |
| `deadworks.version`, `deadworks.sha256` | The Deadworks release we build against, and the checksum a download must match |
| `docs/` | [Playing](docs/PLAYING.md), [the plan to 1.0](docs/V1.md), [status](docs/STATUS.md), [the city](docs/CITY.md), [movement](docs/movement-test.md), [the older plan](docs/PLAN.md), and reports on earlier steps |

## Setting up to develop

For the game as it's played you need steps 1 to 3, then 10 and 11. The rest is for the older way, with Deadlock running.

1. Windows 11, Deadlock (Steam), Minecraft Java Edition.
2. .NET 10 SDK: `winget install Microsoft.DotNet.SDK.10`
3. JDK 25 (protocol reader and Fabric mods). Python 3.11+ (protocol generator, course converter).
4. Deadworks, pinned in `deadworks.version`. Download it and install it into Deadlock (this only adds files):
   ```
   .\tools\get-deadworks.ps1 -Install
   ```
5. Build the plugin (it deploys itself into Deadlock when Deadworks is installed):
   ```
   dotnet build deadworks-plugin
   ```
6. Host map, once. Needs CSDK 12 in `C:\_tools\Reduced_CSDK_12` (setup in [docs/feel-test.md](docs/feel-test.md)):
   ```
   .\tools\compile-map.ps1
   ```
7. Start a local server, then in Deadlock's console run `connect localhost:27067` and `fps_max 122` (Deadlock is hidden under Minecraft; uncapped it takes the GPU Minecraft needs):
   ```
   .\tools\run-server.ps1 -Map deadcraft_void
   ```
8. Watch the bridge live:
   ```
   protocol\java\gradlew -p protocol\java run
   ```
9. Dev Minecraft client (creative superflat world, then `/deadcraft` in chat):
   ```
   fabric-client\gradlew -p fabric-client runClient
   ```
10. Hero model, once per hero (Celeste is `unicorn`; writes to `%USERPROFILE%\Deadcraft\heroes`, or `%DEADCRAFT_HOME%\heroes` if set; never committed):
   ```
   dotnet run --project tools/hero-export unicorn   # or: all (six heroes)
   ```
   Then a build to play, with "Play Deadcraft" on the title screen as players have it. It stays as it is while work goes on:
   ```
   .\tools\play-build.ps1 -Name try
   out\play\try\Play.cmd
   ```
11. Tests: `dotnet test protocol/csharp/tests`, `dotnet test tools/arena-map/tests`, `protocol\java\gradlew -p protocol\java test`, `fabric-client\gradlew -p fabric-client test`, and for the match `fabric-server\gradlew -p fabric-server build runGameTest` (whole matches on a headless server; `DEADCRAFT_TESTS=stages` for one group). In a real client, from an empty game folder into a match: `tools\play-together.ps1 -First`. After editing the protocol: `python protocol/generate.py`.

Before a release: `tools\make-release.ps1` runs both mods' tests and builds the installer into `dist\`. Close-ups of every hero: `fabric-client\gradlew -p fabric-client runClientGameTest -Pportraits=all`.

## License

MIT. See [LICENSE](LICENSE) and [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md). Not affiliated with Valve or Mojang. No Valve files and no one else's maps are in this repo or the installer: hero files are made on each player's PC, from their own Deadlock.
