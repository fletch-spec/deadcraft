# Playing Deadcraft (v1.0.0-beta.2)

You're a Deadlock hero in a Minecraft city at night: their movement, gun, melee and four abilities, against up to five others, bots or friends. Mobs, four bosses, an urn, and items of both games. The last one standing wins, after about 20 minutes.

Everyone needs:

- Windows, and Minecraft: Java Edition (opened and signed in at least once)
- Deadlock, installed through Steam. It doesn't need to be running: the heroes, their sounds and effects are read from your own copy.

## Install

1. Close Minecraft and its launcher.
2. Run `Deadcraft-Setup.exe`. Windows may say it doesn't know the program: **More info**, then **Run anyway**. The first time takes about four minutes, while it makes files from your Deadlock.
3. Open the Minecraft launcher, pick **Deadcraft** next to the Play button, and start it.

Your other Minecraft installations, worlds and mods stay as they are: Deadcraft has a folder of its own, `Deadcraft` in your user folder. To update, run the new Setup the same way. Everyone in a game needs the same version, and is told so if they don't have it.

## Play

**Play Deadcraft** on the title screen opens your own match world. The first time, the city is built around you in a few seconds.

- **Against bots:** type `/dhg bots 5` in the lobby. `/dhg bots 5 easy` and `hard` are the other strengths, `/dhg bots 0` sends them away.
- **With friends:** see [Host a game](#host-a-game). To join one: **Multiplayer**, **Direct Connection**, and the address the host gives you.

The first time, a screen with the six heroes opens. Pick one there; `F8` opens it again, with a list of what to do in a match. `H` shows how to play in short. In the lobby you have all your abilities, and a statue and a machine to practise on. When you're set, press a stone button on the lobby's tree, or **I'm ready** in chat.

### Keys

| | |
|---|---|
| `Left Shift` | dash, in the air too |
| `Left Ctrl` | crouch; in a dash or down stairs, slide |
| `Space` | jump, again in the air, or off a wall. Held at a ledge: climb it |
| Left mouse | shoot |
| Right mouse | use the weapon in your other hand: strike with a sword, axe or mace (held: a heavy one), shoot a bow or crossbow (held for a second: twice the damage), throw a trident. With food, a potion or snowballs in your hand: use that |
| `R` | reload |
| `Q` | melee: a tap is light, held is a heavy one that lunges. |
| `F` | parry. Whoever's melee you parry is stunned |
| `1` to `4` | your abilities. While a choice of three is open: pick |
| `5` to `9`, wheel | the hotbar |
| `E` | take the weapon or armour at your feet in place of yours; otherwise your things |
| `G` | drop |
| `Tab` | the map, and how everyone is doing |
| `F8`, `H` | heroes and what to do; how to play |
| `F6`, `F7` | write to the host; the same with a picture |

All of them can be changed under Options, Controls. The ring around the crosshair is your stamina: dashes and jumps in the air take some.

### A match

1. **Souls** make you stronger. Camps of mobs, crates, the urn, bosses, and whoever you defeat give them. They bring levels, up to 16, and levels bring your abilities and their upgrades by themselves.
2. **Golden statues** break by a shot or a blow and drop something: apples, potions, arrows, snowballs, or a little more health, gun damage or spirit for the rest of the match.
3. **Machines** (Sinner's Sacrifice, small and red on the map) take four melee hits and give you a choice of three. After the third hit a needle sweeps across a bar: land the last one in the light and it's better still.
4. **Items** are Deadlock's and Minecraft's mixed. Nine of Deadlock's count at once. Of Minecraft's you have one weapon, on your back until you use it, and one of each piece of armour. A better one takes the old one's place, and two equal ones become the next better: iron, gold, diamond, netherite. Nothing wears out.
5. **Camps** come back after four minutes. One mob in each has a piece with a name of its own, and drops it once in a match.
6. **Bosses** are the four stages: the Illager Captain, the Warden, the Wither, the Ender Dragon. The first comes at minute 3, each of the others a minute after the one before is gone. Everyone who did a fair part chooses more health, spirit or gun damage for good. While one lives, its followers hunt those who stay away. A boss nobody fights weakens after four minutes.
7. **The urn** comes in each of the first three stages. Carry it to where the map says.
8. **Animals:** a frog makes you 5% faster, up to five of them. The sheep gives spirit damage, the cow health, the pig gun damage, until you fall.
9. **If you fall** you're back after a few seconds, later each time, with 15% fewer souls and without the one thing whoever did it picked. Once the last boss is gone, a fall is final and the border closes on its square.

`/dhg map islands` in the lobby is another map: small islands in the sky, a short match with one life and no bosses. Falling off means you're out. `/dhg map city` goes back.

## Host a game

In your match world, type `/dhg host` and your friends' Minecraft names, such as `/dhg host Alice Bob`. Only they can join. Do this each time you open the world; after the first time, just `/dhg host`. Then give them your address (below). Closing the world ends the game for everyone.

On a laptop: plug it in, and keep it from sleeping with the lid open.

| In the lobby | |
|---|---|
| `/dhg start` | start without waiting for everyone |
| `/dhg stop` | end the match (at any time) |
| `/dhg bots <0 to 5>` | others for the computer to play |
| `/dhg map city`, `islands` | the map |
| `/dhg night off`, `on` | day without fog, or night with it |

What friends send with `F6` and `F7` is in `deadcraft-feedback.json` in the game's folder (`Deadcraft\minecraft`), and the pictures beside it. `deadcraft-matches.jsonl` says what happened in each match. Both have players' names in them, so share them with care.

### Your address

Friends outside your home need a way in. Either:

- **Port forwarding**: in your router's settings, forward TCP port `25565` to the computer you host on (its own address in your home, such as `192.168.1.20`: `ipconfig` shows it). The address is your public IP address (search the web for "what is my IP"). Friends install nothing more, but anyone who has the address can knock; your list of names keeps them out. Remove the rule when you no longer need it.
- **[Tailscale](https://tailscale.com)**: a private network between your computers. You and each friend install it, and you share your computer with them. The address is your computer's Tailscale address (`100.…`). Nothing is opened to the internet.

If Windows asks whether Java may use the network, allow it.

### A server that runs by itself

For a game that goes on without you. In a terminal, where Setup is:

```
.\Deadcraft-Setup.exe --server C:\DeadcraftServer
```

Then double-click `Start.cmd` in that folder. The first time it stops and asks you to read Minecraft's EULA; if you agree, say so in `eula.txt` and start it again. In its window, `op <your Minecraft name>` lets you use the commands above, and `dhg host <names>` says who may join. It needs Java 25: it uses the Minecraft launcher's, which is there once you've played 26.3. Only one server or hosted world can use port 25565 at a time. Run Setup the same way to update it: the world and settings stay.

## If something's wrong

| | |
|---|---|
| No "Play Deadcraft" on the title screen | Pick the **Deadcraft** installation in the launcher, and run Setup again if it's still missing |
| No heroes, machines or statues, only sparks and glows | Run Setup again, with Deadlock installed. If they look wrong after a Deadlock update: `Deadcraft-Setup.exe --heroes` |
| "You're not on this game's list" | The host types `/dhg host` and your name |
| "This server has Deadcraft … and yours is older" (or newer) | You and the host run the same `Deadcraft-Setup.exe` |
| Can't connect | Check the address, and that the host typed `/dhg host` since opening the world. The router may have given the host's computer a new address since the port was forwarded |
| Anything else | Send the host `Deadcraft\minecraft\logs\latest.log` from your user folder |
