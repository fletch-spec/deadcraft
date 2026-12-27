# The movement test

Can Minecraft move a hero the way Deadlock does, without Deadlock running? [PLAN.md](PLAN.md) says why this comes first and what hangs on it.

## Try it
In any world of your own (singleplayer, creative or survival), with this version of Deadcraft. It isn't in a release yet: `fabric-client\gradlew.bat -p fabric-client runClient` starts a Minecraft with it. Then:

| Type | |
|---|---|
| `/deadcraft move course` | turns it on, builds the course in empty air above you the first time, and takes you to its start |
| `/deadcraft move on`, `off` | the same movement anywhere in that world. In creative you can't fly while it's on |
| `/deadcraft move set <number> <value>` | changes one number while playing, and remembers it; without a value, shows it |
| `/deadcraft move reset` | all numbers back |

Dash is `Left Shift` and crouch `Left Ctrl`, unless you've changed them. Space jumps, again in the air, off walls, and held at a ledge climbs it. Hold crouch as a climb ends to go straight into a fast slide (Deadlock's mantle glide). The ring around the crosshair is stamina. Top left: speed, what the last jump and dash came to, and your time on the course.

The course, going east: a run with a line every 5 blocks; a block to jump on; two to climb; a gap of 3 for a running jump; a gap of 10 for a dash jump, or a jump, air jump and air dash; stairs to slide down; a slot to slide under; two walls to jump up between.

**What to look for:** does starting, stopping and turning feel right? Is a dash as far and as quick? Does a slide keep going and turn as you expect? Do wall jumps and climbs come when you want them? Does anything stutter?

For Deadlock's sounds, a computer needs them exported once from its own Deadlock: `tools\hero-export\bin\Release\net10.0\hero-export.exe all --sounds` (seconds; Setup will do it too from the next release). Without them you hear Minecraft's nearest. Loudness: Minecraft's *Players* slider.

## Where the numbers come from
All in `move/Feel.java`, each marked with its source.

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
| Air dash, from 80 to 400 before it | 534 to 675 | within 26 |
| Slide out of a dash: at once, after 0.4 and 0.75 s | 629, 486, 391 | within 6 |
| Slide after landing fast, in 0.5 s | 509 to 464 | within 8 |
| Steering in the air | 12.5 more a tick, up to 80; Celeste 20, up to 116 | same |
| An air jump | 525 up, and up to 200 the way the keys point | same |
| Wall jump | 525 up; the first is free | same |
| Climbing 1 and 2 blocks | 0.3 and 0.5 s up, 0.2 s over, on at 177 | same |
| Climbing with crouch held (163 times) | on at 540 in a slide, whatever the speed before | same |
| Stopping from 316 | 0.5 s | within 6 all the way |

### What they changed
- **Gravity is a hero's own.** Celeste falls at 600, everyone else at 800 (Ivy 720). October's logs were hers alone, so all six heroes floated like her.
- **Steering in the air too:** hers is stronger than the others', and ours was more than twice as strong as hers.
- **A dash jump** goes to 704, not 660: 19 m in the time it takes, as the file says.
- **An air dash** builds up over a tenth of a second and keeps about a fifth of the speed you had that way. Ours jumped to one fixed speed, too fast, and lost it too soon.
- **After a dash** you slow as after running. October suggested you stop almost at once with no key held; in 1,685 dashes hardly anyone does, and steering back explains the quicker stops.
- **Going uphill** a slide slows less on gentle slopes.
- One air jump and one air dash per jump is right (more only with items).

## Camera, stamina and sounds
All read from the installed Deadlock's files, 2026-12-27.

- **Field of view.** Running felt slow at the right speed (Abrams' 5 blocks a second is Deadlock's 316 units, in the files and the replays) because the view was too narrow: 59 degrees up and down, now 74. Deadlock's 90 is across a 4:3 picture, not across the window. That is how its code for cinematic cameras does it; that the player's camera does the same is likely, not proven.
- **Camera moves.** A slide widens the view 5 degrees, an air dash narrows it by 5 for a moment, and in any dash the camera falls behind a little and springs after you. The numbers are Deadlock's; how its camera uses the falling-behind ones is our reading of their names.
- **The floor.** Legs, coats and chains are lifted out of the ground after each pose. Deadlock does that with physics.
- **The stamina ring.** Sizes, colours and timings from its layout files. Guesses: where each arc begins, the gaps, and when the ring shows. The two signs for a used air jump and air dash are ours.
- **The sounds.** Jumps, dashes, wall jumps, slides, climbs, landings, cloth and each hero's own steps, at the volumes and pitches in its files and at the moments its animations say. Guesses: how loud it all is next to Minecraft, and how loud the ground is under a step. Deadlock's sound for having no stamina wasn't found; that one is Minecraft's.

## Known differences
- **Infernus and Wraith** weren't in the replays: they get their own speeds from the files, and what every measured hero but Celeste and Ivy shares.
- **The last of a run-up:** getting from running to sprinting speed takes most heroes in the replays a few ticks longer than ours.
- **In a fight** Deadlock takes the sprint away (Celeste 244 instead of 307). Here you always sprint.
- **Slopes:** downhill slides gain a little more speed here than in the replays. Blocks have no slopes, so steps that go on for two blocks or more count as one.
- **Stairs and slabs:** Deadlock steps up 18 units, less than a slab. Here it is 36, so stairs and slabs are walked up.
- **Not there:** dashing down, sliding faster off a landing, zip lines, ropes, slowing when shot, water (Minecraft's own takes over).
- **Only in your own world.** A server would refuse these moves today.
- The replays say where a hero was, not how it felt to steer. That is what playing it is for.
