// Exports a Deadlock hero (model, materials, textures, animations) from the player's own Deadlock
// install to a local .glb, for the Minecraft client to draw. Nothing exported is ever committed or
// distributed: every player runs this against their own install.
//
//   dotnet run --project tools/hero-export <hero> [--deadlock <install dir>] [--out <dir>] [--triangles <n>] [--pack-only] [--fx] [--sounds]
//
// <hero> is Deadlock's internal name (Celeste is "unicorn"; see citadel_gc_hero_names_english.txt), or "all" for the
// first release's six (HeroData.Heroes) and "arena", or "arena": the machine, statue and item roll of a match (see ArenaPack).
// Output in %USERPROFILE%\Deadcraft\heroes (or %DEADCRAFT_HOME%\heroes) unless --out is given: <hero>.glb (the full export) and
// <hero>.dchero + <hero>_<material>.png + <hero>.json (what Minecraft loads; see HeroPack and HeroData).
// --pack-only repacks an existing .glb. --fx writes only
// <hero>.dcfx, the hero's visual effects (see FxPack), --sounds only the sounds of moving (see SoundPack); a full export writes
// them too.

using Deadcraft.HeroExport;

string? hero = null;
string deadlock = @"C:\Program Files (x86)\Steam\steamapps\common\Deadlock";
string outDir = Exporter.DefaultFolder;
int triangles = Exporter.Triangles;
bool packOnly = false;
bool fxOnly = false;
bool soundsOnly = false;
for (int i = 0; i < args.Length; i++)
{
	switch (args[i])
	{
		case "--deadlock": deadlock = args[++i]; break;
		case "--out": outDir = args[++i]; break;
		case "--triangles": triangles = int.Parse(args[++i]); break;
		case "--pack-only": packOnly = true; break;
		case "--fx": fxOnly = true; break;
		case "--sounds": soundsOnly = true; break;
		default: hero = args[i]; break;
	}
}
if (hero == null)
{
	Console.Error.WriteLine("usage: hero-export <hero> [--deadlock <install dir>] [--out <dir>] [--triangles <n>] [--pack-only] [--fx] [--sounds]   (Celeste is \"unicorn\"; \"all\" for the six heroes of v1)");
	return 2;
}

if (!Exporter.IsDeadlock(deadlock))
{
	Console.Error.WriteLine($"Deadlock not found in {deadlock} (pass --deadlock <install dir>)");
	return 1;
}
using var exporter = new Exporter(deadlock);
if (soundsOnly)
{
	exporter.ExportSounds(outDir, hero == "all" ? HeroData.Heroes : [hero], true);
	return 0;
}
if (hero is "arena" or "all") exporter.ExportArena(outDir, outDir);
if (hero == "arena") return 0;
foreach (string name in hero == "all" ? HeroData.Heroes : [hero])
{
	if (!exporter.Export(name, outDir, outDir, triangles, packOnly, fxOnly)) return 1;
}
if (!packOnly && !fxOnly) exporter.ExportSounds(outDir, hero == "all" ? HeroData.Heroes : [hero], true);
return 0;
