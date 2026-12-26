using System.Numerics;

namespace ArenaMap;

/// <summary>
/// Compares a set of triangles with the arena they should be the outside of. Straight lines are sent through every
/// block along all three axes: each must meet a surface, facing out, exactly where the blocks start and end, and nowhere
/// in the open.
/// </summary>
public static class Check
{
	private const float Close = 0.05f;  // sixteenths of a block: a fifth of a Deadlock unit
	private static readonly (float U, float V)[] Offsets = [(3.3f, 5.7f), (12.4f, 9.6f)];

	public sealed record Result(long Lines, long Surfaces, int Missing, int Stray, int Buried, List<string> Examples)
	{
		public bool Good => Missing == 0 && Stray == 0 && Surfaces > 0;
	}

	public static Result Run(Arena arena, IReadOnlyList<Vector3[]> triangles)
	{
		int[] size = [arena.SizeX, arena.SizeY, arena.SizeZ];
		var rampsIn = arena.Ramps.ToLookup(r => (r.X, r.Y / Arena.Res, r.Z));
		long lines = 0, surfaces = 0;
		int missing = 0, stray = 0, buried = 0;
		var examples = new List<string>();
		for (int axis = 0; axis < 3; axis++)
		{
			int ua = (axis + 1) % 3, va = (axis + 2) % 3;
			// Where each line meets a triangle.
			var hits = new Dictionary<(int U, int V, int O), List<(float At, bool Up)>>();
			foreach (var t in triangles)
			{
				Vector2 A(int i) => new(t[i][ua], t[i][va]);
				Vector2 a = A(0), b = A(1), c = A(2);
				float area = Cross(b - a, c - a);
				if (Math.Abs(area) < 1e-3f) continue;
				var min = Vector2.Min(a, Vector2.Min(b, c)) / Arena.Res;
				var max = Vector2.Max(a, Vector2.Max(b, c)) / Arena.Res;
				for (int u = Math.Max((int)min.X, 0); u <= Math.Min((int)max.X, size[ua] - 1); u++) for (int v = Math.Max((int)min.Y, 0); v <= Math.Min((int)max.Y, size[va] - 1); v++)
					for (int o = 0; o < Offsets.Length; o++)
					{
						var p = new Vector2(u * Arena.Res + Offsets[o].U, v * Arena.Res + Offsets[o].V);
						float wa = Cross(b - p, c - p) / area, wb = Cross(c - p, a - p) / area, wc = 1 - wa - wb;
						if (wa < 0 || wb < 0 || wc < 0) continue;
						if (!hits.TryGetValue((u, v, o), out var list)) hits[(u, v, o)] = list = [];
						list.Add((wa * t[0][axis] + wb * t[1][axis] + wc * t[2][axis], area > 0));
					}
			}
			for (int u = 0; u < size[ua]; u++) for (int v = 0; v < size[va]; v++) for (int o = 0; o < Offsets.Length; o++)
			{
				lines++;
				var solid = Solid(arena, rampsIn, axis, size[axis], u, v, Offsets[o].U, Offsets[o].V);
				var met = hits.GetValueOrDefault((u, v, o)) ?? [];
				surfaces += solid.Count * 2;
				void Say(string what, float at)
				{
					if (examples.Count < 8) examples.Add($"{what} on the line along {"xyz"[axis]} through {"xyz"[ua]} {u}, {"xyz"[va]} {v}, at {at / Arena.Res:0.###} blocks");
				}
				foreach (var (start, end) in solid) foreach (var (at, up) in new[] { (start, false), (end, true) })
					if (!met.Any(h => h.Up == up && Math.Abs(h.At - at) < Close))
					{
						missing++;
						Say("no surface", at);
					}
				foreach (var (h, _) in met)
				{
					if (solid.Any(s => Math.Abs(h - s.Start) < Close || Math.Abs(h - s.End) < Close)) continue;
					if (solid.Any(s => h > s.Start && h < s.End)) buried++;
					else
					{
						stray++;
						Say("a surface in the open", h);
					}
				}
			}
		}
		return new Result(lines, surfaces, missing, stray, buried, examples);
	}

	private static float Cross(Vector2 a, Vector2 b) => a.X * b.Y - a.Y * b.X;

	/// <summary>The solid stretches of one line, worked out from the blocks' boxes and the ramps, not from the faces.</summary>
	private static List<(float Start, float End)> Solid(Arena arena, ILookup<(int, int, int), Ramp> rampsIn, int axis, int length, int u, int v, float du, float dv)
	{
		var parts = new List<(float Start, float End)>();
		for (int i = 0; i < length; i++)
		{
			var (x, y, z) = axis == 0 ? (i, u, v) : axis == 1 ? (v, i, u) : (u, v, i);
			foreach (var b in arena.At(x, y, z).Boxes)
				if (b[(axis + 1) % 3] < du && du < b[(axis + 1) % 3 + 3] && b[(axis + 2) % 3] < dv && dv < b[(axis + 2) % 3 + 3])
					parts.Add((i * Arena.Res + b[axis], i * Arena.Res + b[axis + 3]));
			foreach (var r in rampsIn[(x, y, z)])
			{
				bool alongX = r.Dir is Way.East or Way.West, up = r.Dir is Way.East or Way.South;
				int low = r.Y % Arena.Res;
				float px = axis == 2 ? du : dv, py = axis == 0 ? du : dv, pz = axis == 1 ? du : dv;  // unused along the line's own axis
				float side = alongX ? px : pz;
				if (axis == 1)
				{
					float h = (up ? side : Arena.Res - side) * r.Rise / Arena.Res;
					parts.Add((r.Y, r.Y + h));
				}
				else if (py > low && py < low + r.Rise)
				{
					float from = (py - low) * Arena.Res / r.Rise;  // how far along the ramp it is this high
					if (alongX == (axis == 0)) parts.Add(up ? (i * Arena.Res + from, (i + 1) * Arena.Res) : (i * Arena.Res, (i + 1) * Arena.Res - from));
					else if ((up ? side : Arena.Res - side) > from) parts.Add((i * Arena.Res, (i + 1) * Arena.Res));
				}
			}
		}
		parts.Sort();
		var joined = new List<(float Start, float End)>();
		foreach (var p in parts)
			if (joined.Count > 0 && p.Start <= joined[^1].End + 1e-3f) joined[^1] = (joined[^1].Start, Math.Max(joined[^1].End, p.End));
			else joined.Add(p);
		return joined;
	}
}
