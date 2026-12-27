# Plan: Deadlock's movement in a Minecraft world

Written 2026-12-26 as the plan to a Hunger Games v1.0; the goal changed on 2026-12-27.

**Goal: Deadlock's movement and its feel, inside a Minecraft world, with friends.** Light enough to run with no delay and no lost frames. On top of it, worlds that can be anything: a big open one that can be built on and extended freely, and tight arenas for fast play. Hunger Games is the first thing to do with it, and what brings friends in; it isn't the goal itself.

**Since 2026-12-28 the way to 1.0 is [V1.md](V1.md).** What follows is how it got there, and the older plans it replaces where they disagree.

[STATUS.md](STATUS.md) says how the current singleplayer build works. Where the two disagree about multiplayer, this file is newer.

## Next steps

Updated 2026-12-27. Done so far: one person has played v0.1.1 on the dedicated server with the real installer and launcher. The Minecraft-only game below has been tried by one person; v0.2.2 answers what they found and has been played only by scripted clients.

### Now: the movement test
Decided 2026-12-27. It comes before any more Hunger Games features. The question: can Minecraft move a hero the way Deadlock does, **without Deadlock running**?

**Why this way.** In October Deadlock moved the player and Minecraft drew the world. It felt right, but it needs both games at once (Deadlock at 122 fps took Minecraft from about 460 to 350 fps; uncapped, to 70), Deadworks has to support each Deadlock update, and with friends every move would wait for the host. Moving the hero in the mod itself has none of that. What it may lack is the feel, so that is what gets tested first, and alone.

[movement-test.md](movement-test.md) has the numbers, where each comes from, and how to try it.

1. **Built:** the movement itself (`HeroMove`): running, jump, air jump, dash, air dash, dash jump, slide, wall jump and climbing, 64 steps a second as in Deadlock, drawn at the exact moment of each frame. Its numbers are Deadlock's own where its files have them, and measured in real matches where they don't.
2. **Built:** a course to try it on, in any world of your own: `/deadcraft move course`.
3. **Next: play it.** First alone, against how you remember Deadlock, or right after a few minutes of real Deadlock. Numbers can be changed while playing.
4. **Done:** compared with three replays of real matches, tick by tick. Most of it matched; gravity, steering in the air, air dashes and dash jumps were wrong for most heroes and are corrected.
5. With a friend: the server has to accept these moves (today it's only for a world of your own), and others have to see them smoothly.

**It passes when** you'd happily play on it, and a friend 20 to 50 ms away says the same. Then everything is built on it. **If it still feels wrong after tuning,** the two games together stay as the way to play the tight mode.

**What follows from a pass, in this order:** movement on the server and between players; the Hunger Games on it; then the first open world. One movement, with worlds and modes on top: a mode never changes how a hero moves, only where and what for.

### Meanwhile: the friends' test, with v0.2.6
It doesn't wait for the movement test: v0.2.6 is what friends play until then. Before it:
- [ ] Put v0.2.6 on the server, and send everyone the same `Deadcraft-Setup.exe`. Both sides must match: v0.1.1 can't see the new game.
- [ ] Put their exact Minecraft names on the invite list.
- [ ] One friend tries the public address from their own home. Nobody has joined from outside yet.

During it, write down:
- [ ] Setup: did it finish on every PC, how long it took, and what confused people.
- [ ] Each player's ping and frame rate. The ping feeds the feel test in stage 1.
- [ ] Anything that looks wrong: F7 sends the host a picture and a note, F6 just a note (`deadcraft-feedback.json` on the server).
- [ ] Is it clear what to do after "Go!", without being told? Can they find machines from the air?
- [ ] Two full matches in a row, one with somebody leaving halfway.
- [ ] Whether the border, number of machines, healing and match length feel right.

The server's `deadcraft-matches.jsonl` records the rest: what was offered and picked, timed hits with each player's ping, auto-picks, kills and how, match length.

**Done when:** three people on three PCs have finished a match.

### v0.2.7, after the friends' test
1. Fix what the friends' test finds. Those come first.
2. Live match status for the host's control panel: the server writes `deadcraft-status.json` in its folder about once a second (phase, clock, border, each player's hero, ready, alive and kills, last winner). The panel already reads it.
3. `/dhg` says the arena is still loading, in place of an error in the first seconds after a start.
4. A clear reply when the console sets a player's hero or marks them ready.
5. Merge the branch into `main` through a pull request (GitHub runs every test on it, which it hasn't for this branch yet), and publish the installer as a GitHub release, so updates have one place to come from.

Items 2 to 4 change only the server; players install again only if item 1 changes their mod. A player whose mod can't talk to the server is already told so in chat.

### The Minecraft-only game: v0.2
Decided 2026-12-27. Deadlock is build 6965 and the newest Deadworks release (v0.6.9) was made for 6942; the update for 6965 is [open, not merged](https://github.com/Deadworks-net/deadworks/pull/123). So there is a game that needs Deadlock's files but not Deadlock running: Minecraft's characters, movement and items, with Deadlock's machines, statues and roll. No heroes, no dash or double jump.

| Rule | |
|---|---|
| Start | thrown into the air with an elytra, to about the same height from every spot; the first landing is safe |
| Learning it | How to play opens on first joining; `H` or the pause menu later |
| Golden statue | anything shot or thrown, from any distance: a common item. Everyone starts with 8 snowballs |
| Sinner's Sacrifice | four full-strength punches, a better item; the last one well timed (3 s sweep, 0.5 s window, 1.65x faster 40% of the time, as in Deadlock): enhanced, guaranteed |
| The roll | one spin, three items, pick one; you can move and be attacked meanwhile. 3 s under attack or 20 s in all: picked for you |
| A kill | the same roll, with three things the dead player had |
| Coming back | each breaks once; 30% return at the three-minute refill |

- **Built** (`Props`, `Rolls`, `Gear`, `Machine` on the server; `ArenaProps`, `RollHud` in the client; `ArenaPack` in the exporter). They stand where the map's chests and barrels were, and in up to 40 more places under the open sky: 28 machines and 56 statues on Golden Gorge. The chests and barrels come back afterwards, also after a crash (`deadcraft-swapped.json` in the world). A map's file can add practice ones and signs to its lobby. While a match runs they are invisible barriers and vanilla interaction boxes, so worlds still open without the mod.
- **Guns next:** shooting from the heroes' exported gun numbers, as items, so it can be played without abilities. The server decides hits.
- **Later:** Deadlock's own sounds in place of Minecraft's, statues' lasting buffs, the machine hitting back, then abilities one hero at a time, simplest first.

The match and screens only say *what happened* (hit, broke, was given an item), never which engine did it, so all of this carries over to the Deadlock version.

### A map of our own: floating islands
Asked for 2026-12-27; Golden Gorge is large, and nobody may pass it on. A main island, sparse small ones and floating pillars between them, about 150 blocks across, built from code like the test arena, so it can come with the installer.
1. **Built:** the map in plain blocks (`Islands`), 4096 blocks from the world's own map and just above the clouds. `/dhg map islands` makes it the first time (about 4 s) and moves everyone there; `/dhg map own` goes back. 160 blocks across: a main island, six start islands, six islets, three high islands that always have a machine; 28 places in all. Grey pillars can be jumped, gold ones need a dash, wings or an ender pearl. Falling off is out, and counts for whoever hit you in the last 5 seconds. Next for it: try it with people, and let the installer make a world without a downloaded map.
2. **Built:** dash (`Left Alt`, can be changed in Controls) and double jump. Asked for on this map, then on Golden Gorge too, so they're now part of the Minecraft-only game on every map. Three stamina, each back after 3 s; one of each per time in the air. On the islands, wings go after the first landing; elsewhere they stay, and jumping again in the air opens them instead of a double jump. The player's own game does the moving (`Moves`), as Minecraft always does; the server grants it, counts stamina and shows it to others, but doesn't undo a cheater's move. The distances and stamina are my guesses, to be tuned with people.
3. **Built:** `/dhg night on` and `off`, on any map (`Night`, `NightFog`). Everyone sees 112 blocks for the first 20 s, closing to 58 (48 before v0.2.6) over the next 10. The server doesn't send players beyond that, so removing the fog shows nobody; the land itself could still be seen that way. Beams show through. Those who are out watch without fog.


**Built in v0.2.5, from notes sent in game on 2026-12-27:** on the islands everyone starts on foot, with no wings; night is the default; the border's stripes aren't drawn (the red screen edges stay); no beams, but gold and blue sparks and a glow that shows through the fog; lanterns on every island; stone buttons on the lobby's tree to get ready; dash on Shift, crouch on Ctrl, and speed that builds up over 1.5 s of going one way, up to sprinting. Ender pearls are gone (too easy to fall), and so are firework rockets, which do nothing without wings. Everyone needs v0.2.5.

**Built in v0.2.6, from the next notes:** statues break only by what's shot or thrown, and have sparks but no glow; the border is a red curtain within 36 blocks (`BorderWall`), and outside it costs a heart a second instead of more with every block (it killed at once 20 blocks out); night's view is 58 blocks; the machine's flap is still (its idle clip is two frames, which looped), and it is lit from the nearest lanterns, with a shadow under it and a lamp inside. What turns in its cabinet is a placeholder: items it can pay out.

**Decided 2026-12-27: only maps of our own from here on;** Golden Gorge goes. In this order:
1. **Built, v0.2.4:** a match world starts on Floating Islands, unless someone chose `/dhg map own` in it.
2. The installer makes the match world itself, so hosting needs no downloaded map.
3. Once people have played the islands: take out what only a downloaded map needs (`MatchWorld`'s .zip reading, `tools/maps/golden_gorge.json`, its tests and its part of `PLAYING.md`).
4. More maps, as further `Plan`s, and `/dhg map` with a name for each.

All three need v0.2.3 on both sides, and dashing outside the islands v0.2.4 on the server. With v0.2.2 a player can still take part, but keeps their wings, can't dash and sees no fog; chat tells them so.

**In parallel, if wanted:** the bridge for several heroes (stage 2), tested against made-up heroes; and tidying issues [#2](https://github.com/fletch-spec/deadcraft/issues/2), [#3](https://github.com/fletch-spec/deadcraft/issues/3) and [#5](https://github.com/fletch-spec/deadcraft/issues/5), which look fixed.

### Other game modes, later
| | Hunger Games | Search and Destroy | Capture the Flag |
|---|---|---|---|
| Sides | everyone alone | two teams | two teams |
| After dying | out of the match | out until the next round | respawn |
| Items from | machines | a shop between rounds | a shop at your base |
| Souls | none | kills, planting, winning a round | kills, captures, soul boxes, machines |
| Map needs | start spots, border | two sites, two bases | two flags, two bases |

Search and Destroy first: rounds without respawns are close to what we have, so it mostly adds teams, souls and the shop. Capture the Flag then adds respawning, flags and soul boxes.

What this changes now, and no more than this:
- Items reach a player through one door, "give this item", whether from a roll or a shop.
- Machines and statues say "broken by this player"; the mode decides the reward: a roll here, souls elsewhere.
- Rules ask "are these two enemies?", never "are they different players?".
- `Match.java` stays the Hunger Games' own rules. The common part is split out when the second mode is written, not before.

### When Deadworks supports the installed Deadlock
**No longer the main road** (2026-12-27): it is what our own movement is measured against, and the fallback if that fails its test. The first use of it is to record the same moves in both. The rest below is only for the fallback.
1. Pin the version and its checksum, then check the two functions v0.6.9 had trouble with: `CreateAndRegisterAbility` and `GetAbilityBySlot`. If either is still broken, look for another way or report it to them before going on.
2. Stage 1 below: Celeste again, then the feel test at the friends' real ping. It decides between one shared server and one each, so it comes before stage 2 goes any further.
3. Walk the compiled arena in Deadlock: stairs, lone slabs, and how it runs.

### To decide
- Which machine runs everything in the real build. It hosts the Deadlock and Minecraft servers together; the laptop is for development only.
- Whether the first release on Deadworks is "two Celestes fighting" (stage 2) or waits for more heroes.

## Decided

- **Players:** 1 to 6 per match. A match must also start with one player, for testing.
- **Heroes:** Celeste, Haze, Infernus, Abrams, Seven, Wraith.
- **Items:** Deadlock's only in the Deadlock version; Minecraft's in the Minecraft-only game.
- **Arena:** Golden Gorge by DoctorChosen for playing with friends (2026-12-26; all rights reserved, so each host downloads it and it is never in the repo or a release), and the plain test arena. Nobody breaks or places blocks.
- **Ping:** friends live in the same area; assume 20 to 50 ms to the host.
- **Repo:** stays public.
- **Deadworks:** install the first release that supports the installed Deadlock build (approved 2026-12-26).

**One shared Deadlock server** (2026-12-26; only if the movement test fails). Every player's Deadlock joins the host's Deadworks server, instead of each player running their own.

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

Each stage ends in something playable. Written for the two games together: stages 1 and 2 are needed only if the movement test fails, and the rest will be rewritten once it has passed.

### v0.1, before Deadworks: heroes and fists
Added 2026-12-26 while Deadworks catches up: friends connect, see each other as heroes and play a match with their fists. [PLAYING.md](PLAYING.md) is what they read.

- **Drawing:** the server tells every client who plays which hero (`fabric-shared/`, `HeroNews`); the client draws them all (`PlayerHeroes`), animated from how they move in Minecraft (`PlayerMotion`: run, jump, crouch, fall, punches). A hero whose files are missing stays a Minecraft player.
- **Any map:** a small file in the world's folder names start spots, chests, border and lobby (`Layout`, `tools/maps/`).
- **Hosting:** `/dhg host <names>` opens a single-player world on port 25565 to those names only. Or a dedicated server, which needs no Deadlock and draws nothing: there Minecraft's own whitelist says who may join.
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
- **Built, on plain Minecraft** (`fabric-server/`, 2026-12-26): lobby, hero pick, pedestals and countdown, chests with tiers and a refill, shrinking border, spectating, winner, reset, and a 96-block test arena. Tested with stand-in players on a headless server, and by one person (2026-12-26). Fists and Minecraft health stand in for the heroes, and items do nothing yet.
- Left: Deadlock's movement, damage and death in place of Minecraft's; the match clock's settings tuned by playing.
- **Built** (2026-12-26): the arena converter. `/dhg arena export`, then `tools/make-arena-map.ps1`: any box of a Minecraft world becomes a Deadlock map, using Minecraft's own collision shapes. Stairs are 45 degree ramps and flights of slabs 27 degree ones (`--no-ramps` keeps the steps). The compiled test arena matches its blocks exactly. Not yet walked on in Deadlock: whether heroes run up 45 degrees, and whether they step up a lone slab, is unknown.
- Left for the arena: the plugin still parks and recentres heroes over the void map; with an arena map, block (x, y, z) from the export's anchor is Deadlock's (64x, -64z, 64y).

**Done when:** a full match runs start to finish with no commands typed.

### 5. Heroes and items
- The remaining four heroes, one clear effect per ability, built from the shared effect parts.
- 20 passive items are in the chests already (`Loot.java`), each carrying Deadlock's own name for it. Left: give them to the hero with `AddItem`, then add a few with an active use.

### 6. Release
- One installer, a version check for every part, private-game hosting steps, a playtest with friends, then v1.0. No Valve files in the download.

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
0. **Our own movement's feel.** The movement test.
1. **Feel at real ping.** Stage 1.
2. **The Deadworks animation API.** Read in source, never run here. It is days old.
3. **Arena size.** The void map's slab is 8192 units, 128 blocks. A made-up 500-block landscape compiled in 8 seconds with its collision intact (2026-12-26); how Deadlock runs on it is untested.
4. **Compiling a whole arena.** The test arena compiles and its collision matches; it hasn't been loaded in Deadlock.
5. **Remote joining** of a `-insecure` server with a custom map. Players need the map file beforehand.
6. **Deadlock patches.** An updated Deadlock can't join until Deadworks catches up, so a patch can cancel a game night.
