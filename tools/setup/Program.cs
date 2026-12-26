// Deadcraft Setup: double-click it to play. It
//   1. adds a "Deadcraft" installation to the Minecraft launcher: Fabric, Fabric API and the Deadcraft mod, in a game
//      folder of its own (%USERPROFILE%\Deadcraft\minecraft), so other installations stay as they are;
//   2. makes the hero files from this computer's own Deadlock (they're Valve's, so they can't come with it).
// Running it again updates the mod and makes only the hero files that are missing.
//
//   Deadcraft-Setup <map.zip>      also sets this computer up to host, with a world made from a downloaded map
//                                  (dropping the .zip on the .exe does this)
//   --minecraft <dir>  --deadlock <dir>   if they aren't where Setup looks
//   --heroes           make every hero file again (after a Deadlock update changed how someone looks)
//   --world <dir>      with a map: only make the world, in this folder
//   --yes              don't wait for a key at the end

using Deadcraft.HeroExport;
using Deadcraft.Setup;

string? map = null, minecraft = null, deadlock = null, world = null;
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
			case "--world": world = Next(); break;
			case "--heroes": again = true; break;
			case "--yes": wait = false; break;
			default:
				if (!args[i].EndsWith(".zip", StringComparison.OrdinalIgnoreCase)) throw new SetupException($"What is {args[i]}? To host, drop a map's .zip on Setup.");
				map = args[i];
				break;
		}
	}
	if (world != null)
	{
		MatchWorld.Make(map ?? throw new SetupException("--world needs a map's .zip too."), world);
		Console.WriteLine($"Made {world}.");
		return 0;
	}

	Console.WriteLine($"Deadcraft {Launcher.Version} setup\n");
	string game = Path.Combine(Exporter.Home, "minecraft");
	await Launcher.Install(minecraft, game, host: map != null);
	if (map != null)
	{
		string save = Path.Combine(game, "saves", "Deadcraft Hunger Games");
		if (Directory.Exists(save)) Console.WriteLine("The match world is already there: kept.");
		else
		{
			MatchWorld.Make(map, save);
			Console.WriteLine("Match world made.");
		}
	}
	bool heroes = Heroes.Make(deadlock, again);
	Console.WriteLine();
	Console.WriteLine(heroes ? "Done. Open the Minecraft launcher, pick \"Deadcraft\" next to the Play button, and play."
		: "Minecraft is ready, but some of Deadlock's files are missing (see above): you can play, but may not see machines, statues or heroes.");
	if (map != null) Console.WriteLine("To host: open the world \"Deadcraft Hunger Games\", then type  /dhg host <your friends' Minecraft names>");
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
