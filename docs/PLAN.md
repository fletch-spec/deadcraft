# Plan to 1.0: Deadcraft Hunger Games

Written 2026-12-26. Goal: a v1.0 release on GitHub to share with friends. A traditional Minecraft hunger games match, played as Deadlock heroes (6 for v1), with Deadlock items in the chests.

[STATUS.md](STATUS.md) says how the current singleplayer build works. Where the two disagree about multiplayer, this file is newer.

## Decided

- **Players:** 1 to 6 per match. A match must also start with one player, for testing.
- **Heroes:** Celeste, Haze, Infernus, Abrams, Seven, Wraith.
- **Chests:** Deadlock items only.
- **Arena:** Golden Gorge by DoctorChosen for playing with friends (2026-12-26; all rights reserved, so each host downloads it and it is never in the repo or a release), and the plain test arena. Nobody breaks or places blocks.
- **Ping:** friends live in the same area; assume 20 to 50 ms to the host.
- **Repo:** stays public.
- **Deadworks:** install the first release that supports the installed Deadlock build (approved 2026-12-26).

**One shared Deadlock server** (2026-12-26). Every player's Deadlock joins the host's Deadworks server, instead of each player running their own.

```
 each player's PC                                host's PC
┌─────────────────────────────┐        ┌──────────────────────────────────┐
│ Deadlock client (unmodified)├──UDP──►│ Deadworks server + our plugin    │
│                             │        │        │ shared memory           │
│ Minecraft + fabric-client ◄─┼──TCP───┤ Minecraft server + fabric-server │
└─────────────────────────────┘        └──────────────────────────────────┘
```

- **Deadlock decides:** movement, hits, abilities, stuns, item effects, health and death.
- **The Minecraft server decides:** chests, the border, the match, and who sees what. It places players where Deadlock says they are, so it never trusts a client's movement (this settles issue #4).
- **Friends install:** the Minecraft mod, the Deadlock map file, and a hero export from their own Deadlock. No Deadworks, plugin or .NET.

**Cost:** a player's own hero is drawn about one round trip late. Looking around stays instant (raw mouse). Stage 1 tests whether that feels acceptable. The fallback is a local server per player with stand-in targets, which needs damage and every status effect copied between servers.

## What has to change in today's code

| Today | Shared server |
|---|---|
| The plugin bridges the first human only (`FindHero`) | Every hero, keyed by player |
| Shared memory goes to the Minecraft client | It goes to the Minecraft server, which sends packets to clients |
| The hero is anchored to wherever the player stands; recentring moves the world | One fixed offset for everyone; no recentring |
| Colliders follow one player, 12 blocks around | Arena collision compiled into the Deadlock map; a small collider pool for doors and the like |
| `HeroRenderer` and its animator are static: one hero | One animator per visible hero |
| About 0.7 ms of CPU skinning per hero per frame | GPU skinning, and less detail far away |
| `MobDamage` traces shots in Minecraft | Deadlock's own hits between heroes; Minecraft draws them |

## Stages

Each stage ends in something playable.

### v0.1, before Deadworks: heroes and fists
Added 2026-12-26 while Deadworks catches up: friends connect, see each other as heroes and play a match with their fists. [PLAYING.md](PLAYING.md) is what they read.

- **Drawing:** the server tells every client who plays which hero (`fabric-shared/`, `HeroNews`); the client draws them all (`PlayerHeroes`), animated from how they move in Minecraft (`PlayerMotion`: run, jump, crouch, fall, punches). A hero whose files are missing stays a Minecraft player.
- **Any map:** a small file in the world's folder names start spots, chests, border and lobby (`Layout`, `tools/maps/`).
- **Hosting:** `/dhg host <names>` opens a single-player world on port 25565 to those names only. No separate server.
- **Install:** `Deadcraft-Setup.exe` (`tools/setup`, built by `tools/make-release.ps1`): Fabric, Fabric API and the mod in a launcher installation of its own, then the hero files from the player's own Deadlock. A map's `.zip` dropped on it sets up a host.
- **Test:** `tools/play-together.ps1` starts real clients on one PC that join, fight to a knockout, and turn away someone uninvited.

**Done when:** three people on three PCs have played it.

### 1. Running again, and the feel test
- Move to the first Deadworks release that supports the installed Deadlock build. v0.5.6 refuses build 6965. In a static scan v0.6.9 lacks `CreateAndRegisterAbility` and matches `GetAbilityBySlot` twice.
- Retest Celeste in singleplayer.
- Log Deadworks' `AnimGraph` parameters for the hero every tick, next to our animator's own state.
- **Feel test:** play with `/deadcraft delay 60`, then `100` (`0` goes back to adaptive). The number is the whole delay: the usual 18 to 60 ms plus 20 to 50 ms of ping, so about 40 to 110 (100 is the most it takes).
- One time-limited try at reading finished poses from the server.

**Done when:** Celeste plays as in October, and shared or local is confirmed by feel.

### 2. Two players
- `fabric-server/`: reads the bridge and sends every hero's state to the clients.
- Plugin and protocol carry several heroes. Join flow links a Minecraft player to their Deadlock player.
- Other players drawn as their heroes, with Deadlock's health and death.

**Done when:** two Celestes on two PCs can see, hurt and kill each other.

### 3. Any hero
- Animator driven by the graph's parameters (`hero_action`, `base_action`, `movement_type`, `shoot`, `reload_state`, aim) instead of guessed rules.
- **Built** (2026-12-26): per-hero data. `hero-export all` writes `<hero>.json` beside each model: gun numbers, the four abilities with their clips and timing, and which of the hero's own clips stand in for shared ones he or she lacks (`HeroData.cs`, read by `HeroData.java`). Checked with each hero's real export and drawn in Minecraft. The choice of ability clips is a reading of the game's files, not yet compared with Deadlock itself. Hand-built effects are still Celeste's only; the others use Deadlock's own effects.
- **Built** (2026-12-26): GPU skinning (`HeroGpu`, `hero.vsh`). Six heroes cost about 0.2 to 0.3 ms of CPU a frame, against 1 to 1.7 ms before. Not yet tried with Deadlock running beside it.

**Done when:** Haze plays well without hero-specific animation code.

### 4. The match
- **Built, on plain Minecraft** (`fabric-server/`, 2026-12-26): lobby, hero pick, pedestals and countdown, chests with tiers and a refill, shrinking border, spectating, winner, reset, and a 96-block test arena. Tested with stand-in players on a headless server, not yet by people. Fists and Minecraft health stand in for the heroes, and items do nothing yet.
- Left: Deadlock's movement, damage and death in place of Minecraft's; the match clock's settings tuned by playing.
- **Built** (2026-12-26): the arena converter. `/dhg arena export`, then `tools/make-arena-map.ps1`: any box of a Minecraft world becomes a Deadlock map, using Minecraft's own collision shapes. Stairs are 45 degree ramps and flights of slabs 27 degree ones (`--no-ramps` keeps the steps). The compiled test arena matches its blocks exactly. Not yet walked on in Deadlock: whether heroes run up 45 degrees, and whether they step up a lone slab, is unknown.
- Left for the arena: the plugin still parks and recentres heroes over the void map; with an arena map, block (x, y, z) from the export's anchor is Deadlock's (64x, -64z, 64y).

**Done when:** a full match runs start to finish with no commands typed.

### 5. Heroes and items
- The remaining four heroes, one clear effect per ability, built from the shared effect parts.
- 20 passive items are in the chests already (`Loot.java`), each carrying Deadlock's own name for it. Left: give them to the hero with `AddItem`, then add a few with an active use.

### 6. Release
- One installer, a version check for every part, private-game hosting steps, a playtest with friends, then v1.0. No Valve files in the download.

## Can start before Deadworks catches up
All done: the Fabric server mod and match rules, GPU skinning, per-hero data and the arena converter.

## Heroes for v1
Shared clips are how many of the client's 94 general clip names the hero has. The rest need a per-hero name or a fallback.

| Hero | Shared clips | Gun | Watch out for |
|---|---|---|---|
| Celeste | 94 | slow arcing bullet | done, except ability and melee damage |
| Haze | 73 | fast bullets | invisibility has to hide her in Minecraft too |
| Infernus | 74 | fast bullets | flame trail stays on the ground |
| Abrams | 75 | shotgun, 9 pellets | charge carries other players |
| Seven | 80 | 3-round burst | flying ultimate |
| Wraith | 81 | fast bullets | teleport and lifting a player |

Later: Lash, for the grapple.

## Target PCs

| CPU | GPU | RAM | |
|---|---|---|---|
| Ryzen 7 9700X | RTX 5060, 8 GB | 32 GB | the development PC; weakest GPU, so it sets the graphics target |
| Ryzen 7 7700 | RTX 5070 Ti | 16 GB | least memory: Deadlock and Minecraft have to fit together |
| Ryzen 7 7800X3D | RTX 4080 | not known | strongest; a good host if its memory allows |

The host also runs the Deadlock and Minecraft servers. Drawing six heroes takes about 0.3 ms of CPU a frame on the development PC (Deadlock not running).

## Assumptions, not yet confirmed
- Deadlock items are shown as renamed vanilla items.
- Real ping to the host hasn't been measured.

## Unverified risks
1. **Feel at real ping.** Stage 1.
2. **The Deadworks animation API.** Read in source, never run here. It is days old.
3. **Arena size.** The void map's slab is 8192 units, 128 blocks. A made-up 500-block landscape compiled in 8 seconds with its collision intact (2026-12-26); how Deadlock runs on it is untested.
4. **Compiling a whole arena.** The test arena compiles and its collision matches; it hasn't been loaded in Deadlock.
5. **Remote joining** of a `-insecure` server with a custom map. Players need the map file beforehand.
6. **Deadlock patches.** An updated Deadlock can't join until Deadworks catches up, so a patch can cancel a game night.
