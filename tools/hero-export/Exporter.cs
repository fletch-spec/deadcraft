using System.Diagnostics;
using SteamDatabase.ValvePak;
using ValveKeyValue;
using ValveResourceFormat.IO;
using ValveResourceFormat.ResourceTypes;

namespace Deadcraft.HeroExport;

/// <summary>Exports heroes out of one Deadlock install; used by this tool and by Deadcraft Setup.</summary>
public sealed class Exporter : IDisposable
{
	public const int Triangles = 70000;
	private readonly Package package = new();
	private readonly GameFileLoader loader;
	private readonly KVObject heroes, abilities;

	/// <summary>
	/// Where Minecraft looks. Not AppData: a packaged app (the Claude desktop app, say) running this has AppData writes
	/// redirected into its own package folder, where a Minecraft started elsewhere never finds them.
	/// </summary>
	public static string DefaultFolder => Path.Combine(Home, "heroes");

	public static string Home
	{
		get
		{
			string? home = Environment.GetEnvironmentVariable("DEADCRAFT_HOME");
			return string.IsNullOrWhiteSpace(home) ? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Deadcraft") : home;
		}
	}

	private static string Pak(string deadlock) => Path.Combine(deadlock, "game", "citadel", "pak01_dir.vpk");

	public static bool IsDeadlock(string folder) => File.Exists(Pak(folder));

	public Exporter(string deadlock)
	{
		package.OptimizeEntriesForBinarySearch();
		package.Read(Pak(deadlock));
		loader = new GameFileLoader(package, Pak(deadlock));
		heroes = FxPack.Data(loader, "scripts/heroes.vdata");
		abilities = FxPack.Data(loader, "scripts/abilities.vdata");
	}

	public void Dispose()
	{
		loader.Dispose();
		package.Dispose();
	}

	/// <summary>Writes what a match puts in the arena (see <see cref="ArenaPack"/>) to <paramref name="outDir"/>, by way of .glb files in <paramref name="glbDir"/>.</summary>
	public bool ExportArena(string outDir, string glbDir)
	{
		Directory.CreateDirectory(outDir);
		Directory.CreateDirectory(glbDir);
		ArenaPack.Write(package, loader, abilities, outDir, glbDir);
		return true;
	}

	/// <summary>Whether the sounds of moving are all there, for these heroes.</summary>
	public static bool HasSounds(string folder, IEnumerable<string> names) => names.Prepend("movement").All(n => SoundPack.IsCurrent(Path.Combine(folder, n + ".dcsounds")));

	/// <summary>A hero's four, in order.</summary>
	private IEnumerable<KVObject> Signature(KVObject hero) => Enumerable.Range(1, 4).Select(i => abilities[(string)hero["m_mapBoundAbilities"][$"ESlot_Signature_{i}"]]);

	/// <summary>
	/// Writes the sounds of moving (see <see cref="SoundPack"/>): what everyone shares and these heroes' own. Those already there stay,
	/// unless <paramref name="all"/>.
	/// </summary>
	public void ExportSounds(string outDir, IEnumerable<string> names, bool all)
	{
		Directory.CreateDirectory(outDir);
		string shared = Path.Combine(outDir, SoundPack.Shared);
		if (all || !SoundPack.IsCurrent(shared)) SoundPack.WriteShared(package, loader, shared);
		foreach (string name in names)
		{
			string own = Path.Combine(outDir, name + ".dcsounds");
			if ((all || !SoundPack.IsCurrent(own)) && heroes.TryGetValue("hero_" + name, out var data)) SoundPack.Write(package, loader, name, (string)data["m_strModelName"], Signature(data), own);
		}
	}

	/// <summary>
	/// Writes a hero's files to <paramref name="outDir"/>, by way of a full .glb (a few hundred MB, with its textures) in
	/// <paramref name="glbDir"/>. False (having said why) if there is no such hero.
	/// </summary>
	public bool Export(string name, string outDir, string glbDir, int triangles = Triangles, bool packOnly = false, bool fxOnly = false)
	{
		Directory.CreateDirectory(outDir);
		Directory.CreateDirectory(glbDir);
		// The model's name isn't always the hero's (hero_atlas is Abrams, abrams.vmdl).
		if (!heroes.TryGetValue("hero_" + name, out var data) || !data.TryGetValue("m_strModelName", out var modelName))
		{
			Console.Error.WriteLine($"no hero_{name} in heroes.vdata");
			return false;
		}
		string modelPath = (string)modelName;
		string glbPath = Path.Combine(glbDir, name + ".glb"), fxPath = Path.Combine(outDir, name + ".dcfx");
		if (fxOnly)
		{
			FxPack.Write(package, loader, name, modelPath, fxPath);
			return true;
		}
		var resource = loader.LoadFileCompiled(modelPath) ?? throw new InvalidOperationException($"could not load {modelPath}");
		if (!packOnly)
		{
			Console.WriteLine($"model: {modelPath}");
			var exporter = new GltfModelExporter(loader)
			{
				ExportAnimations = true,
				ExportMaterials = true,
				ProgressReporter = new Progress<string>(Console.WriteLine),
			};
			var watch = Stopwatch.StartNew();
			exporter.Export(resource, glbPath, CancellationToken.None);
			Console.WriteLine($"wrote {glbPath} ({new FileInfo(glbPath).Length / 1024} KiB) in {watch.Elapsed.TotalSeconds:F1} s");
		}
		var clips = HeroPack.Write(glbPath, Path.Combine(outDir, name + ".dchero"), triangles,
			HeroPack.HiddenParts((Model)resource.DataBlock!), loader);
		HeroData.Write(heroes, abilities, name, clips, Path.Combine(outDir, name + ".json"));
		if (!packOnly) FxPack.Write(package, loader, name, modelPath, fxPath);
		return true;
	}
}
