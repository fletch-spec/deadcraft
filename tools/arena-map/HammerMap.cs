using System.Collections;
using System.Numerics;
using Datamodel;
using SteamDatabase.ValvePak;
using ValveResourceFormat;
using ValveResourceFormat.ResourceTypes;
using DM = Datamodel.Datamodel;

namespace ArenaMap;

/// <summary>
/// Hammer map files. A new map is the void map (maps/deadcraft_void.vmap) with its floor slab swapped for the arena
/// and its spawn points moved, so everything else a Deadlock map needs stays as Hammer wrote it.
/// </summary>
public static class HammerMap
{
	/// <summary>Deadlock units in a sixteenth of a block; a block is 64.</summary>
	private const float Units = 4;
	/// <summary>The furthest a Deadlock map reaches from its origin, in units.</summary>
	public const float Reach = 16384;
	private const int FacesPerMesh = 4096;

	/// <summary>From the arena's own sixteenths to the Deadlock map's units: x stays, Minecraft's z is minus y, y is up.</summary>
	public static Vector3 ToMap(Arena a, Vector3 p) =>
		new((p.X - a.Anchor.X * Arena.Res) * Units, -(p.Z - a.Anchor.Z * Arena.Res) * Units, (p.Y - a.Anchor.Y * Arena.Res) * Units);

	public static Vector3 FromMap(Arena a, Vector3 p) =>
		new(p.X / Units + a.Anchor.X * Arena.Res, p.Z / Units + a.Anchor.Y * Arena.Res, -p.Y / Units + a.Anchor.Z * Arena.Res);

	public static void Write(Arena arena, IReadOnlyList<Vector3[]> faces, string template, string file)
	{
		if (arena.Spawns.Count == 0) throw new InvalidDataException("The export has nowhere for heroes to appear.");
		using var map = DM.Load(template, Datamodel.Codecs.DeferredMode.Disabled);
		map.PrefixAttributes.Clear();  // the void map's thumbnail
		var root = map.Root ?? throw new InvalidDataException(template + " is empty.");
		var world = (Element)root["world"]!;
		var children = (ElementArray)world["children"]!;
		var old = children.ToList();
		var slab = old.Single(e => e.ClassName == "CMapMesh");
		string material = ((IEnumerable)((Element)slab["meshData"]!)["materials"]!).Cast<string>().Single();
		slab["meshData"] = null;  // the slab itself; the rest of it is copied below
		children.Clear();
		int node = 1;
		Element Add(Element like)
		{
			var e = Copy(map, like);
			e["nodeID"] = ++node;
			e["referenceID"] = (ulong)(0x4443_0000_0000_0000 + node);
			children.Add(e);
			return e;
		}
		foreach (var part in faces.Chunk(FacesPerMesh))
		{
			var mesh = Add(slab);
			mesh["origin"] = Vector3.Zero;
			mesh["meshData"] = Mesh(map, [.. part.Select(f => f.Select(p => ToMap(arena, p)).ToArray())], material);
		}
		foreach (var entity in old.Where(e => e.ClassName == "CMapEntity"))
		{
			string kind = (string)((Element)entity["entity_properties"]!)["classname"]!;
			// One start for the engine; every spawn for each team.
			foreach (var s in kind == "info_team_spawn" ? arena.Spawns : arena.Spawns.Take(1))
			{
				var at = ToMap(arena, new Vector3((float)s.X, (float)s.Y, (float)s.Z) * Arena.Res);
				var e = Add(entity);
				if (!kind.StartsWith("info_", StringComparison.Ordinal))
				{
					e["origin"] = at + new Vector3(0, 0, 512);
					continue;
				}
				e["origin"] = at + new Vector3(0, 0, 8);
				e["angles"] = new QAngle(0, (float)Math.IEEERemainder(-90 - s.Yaw, 360), 0);  // Minecraft's 0 looks along +z
			}
		}
		var start = ToMap(arena, new Vector3((float)arena.Spawns[0].X, (float)arena.Spawns[0].Y, (float)arena.Spawns[0].Z) * Arena.Res);
		var camera = (Element)root["defaultcamera"]!;
		camera["position"] = start + new Vector3(-512, -512, 512);
		camera["lookat"] = start;
		map.Save(file, map.Encoding, map.EncodingVersion);
	}

	private static Element Copy(DM map, Element from)
	{
		var to = new Element(map, from.Name, null, from.ClassName);
		foreach (var (key, value) in from) to[key] = value switch
		{
			Element e => Copy(map, e),
			ElementArray list => new ElementArray(list.Select(e => Copy(map, e))),
			IntArray a => new IntArray(a),
			StringArray a => new StringArray(a),
			IList => throw new NotSupportedException($"{from.ClassName}.{key}: a {value.GetType().Name}"),
			_ => value,
		};
		return to;
	}

	/// <summary>Faces that share no corners, each with the open edge round it that Hammer's half-edge meshes need.</summary>
	private static Element Mesh(DM map, Vector3[][] faces, string material)
	{
		var positions = new List<Vector3>();
		List<int> vertexEdge = [], edgeVertex = [], edgeOpposite = [], edgeNext = [], edgeFace = [], edgeData = [], faceEdge = [];
		List<Vector2> uvs = [];
		List<Vector3> normals = [];
		List<Vector4> tangents = [], axesU = [], axesV = [];
		foreach (var face in faces)
		{
			int v0 = positions.Count, e0 = edgeVertex.Count, n = face.Length, f = faceEdge.Count;
			var normal = Vector3.Normalize(Vector3.Cross(face[1] - face[0], face[2] - face[0]));
			var axisU = Math.Abs(normal.X) > 0.9f ? Vector3.UnitY : Vector3.UnitX;
			var axisV = Math.Abs(normal.Z) > 0.5f ? -Vector3.UnitY : -Vector3.UnitZ;
			for (int i = 0; i < n; i++)
			{
				int to = (i + 1) % n;
				positions.Add(face[i]);
				vertexEdge.Add(e0 + 2 * i);
				// Round the face, then back along its outside.
				edgeVertex.AddRange([v0 + to, v0 + i]);
				edgeOpposite.AddRange([e0 + 2 * i + 1, e0 + 2 * i]);
				edgeNext.AddRange([e0 + 2 * to, e0 + 2 * ((i + n - 1) % n) + 1]);
				edgeFace.AddRange([f, -1]);
				edgeData.AddRange([e0 / 2 + i, e0 / 2 + i]);
				foreach (var corner in new[] { face[to], face[i] })
				{
					uvs.Add(new Vector2(Vector3.Dot(corner, axisU), Vector3.Dot(corner, axisV)) / 128);
					normals.Add(normal);
					tangents.Add(new Vector4(axisU, Vector3.Dot(Vector3.Cross(normal, axisU), axisV) < 0 ? -1 : 1));
				}
			}
			faceEdge.Add(e0);
			axesU.Add(new Vector4(axisU, 0));
			axesV.Add(new Vector4(axisV, 0));
		}
		int faceCount = faces.Length, corners = edgeVertex.Count;
		Element Stream(string name, int flags, IList data) => new(map, name + ":0", null, "CDmePolygonMeshDataStream")
		{
			["standardAttributeName"] = name, ["semanticName"] = name, ["semanticIndex"] = 0, ["vertexBufferLocation"] = 0,
			["dataStateFlags"] = flags, ["subdivisionBinding"] = null, ["data"] = data,
		};
		Element Data(int size, params Element[] streams) => new(map, "", null, "CDmePolygonMeshDataArray") { ["size"] = size, ["streams"] = new ElementArray(streams) };
		static IntArray Zeros(int n) => new(Enumerable.Repeat(0, n));
		return new Element(map, "meshData", null, "CDmePolygonMesh")
		{
			["vertexEdgeIndices"] = new IntArray(vertexEdge),
			["vertexDataIndices"] = new IntArray(Enumerable.Range(0, positions.Count)),
			["edgeVertexIndices"] = new IntArray(edgeVertex),
			["edgeOppositeIndices"] = new IntArray(edgeOpposite),
			["edgeNextIndices"] = new IntArray(edgeNext),
			["edgeFaceIndices"] = new IntArray(edgeFace),
			["edgeDataIndices"] = new IntArray(edgeData),
			["edgeVertexDataIndices"] = new IntArray(Enumerable.Range(0, corners)),
			["faceEdgeIndices"] = new IntArray(faceEdge),
			["faceDataIndices"] = new IntArray(Enumerable.Range(0, faceCount)),
			["materials"] = new StringArray([material]),
			["vertexData"] = Data(positions.Count, Stream("position", 3, new Vector3Array(positions))),
			["faceVertexData"] = Data(corners, Stream("texcoord", 1, new Vector2Array(uvs)), Stream("normal", 1, new Vector3Array(normals)),
				Stream("tangent", 1, new Vector4Array(tangents))),
			["edgeData"] = Data(corners / 2, Stream("flags", 3, Zeros(corners / 2))),
			["faceData"] = Data(faceCount, Stream("textureScale", 0, new Vector2Array(Enumerable.Repeat(new Vector2(0.25f), faceCount))),
				Stream("textureAxisU", 0, new Vector4Array(axesU)), Stream("textureAxisV", 0, new Vector4Array(axesV)),
				Stream("materialindex", 8, Zeros(faceCount)), Stream("flags", 3, Zeros(faceCount)), Stream("lightmapScaleBias", 1, Zeros(faceCount))),
			["subdivisionData"] = new Element(map, "", null, "CDmePolygonMeshSubdivisionData") { ["subdivisionLevels"] = Zeros(corners), ["streams"] = new ElementArray() },
		};
	}

	/// <summary>A map file's faces as triangles, in the map's units.</summary>
	public static List<Vector3[]> ReadFaces(string file)
	{
		using var map = DM.Load(file, Datamodel.Codecs.DeferredMode.Disabled);
		var triangles = new List<Vector3[]>();
		foreach (var e in ((ElementArray)((Element)map.Root!["world"]!)["children"]!).Where(e => e.ClassName == "CMapMesh"))
		{
			var mesh = (Element)e["meshData"]!;
			int[] Ints(string key) => [.. (IntArray)mesh[key]!];
			int[] to = Ints("edgeVertexIndices"), next = Ints("edgeNextIndices"), data = Ints("vertexDataIndices");
			var positions = ((Vector3Array)((ElementArray)((Element)mesh["vertexData"]!)["streams"]!).First()["data"]!).ToArray();
			var origin = (Vector3)e["origin"]!;
			foreach (int first in Ints("faceEdgeIndices"))
			{
				var p = new List<Vector3>();
				for (int edge = first; p.Count == 0 || edge != first; edge = next[edge]) p.Add(positions[data[to[edge]]] + origin);
				for (int i = 2; i < p.Count; i++) triangles.Add([p[0], p[i - 1], p[i]]);
			}
		}
		return triangles;
	}

	/// <summary>The collision in a compiled map (.vpk) as triangles, in the map's units.</summary>
	public static List<Vector3[]> ReadCollision(string vpk)
	{
		using var package = new Package();
		package.Read(vpk);
		var entry = package.Entries!.SelectMany(t => t.Value).Single(e => e.FileName == "world_physics" && e.TypeName is ("vmdl_c" or "vphys_c"));
		package.ReadEntry(entry, out byte[] bytes);
		using var resource = new Resource();
		resource.Read(new MemoryStream(bytes));
		var physics = resource.DataBlock as PhysAggregateData ?? ((Model)resource.DataBlock!).GetEmbeddedPhys() ?? throw new InvalidDataException("The map has no collision.");
		var triangles = new List<Vector3[]>();
		foreach (var part in physics.Parts)
		{
			foreach (var m in part.Shape.Meshes)
			{
				var v = m.Shape.GetVertices();
				foreach (var t in m.Shape.GetTriangles()) triangles.Add([v[t.X], v[t.Y], v[t.Z]]);
			}
			foreach (var h in part.Shape.Hulls)
			{
				var v = h.Shape.GetVertexPositions();
				var edges = h.Shape.GetEdges();
				foreach (var face in h.Shape.GetFaces())
				{
					var p = new List<Vector3>();
					for (int edge = face.Edge; p.Count == 0 || edge != face.Edge; edge = edges[edge].Next) p.Add(v[edges[edge].Origin]);
					for (int i = 2; i < p.Count; i++) triangles.Add([p[0], p[i - 1], p[i]]);
				}
			}
		}
		return triangles;
	}
}
