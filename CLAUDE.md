# Deadcraft

Play as a Deadlock hero in Minecraft: Deadlock's movement, guns and abilities, run by our own code on a Minecraft server; a night city with bosses, bots and items of both games. Deadlock doesn't run while playing. (The older way, where Deadlock's engine moves the hero, is paused.)

Read [docs/STATUS.md](docs/STATUS.md) first: it is the handoff (where it stands, how to run it, what Deadlock does and doesn't tell us, the protocol signals). README.md has the architecture and layout.

## Rules

- The server decides: it makes every step from the keys a client sends. Nothing a client claims is believed without a check.
- Deadlock's own numbers stay as they are; what matches need besides goes into `match/Balance`.
- The world must always reopen in a vanilla 26.3 server: no custom blocks, items, entities or dimensions.
- Hero exports (`.dchero`, `.dcfx`, textures, models) come from the player's own Deadlock install and are never committed.
- The shared-memory layout lives in `protocol/` (one schema, generated C# and Java bindings, golden fixture). Change the schema there and regenerate; bump the protocol version.
- Every C# project builds against the Deadworks release pinned in `deadworks.version`.

## Commands

```bash
tools/play-build.ps1 -Name try                    # a build to play: out/play/try/Play.cmd
fabric-server/gradlew -p fabric-server build runGameTest   # tests, and whole matches on a headless server (DEADCRAFT_TESTS=<group>)
fabric-client/gradlew -p fabric-client test
tools/play-together.ps1 -First                    # a real client, from an empty game folder into a match
dotnet run --project tools/hero-export all        # hero files from your install
tools/make-release.ps1                            # the installer, into dist/ (publishes nothing)
```

Logs of a real client: `logs/latest.log` in its game folder. The older way: `tools/run-server.ps1 -Map deadcraft_void`, `%TEMP%\deadcraft-plugin.log`.

## Status and gaps

1.0 is built and tested by bots and scripted clients; it is published only after the user's yes. What's left out or not tested is in [docs/V1.md](docs/V1.md) under Progress. Heavy melee steps still slide a little (issue #1).
