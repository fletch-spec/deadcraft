using System.Numerics;
using System.Text.Json;
using ArenaMap;
using Xunit;

/// <summary>Small builds, written as the server mod exports them, through the converter and back.</summary>
public class ArenaMapTests
{
	// Shapes: 1 full block, 2 bottom slab, 3 fence, 4 to 7 stairs climbing east, south, west and north, 8 top slab.
	private static readonly object[] Shapes =
	[
		new { }, Boxes([0, 0, 0, 16, 16, 16]), Boxes([0, 0, 0, 16, 8, 16]), Boxes([6, 0, 6, 10, 24, 10]),
		Stairs("east", [8, 8, 0, 16, 16, 16]), Stairs("south", [0, 8, 8, 16, 16, 16]), Stairs("west", [0, 8, 0, 8, 16, 16]), Stairs("north", [0, 8, 0, 16, 16, 8]),
		Boxes([0, 8, 0, 16, 16, 16]),
	];

	private static object Boxes(params int[][] boxes) => new { boxes };

	private static object Stairs(string way, int[] step) => new { boxes = new int[][] { [0, 0, 0, 16, 8, 16], step }, stairs = way };

	/// <summary>Layers from the bottom, each a list of rows (z) of digits (x).</summary>
	private static Arena Build(bool ramps, params string[][] layers)
	{
		var runs = layers.SelectMany(l => l.SelectMany(r => r)).SelectMany(c => new[] { c - '0', 1 }).ToArray();
		return Arena.Read(JsonSerializer.Serialize(new
		{
			version = 1, name = "test", from = new[] { -3, 60, 5 }, size = new[] { layers[0][0].Length, layers.Length, layers[0].Length },
			anchor = new[] { -2, 61, 6 }, spawns = new[] { new[] { -1.5, 62, 7.5, 90 } }, shapes = Shapes, blocks = runs,
		}), ramps);
	}

	private static List<Vector3[]> Triangles(IEnumerable<Vector3[]> faces) =>
		[.. faces.SelectMany(f => Enumerable.Range(2, f.Length - 2).Select(i => new[] { f[0], f[i - 1], f[i] }))];

	private static Check.Result Convert(Arena arena) => Check.Run(arena, Triangles(Surface.Build(arena)));

	private static void Matches(Arena arena)
	{
		var r = Convert(arena);
		Assert.True(r.Good, string.Join("\n", r.Examples));
	}

	[Fact]
	public void AFloorIsOneBoxWhateverItsSize()
	{
		var arena = Build(true, ["1111", "1111", "1111"]);
		Assert.Equal(6, Surface.Build(arena).Count);
		Matches(arena);
	}

	[Fact]
	public void SlabsAndFencesKeepTheirShape()
	{
		var arena = Build(true, ["111", "111"], ["203", "080"], ["000", "001"]);
		Assert.Empty(arena.Ramps);
		Matches(arena);
		Assert.True(arena.At(2, 2, 0).Solid(8, 7, 8) && !arena.At(2, 2, 0).Solid(8, 8, 8), "the fence reaches half a block into the next layer");
	}

	[Theory]
	[InlineData('4', Way.East)]
	[InlineData('5', Way.South)]
	[InlineData('6', Way.West)]
	[InlineData('7', Way.North)]
	public void StairsAreRamps(char stairs, Way way)
	{
		string row = $"0{stairs}0", none = "000";
		var arena = Build(true, ["111", "111", "111"], [none, row, none]);
		Assert.Equal([new Ramp(1, 16, 1, way, 16)], arena.Ramps);
		Matches(arena);
		// And with a block against each side in turn, and in the air.
		Matches(Build(true, ["111", "111", "111"], ["010", $"1{stairs}1", "010"]));
		Matches(Build(true, ["000", "000", "000"], [none, row, none]));
		var asBuilt = Build(false, ["111", "111", "111"], [none, row, none]);
		Assert.Empty(asBuilt.Ramps);
		Matches(asBuilt);
	}

	[Fact]
	public void AFlightOfStairsIsOneSlope()
	{
		var arena = Build(true, ["11111", "11111"], ["04111", "04111"], ["00411", "00411"], ["00041", "00041"]);
		Assert.Equal(6, arena.Ramps.Count);
		Matches(arena);
		Assert.Equal(3, Surface.Build(arena).Count(f => Normal(f) is { Y: > 0.1f and < 0.9f }));  // one a step, both blocks wide
	}

	[Fact]
	public void AFlightOfSlabsIsOneSlopeFromTheFloorToTheTop()
	{
		var arena = Build(true, ["1111111"], ["0021111"], ["0000211"]);
		Assert.Equal([1, 2, 3, 4], arena.Ramps.Select(r => r.X).Order());
		foreach (var r in arena.Ramps) Assert.Equal((Way.East, 8, 16 + 8 * (r.X - 1)), (r.Dir, r.Rise, r.Y));
		Matches(arena);
	}

	[Fact]
	public void ALoneSlabIsStillAStep() => Assert.Empty(Build(true, ["11111"], ["00200"]).Ramps);

	[Fact]
	public void AnythingBuiltOfTheseMatches()
	{
		var random = new Random(1);
		for (int i = 0; i < 60; i++)
		{
			string[][] layers = [.. Enumerable.Range(0, 5).Select(_ => Enumerable.Range(0, 5).Select(_ =>
				string.Concat(Enumerable.Range(0, 5).Select(_ => random.Next(2) == 0 ? '0' : (char)('1' + random.Next(8))))).ToArray())];
			Matches(Build(i % 3 != 0, layers));
		}
	}

	[Fact]
	public void TheCheckNoticesMistakes()
	{
		var arena = Build(true, ["111", "111", "111"], ["000", "040", "000"]);
		var faces = Surface.Build(arena);
		for (int i = 0; i < faces.Count; i++)
		{
			if (Normal(faces[i]) is { Y: < 0.1f } side && faces[i].Length == 3 && side.Y > -0.1f) continue;  // found by other lines only if they pass it
			Assert.False(Check.Run(arena, Triangles(faces.Where((_, n) => n != i))).Good, "a face is missing");
			Assert.False(Check.Run(arena, Triangles(faces.Select((f, n) => n == i ? [.. f.Reverse()] : f))).Good, "a face looks inwards");
		}
		Assert.False(Check.Run(arena, Triangles(faces.Append([new(0, 40, 0), new(0, 40, 48), new(48, 40, 48), new(48, 40, 0)]))).Good, "there's a face in the open");
	}

	[Fact]
	public void TheMapFileHoldsTheSameFacesAndTheSpawns()
	{
		var arena = Build(true, ["111", "111", "111"], ["000", "042", "000"]);
		string file = Path.Combine(Path.GetTempPath(), $"arena-map-{Guid.NewGuid():N}.vmap");
		try
		{
			HammerMap.Write(arena, Surface.Build(arena), Path.Combine(AppContext.BaseDirectory, "deadcraft_void.vmap"), file);
			var r = Check.Run(arena, [.. HammerMap.ReadFaces(file).Select(t => t.Select(p => HammerMap.FromMap(arena, p)).ToArray())]);
			Assert.True(r.Good, string.Join("\n", r.Examples));
			using var map = Datamodel.Datamodel.Load(file, Datamodel.Codecs.DeferredMode.Disabled);
			var children = (Datamodel.ElementArray)((Datamodel.Element)map.Root!["world"]!)["children"]!;
			var spawns = children.Where(c => c.ClassName == "CMapEntity" && (string)((Datamodel.Element)c["entity_properties"]!)["classname"]! == "info_team_spawn").ToList();
			Assert.Equal(2, spawns.Count);  // one a team
			// Half a block east, one up and one and a half south of the anchor: Minecraft's south is Deadlock's -y.
			Assert.All(spawns, s => Assert.Equal(new Vector3(32, -96, 64 + 8), (Vector3)s["origin"]!));
			Assert.Equal(children.Count, children.Select(c => (int)c["nodeID"]!).Distinct().Count());
		}
		finally
		{
			File.Delete(file);
		}
	}

	private static Vector3 Normal(Vector3[] f) => Vector3.Normalize(Vector3.Cross(f[1] - f[0], f[2] - f[0]));
}
