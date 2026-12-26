using System.IO.Compression;
using System.Reflection;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;

namespace Deadcraft.Setup;

/// <summary>
/// Makes a world for matches from a map someone downloaded: the ground and buildings out of its .zip (not its author's
/// player, statistics or data packs), and the file that tells Deadcraft where players start. The maps are their
/// authors' and never come with Deadcraft: tools/maps says where each is from.
/// </summary>
public static partial class MatchWorld
{
	private const int Region = 512;

	public static void Make(string zip, string world)
	{
		if (!File.Exists(zip)) throw new SetupException($"There's no {zip}.");
		if (Directory.Exists(world)) throw new SetupException($"{world} is already there. Move it away first.");
		ZipArchive archive;
		try { archive = ZipFile.OpenRead(zip); }
		catch (InvalidDataException) { throw new SetupException($"{zip} isn't a .zip, or didn't download completely."); }
		using (archive)
		{
			var level = archive.Entries.FirstOrDefault(e => LevelDat().IsMatch(e.FullName)) ?? throw new SetupException($"{zip} holds no Minecraft world.");
			string root = level.FullName[..^"level.dat".Length];
			var maps = Assembly.GetExecutingAssembly().GetManifestResourceNames().Where(n => n.StartsWith("maps/")).ToDictionary(n => n, n =>
			{
				using var s = new StreamReader(Assembly.GetExecutingAssembly().GetManifestResourceStream(n)!);
				return s.ReadToEnd();
			});
			var (name, layout) = maps.FirstOrDefault(m => root.TrimEnd('/', '\\').Equals((string?)JsonNode.Parse(m.Value)!["name"], StringComparison.OrdinalIgnoreCase));
			if (name == null) throw new SetupException("Deadcraft doesn't know that map. It knows: " + string.Join(", ", maps.Values.Select(m => $"{JsonNode.Parse(m)!["name"]} ({JsonNode.Parse(m)!["from"]})")) + ".");
			var border = JsonNode.Parse(layout)!["border"]!;
			double bx = (double)border["x"]!, bz = (double)border["z"]!, near = (double)border["size"]! / 2 + 128;  // the lobby can be outside the border

			// Made beside it first, so a failure half way doesn't leave half a world.
			string making = world.TrimEnd('/', '\\') + ".making";
			if (Directory.Exists(making)) Directory.Delete(making, true);
			foreach (var e in archive.Entries.Where(e => e.FullName.StartsWith(root, StringComparison.Ordinal)))
			{
				string file = e.FullName[root.Length..].Replace('\\', '/');
				var part = Part().Match(file);
				bool keep = file is "level.dat" or "icon.png";
				if (part.Success && e.Length > 0)
				{
					int x = int.Parse(part.Groups[1].Value) * Region, z = int.Parse(part.Groups[2].Value) * Region;
					keep = x < bx + near && x + Region > bx - near && z < bz + near && z + Region > bz - near;
				}
				if (!keep) continue;
				string to = Path.Combine(making, file);
				Directory.CreateDirectory(Path.GetDirectoryName(to)!);
				e.ExtractToFile(to);
			}
			File.WriteAllText(Path.Combine(making, "deadcraft-map.json"), layout);
			Directory.Move(making, world);
		}
	}

	[GeneratedRegex(@"^([^/\\]+[/\\])?level\.dat$")]
	private static partial Regex LevelDat();

	/// <summary>The only other files taken, so nothing in a .zip can land outside the world's folder.</summary>
	[GeneratedRegex(@"^(?:region|entities|poi)/r\.(-?\d{1,5})\.(-?\d{1,5})\.mca$")]
	private static partial Regex Part();
}
