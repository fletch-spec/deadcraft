using System.Numerics;
using System.Text;
using SharpGLTF.Runtime;
using SharpGLTF.Schema2;
using SharpGLTF.Transforms;
using SkiaSharp;
using ValveResourceFormat.IO;
using ValveResourceFormat.ResourceTypes;
using Model = ValveResourceFormat.ResourceTypes.Model;

namespace Deadcraft.HeroExport;

/// <summary>
/// Packs an exported hero .glb into the small file the Minecraft client draws (format below, read by
/// fabric-client's HeroModel). One simplified mesh, the skeleton, the animation clips the client uses
/// as each joint's local transform at a fixed rate (so the client blends per joint and can add layers,
/// such as the upper body turning to the camera), and one downscaled texture per material beside it.
///
/// <code>
/// "DCHM" int32 version=5
/// int32 materials; per material: string name, string texture file, string normal map file, string glow file (beside
///                 the pack, or ""), byte additive (shines through instead of covering), float alpha cutoff,
///                 float alpha angle power (fades what faces the camera, or below 0 the reverse), float edge light, float2 texture
///                 scroll (per second); see HeroMaterial
/// int32 vertices; per vertex: float3 position (metres, glTF axes), float3 normal, float2 uv,
///                 uint32 colour (RGBA8), uint16x8 joints (skinned joint index), float8 weights (adding up to 1)
/// per material: int32 triangles, int32x3 indices each
/// int32 nodes; per node, parents first: string name, int32 parent (-1 for none),
///                 rest pose float10 (translation xyz, rotation quaternion xyzw, scale xyz)
/// int32 skinned joints; per joint: int32 node, float12 inverse bind (3x4 rows: x' = row0 . (x, y, z, 1), ...)
/// int32 clips; per clip: string name, float fps, int32 frames, byte flags (1 loops, 2 additive),
///                 frames x nodes x float10 (each node's local transform, as the rest pose; for an
///                 additive clip, the change from the bind pose, to layer on another pose),
///                 then frames x float3: the clip's travel (root_motion's translation from rest, in its
///                 parent's frame), taken off the poses; zero for additive clips)
/// </code>
/// Strings are int32 byte length + UTF-8. Little-endian throughout.
/// </summary>
internal static class HeroPack
{
	public const int Version = 5;
	private const float Fps = 30f;
	/// <summary>Bones that can move a vertex: Abrams's face and coat need all eight Deadlock allows.</summary>
	private const int Influences = 8;
	/// <summary>Where people look, these keep this many times more of their triangles than the rest.</summary>
	private const double HeadDetail = 2.5;
	private static readonly string[] HeadMaterials = ["head", "hair", "eye", "teeth", "face"];

	/// <summary>Short clip names to keep, and whether each loops.</summary>
	private static readonly (string Name, bool Loop)[] Clips =
	[
		("out_of_combat_stand_idle", true), ("out_of_combat_crouch_idle", true), ("weapon_stand_idle", true),
		("out_of_combat_run_n", true), ("out_of_combat_run_ne", true), ("out_of_combat_run_e", true), ("out_of_combat_run_se", true),
		("out_of_combat_run_s", true), ("out_of_combat_run_sw", true), ("out_of_combat_run_w", true), ("out_of_combat_run_nw", true),
		("out_of_combat_crouch_run_n", true), ("out_of_combat_crouch_run_ne", true), ("out_of_combat_crouch_run_e", true),
		("out_of_combat_crouch_run_se", true), ("out_of_combat_crouch_run_s", true), ("out_of_combat_crouch_run_sw", true),
		("out_of_combat_crouch_run_w", true), ("out_of_combat_crouch_run_nw", true),
		("jump_ground", false), ("jump_air", false), ("in_air_apex", false), ("in_air_loop_down", true), ("landing_impact_idle", false),
		("slide_start", false), ("slide_loop", true), ("slide_getup", false),
		("dash_ground", false), ("dash_air_forward", false), ("dash_air_back", false), ("dash_air_left", false), ("dash_air_right", false),
		("run_to_stop_stand", false),
		("mantle_32", false), ("mantle_64", false), ("mantle_96", false), ("mantle_128", false),
		("wall_attach_forward", false), ("wall_attach_left", false), ("wall_attach_right", false),
		// Combat: weapon stance, aiming (additive: up, centre and down, blended by camera pitch), shooting,
		// reloading, melee.
		("weapon_crouch_idle", true),
		("weapon_run_n", true), ("weapon_run_ne", true), ("weapon_run_e", true), ("weapon_run_se", true),
		("weapon_run_s", true), ("weapon_run_sw", true), ("weapon_run_w", true), ("weapon_run_nw", true),
		("weapon_crouch_run_n", true), ("weapon_crouch_run_ne", true), ("weapon_crouch_run_e", true), ("weapon_crouch_run_se", true),
		("weapon_crouch_run_s", true), ("weapon_crouch_run_sw", true), ("weapon_crouch_run_w", true), ("weapon_crouch_run_nw", true),
		("aim_out_of_combat_idle", true), ("aim_out_of_combat_idle_up", true), ("aim_out_of_combat_idle_down", true),
		("aim_weapon_idle", true), ("aim_weapon_idle_up", true), ("aim_weapon_idle_down", true),
		("aim_weapon_run", true), ("aim_weapon_run_up", true), ("aim_weapon_run_down", true),
		("aim_weapon_crouch", true), ("aim_weapon_crouch_up", true), ("aim_weapon_crouch_down", true),
		("aim_weapon_slide", true), ("aim_weapon_slide_up", true), ("aim_weapon_slide_down", true),
		("shoot_idle_start", false), ("shoot_idle_loop", true), ("shoot_crouch_start", false), ("shoot_crouch_loop", true),
		("reload_idle", false), ("reload_run", false), ("reload_crouch_idle", false), ("reload_in_air_quick", false), ("reload_slide_quick", false),
		("melee_quick_1", false), ("melee_quick_2", false), ("melee_quick_in_air_1", false), ("melee_quick_in_air_2", false),
		("melee_start", false), ("melee_hit", false), ("melee_in_air_start", false), ("melee_in_air_hit", false),
		("flinch_back", false), ("flinch_left", false), ("flinch_right", false),
		("parry", false), ("parry_inair", false),
		("ability_radiant_daggers_stand_idle", true), ("ability_unicorn_dazzlingorb_reload_start", false),
		("aim_dazzling_orb", true), ("aim_dazzling_orb_up", true), ("aim_dazzling_orb_down", true), ("ability_luminous_flux_running", true),
		("cast_start", false), ("cast_loop", true), ("cast_end", false), ("throw", false),
	];

	/// <summary>Whether there is a pack that the client of this version can read.</summary>
	public static bool IsCurrent(string path)
	{
		if (!File.Exists(path)) return false;
		using var r = new BinaryReader(File.OpenRead(path));
		return r.BaseStream.Length > 8 && Encoding.ASCII.GetString(r.ReadBytes(4)) == "DCHM" && r.ReadInt32() == Version;
	}

	/// <summary>
	/// The model's parts that aren't drawn by default (the flasks in Infernus's hands, Seven without his suit), by
	/// name: the exported .glb has every part.
	/// </summary>
	public static IReadOnlySet<string> HiddenParts(Model model)
	{
		ulong shown = model.Data.TryGetValue("m_nDefaultMeshGroupMask", out var mask) ? (ulong)mask : ulong.MaxValue;
		var masks = model.Data.TryGetValue("m_refMeshGroupMasks", out var all) && all.IsArray
			? all.Children.Select(c => (ulong)c.Value).ToArray() : [];
		return model.GetEmbeddedMeshesForLod(0).Where(m => m.Item2 < masks.Length && (masks[m.Item2] & shown) == 0).Select(m => m.Item3).ToHashSet();
	}

	/// <summary>Writes the pack, without the <paramref name="hidden"/> parts; returns the names of the clips in it: a hero's, unless <paramref name="others"/> are named.</summary>
	public static IReadOnlySet<string> Write(string glbPath, string outPath, int targetTriangles, IReadOnlySet<string> hidden, GameFileLoader loader,
		(string Name, bool Loop)[]? others = null)
	{
		var model = ModelRoot.Load(glbPath);
		var template = SceneTemplate.Create(model.DefaultScene, new RuntimeOptions());
		var instance = template.CreateInstance();
		string dir = Path.GetDirectoryName(outPath)!, stem = Path.GetFileNameWithoutExtension(outPath);

		// ---- geometry: every primitive of every drawable, simplified per primitive ----
		var positions = new List<Vector3>();
		var normals = new List<Vector3>();
		var uvs = new List<Vector2>();
		var colours = new List<uint>();
		var joints = new List<int>();  // Influences per vertex
		var weights = new List<float>();
		var materials = new List<string>();
		var materialTris = new List<List<int>>();
		var jointIds = new Dictionary<(int Drawable, int Joint), int>();  // packed joint numbering

		// A part's node is named "<model file>.<part>".
		bool Shown(DrawableInstance x) => !hidden.Contains(x.Template.NodeName[(x.Template.NodeName.LastIndexOf('.') + 1)..]);
		var drawables = instance.Where(Shown).ToArray();
		if (hidden.Count > 0) Console.WriteLine($"pack: left out (not shown by default): {string.Join(", ", hidden)}");
		var parts = drawables.SelectMany(x => model.LogicalMeshes[x.Template.LogicalMeshIndex].Primitives)
			.Select(p => (Triangles: p.GetIndices().Count / 3, Detail: Detail(p))).ToArray();
		int sourceTris = parts.Sum(p => p.Triangles);
		// The share of an ordinary part's triangles that brings the whole to the target.
		double keep = 1, least = 0;
		for (int i = 0; i < 30 && sourceTris > targetTriangles; i++)
		{
			double middle = (keep + least) / 2;
			if (parts.Sum(p => p.Triangles * Math.Min(1, middle * p.Detail)) > targetTriangles) keep = middle;
			else least = middle;
		}
		static double Detail(MeshPrimitive p) => HeadMaterials.Any(m => p.Material?.Name?.Contains(m, StringComparison.Ordinal) == true) ? HeadDetail : 1;
		for (int d = 0; d < drawables.Length; d++)
		{
			var drawable = drawables[d];
			var mesh = model.LogicalMeshes[drawable.Template.LogicalMeshIndex];
			foreach (var prim in mesh.Primitives)
			{
				// Window panes of a machine or statue: drawn solid they'd hide what's inside.
				if (others != null && prim.Material?.Name?.EndsWith("glass", StringComparison.Ordinal) == true) continue;
				var pos = prim.GetVertexAccessor("POSITION").AsVector3Array();
				var nrm = prim.GetVertexAccessor("NORMAL")?.AsVector3Array();
				var uv = prim.GetVertexAccessor("TEXCOORD_0")?.AsVector2Array();
				var col = prim.GetVertexAccessor("COLOR_0")?.AsColorArray();
				// In fours: _0 always, _1 where some vertex has more than four bones.
				var jnt = new[] { "JOINTS_0", "JOINTS_1" }.Select(a => prim.GetVertexAccessor(a)?.AsVector4Array()).ToArray();
				var wgt = new[] { "WEIGHTS_0", "WEIGHTS_1" }.Select(a => prim.GetVertexAccessor(a)?.AsVector4Array()).ToArray();
				var indices = prim.GetIndices().Select(i => (int)i).ToArray();
				var pa = pos.ToArray();
				var kept = Simplifier.Simplify(pa, indices, Math.Max(16, (int)(indices.Length / 3 * Math.Min(1, keep * Detail(prim)))));
				Console.WriteLine($"pack:   {prim.Material?.Name}: {indices.Length / 3} -> {kept.Length / 3} triangles");

				// Only vertices the kept triangles use.
				var remap = new Dictionary<int, int>();
				string matName = prim.Material?.Name ?? "default";
				int mi = materials.IndexOf(matName);
				if (mi < 0)
				{
					materials.Add(matName);
					materialTris.Add([]);
					mi = materials.Count - 1;
				}
				foreach (int i in kept)
				{
					if (!remap.TryGetValue(i, out int ni))
					{
						ni = positions.Count;
						remap[i] = ni;
						positions.Add(pa[i]);
						normals.Add(nrm != null ? nrm[i] : Vector3.UnitY);
						uvs.Add(uv != null ? uv[i] : Vector2.Zero);
						colours.Add(col != null ? Rgba(col[i]) : 0xFFFFFFFFu);
						float total = Enumerable.Range(0, Influences).Sum(k => wgt[k / 4]?[i][k % 4] ?? 0);
						for (int k = 0; k < Influences; k++)
						{
							// A part no skin moves hangs from its first joint.
							float wt = total <= 0 ? k == 0 ? 1 : 0 : (wgt[k / 4]?[i][k % 4] ?? 0) / total;
							joints.Add(Joint(d, (int)(jnt[k / 4]?[i][k % 4] ?? 0), wt));
							weights.Add(wt);
						}
					}
					materialTris[mi].Add(ni);
				}
			}
		}
		int Joint(int drawable, int joint, float weight)
		{
			if (weight <= 0) return 0;
			if (!jointIds.TryGetValue((drawable, joint), out int id)) jointIds[(drawable, joint)] = id = jointIds.Count;
			return id;
		}
		int keptTris = materialTris.Sum(t => t.Count) / 3;
		Console.WriteLine($"pack: {sourceTris} -> {keptTris} triangles, {positions.Count} vertices, {jointIds.Count} joints, {materials.Count} materials");

		// ---- materials and their textures ----
		var made = materials.Select(m => HeroMaterial.Make(model.LogicalMaterials.FirstOrDefault(x => x.Name == m), m, dir, stem, loader)).ToList();

		// ---- skeleton: every joint the skins use and their ancestors, parents before children ----
		var armature = instance.Armature;
		var nodeOf = drawables.Select(dr => model.LogicalNodes.First(n => n.Name == dr.Template.NodeName)).ToArray();
		// A part without a skin (the golden statue's) hangs from its own node.
		(Node Joint, Matrix4x4 InverseBind) JointOf(int d, int j) => nodeOf[d].Skin?.GetJoint(j) is { } joint ? (joint.Joint, joint.InverseBindMatrix) : (nodeOf[d], Matrix4x4.Identity);
		var wanted = new HashSet<int>();
		foreach (var (d, j) in jointIds.Keys)
		{
			for (var n = JointOf(d, j).Joint; n != null; n = n.VisualParent) wanted.Add(n.LogicalIndex);
		}
		// Joints that move no vertex but are needed: the weapon's hand targets (Deadlock pulls the hands onto them at
		// runtime), and root_motion, which carries the clips' travel (in some heroes it stands beside the pelvis, not
		// above it, so no skinned joint leads to it).
		foreach (var extra in new[] { "weaponHand_R", "weaponHand_L", "root_motion" })
		{
			for (var n = model.LogicalNodes.FirstOrDefault(x => x.Name == extra); n != null; n = n.VisualParent) wanted.Add(n.LogicalIndex);
		}
		int Depth(int logical)
		{
			int k = 0;
			for (var n = model.LogicalNodes[logical].VisualParent; n != null; n = n.VisualParent) k++;
			return k;
		}
		var nodes = wanted.OrderBy(Depth).ThenBy(i => i).ToList();
		var nodeIndex = nodes.Select((logical, i) => (logical, i)).ToDictionary(p => p.logical, p => p.i);
		var parents = nodes.Select(l => model.LogicalNodes[l].VisualParent is { } p && nodeIndex.TryGetValue(p.LogicalIndex, out int pi) ? pi : -1).ToArray();
		var skinTable = new (int Node, Matrix4x4 InverseBind)[jointIds.Count];
		foreach (var ((d, j), id) in jointIds)
		{
			var (joint, inverseBind) = JointOf(d, j);
			skinTable[id] = (nodeIndex[joint.LogicalIndex], inverseBind);
		}
		armature.SetPoseTransforms();
		var rest = nodes.Select(l => Decompose(armature.LogicalNodes[l].LocalMatrix)).ToArray();
		// Clips carry their own travel on the root_motion joint (a dash moves the body forward). The real
		// movement comes from Deadlock, so root_motion keeps its rest position (its turn stays), and the
		// joints beside it lose the same travel.
		int rootMotion = nodes.FindIndex(l => model.LogicalNodes[l].Name == "root_motion");
		Console.WriteLine($"pack: skeleton {nodes.Count} nodes, {skinTable.Length} skinned joints" + (rootMotion < 0 ? ", no root_motion joint" : ""));

		// ---- animations: each node's local translation, rotation and scale, sampled at Fps ----
		var tracks = armature.AnimationTracks;
		var clipData = new List<(string Name, bool Loop, bool Additive, int Frames, float[] Locals, float[] Travel)>();
		double worstCheck = 0;
		string worstAt = "";
		int Track(string clip)
		{
			for (int t = 0; t < tracks.Count; t++)
				if (tracks[t].Name == clip || tracks[t].Name.EndsWith("/" + clip, StringComparison.Ordinal)) return t;
			return -1;
		}
		// The shared clips, the hero's abilities' own, and what stands in for shared ones it lacks.
		var wantedClips = new List<(string Name, bool Loop)>(others ?? Clips);
		foreach (var extra in others == null ? HeroData.AbilityClipNames() : [])
			if (Track(extra.Name) >= 0 && wantedClips.All(c => c.Name != extra.Name)) wantedClips.Add(extra);
		foreach (var (clip, standIns) in others == null ? HeroData.StandIns : [])
		{
			if (Track(clip) >= 0) continue;
			string? found = standIns.FirstOrDefault(c => Track(c) >= 0);
			if (found != null && wantedClips.All(c => c.Name != found)) wantedClips.Add((found, HeroData.Loops(clip)));
		}
		foreach (var (clipName, loop) in wantedClips)
		{
			int track = Track(clipName);
			if (track < 0)
			{
				Console.WriteLine($"pack: no clip {clipName}");
				continue;
			}
			float duration = tracks[track].Duration;
			int frames = Math.Max(1, (int)Math.Round(duration * Fps) + (loop ? 0 : 1));
			// Additive clips (a landing impact, a skid) hold changes to layer on another pose, made against the
			// bind pose; they are stored raw, without the full-pose fixes below.
			bool additive = model.LogicalAnimations.FirstOrDefault(a => a.Name == tracks[track].Name)?.Extras?["additive"]?.GetValue<bool>() == true;
			var locals = new float[frames * nodes.Count * 10];
			var travels = new float[frames * 3];
			var frameLocals = new Trs[frames][];
			for (int f = 0; f < frames; f++)
			{
				armature.SetAnimationFrame(track, Math.Min(duration, f / Fps), loop);
				var local = nodes.Select(l => Decompose(armature.LogicalNodes[l].LocalMatrix)).ToArray();
				double err = Check(local, instance.Where(Shown).ToArray());
				if (err > worstCheck) { worstCheck = err; worstAt = $"{clipName} frame {f}"; }
				if (rootMotion >= 0 && !additive)
				{
					// The same travel is baked into the joints beside root_motion (196 cloth bones for Celeste,
					// simulated in the clip's space): take it off them too, or the skirt is left metres behind.
					var travel = local[rootMotion].T - rest[rootMotion].T;
					travels[f * 3] = travel.X;
					travels[f * 3 + 1] = travel.Y;
					travels[f * 3 + 2] = travel.Z;
					for (int n = 0; n < nodes.Count; n++)
						if (n != rootMotion && parents[n] == parents[rootMotion]) local[n].T -= travel;
					local[rootMotion].T = rest[rootMotion].T;
					// Clips also differ in root_motion's orientation (standing idle at rest, the others turned
					// 120 degrees, each compensated in the pelvis), so blending idle with anything twisted the
					// whole body mid-blend. Re-express every clip with root_motion at its rest orientation and
					// its children carrying the difference: world positions don't change.
					var clipRoot = Compose(local[rootMotion]);
					if (Matrix4x4.Invert(Compose(rest[rootMotion]), out var restRootInverse))
					{
						var change = clipRoot * restRootInverse;  // row vectors: child-local * change = child under the rest root
						for (int n = 0; n < nodes.Count; n++)
							if (parents[n] == rootMotion) local[n] = Decompose(Compose(local[n]) * change);
						local[rootMotion].R = rest[rootMotion].R;
						local[rootMotion].S = rest[rootMotion].S;
					}
				}
				frameLocals[f] = local;
			}
			int stillCloth = additive ? 0 : PinStillClothToHips(frameLocals);
			if (additive) Console.WriteLine($"pack:   {clipName}: additive (layered on another pose by the client)");
			if (stillCloth > 0) Console.WriteLine($"pack:   {clipName}: {stillCloth} cloth bones don't move in this clip; they follow the hips");
			for (int f = 0; f < frames; f++)
			{
				for (int n = 0; n < nodes.Count; n++) Put(locals, (f * nodes.Count + n) * 10, frameLocals[f][n]);
				if (clipName == "dash_ground" && f == 15) WriteReference(frameLocals[f]);
			}
			clipData.Add((clipName, loop, additive, frames, locals, travels));
		}
		Console.WriteLine($"pack: {clipData.Count} clips, {clipData.Sum(c => c.Frames)} frames; rebuilt skinning differs from the exporter's by at most {worstCheck:E1} ({worstAt})");
		if (worstCheck > 1e-3) throw new InvalidOperationException("skeleton rebuild doesn't match the exporter's skinning; refusing to write a broken pack");

		// ---- write ----
		using var w = new BinaryWriter(File.Create(outPath));
		w.Write(Encoding.ASCII.GetBytes("DCHM"));
		w.Write(Version);
		w.Write(materials.Count);
		for (int i = 0; i < materials.Count; i++)
		{
			var m = made[i];
			Str(m.Name);
			Str(m.Texture);
			Str(m.Normal);
			Str(m.Glow);
			w.Write((byte)(m.Additive ? 1 : 0));
			w.Write(m.Cutoff);
			w.Write(m.AnglePower);
			w.Write(m.Rim);
			w.Write(m.Scroll.X);
			w.Write(m.Scroll.Y);
		}
		w.Write(positions.Count);
		for (int i = 0; i < positions.Count; i++)
		{
			w.Write(positions[i].X); w.Write(positions[i].Y); w.Write(positions[i].Z);
			w.Write(normals[i].X); w.Write(normals[i].Y); w.Write(normals[i].Z);
			w.Write(uvs[i].X); w.Write(uvs[i].Y);
			w.Write(colours[i]);
			for (int k = 0; k < Influences; k++) w.Write((ushort)joints[i * Influences + k]);
			for (int k = 0; k < Influences; k++) w.Write(weights[i * Influences + k]);
		}
		foreach (var tris in materialTris)
		{
			w.Write(tris.Count / 3);
			foreach (int i in tris) w.Write(i);
		}
		w.Write(nodes.Count);
		var restFloats = new float[10];
		for (int n = 0; n < nodes.Count; n++)
		{
			Str(model.LogicalNodes[nodes[n]].Name ?? "");
			w.Write(parents[n]);
			Put(restFloats, 0, rest[n]);
			foreach (float f in restFloats) w.Write(f);
		}
		w.Write(skinTable.Length);
		foreach (var (node, ib) in skinTable)
		{
			w.Write(node);
			// System.Numerics is row-vector (v * M): rows of the 3x4 are M's columns.
			foreach (float f in new[] { ib.M11, ib.M21, ib.M31, ib.M41, ib.M12, ib.M22, ib.M32, ib.M42, ib.M13, ib.M23, ib.M33, ib.M43 }) w.Write(f);
		}
		w.Write(clipData.Count);
		foreach (var (name, loop, additive, frames, locals, travels) in clipData)
		{
			Str(name);
			w.Write(Fps);
			w.Write(frames);
			w.Write((byte)((loop ? 1 : 0) | (additive ? 2 : 0)));
			foreach (float f in locals) w.Write(f);
			foreach (float f in travels) w.Write(f);
		}
		Console.WriteLine($"pack: wrote {outPath} ({w.BaseStream.Length / 1024} KiB)");
		return clipData.Select(c => c.Name).ToHashSet();

		void Str(string s)
		{
			var bytes = Encoding.UTF8.GetBytes(s);
			w.Write(bytes.Length);
			w.Write(bytes);
		}

		// Deadlock simulates the cloth (Celeste's skirt) live, and some clips (landing, stopping, wall
		// braces) carry no cloth motion: those bones keep their standing pose while the body crouches or
		// leans, stretching the skirt into spikes. In such a clip, each bone beside root_motion that never
		// moves instead keeps its rest placement relative to the pelvis. Returns how many were pinned.
		int PinStillClothToHips(Trs[][] frameLocals)
		{
			int pelvis = nodes.FindIndex(l => model.LogicalNodes[l].Name == "pelvis");
			if (rootMotion < 0 || pelvis < 0) return 0;
			var still = new List<int>();
			for (int n = 0; n < nodes.Count; n++)
			{
				if (n == rootMotion || n == pelvis || parents[n] != parents[rootMotion]) continue;
				bool moves = false;
				for (int f = 1; f < frameLocals.Length && !moves; f++)
					moves = Math.Abs(Quaternion.Dot(frameLocals[f][n].R, frameLocals[0][n].R)) < 0.99999f;
				if (!moves) still.Add(n);  // frozen for the whole clip (not necessarily at its rest pose)
			}
			if (still.Count == 0) return 0;
			var restWorld = Worlds(rest);
			Matrix4x4.Invert(restWorld[pelvis], out var restPelvisInverse);
			foreach (var local in frameLocals)
			{
				var world = Worlds(local);
				foreach (int n in still)
				{
					var target = restWorld[n] * restPelvisInverse * world[pelvis];  // row vectors: rest offset, then the hips
					var parentWorld = parents[n] < 0 ? Matrix4x4.Identity : world[parents[n]];
					Matrix4x4.Invert(parentWorld, out var parentInverse);
					local[n] = Decompose(target * parentInverse);
				}
			}
			return still.Count;
		}

		Matrix4x4[] Worlds(Trs[] local)
		{
			var world = new Matrix4x4[nodes.Count];
			for (int n = 0; n < nodes.Count; n++)
			{
				var m = Matrix4x4.CreateScale(local[n].S) * Matrix4x4.CreateFromQuaternion(local[n].R) * Matrix4x4.CreateTranslation(local[n].T);
				world[n] = parents[n] < 0 ? m : m * world[parents[n]];
			}
			return world;
		}

		// For the client's tests: the skinning matrices (3x4 rows) of dash_ground frame 15, as built here.
		void WriteReference(Trs[] local)
		{
			var world = new Matrix4x4[nodes.Count];
			for (int n = 0; n < nodes.Count; n++)
			{
				var m = Matrix4x4.CreateScale(local[n].S) * Matrix4x4.CreateFromQuaternion(local[n].R) * Matrix4x4.CreateTranslation(local[n].T);
				world[n] = parents[n] < 0 ? m : m * world[parents[n]];
			}
			using var r = new BinaryWriter(File.Create(Path.ChangeExtension(outPath, ".reference")));
			r.Write(skinTable.Length);
			foreach (var (node, ib) in skinTable)
			{
				var x = ib * world[node];
				foreach (float v in new[] { x.M11, x.M21, x.M31, x.M41, x.M12, x.M22, x.M32, x.M42, x.M13, x.M23, x.M33, x.M43 }) r.Write(v);
			}
		}

		// Rebuilds skinning matrices from the locals, as the Minecraft client will, and compares them with
		// the exporter's own: the largest difference in any matrix element.
		double Check(Trs[] local, DrawableInstance[] posed)
		{
			var world = new Matrix4x4[nodes.Count];
			for (int n = 0; n < nodes.Count; n++)
			{
				var m = Matrix4x4.CreateScale(local[n].S) * Matrix4x4.CreateFromQuaternion(local[n].R) * Matrix4x4.CreateTranslation(local[n].T);
				world[n] = parents[n] < 0 ? m : m * world[parents[n]];
			}
			double worst = 0;
			foreach (var ((d, j), id) in jointIds)
			{
				var mine = skinTable[id].InverseBind * world[skinTable[id].Node];
				var theirs = ((SkinnedTransform)posed[d].Transform).SkinMatrices[j];
				for (int r = 0; r < 4; r++)
					for (int c = 0; c < 3; c++) worst = Math.Max(worst, Math.Abs(mine[r, c] - theirs[r, c]));
			}
			return worst;
		}
	}

	private struct Trs
	{
		public Vector3 T, S;
		public Quaternion R;
	}

	private static Matrix4x4 Compose(Trs x) =>
		Matrix4x4.CreateScale(x.S) * Matrix4x4.CreateFromQuaternion(x.R) * Matrix4x4.CreateTranslation(x.T);

	private static Trs Decompose(Matrix4x4 m)
	{
		if (!Matrix4x4.Decompose(m, out var s, out var r, out var t)) (s, r, t) = (Vector3.One, Quaternion.Identity, m.Translation);
		return new Trs { T = t, R = Quaternion.Normalize(r), S = s };
	}

	// T xyz, R xyzw, S xyz.
	private static void Put(float[] a, int o, Trs x)
	{
		a[o] = x.T.X; a[o + 1] = x.T.Y; a[o + 2] = x.T.Z;
		a[o + 3] = x.R.X; a[o + 4] = x.R.Y; a[o + 5] = x.R.Z; a[o + 6] = x.R.W;
		a[o + 7] = x.S.X; a[o + 8] = x.S.Y; a[o + 9] = x.S.Z;
	}

	private static uint Rgba(Vector4 c) =>
		(uint)(Math.Clamp(c.X, 0, 1) * 255) << 24 | (uint)(Math.Clamp(c.Y, 0, 1) * 255) << 16
		| (uint)(Math.Clamp(c.Z, 0, 1) * 255) << 8 | (uint)(Math.Clamp(c.W, 0, 1) * 255);
}
