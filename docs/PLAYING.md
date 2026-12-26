# Playing Deadcraft with friends (v0.2.2)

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

At the start there is one statue and one machine to practise on. They give nothing, and come back after a few seconds.

In chat, click **I'm ready**. The match starts when everyone is. Stand on your start spot until the countdown ends.

1. **Fly.** You are thrown into the air wearing an elytra: press jump while falling to glide. The first landing can't hurt you, and nobody can for the first 15 seconds. You keep the elytra, but armour goes in the same place.
2. **Find something to break.** Beams of light mark those you can reach from the air: gold for statues, blue for machines. More are hidden under roofs, with only sparks above them. Punch at full strength: let the attack bar fill between hits.
   - **Golden statue:** one hit. A common item.
   - **Sinner's Sacrifice machine:** four hits, better items. After the third, a needle sweeps across a bar under your crosshair. Land the last hit while it's in the bright part and the item is enhanced.
3. **Pick one of three** with `1`, `2` or `3`. You can still move while you choose. If someone attacks you for 3 seconds, or you wait 20, one is picked for you.
4. **Kill someone** and you pick one of three things they had.

Whoever lands the last hit gets the roll. Each machine and statue breaks once; a few come back after three minutes. The border closes, you heal slowly once nobody has hurt you for 10 seconds, and the last one standing wins.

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

`/dhg play heroes` goes back to v0.1's game: everyone a Deadlock hero, fists only. `/dhg play minecraft` returns to this one.

`/dhg start` starts without waiting for everyone; `/dhg stop` ends a match. Closing the world ends the game for everyone.

### Your address

Friends outside your home need a way in. Either:

- **Port forwarding**: in your router's settings, forward TCP port `25565` to the computer you host on (its own address in your home, such as `192.168.1.20`: `ipconfig` shows it). The address is your public IP address (search the web for "what is my IP"). Friends install nothing more, but anyone who has the address can knock; the list in step 4 keeps them out. Remove the rule when you're done testing.
- **[Tailscale](https://tailscale.com)**: a private network between your computers. You and each friend install it, and you share your computer with them. The address is your computer's Tailscale address (`100.…`). Nothing is opened to the internet.

If Windows asks whether Java may use the network, allow it.

## If something's wrong

| | |
|---|---|
| No machines or statues, only sparks and beams | Run Setup again, with Deadlock installed. If they look wrong after a Deadlock update: `Deadcraft-Setup.exe --heroes` |
| "You're not on this game's list" | The host types `/dhg host` and your name |
| Can't connect | Check the address, and that the host typed `/dhg host` since opening the world. The host's router may have given the computer a new address since the port was forwarded |
| Anything else | Send the host `Deadcraft\minecraft\logs\latest.log` from your user folder |
