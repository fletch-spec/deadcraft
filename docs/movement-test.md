# The movement test

Can Minecraft move a hero the way Deadlock does, without Deadlock running? [PLAN.md](PLAN.md) says why this comes first and what hangs on it.

## Try it
In any world of your own (singleplayer, creative or survival), with this version of Deadcraft. It isn't in a release yet: `tools\play-build.ps1 -Name <name>` makes a build that stays as it is while work goes on, and `out\play\<name>\Play.cmd` starts it (or `fabric-client\gradlew.bat -p fabric-client runClient` for the code as it is now). Then:

| Type | |
|---|---|
| `/deadcraft move course` | turns it on, builds the course in empty air above you the first time, and takes you to its start |
| `/dhg course` | the same course with the server mod: the server checks every step, and others there move as heroes too. `/dhg hero` changes yours. (`/deadcraft move course` does this by itself where the server has the mod) |
| `/deadcraft move on`, `off` | the same movement anywhere in that world. In creative you can't fly while it's on |
| `/deadcraft move set <number> <value>` | changes one number while playing, and remembers it; without a value, shows it |
| `/deadcraft move ring`, `sound`, `lag` `<percent>` | the stamina ring's size (30 unless changed; never inside Minecraft's crosshair), how loud moving is, how far the camera falls behind in a dash. Kept between runs |
| `/deadcraft move reset` | all numbers and settings back |

Dash is `Left Shift` and crouch `Left Ctrl`, unless you've changed them. Space jumps, again in the air, off walls, and held at a ledge climbs it. Hold crouch as a climb ends to go straight into a fast slide (Deadlock's mantle glide). The ring around the crosshair is stamina. Top left: speed, what the last jump and dash came to, and your time on the course.

The course, going east: a run with a line every 5 blocks; a block to jump on; two to climb; a gap of 3 for a running jump; a gap of 10 for a dash jump, or a jump, air jump and air dash; stairs to slide down; a slot to slide under; two walls to jump up between.

**What to look for:** does starting, stopping and turning feel right? Is a dash as far and as quick? Does a slide keep going and turn as you expect? Do wall jumps and climbs come when you want them? Does anything stutter?

For Deadlock's sounds, a computer needs them exported once from its own Deadlock: `tools\hero-export\bin\Release\net10.0\hero-export.exe all --sounds` (seconds; Setup will do it too from the next release). Without them you hear Minecraft's nearest. Loudness: Minecraft's *Players* slider.

## Where the numbers come from
All in `fabric-shared`'s `move/Feel.java`, each marked with its source.

- **Deadlock's files** (build 6965, the one installed): the heroes' speeds, stamina and dashes from `heroes.vdata`; jump, dash, slide and climb from `abilities.vdata`; friction and acceleration from the game's settings.
- **Three replays of real matches** (15 October, 14 and 16 November 2026; read 2026-12-27): 27 heroes, 4.5 million moments, one every tick, with position, speed, sliding, air jumps, dashes, stamina and climbs. They don't record keys.
- **October's logs:** when Deadlock moved the player here, about 10,000 lines, Celeste only. The replays confirm most of what they said.
- **Guesses**, where none of them says: only how forgiving early key presses are (0.1 s), and stepping up slabs.

### Ours against the replays
Middle values, in Deadlock's units a second (64 to a block) and seconds. `HeroMoveTest` checks these on every build.

| | Replays | Ours |
|---|---|---|
| A jump: how long, how high | 0.73 s, 0.84 blocks; Celeste 0.97 s, 1.11 blocks | same |
| Dash jump (all but Celeste, who stays up 1.4 s) | 700, 1.05 s, 10.4 blocks far | same |
| Dash: Seven, Abrams, Haze and Celeste | 579, 547, 635 and 635 for 0.68, 0.72, 0.62 and 0.62 s | same |
| Two, four and six ticks after a dash | 88, 77, 68% of its speed | same |
| Air dash, tick by tick, from 80 to 360 before it | 503 (Abrams) to 647 (Haze) at its fastest | within 1 |
| Crouch pressed within 0.3 s of a dash | a slide at 450 instead of 650 | same |
| A jump out of a dash slide, on the flat | keeps 75% of the speed (238 of 263 that lost it); downhill all of it (189 of 192) | same |
| Slide out of a dash: at once, after 0.4 and 0.75 s | 629, 486, 391 | within 6 |
| Slide after landing fast, in 0.5 s | 509 to 464 | within 8 |
| Steering in the air | 12.5 more a tick, up to 80; Celeste 20, up to 116 | same |
| An air jump | 525 up, and up to 200 the way the keys point, to no more than the hero runs at | same |
| Wall jump | 525 up; the first is free | same |
| Climbing 1 and 2 blocks | 0.3 and 0.5 s up, 0.2 s over, on at 177 | same |
| Climbing with crouch held (163 times) | on at 540 in a slide, whatever the speed before | same |
| Stopping from 316 | 0.5 s | within 6 all the way |

### Whole stretches of play
Single moves can all be right and the whole still fall short, so on 2026-12-28 our heroes were put through the replays' own play: started where a player was, looking where they looked, jumping, dashing and crouching when they did, for 2, 5 and 10 seconds. The replays don't record the movement keys, so at each tick the direction (of eight, or none) that came closest to the player's speed was held. This shows that ours can do what theirs did and no more; it can't show which keys they pressed. First 16 minutes, Abrams, Celeste, Haze and Seven.

Left out: walls, climbs, zip lines, abilities, being pushed, and items that change speed. That is most of a match: 1,850 of 5,094 stretches of 2 seconds were left, 211 of 5 seconds, and 30 of 10 seconds, none of those Celeste's.

| Ours for each 1.00 of the replays | Middle | 8 in 10 are between | All added up |
|---|---|---|---|
| Distance in 2 s | 1.00 | 0.99 and 1.02 | 1.00 |
| Distance in 5 s | 1.00 | 0.95 and 1.01 | 0.99 |
| Distance in 10 s | 1.00 | 0.93 and 1.01 | 0.98 |
| 2 s with a dash | 1.01 | 0.99 and 1.04 | 1.01 |
| 2 s with a slide on the flat | 1.01 | 0.99 and 1.02 | 1.01 |
| 2 s with an air dash | 1.00 | 0.96 and 1.07 | 0.99 |
| 2 s with an air jump | 0.99 | 0.81 and 1.00 | 0.96 |
| 2 s in the air throughout (only 11) | 1.00 | 0.81 and 1.00 | 0.95 |
| 2 s with a slide on slopes | 0.97 | 0.76 and 1.09 | **0.93** |
| 5 s with a slide on slopes | 0.96 | 0.87 and 1.03 | **0.95** |

The slope rows most likely fall short because the ground in this test is flat: ours gets nothing for going down. Slopes are compared on their own below.

| Speeds in those 2 s, ours / replays | Fastest 5% | Fastest 1% |
|---|---|---|
| Abrams | 547 / 547 | 605 / 629 |
| Celeste | 635 / 635 | 635 / 636 |
| Haze | 549 / 558 | 635 / 635 |
| Seven | 579 / 579 | 636 / 657 |

- **Turning in the air:** over 134 plain jumps the speed changed by -38 in the middle and +9 for the best tenth; in the replays by -31 and +13.
- **Off walls:** 34 wall jumps, only the moment of the jump, with the wall and key direction that fit best because the replays have neither: 9 off along the ground in the middle, of about 290, and 29 off upwards, of about 512.
- **Downhill**, how fast a slide gains speed: it gains 417 a second on block stairs where the replays gain 392; on gentler slopes 6 to 14% more, and half as much again on the gentlest (9 to 14 degrees), which blocks don't have.

**How far they get in a real match,** zip lines left out, in blocks: Abrams' best 5% are 14, 28 and 46 in 2, 5 and 10 seconds, his best 1% 18, 38 and 72; Celeste's 13, 26 and 42, and 15, 31 and 52. Those include items, abilities and falls.

So the range of motion was mostly there already. If Celeste goes further in Deadlock than Abrams does here, part of that is the hero: Celeste falls slower and steers more strongly in the air than Abrams. His dash is slower too, 547 to her 635.

**Size.** Heroes are drawn 1.2 times life size, by an eye judgement of October. That makes every distance 17% shorter in body lengths. It was so in October as well, so it isn't why Celeste felt further then. `/deadcraft hero scale 1` shows the true size.

### What they changed
- **Gravity is a hero's own.** Celeste falls at 600, everyone else at 800 (Ivy 720). October's logs were hers alone, so all six heroes floated like her.
- **Steering in the air too:** hers is stronger than the others', and ours was more than twice as strong as hers.
- **A dash jump** goes to 704, not 660: 19 m in the time it takes, as the file says.
- **An air dash** is a push towards a speed that itself falls during the dash (Deadlock's file: to a fifth of it, at 40% less). So it ends faster the faster you went, and what you had sideways stays. Afterwards you slow only above 12 m/s. The first version had one formula for everyone and took the sideways speed away.
- **An air jump** stops adding at the hero's own running speed. Ours went to 335 for everybody.
- **Out of a dash slide** a jump on the flat costs a quarter of the speed, and crouching too early in a dash makes the slide slow. Neither is in the files that were read; both are clear in the replays.
- **After a dash** you slow as after running. October suggested you stop almost at once with no key held; in 1,685 dashes hardly anyone does, and steering back explains the quicker stops.
- **Going uphill** a slide slows less on gentle slopes.
- One air jump and one air dash per jump is right (more only with items).

## Camera, stamina and sounds
All read from the installed Deadlock's files, 2026-12-27.

- **Field of view.** Running felt slow at the right speed (Abrams' 5 blocks a second is Deadlock's 316 units, in the files and the replays) because the view was too narrow: 59 degrees up and down, now 74. Deadlock's 90 is across a 4:3 picture, not across the window. That is how its code for cinematic cameras does it; that the player's camera does the same is likely, not proven.
- **Camera moves.** A slide widens the view 5 degrees, an air dash narrows it by 5 for a moment, and in any dash the camera falls behind a little and springs after you. The numbers are Deadlock's; how its camera uses the falling-behind ones is our reading of their names.
- **The floor.** Legs, coats and chains are lifted out of the ground after each pose. Deadlock does that with physics.
- **Wall jumps** looked stiff because the hero was back in the pose braced against the wall in the same frame. Deadlock's own animation graph has the kick play as an air dash the way it goes, for 0.2 s before anything else.
- **The stamina ring.** 30% of Deadlock's size, as asked for. Sizes, colours and timings from its layout files. Guesses: where each arc begins, the gaps, and when the ring shows. The two signs for a used air jump and air dash are ours.
- **The sounds.** Footsteps are 20% quieter than in Deadlock's file, as asked for. Jumps, dashes, wall jumps, slides, climbs, landings, cloth and each hero's own steps, at the volumes and pitches in its files and at the moments its animations say. Guesses: how loud it all is next to Minecraft, and how loud the ground is under a step. Deadlock's sound for having no stamina wasn't found; that one is Minecraft's.

## Between players
The player's game sends every step's keys and way of looking; the server makes the same steps itself (`Referee`, among its own blocks) and tells the player only if it came out somewhere else, and others always. Both sides use the same `HeroMove`, whose results are the same to the last bit on every computer. `Predictor` is the player's side: told where they really were after some step, it goes on from there with the keys pressed since. How well it works is in [V1.md](V1.md#progress).

`tools\play-together.ps1 -Course -Delay 50 -Jitter 20` has two real clients do the course together; `python tools\seen.py <the run's folder>` then says how far off each saw the other. With `-Jvm '-Ddeadcraft.cheat=true'` the second one cheats while the first watches.

## Known differences
- **Infernus and Wraith** weren't in the replays: they get their own speeds from the files, and what every measured hero but Celeste and Ivy shares.
- **The last of a run-up:** getting from running to sprinting speed takes most heroes in the replays a few ticks longer than ours.
- **In a fight** Deadlock takes the sprint away (Celeste 244 instead of 307). Here you always sprint.
- **Slopes:** downhill slides gain a little more speed here than in the replays (above). Blocks have no slopes, so steps that go on for two blocks or more count as one.
- **Stairs and slabs:** Deadlock steps up 18 units, less than a slab. Here it is 36, so stairs and slabs are walked up.
- **Not there:** dashing down, sliding faster off a landing, zip lines, ropes, slowing when shot, water (Minecraft's own takes over).
- **Items in hand** aren't drawn on a hero.
- The replays say where a hero was, not how it felt to steer. That is what playing it is for.
