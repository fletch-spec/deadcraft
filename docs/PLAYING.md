# Playing Deadcraft with friends (v0.2.6)

A test version: Hunger Games with Minecraft's own players, movement and items, and Deadlock's machines, statues and item roll.

Everyone needs:

- Windows, and Minecraft: Java Edition (opened and signed in at least once)
- Deadlock, installed through Steam. It doesn't need to be running: the machines, statues and roll are read from it.

## Install

1. Close Minecraft and its launcher.
2. Run `Deadcraft-Setup.exe`. Windows may say it doesn't know the program: **More info**, then **Run anyway**. The first time takes three or four minutes, while it makes files from your Deadlock.
3. Open the Minecraft launcher, pick **Deadcraft** next to the Play button, and play.

Your other Minecraft installations, worlds and mods stay as they are: Deadcraft has a folder of its own, `Deadcraft` in your user folder.

To update, run the new `Deadcraft-Setup.exe` the same way. Everyone needs the same version. If you had v0.1, it only adds the machines, statues and roll (under a minute).

## Join a game

**Multiplayer**, then **Direct Connection**, then the address the host gives you.

The first time, **How to play** opens and says what follows in short. `H`, or the button in the pause menu, shows it again.

At the start there is one statue and one machine to practise on. They give nothing, and come back after a few seconds. You always have a few snowballs there. Hits on other players don't count in the lobby.

Press a stone button on the lobby's tree, or click **I'm ready** in chat. The match starts when everyone is. Stand on your start spot until the countdown ends.

1. **Move.** You move as in Deadlock. `Left Shift` dashes, `Left Ctrl` crouches, and in a dash or down stairs it slides. Jump again in the air, or off a wall; hold jump at a ledge to climb it. The ring around the crosshair is your stamina: dashes and jumps in the air take some, and it comes back. Grey pillars can be jumped to; gold ones need a dash or a second jump. Falling off means you're out, and counts for whoever hit you last. Nobody can be hurt by another player for the first 15 seconds.
2. **Fight.** Every hero has their own gun from Deadlock: hold the attack button. `R` reloads. `Q` is melee: a tap is light, holding it is a heavy one that lunges. `F` parries, and whoever's melee you parry is stunned. Hits to the head hurt more, and damage falls with distance. Your health is above the hotbar. It comes back by itself, slowly. With one of Minecraft's weapons or tools in your hand, the attack button swings that instead. Dropping an item is on `G`.
3. **Find something to break.** Each sends up sparks, gold for statues and blue for machines, and machines glow through the fog at night. You start with 8 snowballs.
   - **Golden statue:** shoot it, or throw something at it. One hit from any distance breaks it, and you get to pick a common item where you stand. Melee does nothing to it.
   - **Sinner's Sacrifice machine:** four melee hits, better items. After the third, a needle sweeps across a bar under your crosshair. Land the last hit while it's in the bright part and the item is enhanced.
4. **Pick one of three** with `1`, `2` or `3`. You can still move while you choose. If someone attacks you for 3 seconds, or you wait 20, one is picked for you.
5. **Kill someone** and you pick one of three things they had.

Whoever lands the last hit gets the roll. Each machine and statue breaks once; a few come back after three minutes. The border closes, and the last one standing wins. The border is a red wall that shows when you're near it. Outside it you lose a tenth of your health a second until you go back.

## Send feedback

`F6` opens a box to write in. `F7` does the same with a picture of what you were just looking at. Enter sends it. The host gets it with your Minecraft name, where you were, your ping and your frame rate. The match goes on while you write.

## Host a game

1. Download a map. Deadcraft knows [Golden Gorge](https://www.curseforge.com/minecraft/worlds/golden-gorge) by DoctorChosen (all rights reserved: get your own copy, don't pass it on).
2. Drop its `.zip` onto `Deadcraft-Setup.exe`. That installs everything above, plus hosting and a world called **Deadcraft Hunger Games**.
3. In Minecraft, open that world. The first time, it asks to upgrade it: **I Know What I'm Doing!**, then **Yes**.
4. Type `/dhg host` and your friends' Minecraft names, such as `/dhg host Alice Bob`. Only they can join. Do this each time you open the world; after the first time, just `/dhg host`.
5. Give them your address (below).

On a laptop: plug it in, and keep it from sleeping with the lid open. If it also runs another Minecraft server, stop that one first: both use port 25565.

After each match, `deadcraft-matches.jsonl` in the game's folder (`Deadcraft\minecraft`) says what happened: picks, timed hits, kills, how long it took. It has players' names in it, so share it with care.

What players send with F6 and F7 is in `deadcraft-feedback.json` in the same folder, and the pictures in `deadcraft-feedback` beside it. On a dedicated server, both are in the server's folder.

`/dhg play heroes` goes back to v0.1's game: chests of Deadlock items. `/dhg play minecraft` returns to this one. Everyone is a hero in both.

`/dhg map city` plays in a city at night, built in a few seconds in the lobby. A match there is longer, about 15 to 20 minutes: mobs in camps, four bosses, an urn to carry home and crates give souls, and souls give levels, up to 16, and your four abilities (`1` to `4`). If you fall in the first 8 minutes you're back after a few seconds, with 15% fewer souls. After that a fall is final, and the border closes on one of the bosses' places. `M` shows the map.

Matches are on Floating Islands, a map that comes with Deadcraft; the first start takes a few seconds longer while it's built. `/dhg map own` switches to the map you downloaded, and `/dhg map islands` goes back. On a downloaded map you are thrown into the air with wings at the start: press jump while falling to glide, and the first landing can't hurt you.

Matches are at night, in fog: everyone sees equally far. `/dhg night off` makes it day, and `/dhg night on` night again. The world remembers the map and the light you chose. Both are changed in the lobby, not during a match.

The first time v0.2.5 or later starts, it puts dash on `Left Shift` and crouch on `Left Ctrl`, as in Deadlock, unless you had chosen your own keys. Change them under Options, Controls.

`/dhg bots 3` adds three players the computer plays, up to 6 altogether, and `/dhg bots 0` sends them away. `/dhg bots 3 easy` or `hard` makes them worse or better. In the lobby only. They're ready when you are, so you can play a match alone.

`/dhg start` starts without waiting for everyone; `/dhg stop` ends a match. Closing the world ends the game for everyone.

### Your address

Friends outside your home need a way in. Either:

- **Port forwarding**: in your router's settings, forward TCP port `25565` to the computer you host on (its own address in your home, such as `192.168.1.20`: `ipconfig` shows it). The address is your public IP address (search the web for "what is my IP"). Friends install nothing more, but anyone who has the address can knock; the list in step 4 keeps them out. Remove the rule when you're done testing.
- **[Tailscale](https://tailscale.com)**: a private network between your computers. You and each friend install it, and you share your computer with them. The address is your computer's Tailscale address (`100.…`). Nothing is opened to the internet.

If Windows asks whether Java may use the network, allow it.

## If something's wrong

| | |
|---|---|
| No machines or statues, only sparks and glows | Run Setup again, with Deadlock installed. If they look wrong after a Deadlock update: `Deadcraft-Setup.exe --heroes` |
| "You're not on this game's list" | The host types `/dhg host` and your name |
| Can't connect | Check the address, and that the host typed `/dhg host` since opening the world. The host's router may have given the computer a new address since the port was forwarded |
| Anything else | Send the host `Deadcraft\minecraft\logs\latest.log` from your user folder |
