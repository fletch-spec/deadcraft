using System.Numerics;

namespace ArenaMap;

/// <summary>
/// The arena's outside: every face something could touch, and none buried between blocks (a hero's hull can catch on
/// the seams of those). Faces in one plane are merged into large rectangles. Corners run anticlockwise seen from
/// outside, in sixteenths of a block from the box's lowest corner.
/// </summary>
public static class Surface
{
	private const int Res = Arena.Res;

	private readonly record struct Rect(int U0, int V0, int U1, int V1);

	public static List<Vector3[]> Build(Arena arena)
	{
		var faces = new List<Vector3[]>();
		var hidden = new Dictionary<(int X, int Y, int Z, int Side, int Slice), ushort[]>();
		AddRamps(arena, faces, hidden);

		// Sides 0 to 2 face up the x, y and z axes, 3 to 5 down them.
		var planes = new Dictionary<(int Side, int At), List<Rect>>();
		var known = new Dictionary<(int, int, int), List<(int Slice, Rect Rect)>>();
		var covered = hidden.Keys.Select(k => (k.X, k.Y, k.Z)).ToHashSet();
		for (int y = 0; y < arena.SizeY; y++) for (int z = 0; z < arena.SizeZ; z++) for (int x = 0; x < arena.SizeX; x++)
		{
			int cell = arena.Cell(x, y, z);
			if (cell == 0) continue;
			bool special = covered.Contains((x, y, z));
			for (int side = 0; side < 6; side++)
			{
				int axis = side % 3, d = side < 3 ? 1 : -1;
				int next = arena.Cell(x + (axis == 0 ? d : 0), y + (axis == 1 ? d : 0), z + (axis == 2 ? d : 0));
				if (special || !known.TryGetValue((cell, next, side), out var rects))
				{
					rects = Exposed(arena.Shapes[cell], arena.Shapes[next], side, slice => special ? hidden.GetValueOrDefault((x, y, z, side, slice)) : null);
					if (!special) known[(cell, next, side)] = rects;
				}
				if (rects.Count == 0) continue;
				int[] o = [x * Res, y * Res, z * Res];
				int u = o[(axis + 1) % 3], v = o[(axis + 2) % 3];
				foreach (var (slice, r) in rects)
				{
					var key = (side, o[axis] + slice + (d > 0 ? 1 : 0));
					if (!planes.TryGetValue(key, out var list)) planes[key] = list = [];
					list.Add(new Rect(r.U0 + u, r.V0 + v, r.U1 + u, r.V1 + v));
				}
			}
		}
		foreach (var ((side, at), rects) in planes.OrderBy(p => p.Key)) foreach (var r in Merge(rects)) faces.Add(Face(side, at, r));
		return faces;
	}

	/// <summary>Bit u of row v of a cell's slice along an axis.</summary>
	private static ushort[] Slice(Arena.Shape shape, int axis, int slice)
	{
		var rows = new ushort[Res];
		for (int v = 0; v < Res; v++) for (int u = 0; u < Res; u++)
			if (axis == 0 ? shape.Solid(slice, u, v) : axis == 1 ? shape.Solid(v, slice, u) : shape.Solid(u, v, slice)) rows[v] |= (ushort)(1 << u);
		return rows;
	}

	private static List<(int, Rect)> Exposed(Arena.Shape shape, Arena.Shape next, int side, Func<int, ushort[]?> hidden)
	{
		var found = new List<(int, Rect)>();
		int axis = side % 3;
		for (int slice = 0; slice < Res; slice++)
		{
			ushort[] here = Slice(shape, axis, slice);
			ushort[] beyond = side < 3 ? slice < Res - 1 ? Slice(shape, axis, slice + 1) : Slice(next, axis, 0)
				: slice > 0 ? Slice(shape, axis, slice - 1) : Slice(next, axis, Res - 1);
			ushort[]? cover = hidden(slice);
			for (int v = 0; v < Res; v++) here[v] &= (ushort)~(beyond[v] | (cover?[v] ?? 0));
			foreach (var r in Rects(here)) found.Add((slice, r));
		}
		return found;
	}

	private static IEnumerable<Rect> Rects(ushort[] rows)
	{
		rows = (ushort[])rows.Clone();
		for (int v = 0; v < Res; v++) while (rows[v] != 0)
		{
			int u0 = BitOperations.TrailingZeroCount(rows[v]), u1 = u0;
			while (u1 < Res && (rows[v] >> u1 & 1) != 0) u1++;
			ushort mask = (ushort)((1 << u1) - (1 << u0));
			int v1 = v;
			while (v1 < Res && (rows[v1] & mask) == mask) rows[v1++] &= (ushort)~mask;
			yield return new Rect(u0, v, u1, v1);
		}
	}

	private static List<Rect> Merge(List<Rect> rects)
	{
		static List<Rect> Join(IEnumerable<Rect> sorted, Func<Rect, Rect, bool> meet, Func<Rect, Rect, Rect> join)
		{
			var done = new List<Rect>();
			foreach (var r in sorted)
				if (done.Count > 0 && meet(done[^1], r)) done[^1] = join(done[^1], r);
				else done.Add(r);
			return done;
		}
		var across = Join(rects.OrderBy(r => (r.V0, r.V1, r.U0)), (a, b) => a.V0 == b.V0 && a.V1 == b.V1 && a.U1 == b.U0, (a, b) => a with { U1 = b.U1 });
		return Join(across.OrderBy(r => (r.U0, r.U1, r.V0)), (a, b) => a.U0 == b.U0 && a.U1 == b.U1 && a.V1 == b.V0, (a, b) => a with { V1 = b.V1 });
	}

	private static Vector3[] Face(int side, int at, Rect r)
	{
		int axis = side % 3;
		Vector3 P(int u, int v) => axis == 0 ? new(at, u, v) : axis == 1 ? new(v, at, u) : new(u, v, at);
		Vector3[] p = [P(r.U0, r.V0), P(r.U1, r.V0), P(r.U1, r.V1), P(r.U0, r.V1)];
		if (side >= 3) Array.Reverse(p);
		return p;
	}

	/// <summary>
	/// Each ramp's slope, sides, and its underside and back where nothing solid is against them. Where something is,
	/// neither that block's face nor the ramp's can be touched, so both are left out (<paramref name="hidden"/>).
	/// </summary>
	private static void AddRamps(Arena arena, List<Vector3[]> faces, Dictionary<(int, int, int, int, int), ushort[]> hidden)
	{
		void Hide(int x, int y, int z, int side, int slice, Rect r)
		{
			if (!hidden.TryGetValue((x, y, z, side, slice), out var rows)) hidden[(x, y, z, side, slice)] = rows = new ushort[Res];
			for (int v = r.V0; v < r.V1; v++) rows[v] |= (ushort)((1 << r.U1) - (1 << r.U0));
		}
		// Whatever of one face of a ramp's cell isn't backed by blocks. The rectangle is in the neighbour's own cell.
		void Backed(int x, int y, int z, int side, int slice, Rect want)
		{
			var solid = Slice(arena.At(x, y, z), side % 3, slice);
			var open = new ushort[Res];
			for (int v = want.V0; v < want.V1; v++) open[v] = (ushort)(((1 << want.U1) - (1 << want.U0)) & ~solid[v]);
			Hide(x, y, z, side, slice, want);
			int axis = side % 3;
			int[] o = [x * Res, y * Res, z * Res];
			int at = o[axis] + slice + (side < 3 ? 1 : 0), u = o[(axis + 1) % 3], w = o[(axis + 2) % 3];
			foreach (var r in Rects(open)) faces.Add(Face((side + 3) % 6, at, new Rect(r.U0 + u, r.V0 + w, r.U1 + u, r.V1 + w)));
		}

		var left = new HashSet<Ramp>(arena.Ramps);
		foreach (var ramp in arena.Ramps.OrderBy(r => (r.Y, r.X, r.Z)))
		{
			var (dx, dz) = Arena.Step(ramp.Dir);
			int cellY = ramp.Y / Res, low = ramp.Y % Res, high = low + ramp.Rise;
			if (low == 0) Backed(ramp.X, cellY - 1, ramp.Z, 1, Res - 1, new Rect(0, 0, Res, Res));
			else Backed(ramp.X, cellY, ramp.Z, 1, low - 1, new Rect(0, 0, Res, Res));
			// The block behind is met on its side facing back down the ramp.
			if (dx != 0) Backed(ramp.X + dx, cellY, ramp.Z, dx > 0 ? 3 : 0, dx > 0 ? 0 : Res - 1, new Rect(low, 0, high, Res));
			else Backed(ramp.X, cellY, ramp.Z + dz, dz > 0 ? 5 : 2, dz > 0 ? 0 : Res - 1, new Rect(0, low, Res, high));

			// Ramps side by side are one wide ramp.
			if (!left.Contains(ramp)) continue;
			int sx = dz != 0 ? 1 : 0, sz = dx != 0 ? 1 : 0, wide = 0;
			while (left.Remove(ramp with { X = ramp.X + sx * wide, Z = ramp.Z + sz * wide })) wide++;
			// Along the ramp (0 low, 1 high), across it, and up.
			Vector3 P(int along, int across, int up) => new(
				ramp.X * Res + (dx > 0 ? along : dx < 0 ? 1 - along : 0) * Res + sx * across * Res, ramp.Y + up,
				ramp.Z * Res + (dz > 0 ? along : dz < 0 ? 1 - along : 0) * Res + sz * across * Res);
			void Add(Vector3 outward, params Vector3[] p)
			{
				if (Vector3.Dot(Vector3.Cross(p[1] - p[0], p[2] - p[0]), outward) < 0) Array.Reverse(p);
				faces.Add(p);
			}
			Add(Vector3.UnitY, P(0, 0, 0), P(1, 0, ramp.Rise), P(1, wide, ramp.Rise), P(0, wide, 0));
			foreach (int end in new[] { 0, wide })
			{
				int side = sx != 0 ? 0 : 2, beside = end == 0 ? -1 : wide;
				var solid = Slice(arena.At(ramp.X + sx * beside, cellY, ramp.Z + sz * beside), side, end == 0 ? Res - 1 : 0);
				bool buried = true;
				for (int y = low; y < high; y++) for (int a = 0; a < Res; a++) buried &= (side == 0 ? solid[a] >> y & 1 : solid[y] >> a & 1) != 0;
				if (!buried) Add(new Vector3(sx, 0, sz) * (end == 0 ? -1 : 1), P(0, end, 0), P(1, end, 0), P(1, end, ramp.Rise));
			}
		}
	}
}
