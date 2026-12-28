using System.Text.Json;

namespace ArenaMap;

/// <summary>A slope laid over blocks: it rises <see cref="Rise"/> across one block towards <see cref="Dir"/>.
/// <see cref="Y"/> is its low edge's height in sixteenths of a block above the box's floor.</summary>
public readonly record struct Ramp(int X, int Y, int Z, Way Dir, int Rise);

/// <summary>Minecraft's horizontal directions: x is east, z is south.</summary>
public enum Way { East, South, West, North }

/// <summary>One place a hero may appear, in blocks from the box's lowest corner; the yaw is Minecraft's.</summary>
public readonly record struct Spawn(double X, double Y, double Z, double Yaw);

/// <summary>
/// The solid shape of a box of a Minecraft world, as <c>/dhg arena export</c> writes it (ArenaExport.java has the
/// format). Everything here is measured from the box's lowest corner, in sixteenths of a block unless it says blocks.
/// </summary>
public sealed class Arena
{
	public const int Res = 16;
	/// <summary>One cell's solid sixteenths: bit x of row [y * 16 + z].</summary>
	public sealed class Shape
	{
		public readonly ushort[] Rows = new ushort[Res * Res];
		public int[][] Boxes = [];

		public bool Solid(int x, int y, int z) => (Rows[y * Res + z] >> x & 1) != 0;
	}

	public string Name { get; private init; } = "";
	public int SizeX { get; private init; }
	/// <summary>One more than was exported: a fence on the top layer reaches into it.</summary>
	public int SizeY { get; private init; }
	public int SizeZ { get; private init; }
	/// <summary>The block corner that sits at the Deadlock map's origin, in blocks.</summary>
	public (int X, int Y, int Z) Anchor { get; private init; }
	public List<Spawn> Spawns { get; } = [];
	/// <summary>Shape 0 is empty.</summary>
	public List<Shape> Shapes { get; } = [new Shape()];
	public List<Ramp> Ramps { get; } = [];
	private int[] _cells = [];

	public int Cell(int x, int y, int z) =>
		x < 0 || y < 0 || z < 0 || x >= SizeX || y >= SizeY || z >= SizeZ ? 0 : _cells[(y * SizeZ + z) * SizeX + x];

	public Shape At(int x, int y, int z) => Shapes[Cell(x, y, z)];

	/// <summary>Reads an export. <paramref name="ramps"/>: stairs and flights of half-block steps become slopes.</summary>
	public static Arena Read(string json, bool ramps = true)
	{
		using var doc = JsonDocument.Parse(json);
		var root = doc.RootElement;
		if (root.GetProperty("version").GetInt32() != 1) throw new InvalidDataException("The export is from another version of the server mod.");
		int[] from = Ints(root.GetProperty("from")), size = Ints(root.GetProperty("size")), anchor = Ints(root.GetProperty("anchor"));
		if (size.Any(s => s is < 1 or > 1024) || (long)size[0] * (size[1] + 1) * size[2] > 1 << 28) throw new InvalidDataException("The export's size makes no sense.");
		var arena = new Arena
		{
			Name = root.GetProperty("name").GetString()!, SizeX = size[0], SizeY = size[1] + 1, SizeZ = size[2],
			Anchor = (anchor[0] - from[0], anchor[1] - from[1], anchor[2] - from[2]),
		};
		foreach (var s in root.GetProperty("spawns").EnumerateArray())
		{
			var v = s.EnumerateArray().Select(n => n.GetDouble()).ToArray();
			arena.Spawns.Add(new Spawn(v[0] - from[0], v[1] - from[1], v[2] - from[2], v[3]));
		}
		var boxes = new List<int[][]>();
		var stairs = new List<Way?>();
		foreach (var s in root.GetProperty("shapes").EnumerateArray())
		{
			boxes.Add(s.TryGetProperty("boxes", out var b) ? b.EnumerateArray().Select(Ints).ToArray() : []);
			stairs.Add(s.TryGetProperty("stairs", out var w) ? Enum.Parse<Way>(w.GetString()!, true) : null);
		}
		int[] cells = new int[size[0] * size[1] * size[2]];
		int at = 0;
		int[] runs = Ints(root.GetProperty("blocks"));
		for (int i = 0; i + 1 < runs.Length; i += 2)
		{
			if (runs[i] < 0 || runs[i] >= boxes.Count || runs[i + 1] < 0 || at + runs[i + 1] > cells.Length) throw new InvalidDataException("The export's blocks don't fit its box.");
			cells.AsSpan(at, runs[i + 1]).Fill(runs[i]);
			at += runs[i + 1];
		}
		if (at != cells.Length) throw new InvalidDataException("The export's blocks don't fill its box.");
		arena.Fill(cells, boxes, stairs, ramps);
		if (ramps) arena.FindFlights();
		return arena;
	}

	private static int[] Ints(JsonElement e) => e.EnumerateArray().Select(n => n.GetInt32()).ToArray();

	/// <summary>Each cell's own shape together with whatever the block below pushes up into it (fences and walls).</summary>
	private void Fill(int[] cells, List<int[][]> boxes, List<Way?> stairs, bool ramps)
	{
		_cells = new int[SizeX * SizeY * SizeZ];
		int layer = SizeX * SizeZ;
		var known = new Dictionary<(int, int), int> { [(0, 0)] = 0 };
		bool[] reachesUp = [.. boxes.Select(s => s.Any(b => b[4] > Res))];
		for (int i = 0; i < _cells.Length; i++)
		{
			int own = i < cells.Length ? cells[i] : 0, below = i >= layer && reachesUp[cells[i - layer]] ? cells[i - layer] : 0;
			if (ramps && stairs[own] is { } way)
			{
				Ramps.Add(new Ramp(i % SizeX, i / layer * Res, i % layer / SizeX, way, Res));
				own = 0;
			}
			if (!known.TryGetValue((own, below), out int id))
			{
				var shape = new Shape
				{
					Boxes = [.. boxes[own].Concat(boxes[below].Where(b => b[4] > Res).Select(b => new[] { b[0], Math.Max(b[1] - Res, 0), b[2], b[3], b[4] - Res, b[5] }))
						.Select(b => b.Select(v => Math.Clamp(v, 0, Res)).ToArray()).Where(b => b[0] < b[3] && b[1] < b[4] && b[2] < b[5])],
				};
				foreach (var b in shape.Boxes)
					for (int y = b[1]; y < b[4]; y++) for (int z = b[2]; z < b[5]; z++)
						shape.Rows[y * Res + z] |= (ushort)((1 << b[3]) - (1 << b[0]));
				id = Shapes.Count;
				Shapes.Add(shape);
				known[(own, below)] = id;
			}
			_cells[i] = id;
		}
	}

	public static (int X, int Z) Step(Way way) => way switch { Way.East => (1, 0), Way.South => (0, 1), Way.West => (-1, 0), _ => (0, -1) };

	/// <summary>Whether a whole block's width can be stood on at this height, with the half block above it open.</summary>
	private bool Tread(int x, int h, int z)
	{
		if (h <= 0) return false;
		if (h % Res == 0)
			return At(x, h / Res - 1, z).Rows.AsSpan((Res - 1) * Res, Res).IndexOfAnyExcept((ushort)0xFFFF) < 0 && Cell(x, h / Res, z) == 0;
		var rows = At(x, h / Res, z).Rows.AsSpan();
		return rows[..(h % Res * Res)].IndexOfAnyExcept((ushort)0xFFFF) < 0 && rows[(h % Res * Res)..].IndexOfAnyExcept((ushort)0) < 0;
	}

	/// <summary>
	/// Slopes over flights of half-block steps, one block a tread (how slabs make a staircase): two half-block rises in
	/// a row, so a lone slab stays a step. A tread that climbs in two directions, an outside corner, stays as it is.
	/// </summary>
	private void FindFlights()
	{
		const int rise = Res / 2;
		var stairs = Ramps.Select(r => (r.X, r.Y / Res, r.Z)).ToHashSet();
		for (int y = 0; y < SizeY; y++) for (int z = 0; z < SizeZ; z++) for (int x = 0; x < SizeX; x++)
		{
			if (Cell(x, y, z) == 0) continue;
			foreach (int h in new[] { y * Res + rise, (y + 1) * Res })
			{
				if (!Tread(x, h, z) || stairs.Contains((x, h / Res, z))) continue;
				Way? climbs = null;
				int ways = 0;
				foreach (var way in Enum.GetValues<Way>())
				{
					var (dx, dz) = Step(way);
					if (!Tread(x + dx, h + rise, z + dz) || !(Tread(x - dx, h - rise, z - dz) || Tread(x + 2 * dx, h + 2 * rise, z + 2 * dz))) continue;
					climbs = way;
					ways++;
				}
				if (ways == 1) Ramps.Add(new Ramp(x, h, z, climbs!.Value, rise));
			}
		}
	}
}
