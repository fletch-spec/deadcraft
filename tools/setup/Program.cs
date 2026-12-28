// Deadcraft Setup: double-click it to play. It
//   1. adds a "Deadcraft" installation to the Minecraft launcher: Fabric, Fabric API and the Deadcraft mod, in a game
//      folder of its own (%USERPROFILE%\Deadcraft\minecraft), so other installations stay as they are;
//   2. makes the hero files from this computer's own Deadlock (they're Valve's, so they can't come with it).
// Running it again updates the mod and makes only the hero files that are missing.
//
//   --server <dir>     instead of the above: a dedicated server in this folder, with a world for matches
//   --minecraft <dir>  --deadlock <dir>   if they aren't where Setup looks
//   --heroes           make every hero file again (after a Deadlock update changed how someone looks)
//   --yes              don't wait for a key at the end

using Deadcraft.HeroExport;
using Deadcraft.Setup;

string? minecraft = null, deadlock = null, server = null;
bool again = false, wait = true;
try
{
	for (int i = 0; i < args.Length; i++)
	{
		string Next() => i + 1 < args.Length ? args[++i] : throw new SetupException($"{args[i]} needs something after it.");
		switch (args[i])
		{
			case "--minecraft": minecraft = Next(); break;
			case "--deadlock": deadlock = Next(); break;
			case "--server": server = Next(); break;
			case "--heroes": again = true; break;
			case "--yes": wait = false; break;
			default:
				throw new SetupException(args[i].EndsWith(".zip", StringComparison.OrdinalIgnoreCase) ? "Deadcraft has maps of its own now and needs no download: just run Setup, then press Play Deadcraft in Minecraft."
					: $"What is {args[i]}? Setup knows --server, --minecraft, --deadlock, --heroes and --yes.");
		}
	}
	Console.WriteLine($"Deadcraft {Launcher.Version} setup\n");
	if (server != null)
	{
		await Launcher.Server(Path.GetFullPath(server));
		Console.WriteLine($"""

			Next:
			  1. Double-click Start.cmd there. The first time it stops and asks you to read Minecraft's EULA; if you agree, say so in eula.txt and start it again.
			  2. In its window, type  op <your Minecraft name>  so you can start matches and add bots.
			  3. Friends outside your home need port 25565 (TCP) forwarded to this computer, and your address. Everyone needs Deadcraft {Launcher.Version}.
			""");
		return 0;
	}
	string game = Path.Combine(Exporter.Home, "minecraft");
	await Launcher.Install(minecraft, game);
	bool heroes = Heroes.Make(deadlock, again);
	Console.WriteLine();
	Console.WriteLine(heroes ? "Done. Open the Minecraft launcher, pick \"Deadcraft\" next to the Play button, start it, and press \"Play Deadcraft\"."
		: "Minecraft is ready, but some of Deadlock's files are missing (see above): you can play, but may not see machines, statues or heroes.");
	Console.WriteLine("With friends: in that world, type  /dhg host <their Minecraft names>  and send them the address it gives you.");
	return heroes ? 0 : 1;
}
catch (Exception e)
{
	Console.WriteLine();
	Console.WriteLine(e is SetupException ? e.Message : $"Something went wrong: {e}");
	return 1;
}
finally
{
	if (wait && !Console.IsInputRedirected)
	{
		Console.WriteLine("\nPress any key to close.");
		Console.ReadKey(true);
	}
}
