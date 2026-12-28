# Deadcraft

Minecraft Hunger Games with Deadlock's machines, statues and item roll, on the way to playing it as Deadlock heroes. For 1 to 6 friends on one Minecraft Java server.

**To play or host: [docs/PLAYING.md](docs/PLAYING.md).** To work on it: [docs/PLAN.md](docs/PLAN.md) for what's next, [docs/STATUS.md](docs/STATUS.md) for how the Deadlock side works.

## Where it stands (v0.2.6, December 2026)

| | |
|---|---|
| **Works** | A whole match on plain Minecraft: glide in, break golden statues and Sinner's Sacrifice machines, pick one of three items from Street Brawl's roll, closing border, a winner. Tested with scripted players; friends are next. |
| **Works, no items** | The same match with chests in place of machines (`/dhg play heroes`), fought with the same guns. In both, everyone is Celeste, Haze, Infernus, Abrams, Seven or Wraith. |
| **Works, one player** | Celeste moved by Deadlock itself in a Minecraft world, with her abilities, gun and effects. Paused: Deadworks, which it runs on, doesn't support the current Deadlock yet. |
| **Being tested** | Deadlock's movement in Minecraft without Deadlock running, in a world of your own, on a server and in a match, checked by the server: `/dhg course` ([how and why](docs/movement-test.md)). In a match, the six heroes' guns, melee, parry and health, their four abilities and 16 levels. A night city of our own (`/dhg map city`) with camps of mobs, four bosses, a soul urn, crates and pickups. A match there: coming back after a fall until minute 8, then the border; Deadlock's items from the roll; and bots that play all of it, in three strengths: `/dhg bots 5 hard`. Not in a release yet. |
| **Not yet** | Minecraft's weapons and armour mixed with Deadlock's items, and a match that goes from boss to boss ([the plan](docs/V1.md), stage 6). |

Windows only. Players need Minecraft: Java Edition and their own Deadlock from Steam, which the looks are read from.

## How it works

**Today (v0.2).** Minecraft does everything. The server mod runs the match and tells each client where the machines and statues are, what the roll offers and who plays which hero; the client mod draws them.

```
 each player's PC                          host
┌──────────────────────────────┐        ┌──────────────────────────────────┐
│ Minecraft + fabric-client ◄──┼──TCP───┤ Minecraft server + fabric-server │
│   looks made from the        │        └──────────────────────────────────┘
│   player's own Deadlock      │
└──────────────────────────────┘
```

**The goal (v1.0).** One Deadlock server, on the same machine as the Minecraft server, decides movement, hits, abilities and health. Minecraft supplies the world, the chests, the border and the picture.

```
 each player's PC                                host
┌─────────────────────────────┐        ┌──────────────────────────────────┐
│ Deadlock client (unmodified)├──UDP──►│ Deadworks server + our plugin    │
│                             │        │        │ shared memory           │
│ Minecraft + fabric-client ◄─┼──TCP───┤ Minecraft server + fabric-server │
└─────────────────────────────┘        └──────────────────────────────────┘
```

Worlds stay plain Minecraft 26.3: no custom blocks, items, entities or dimensions.

## Layout

| Path | What |
|---|---|
| `fabric-client/` | Client mod, Minecraft 26.3: draws the heroes, and follows a Deadlock hero when there is one |
| `fabric-server/` | Server mod: the match (`/dhg`), on a dedicated server or a world opened to friends |
| `fabric-shared/` | The messages between the two mods and Deadlock's movement, compiled into both |
| `deadworks-plugin/` | C# Deadworks plugin: writes the hero's state and ability casts every tick |
| `protocol/` | The shared memory between the plugin and Minecraft: one schema, C# and Java made from it. [README](protocol/README.md) |
| `tools/setup/`, `make-release.ps1` | The players' installer, `Deadcraft-Setup.exe` |
| `tools/hero-export/` | A hero's model, animations and materials from your own Deadlock |
| `tools/play-together.ps1` | Several real clients play a match on one PC |
| `tools/play-build.ps1` | A build to play that stays as it is while work goes on |
| `tools/maps/` | Where players start on the maps we play (never the maps themselves) |
| `tools/arena-map/`, `make-arena-map.ps1` | A Minecraft arena into a Deadlock map |
| `tools/`, the rest | `get-deadworks.ps1` (pinned Deadworks), `run-server.ps1` (local Deadlock server), `compile-map.ps1` (empty map), `nbt-to-colliders.py`, `make-shortcuts.ps1` |
| `maps/`, `courses/`, `spikes/` | The empty Deadlock map, feel-test courses, a throwaway experiment |
| `deadworks.version`, `deadworks.sha256` | The Deadworks release we build against, and the checksum a download must match |
| `docs/` | [Playing](docs/PLAYING.md), [plan](docs/PLAN.md), [status](docs/STATUS.md), and reports on earlier steps |

## Setting up to develop

Only the Hunger Games part? You need steps 1 to 3, then 10 and 11. The rest is for the Deadlock side.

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
   Hunger Games match, in a **new** world (it becomes a match world: starting one empties players' inventories). Accept the EULA in `fabric-server/run/eula.txt` after the first run, then type `dhg arena build` in the server console. Players click a hero and "I'm ready" in chat; `/dhg start` starts without waiting. To look round alone, use `runClient` instead: make a creative world with commands on, then `/dhg arena build` and `/dhg start`.
   ```
   fabric-server\gradlew -p fabric-server runServer
   ```
11. Tests: `dotnet test protocol/csharp/tests`, `dotnet test tools/arena-map/tests`, `protocol\java\gradlew -p protocol\java test`, `fabric-client\gradlew -p fabric-client test`, and for the match `fabric-server\gradlew -p fabric-server build runGameTest`. After editing the protocol: `python protocol/generate.py`.

Before a release: `tools\make-release.ps1` runs both mods' tests and builds the installer into `dist\`. Close-ups of every hero: `fabric-client\gradlew -p fabric-client runClientGameTest -Pportraits=all`.

## License

MIT. See [LICENSE](LICENSE) and [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md). Not affiliated with Valve or Mojang. No Valve files and no one else's maps are in this repo or the installer: hero files are made on each player's PC, from their own Deadlock.
