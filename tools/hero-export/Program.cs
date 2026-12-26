// Exports a Deadlock hero (model, materials, textures, animations) from the player's own Deadlock
// install to a local .glb, for the Minecraft client to draw. Nothing exported is ever committed or
// distributed: every player runs this against their own install.
//
//   dotnet run --project tools/hero-export <hero> [--deadlock <install dir>] [--out <dir>] [--triangles <n>] [--pack-only] [--fx]
//
// <hero> is Deadlock's internal name (Celeste is "unicorn"; see citadel_gc_hero_names_english.txt), or "all" for the
// first release's six (HeroData.Heroes).
// Output in %USERPROFILE%\Deadcraft\heroes (or %DEADCRAFT_HOME%\heroes) unless --out is given: <hero>.glb (the full export) and
// <hero>.dchero + <hero>_<material>.png + <hero>.json (what Minecraft loads; see HeroPack and HeroData).
// --pack-only repacks an existing .glb. --fx writes only
// <hero>.dcfx, the hero's visual effects (see FxPack); a full export writes it too.

using System.Diagnostics;
using SteamDatabase.ValvePak;
using ValveResourceFormat.IO;
using ValveResourceFormat.ResourceTypes;
using Deadcraft.HeroExport;

string? hero = null;
string deadlock = @"C:\Program Files (x86)\Steam\steamapps\common\Deadlock";
// Not AppData: a packaged app (the Claude desktop app, say) running this has AppData writes redirected into its
// own package folder, where a Minecraft started elsewhere never finds them.
string? home = Environment.GetEnvironmentVariable("DEADCRAFT_HOME");
string outDir = Path.Combine(string.IsNullOrWhiteSpace(home)
	? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Deadcraft") : home, "heroes");
int triangles = 25000;
bool packOnly = false;
bool fxOnly = false;
for (int i = 0; i < args.Length; i++)
{
	switch (args[i])
	{
		case "--deadlock": deadlock = args[++i]; break;
		case "--out": outDir = args[++i]; break;
		case "--triangles": triangles = int.Parse(args[++i]); break;
		case "--pack-only": packOnly = true; break;
		case "--fx": fxOnly = true; break;
		default: hero = args[i]; break;
	}
}
if (hero == null)
{
	Console.Error.WriteLine("usage: hero-export <hero> [--deadlock <install dir>] [--out <dir>] [--triangles <n>] [--pack-only] [--fx]   (Celeste is \"unicorn\"; \"all\" for the six heroes of v1)");
	return 2;
}

Directory.CreateDirectory(outDir);
string vpk = Path.Combine(deadlock, "game", "citadel", "pak01_dir.vpk");
if (!File.Exists(vpk))
{
	Console.Error.WriteLine($"Deadlock not found: {vpk} (pass --deadlock <install dir>)");
	return 1;
}

using var package = new Package();
package.OptimizeEntriesForBinarySearch();
package.Read(vpk);
using var loader = new GameFileLoader(package, vpk);
var heroes = FxPack.Data(loader, "scripts/heroes.vdata");
var abilities = FxPack.Data(loader, "scripts/abilities.vdata");

foreach (string name in hero == "all" ? HeroData.Heroes : [hero])
{
	if (!Export(name)) return 1;
}
return 0;

bool Export(string name)
{
	// The model's name isn't always the hero's (hero_atlas is Abrams, abrams.vmdl).
	if (!heroes.TryGetValue("hero_" + name, out var data) || !data.TryGetValue("m_strModelName", out var modelName))
	{
		Console.Error.WriteLine($"no hero_{name} in heroes.vdata");
		return false;
	}
	string modelPath = (string)modelName;
	string glbPath = Path.Combine(outDir, name + ".glb"), fxPath = Path.Combine(outDir, name + ".dcfx");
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
		HeroPack.HiddenParts((Model)resource.DataBlock!));
	HeroData.Write(heroes, abilities, name, clips, Path.Combine(outDir, name + ".json"));
	if (!packOnly) FxPack.Write(package, loader, name, modelPath, fxPath);
	return true;
}
