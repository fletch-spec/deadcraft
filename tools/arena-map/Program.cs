// Minecraft arena to Deadlock map.
//
//   1. In Minecraft, with the Deadcraft server mod: /dhg arena export
//      (or any box of a world: /dhg arena export <corner> <corner> <name>, standing where heroes should appear)
//      It writes %USERPROFILE%\Deadcraft\maps\<name>.json.
//   2. .\tools\make-arena-map.ps1 <name>     converts, compiles, checks and installs the map
//
// or this program on its own:
//   dotnet run --project tools/arena-map -- <export.json> [-o <map.vmap>] [--no-ramps]
//       writes a Hammer map (next to the export unless -o says where): the arena's outside as collision, stairs and half-block flights as ramps
//   dotnet run --project tools/arena-map -- <export.json> --check <map.vpk or map.vmap> [--no-ramps]
//       compares a map's collision with the blocks it was made from
using System.Diagnostics;
using System.Numerics;
using ArenaMap;

string? input = null, output = null, check = null;
bool ramps = true;
for (int i = 0; i < args.Length; i++)
{
	if (args[i] == "-o" && i + 1 < args.Length) output = args[++i];
	else if (args[i] == "--check" && i + 1 < args.Length) check = args[++i];
	else if (args[i] == "--no-ramps") ramps = false;
	else if (input == null && !args[i].StartsWith('-')) input = args[i];
	else return Fail($"Don't know what to do with '{args[i]}'.");
}
if (input == null) return Fail("Which export? Usage is at the top of tools/arena-map/Program.cs.");
try
{
	var watch = Stopwatch.StartNew();
	var arena = Arena.Read(File.ReadAllText(input), ramps);
	Console.WriteLine($"{arena.Name}: {arena.SizeX} x {arena.SizeY - 1} x {arena.SizeZ} blocks, {arena.Ramps.Count} blocks of ramp, {arena.Spawns.Count} places to appear");
	if (check != null)
	{
		var found = check.EndsWith(".vpk", StringComparison.OrdinalIgnoreCase) ? HammerMap.ReadCollision(check) : HammerMap.ReadFaces(check);
		return Report($"{Path.GetFileName(check)} ({found.Count} triangles)", Check.Run(arena, [.. found.Select(t => t.Select(p => HammerMap.FromMap(arena, p)).ToArray())])) ? 0 : 1;
	}
	var faces = Surface.Build(arena);
	if (faces.Count == 0) return Fail("There's nothing solid in the export.");
	float reach = faces.SelectMany(f => f).Select(p => HammerMap.ToMap(arena, p)).Max(p => Math.Max(Math.Abs(p.X), Math.Max(Math.Abs(p.Y), Math.Abs(p.Z))));
	if (reach > HammerMap.Reach) return Fail($"The arena reaches {reach / 64:0} blocks from its middle; a Deadlock map holds {HammerMap.Reach / 64:0}.");
	string repo = Repo();
	output ??= Path.ChangeExtension(input, ".vmap");
	HammerMap.Write(arena, faces, Path.Combine(repo, "maps", "deadcraft_void.vmap"), output);
	Console.WriteLine($"{faces.Count} faces, reaching {reach / 64:0.#} blocks from the map's origin");
	bool good = Report(Path.GetFileName(output), Check.Run(arena, [.. HammerMap.ReadFaces(output).Select(t => t.Select(p => HammerMap.FromMap(arena, p)).ToArray())]));
	Console.WriteLine($"wrote {output} in {watch.Elapsed.TotalSeconds:0.0} s");
	return good ? 0 : 1;
}
catch (Exception e) when (e is IOException or InvalidDataException or System.Text.Json.JsonException or KeyNotFoundException)
{
	return Fail(e.Message);
}

static bool Report(string what, Check.Result r)
{
	Console.WriteLine($"check of {what}: {r.Lines} lines met {r.Surfaces} surfaces; {r.Missing} missing, {r.Stray} in the open, {r.Buried} inside blocks: {(r.Good ? "matches the blocks" : "DOES NOT match the blocks")}");
	foreach (string e in r.Examples) Console.WriteLine("  " + e);
	return r.Good;
}

static int Fail(string why)
{
	Console.Error.WriteLine(why);
	return 1;
}

static string Repo()
{
	for (var d = new DirectoryInfo(AppContext.BaseDirectory); d != null; d = d.Parent)
		if (File.Exists(Path.Combine(d.FullName, "maps", "deadcraft_void.vmap"))) return d.FullName;
	throw new FileNotFoundException("Can't find maps/deadcraft_void.vmap above this program.");
}
