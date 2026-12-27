using System.Text.RegularExpressions;
using Deadcraft.HeroExport;
using Microsoft.Win32;

namespace Deadcraft.Setup;

/// <summary>Makes the hero files from the player's own Deadlock.</summary>
public static partial class Heroes
{
	private const string Arena = "arena", Sounds = "sounds";
	private static readonly Dictionary<string, string> Names = new()
	{
		["unicorn"] = "Celeste", ["haze"] = "Haze", ["inferno"] = "Infernus", ["atlas"] = "Abrams", ["gigawatt"] = "Seven", ["wraith"] = "Wraith",
	};

	/// <summary>Makes those that are missing or from an older version, or <paramref name="all"/>. True if every hero is there afterwards.</summary>
	public static bool Make(string? deadlock, bool all)
	{
		string folder = Exporter.DefaultFolder;
		// The .dcfx is written last: with it, the hero is complete.
		var toMake = HeroData.Heroes.Where(h => all || !HeroPack.IsCurrent(Path.Combine(folder, h + ".dchero")) || !FxPack.IsCurrent(Path.Combine(folder, h + ".dcfx"))).ToList();
		bool arena = all || !ArenaPack.IsCurrent(folder);
		bool sounds = all || !Exporter.HasSounds(folder, HeroData.Heroes);
		if (toMake.Count == 0 && !arena && !sounds)
		{
			Console.WriteLine("Files from Deadlock: all there.");
			return true;
		}
		deadlock ??= Find();
		if (deadlock == null || !Exporter.IsDeadlock(deadlock))
		{
			Console.WriteLine(deadlock == null ? "Can't find Deadlock. Install it with Steam and run this again to see machines, statues and heroes" : $"There's no Deadlock in {deadlock}");
			return false;
		}
		Console.WriteLine($"Making files from {deadlock} ({(toMake.Count > 0 ? "this takes three or four minutes, once" : "a few seconds")}):");
		string work = Path.Combine(folder, "making");
		var output = Console.Out;
		int missing = 0;
		Directory.CreateDirectory(folder);
		string log = Path.Combine(folder, "setup.log");
		using var details = new StreamWriter(log) { AutoFlush = true };
		var error = Console.Error;
		// Everything the exporter says goes to the log; the player sees names.
		Console.SetOut(details);
		Console.SetError(details);
		try
		{
			using var exporter = new Exporter(deadlock);
			// Machines, statues and the item roll first: today's game needs those most.
			var steps = new List<string>(toMake);
			if (sounds) steps.Insert(0, Sounds);
			if (arena) steps.Insert(0, Arena);
			foreach (string hero in steps)
			{
				output.Write($"  {(hero == Arena ? "Machines, statues and the item roll" : hero == Sounds ? "Sounds of moving" : Names.GetValueOrDefault(hero, hero))}... ");
				try
				{
					if (hero == Sounds)
					{
						exporter.ExportSounds(folder, HeroData.Heroes, all);
						output.WriteLine("done");
						continue;
					}
					string glb = Path.Combine(work, hero);
					bool made = hero == Arena ? exporter.ExportArena(folder, glb) : exporter.Export(hero, folder, glb);
					Directory.Delete(glb, true);  // some 300 MB nobody needs now
					if (!made) throw new InvalidOperationException("not in this Deadlock");
					output.WriteLine("done");
				}
				catch (Exception e)
				{
					missing++;
					details.WriteLine(e);
					output.WriteLine($"failed: {e.Message} (details in {log})");
				}
			}
		}
		finally
		{
			Console.SetOut(output);
			Console.SetError(error);
		}
		if (Directory.Exists(work)) Directory.Delete(work, true);
		return missing == 0;
	}

	/// <summary>Deadlock's folder, from Steam's list of its libraries.</summary>
	private static string? Find()
	{
		var steam = new[]
		{
			Registry.GetValue(@"HKEY_CURRENT_USER\Software\Valve\Steam", "SteamPath", null) as string,
			Registry.GetValue(@"HKEY_LOCAL_MACHINE\SOFTWARE\WOW6432Node\Valve\Steam", "InstallPath", null) as string,
			@"C:\Program Files (x86)\Steam",
		}.OfType<string>().Distinct().ToList();
		var libraries = new List<string>(steam);
		foreach (string s in steam)
		{
			string list = Path.Combine(s, "steamapps", "libraryfolders.vdf");
			if (File.Exists(list)) libraries.AddRange(LibraryPath().Matches(File.ReadAllText(list)).Select(m => m.Groups[1].Value.Replace(@"\\", @"\")));
		}
		return libraries.Select(l => Path.GetFullPath(Path.Combine(l, "steamapps", "common", "Deadlock"))).FirstOrDefault(Exporter.IsDeadlock);
	}

	[GeneratedRegex("\"path\"\\s+\"([^\"]+)\"")]
	private static partial Regex LibraryPath();
}
