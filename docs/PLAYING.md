# Playing Deadcraft with friends (v0.1.1)

A test version: a Hunger Games match in Minecraft where everyone is a Deadlock hero. For now you fight with your fists, and the Deadlock items in chests do nothing yet.

Everyone needs:

- Windows, and Minecraft: Java Edition (opened and signed in at least once)
- Deadlock, installed through Steam. It doesn't need to be running: the heroes' looks are read from it.

## Install

1. Close Minecraft and its launcher.
2. Run `Deadcraft-Setup.exe`. Windows may say it doesn't know the program: **More info**, then **Run anyway**. The first time takes three or four minutes, while it makes the hero files from your Deadlock.
3. Open the Minecraft launcher, pick **Deadcraft** next to the Play button, and play.

Your other Minecraft installations, worlds and mods stay as they are: Deadcraft has a folder of its own, `Deadcraft` in your user folder.

To update, run the new `Deadcraft-Setup.exe` the same way. Everyone needs the same version. If the heroes' files have changed too, it makes them again (three or four minutes).

## Join a game

**Multiplayer**, then **Direct Connection**, then the address the host gives you.

In chat, click a hero (or type `/dhg hero haze`), then **I'm ready**. The match starts when everyone is ready. F5 shows your own hero. Stand on your start spot until the countdown ends; nobody can hurt you for the first 15 seconds. You heal slowly, and only once nobody has hurt you for 10 seconds. Last one standing wins.

## Host a game

1. Download a map. Deadcraft knows [Golden Gorge](https://www.curseforge.com/minecraft/worlds/golden-gorge) by DoctorChosen (all rights reserved: get your own copy, don't pass it on).
2. Drop its `.zip` onto `Deadcraft-Setup.exe`. That installs everything above, plus hosting and a world called **Deadcraft Hunger Games**.
3. In Minecraft, open that world. The first time, it asks to upgrade it: **I Know What I'm Doing!**, then **Yes**.
4. Type `/dhg host` and your friends' Minecraft names, such as `/dhg host Alice Bob`. Only they can join. Do this each time you open the world; after the first time, just `/dhg host`.
5. Give them your address (below).

On a laptop: plug it in, and keep it from sleeping with the lid open. If it also runs another Minecraft server, stop that one first: both use port 25565.

`/dhg start` starts without waiting for everyone; `/dhg stop` ends a match. Closing the world ends the game for everyone.

### Your address

Friends outside your home need a way in. Either:

- **Port forwarding**: in your router's settings, forward TCP port `25565` to the computer you host on (its own address in your home, such as `192.168.1.20`: `ipconfig` shows it). The address is your public IP address (search the web for "what is my IP"). Friends install nothing more, but anyone who has the address can knock; the list in step 4 keeps them out. Remove the rule when you're done testing.
- **[Tailscale](https://tailscale.com)**: a private network between your computers. You and each friend install it, and you share your computer with them. The address is your computer's Tailscale address (`100.…`). Nothing is opened to the internet.

If Windows asks whether Java may use the network, allow it.

## If something's wrong

| | |
|---|---|
| Someone looks like a Minecraft player | Run Setup again, with Deadlock installed. After a Deadlock update: `Deadcraft-Setup.exe --heroes` |
| "You're not on this game's list" | The host types `/dhg host` and your name |
| Can't connect | Check the address, and that the host typed `/dhg host` since opening the world. The host's router may have given the computer a new address since the port was forwarded |
| Anything else | Send the host `Deadcraft\minecraft\logs\latest.log` from your user folder |
