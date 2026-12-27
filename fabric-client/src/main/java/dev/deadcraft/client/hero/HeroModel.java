package dev.deadcraft.client.hero;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A hero packed by {@code tools/hero-export} ({@code <hero>.dchero}, format in its HeroPack.cs): one
 * skinned mesh in glTF axes and metres split by material, the skeleton (parents first) with its rest
 * pose, the skinned joints' inverse binds, and animation clips as every node's local transform per
 * frame. Transforms are 10 floats: translation xyz, rotation quaternion xyzw, scale xyz.
 *
 * <p>Clips are sampled and blended per node into a {@link Pose}; {@link #skin} then builds the
 * skeleton and the skinning matrices, with an optional turn of the upper body (to the camera).
 */
public final class HeroModel {
	public static final int VERSION = 5;
	/** Bones that can move a vertex. */
	static final int INFLUENCES = 8;
	static final int TRS = 10;

	/**
	 * Files beside the pack, or "". {@code additive}: shines through instead of covering. {@code anglePower}: fades what
	 * faces the camera, or below 0 the reverse. {@code rim}: how strong the light on its edges is.
	 * {@code scrollU, scrollV}: how the texture moves, a second.
	 */
	public record Material(String name, String texture, String relief, String glow, boolean additive, float cutoff, float anglePower, float rim,
		float scrollU, float scrollV, int[] indices) {}

	/**
	 * {@code additive}: the frames are changes from the bind pose, to layer with {@link Pose#addLayer}.
	 * {@code travel}: 3 per frame, the clip's own travel (root_motion's translation, in its parent's frame),
	 * taken off the poses because Deadlock moves the hero. (Played back in a heavy melee, it leapt the
	 * whole body, feet and all: kept for foot placement later.)
	 */
	public record Clip(String name, float fps, int frames, boolean loop, boolean additive, float[] locals, float[] travel) {
		public float duration() {
			return loop ? frames / fps : (frames - 1) / fps;
		}
	}

	public final List<Material> materials;
	public final float[] positions, normals, uvs, weights;  // 3, 3, 2, INFLUENCES per vertex
	public final int[] colours;  // RGBA8
	public final int[] joints;   // INFLUENCES per vertex, into the skinned joints
	public final String[] nodeNames;
	public final int[] parents;
	public final float[] rest;   // TRS per node
	public final int[] skinNodes;
	public final float[] inverseBinds;  // 12 per skinned joint, 3x4 rows
	public final Map<String, Clip> clips;
	/** Where the pack was read from; textures sit beside it. */
	public final Path directory;

	private HeroModel(Path directory, List<Material> materials, float[] positions, float[] normals, float[] uvs, int[] colours,
		int[] joints, float[] weights, String[] nodeNames, int[] parents, float[] rest, int[] skinNodes, float[] inverseBinds,
		Map<String, Clip> clips) {
		this.directory = directory;
		this.materials = materials;
		this.positions = positions;
		this.normals = normals;
		this.uvs = uvs;
		this.colours = colours;
		this.joints = joints;
		this.weights = weights;
		this.nodeNames = nodeNames;
		this.parents = parents;
		this.rest = rest;
		this.skinNodes = skinNodes;
		this.inverseBinds = inverseBinds;
		this.clips = clips;
	}

	private Floor floor;

	/** Made once for everyone drawn as this hero. */
	synchronized Floor floor() {
		if (floor == null) floor = new Floor(this);
		return floor;
	}

	public int vertexCount() {
		return positions.length / 3;
	}

	public int nodeCount() {
		return parents.length;
	}

	public int skinnedJointCount() {
		return skinNodes.length;
	}

	/** The named nodes and everything below them. */
	public boolean[] subtree(String... names) {
		boolean[] in = new boolean[nodeCount()];
		for (String name : names) {
			int n = node(name);
			if (n >= 0) in[n] = true;
		}
		for (int n = 0; n < in.length; n++) if (parents[n] >= 0 && in[parents[n]]) in[n] = true;  // parents come first
		return in;
	}

	public int node(String name) {
		for (int i = 0; i < nodeNames.length; i++) if (nodeNames[i].equals(name)) return i;
		return -1;
	}

	public static HeroModel load(Path file) throws IOException {
		return read(ByteBuffer.wrap(Files.readAllBytes(file)), file.toAbsolutePath().getParent());
	}

	static HeroModel read(ByteBuffer b, Path directory) throws IOException {
		b.order(ByteOrder.LITTLE_ENDIAN);
		byte[] magic = new byte[4];
		b.get(magic);
		if (!"DCHM".equals(new String(magic, StandardCharsets.US_ASCII))) throw new IOException("not a hero pack");
		int version = b.getInt();
		if (version != VERSION) throw new IOException("hero pack version " + version + ", expected " + VERSION + ": rerun hero-export");
		int nm = b.getInt();
		Material[] looks = new Material[nm];
		for (int i = 0; i < nm; i++) {
			looks[i] = new Material(string(b), string(b), string(b), string(b), b.get() != 0, b.getFloat(), b.getFloat(), b.getFloat(), b.getFloat(), b.getFloat(), null);
		}
		int nv = b.getInt();
		float[] p = new float[nv * 3], n = new float[nv * 3], uv = new float[nv * 2], w = new float[nv * INFLUENCES];
		int[] c = new int[nv], j = new int[nv * INFLUENCES];
		for (int v = 0; v < nv; v++) {
			for (int k = 0; k < 3; k++) p[v * 3 + k] = b.getFloat();
			for (int k = 0; k < 3; k++) n[v * 3 + k] = b.getFloat();
			uv[v * 2] = b.getFloat();
			uv[v * 2 + 1] = b.getFloat();
			c[v] = b.getInt();
			for (int k = 0; k < INFLUENCES; k++) j[v * INFLUENCES + k] = Short.toUnsignedInt(b.getShort());
			for (int k = 0; k < INFLUENCES; k++) w[v * INFLUENCES + k] = b.getFloat();
		}
		List<Material> materials = new ArrayList<>(nm);
		for (int i = 0; i < nm; i++) {
			int[] idx = new int[b.getInt() * 3];
			for (int k = 0; k < idx.length; k++) idx[k] = b.getInt();
			Material m = looks[i];
			materials.add(new Material(m.name, m.texture, m.relief, m.glow, m.additive, m.cutoff, m.anglePower, m.rim, m.scrollU, m.scrollV, idx));
		}
		int nodes = b.getInt();
		String[] nodeNames = new String[nodes];
		int[] parents = new int[nodes];
		float[] rest = new float[nodes * TRS];
		for (int i = 0; i < nodes; i++) {
			nodeNames[i] = string(b);
			parents[i] = b.getInt();
			if (parents[i] >= i) throw new IOException("hero pack nodes out of order");
			for (int k = 0; k < TRS; k++) rest[i * TRS + k] = b.getFloat();
		}
		int skinned = b.getInt();
		int[] skinNodes = new int[skinned];
		float[] inverseBinds = new float[skinned * 12];
		for (int i = 0; i < skinned; i++) {
			skinNodes[i] = b.getInt();
			for (int k = 0; k < 12; k++) inverseBinds[i * 12 + k] = b.getFloat();
		}
		int nc = b.getInt();
		Map<String, Clip> clips = new LinkedHashMap<>();
		for (int i = 0; i < nc; i++) {
			String name = string(b);
			float fps = b.getFloat();
			int frames = b.getInt();
			int flags = b.get();
			boolean loop = (flags & 1) != 0, additive = (flags & 2) != 0;
			float[] locals = new float[frames * nodes * TRS];
			b.asFloatBuffer().get(locals);
			b.position(b.position() + locals.length * 4);
			float[] travel = new float[frames * 3];
			b.asFloatBuffer().get(travel);
			b.position(b.position() + travel.length * 4);
			clips.put(name, new Clip(name, fps, frames, loop, additive, locals, travel));
		}
		return new HeroModel(directory, materials, p, n, uv, c, j, w, nodeNames, parents, rest, skinNodes, inverseBinds, clips);
	}

	private static String string(ByteBuffer b) {
		byte[] s = new byte[b.getInt()];
		b.get(s);
		return new String(s, StandardCharsets.UTF_8);
	}

	/** Every node's local transform, blended from clips. */
	public final class Pose {
		final float[] trs = new float[nodeCount() * TRS];
		private float total;
		private final float[] layerChange = new float[4], layerReference = new float[4];

		public void clear() {
			java.util.Arrays.fill(trs, 0);
			total = 0;
		}

		/**
		 * Adds {@code weight} of clip {@code clip} at {@code time} seconds (looping, or held at the end),
		 * interpolating between frames. Rotations are summed (see {@link #addRotation}) and normalised
		 * in {@link #finish}.
		 */
		public void add(Clip clip, float time, float weight) {
			if (weight <= 0) return;
			int frames = clip.frames();
			float f = time * clip.fps();
			int f0, f1;
			if (clip.loop()) {
				f = ((f % frames) + frames) % frames;
				f0 = (int) f;
				f1 = (f0 + 1) % frames;
			} else {
				f = Math.max(0, Math.min(f, frames - 1));
				f0 = (int) f;
				f1 = Math.min(f0 + 1, frames - 1);
			}
			float a = f - f0;
			float[] l = clip.locals();
			int stride = nodeCount() * TRS, o0 = f0 * stride, o1 = f1 * stride;
			for (int n = 0, nodes = nodeCount(); n < nodes; n++) {
				int i = n * TRS, i0 = o0 + i, i1 = o1 + i;
				for (int k = 0; k < 3; k++) trs[i + k] += weight * (l[i0 + k] + (l[i1 + k] - l[i0 + k]) * a);
				for (int k = 7; k < 10; k++) trs[i + k] += weight * (l[i0 + k] + (l[i1 + k] - l[i0 + k]) * a);
				addRotation(i, l, i0, i1, a, weight);
			}
			total += weight;
		}

		/**
		 * q and -q are the same rotation, so every pair being mixed is first put on the same side: the
		 * next frame on the side of this one, and the result on the side of what this joint has gathered
		 * so far (the rest rotation for the first clip). Choosing each frame's side against the rest pose
		 * instead flips joints that swing far from rest (skirt panels, landings) between frames, and the
		 * mix then passes through no rotation at all: the joint whips round.
		 */
		private void addRotation(int i, float[] l, int i0, int i1, float a, float weight) {
			float d01 = 0;
			for (int k = 3; k < 7; k++) d01 += l[i0 + k] * l[i1 + k];
			float s1 = d01 < 0 ? -1 : 1;
			float q0 = l[i0 + 3] + (s1 * l[i1 + 3] - l[i0 + 3]) * a;
			float q1 = l[i0 + 4] + (s1 * l[i1 + 4] - l[i0 + 4]) * a;
			float q2 = l[i0 + 5] + (s1 * l[i1 + 5] - l[i0 + 5]) * a;
			float q3 = l[i0 + 6] + (s1 * l[i1 + 6] - l[i0 + 6]) * a;
			float[] ref = total > 0 ? trs : rest;
			float d = ref[i + 3] * q0 + ref[i + 4] * q1 + ref[i + 5] * q2 + ref[i + 6] * q3;
			float s = (d < 0 ? -1 : 1) * weight;
			trs[i + 3] += s * q0;
			trs[i + 4] += s * q1;
			trs[i + 5] += s * q2;
			trs[i + 6] += s * q3;
		}

		/**
		 * Layers an additive clip on this (finished) pose, for the nodes {@code mask} marks: each
		 * rotation is turned further by the clip's change ({@code weight} of it), each translation moved
		 * by the change's. The changes are against the bind pose, local to each joint.
		 */
		public void addLayer(Clip clip, float time, float weight, boolean[] mask) {
			addLayer(clip, null, time, weight, mask);
		}

		/**
		 * As {@link #addLayer(Clip, float, float, boolean[])}, with the change measured from
		 * {@code reference} instead of from the bind pose (null: the bind pose). Aim clips are poses
		 * against the bind pose: looking up is the change from aiming ahead to aiming up.
		 */
		public void addLayer(Clip clip, Clip reference, float time, float weight, boolean[] mask) {
			if (weight <= 0) return;
			float[] l = clip.locals(), r = reference == null ? null : reference.locals();
			int stride = nodeCount() * TRS;
			float fc = frame(clip, time), fr = reference == null ? 0 : frame(reference, time);
			int c0 = (int) fc, c1 = next(clip, c0), r0 = (int) fr, r1 = reference == null ? 0 : next(reference, r0);
			float ca = fc - c0, ra = fr - r0;
			float[] d = layerChange, ref = layerReference;
			for (int n = 0, nodes = nodeCount(); n < nodes; n++) {
				if (!mask[n]) continue;
				int i = n * TRS;
				sampleRotation(l, c0 * stride + i, c1 * stride + i, ca, d);
				if (r != null) {
					// reference^-1 * clip: the turn from the reference's rotation to the clip's, in the joint's frame.
					sampleRotation(r, r0 * stride + i, r1 * stride + i, ra, ref);
					float x = -ref[0], y = -ref[1], z = -ref[2], w = ref[3];
					float dx = w * d[0] + x * d[3] + y * d[2] - z * d[1];
					float dy = w * d[1] - x * d[2] + y * d[3] + z * d[0];
					float dz = w * d[2] + x * d[1] - y * d[0] + z * d[3];
					float dw = w * d[3] - x * d[0] - y * d[1] - z * d[2];
					d[0] = dx; d[1] = dy; d[2] = dz; d[3] = dw;
				}
				turnBy(i + 3, d[0], d[1], d[2], d[3], weight);
				// Translations: the clip's change from the bind pose, or from the reference's.
				for (int k = 0; k < 3; k++) {
					float t = l[c0 * stride + i + k] + (l[c1 * stride + i + k] - l[c0 * stride + i + k]) * ca;
					if (r != null) t -= r[r0 * stride + i + k] + (r[r1 * stride + i + k] - r[r0 * stride + i + k]) * ra;
					trs[i + k] += weight * t;
				}
			}
		}

		/**
		 * Adds the change from pose {@code from} to pose {@code to} ({@code weight} of it) to this pose, for
		 * the nodes {@code mask} marks, each joint in its own frame: an action's motion on top of other
		 * movement, keeping that movement (a reload's arm swing over a run).
		 */
		public void addDifference(Pose to, Pose from, float weight, boolean[] mask) {
			if (weight <= 0) return;
			for (int n = 0, nodes = nodeCount(); n < nodes; n++) {
				if (!mask[n]) continue;
				int q = n * TRS + 3;
				// from^-1 * to
				float x = -from.trs[q], y = -from.trs[q + 1], z = -from.trs[q + 2], w = from.trs[q + 3];
				float bx = to.trs[q], by = to.trs[q + 1], bz = to.trs[q + 2], bw = to.trs[q + 3];
				float dx = w * bx + x * bw + y * bz - z * by;
				float dy = w * by - x * bz + y * bw + z * bx;
				float dz = w * bz + x * by - y * bx + z * bw;
				float dw = w * bw - x * bx - y * by - z * bz;
				turnBy(q, dx, dy, dz, dw, weight);
				for (int k = 0; k < 3; k++) trs[n * TRS + k] += weight * (to.trs[n * TRS + k] - from.trs[n * TRS + k]);
			}
		}

		/** Turns the rotation at q further by (dx, dy, dz, dw), weighted towards no turn, in the joint's own frame. */
		private void turnBy(int q, float dx, float dy, float dz, float dw, float weight) {
			if (dw < 0) {
				dx = -dx; dy = -dy; dz = -dz; dw = -dw;
			}
			dx *= weight; dy *= weight; dz *= weight; dw = 1 + (dw - 1) * weight;
			float qx = trs[q], qy = trs[q + 1], qz = trs[q + 2], qw = trs[q + 3];
			// base * change: the change turns the joint within its own (local) frame.
			trs[q] = qw * dx + qx * dw + qy * dz - qz * dy;
			trs[q + 1] = qw * dy - qx * dz + qy * dw + qz * dx;
			trs[q + 2] = qw * dz + qx * dy - qy * dx + qz * dw;
			trs[q + 3] = qw * dw - qx * dx - qy * dy - qz * dz;
			normalise(trs, q);
		}

		/** Moves a node's translation by (dx, dy, dz), in its parent's frame. */
		public void translate(int node, float dx, float dy, float dz) {
			trs[node * TRS] += dx;
			trs[node * TRS + 1] += dy;
			trs[node * TRS + 2] += dz;
		}

		/** The frame (with fraction) at {@code time}: wrapped for a looping clip, held at the ends otherwise. */
		private static float frame(Clip clip, float time) {
			int frames = clip.frames();
			float f = time * clip.fps();
			return clip.loop() ? ((f % frames) + frames) % frames : Math.max(0, Math.min(f, frames - 1));
		}

		private static int next(Clip clip, int f) {
			return clip.loop() ? (f + 1) % clip.frames() : Math.min(f + 1, clip.frames() - 1);
		}

		/** The rotation between two frames (nlerp), into out (x, y, z, w). */
		private static void sampleRotation(float[] l, int i0, int i1, float a, float[] out) {
			float d0 = 0;
			for (int k = 3; k < 7; k++) d0 += l[i0 + k] * l[i1 + k];
			float s1 = d0 < 0 ? -1 : 1;
			for (int k = 0; k < 4; k++) out[k] = l[i0 + 3 + k] + (s1 * l[i1 + 3 + k] - l[i0 + 3 + k]) * a;
			float len = (float) Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2] + out[3] * out[3]);
			if (len > 1e-8f) for (int k = 0; k < 4; k++) out[k] /= len;
		}

		/** Divides out the summed weights and normalises rotations. With nothing added, the rest pose. */
		public void finish() {
			if (total <= 0) {
				System.arraycopy(rest, 0, trs, 0, trs.length);
				return;
			}
			float inv = 1 / total;
			for (int n = 0, nodes = nodeCount(); n < nodes; n++) {
				int i = n * TRS;
				for (int k = 0; k < 3; k++) trs[i + k] *= inv;
				for (int k = 7; k < 10; k++) trs[i + k] *= inv;
				normalise(trs, i + 3);
			}
			total = 1;
		}

		/** This pose blended towards {@code other} by {@code a} (0 = this, 1 = other), into this. */
		public void blendTowards(Pose other, float a) {
			blendTowards(other, a, null);
		}

		/** As {@link #blendTowards(Pose, float)}, only for the nodes {@code mask} marks (all if null). */
		public void blendTowards(Pose other, float a, boolean[] mask) {
			for (int n = 0, nodes = nodeCount(); n < nodes; n++) {
				if (mask != null && !mask[n]) continue;
				int i = n * TRS;
				for (int k = 0; k < 3; k++) trs[i + k] += (other.trs[i + k] - trs[i + k]) * a;
				for (int k = 7; k < 10; k++) trs[i + k] += (other.trs[i + k] - trs[i + k]) * a;
				float d = 0;
				for (int k = 3; k < 7; k++) d += trs[i + k] * other.trs[i + k];
				float s = d < 0 ? -1 : 1;
				for (int k = 3; k < 7; k++) trs[i + k] += (s * other.trs[i + k] - trs[i + k]) * a;
				normalise(trs, i + 3);
			}
		}

		public void copyFrom(Pose other) {
			System.arraycopy(other.trs, 0, trs, 0, trs.length);
			total = other.total;
		}
	}

	/** Component {@code k} (0 x, 1 y, 2 z) of a node's translation in a clip at {@code time}, interpolated. */
	public float translation(Clip clip, int node, int k, float time) {
		float f = Pose.frame(clip, time);
		int f0 = (int) f, f1 = Pose.next(clip, f0), stride = nodeCount() * TRS, i = node * TRS + k;
		float[] l = clip.locals();
		return l[f0 * stride + i] + (l[f1 * stride + i] - l[f0 * stride + i]) * (f - f0);
	}

	public Pose newPose() {
		return new Pose();
	}

	private static void normalise(float[] q, int at) {
		float len = (float) Math.sqrt(q[at] * q[at] + q[at + 1] * q[at + 1] + q[at + 2] * q[at + 2] + q[at + 3] * q[at + 3]);
		if (len < 1e-8f) {
			q[at] = q[at + 1] = q[at + 2] = 0;
			q[at + 3] = 1;
			return;
		}
		for (int k = 0; k < 4; k++) q[at + k] /= len;
	}

	/** Adjustments on top of the blended pose, applied by {@link #skin(Pose, float[], Rig, float[])}. */
	public static final class Rig {
		/** Upper-body turn about the model's up axis (+Y), radians, spread over twistNodes by twistShares. */
		public float twist;
		public int[] twistNodes = {};
		public float[] twistShares = {};
		/** Hair swing about the model's side axis (+X), radians, positive backwards, spread over swingNodes. */
		public float swing;
		public int[] swingNodes = {};
		public float[] swingShares = {};
		/**
		 * The weapon: {@code follower} and everything below it is moved so that {@code grip} (a node below
		 * it) lands on {@code leader} (the hand), after turning about the grip by {@code followerTwist}
		 * radians (the arm's share of the upper-body turn). -1 for none.
		 */
		public int follower = -1, grip = -1, leader = -1;
		public float followerTwist;
		/**
		 * A model-space transform (3x4) to move the follower by first, {@code followerDeltaWeight} of it: the
		 * turn the torso took under an action's arms (the arms follow the torso; the wand, hanging off the
		 * root, doesn't by itself).
		 */
		public final float[] followerDelta = new float[12];
		public float followerDeltaWeight;
	}

	/**
	 * Builds the skeleton from {@code pose} and writes each skinned joint's 3x4 matrix into
	 * {@code out}. {@code twist} adds a turn about the model's up axis (glTF +Y), in radians, to the
	 * nodes listed with their share of it ({@code twistNodes}/{@code twistShares}), each about its own
	 * position: children inherit it, so the shares add up along a chain such as spine to head.
	 */
	public void skin(Pose pose, float[] world, float twist, int[] twistNodes, float[] twistShares, float[] out) {
		Rig rig = new Rig();
		rig.twist = twist;
		rig.twistNodes = twistNodes;
		rig.twistShares = twistShares;
		skin(pose, world, rig, out);
	}

	/**
	 * Builds the skeleton from {@code pose} with {@code rig}'s adjustments and writes each skinned
	 * joint's 3x4 matrix into {@code out}. Turns are about each listed node's own position, and children
	 * inherit them, so shares add up along a chain (spine to head, the ponytail). The weapon then goes to
	 * the hand: Celeste's weapon hangs off the skeleton's root and Deadlock pulls her hand onto it at
	 * runtime; in every clip her hand sits exactly on the weapon's grip, but blends, layers and the twist
	 * move the two apart, so the weapon keeps its animated turn and is placed in the hand. (The grip is
	 * the hand's target, not part of the weapon: when Celeste tosses her wand up while reloading, the
	 * grip stays in her hand and the wand flies relative to it, so the toss survives this.)
	 */
	public void skin(Pose pose, float[] world, Rig rig, float[] out) {
		for (int n = 0, nodes = nodeCount(); n < nodes; n++) {
			int o = n * 12;
			local(pose.trs, n, world, o, parents[n] < 0 ? null : world, parents[n] * 12);
			if (rig.twist != 0) {
				for (int k = 0; k < rig.twistNodes.length; k++) {
					if (rig.twistNodes[k] == n) turnAboutUp(world, o, rig.twist * rig.twistShares[k], world[o + 3], world[o + 11]);
				}
			}
			if (rig.swing != 0) {
				for (int k = 0; k < rig.swingNodes.length; k++) {
					if (rig.swingNodes[k] == n) turnAboutSide(world, o, rig.swing * rig.swingShares[k]);
				}
			}
		}
		if (rig.follower >= 0 && rig.grip >= 0 && rig.leader >= 0) {
			boolean[] below = new boolean[nodeCount()];
			below[rig.follower] = true;
			for (int n = rig.follower + 1; n < below.length; n++) below[n] = parents[n] >= 0 && below[parents[n]];
			if (rig.followerDeltaWeight > 0) {
				float k = rig.followerDeltaWeight;
				float[] moved = new float[12];
				for (int n = 0; n < below.length; n++) {
					if (!below[n]) continue;
					mul(rig.followerDelta, 0, world[n * 12], world[n * 12 + 1], world[n * 12 + 2], world[n * 12 + 3], world[n * 12 + 4], world[n * 12 + 5],
						world[n * 12 + 6], world[n * 12 + 7], world[n * 12 + 8], world[n * 12 + 9], world[n * 12 + 10], world[n * 12 + 11], moved, 0);
					for (int i = 0; i < 12; i++) world[n * 12 + i] += (moved[i] - world[n * 12 + i]) * k;
				}
			}
			float gx = world[rig.grip * 12 + 3], gz = world[rig.grip * 12 + 11];
			if (rig.followerTwist != 0) {
				for (int n = 0; n < below.length; n++) if (below[n]) turnAboutUp(world, n * 12, rig.followerTwist, gx, gz);
			}
			float dx = world[rig.leader * 12 + 3] - world[rig.grip * 12 + 3];
			float dy = world[rig.leader * 12 + 7] - world[rig.grip * 12 + 7];
			float dz = world[rig.leader * 12 + 11] - world[rig.grip * 12 + 11];
			for (int n = 0; n < below.length; n++) {
				if (!below[n]) continue;
				world[n * 12 + 3] += dx;
				world[n * 12 + 7] += dy;
				world[n * 12 + 11] += dz;
			}
		}
		for (int s = 0, joints = skinnedJointCount(); s < joints; s++) {
			int ib = s * 12;
			float[] m = inverseBinds;
			mul(world, skinNodes[s] * 12, m[ib], m[ib + 1], m[ib + 2], m[ib + 3], m[ib + 4], m[ib + 5], m[ib + 6], m[ib + 7],
				m[ib + 8], m[ib + 9], m[ib + 10], m[ib + 11], out, s * 12);
		}
	}

	/**
	 * The model-space transform (3x4) of {@code node} from poses alone (no rig): each joint on the way
	 * down takes its local transform from {@code b} where {@code useB} marks it, from {@code a} otherwise.
	 */
	public void chainWorld(Pose a, Pose b, boolean[] useB, int node, float[] out) {
		int[] path = new int[64];
		int depth = 0;
		for (int n = node; n >= 0; n = parents[n]) path[depth++] = n;
		float[] parent = new float[12];
		for (int d = depth - 1; d >= 0; d--) {
			int n = path[d];
			float[] t = useB != null && useB[n] ? b.trs : a.trs;
			if (d == depth - 1) local(t, n, out, 0, null, 0);
			else {
				System.arraycopy(out, 0, parent, 0, 12);
				local(t, n, out, 0, parent, 0);
			}
		}
	}

	/** out = a * inverse(b), for affine 3x4 transforms (the export's root carries a scale, so a full inverse). */
	public static void relative(float[] a, float[] b, float[] out) {
		float b00 = b[0], b01 = b[1], b02 = b[2], b10 = b[4], b11 = b[5], b12 = b[6], b20 = b[8], b21 = b[9], b22 = b[10];
		float c00 = b11 * b22 - b12 * b21, c01 = b02 * b21 - b01 * b22, c02 = b01 * b12 - b02 * b11;
		float c10 = b12 * b20 - b10 * b22, c11 = b00 * b22 - b02 * b20, c12 = b02 * b10 - b00 * b12;
		float c20 = b10 * b21 - b11 * b20, c21 = b01 * b20 - b00 * b21, c22 = b00 * b11 - b01 * b10;
		float det = b00 * c00 + b01 * c10 + b02 * c20, inv = det == 0 ? 0 : 1 / det;
		float i00 = c00 * inv, i01 = c01 * inv, i02 = c02 * inv, i10 = c10 * inv, i11 = c11 * inv, i12 = c12 * inv, i20 = c20 * inv, i21 = c21 * inv, i22 = c22 * inv;
		float i03 = -(i00 * b[3] + i01 * b[7] + i02 * b[11]), i13 = -(i10 * b[3] + i11 * b[7] + i12 * b[11]), i23 = -(i20 * b[3] + i21 * b[7] + i22 * b[11]);
		mul(a, 0, i00, i01, i02, i03, i10, i11, i12, i13, i20, i21, i22, i23, out, 0);
	}

	/** Whether {@code ancestor} is {@code node} or above it. */
	public boolean isAncestor(int ancestor, int node) {
		for (int n = node; n >= 0; n = parents[n]) if (n == ancestor) return true;
		return false;
	}

	/** out[o..] = parent[po..] * node n's local transform (the local alone when parent is null). */
	private static void local(float[] t, int n, float[] out, int o, float[] parent, int po) {
		int i = n * TRS;
		float x = t[i + 3], y = t[i + 4], z = t[i + 5], w = t[i + 6];
		float sx = t[i + 7], sy = t[i + 8], sz = t[i + 9];
		// Local = translation * rotation * scale, as 3x4 rows.
		float r00 = 1 - 2 * (y * y + z * z), r01 = 2 * (x * y - z * w), r02 = 2 * (x * z + y * w);
		float r10 = 2 * (x * y + z * w), r11 = 1 - 2 * (x * x + z * z), r12 = 2 * (y * z - x * w);
		float r20 = 2 * (x * z - y * w), r21 = 2 * (y * z + x * w), r22 = 1 - 2 * (x * x + y * y);
		float l00 = r00 * sx, l01 = r01 * sy, l02 = r02 * sz, l03 = t[i];
		float l10 = r10 * sx, l11 = r11 * sy, l12 = r12 * sz, l13 = t[i + 1];
		float l20 = r20 * sx, l21 = r21 * sy, l22 = r22 * sz, l23 = t[i + 2];
		if (parent == null) {
			out[o] = l00; out[o + 1] = l01; out[o + 2] = l02; out[o + 3] = l03;
			out[o + 4] = l10; out[o + 5] = l11; out[o + 6] = l12; out[o + 7] = l13;
			out[o + 8] = l20; out[o + 9] = l21; out[o + 10] = l22; out[o + 11] = l23;
		} else {
			mul(parent, po, l00, l01, l02, l03, l10, l11, l12, l13, l20, l21, l22, l23, out, o);
		}
	}

	/** out[o..] = a[ao..] * b, both 3x4 with an implied (0, 0, 0, 1) last row. */
	private static void mul(float[] a, int ao, float b00, float b01, float b02, float b03, float b10, float b11, float b12, float b13,
		float b20, float b21, float b22, float b23, float[] out, int o) {
		float a00 = a[ao], a01 = a[ao + 1], a02 = a[ao + 2], a03 = a[ao + 3];
		float a10 = a[ao + 4], a11 = a[ao + 5], a12 = a[ao + 6], a13 = a[ao + 7];
		float a20 = a[ao + 8], a21 = a[ao + 9], a22 = a[ao + 10], a23 = a[ao + 11];
		out[o] = a00 * b00 + a01 * b10 + a02 * b20;
		out[o + 1] = a00 * b01 + a01 * b11 + a02 * b21;
		out[o + 2] = a00 * b02 + a01 * b12 + a02 * b22;
		out[o + 3] = a00 * b03 + a01 * b13 + a02 * b23 + a03;
		out[o + 4] = a10 * b00 + a11 * b10 + a12 * b20;
		out[o + 5] = a10 * b01 + a11 * b11 + a12 * b21;
		out[o + 6] = a10 * b02 + a11 * b12 + a12 * b22;
		out[o + 7] = a10 * b03 + a11 * b13 + a12 * b23 + a13;
		out[o + 8] = a20 * b00 + a21 * b10 + a22 * b20;
		out[o + 9] = a20 * b01 + a21 * b11 + a22 * b21;
		out[o + 10] = a20 * b02 + a21 * b12 + a22 * b22;
		out[o + 11] = a20 * b03 + a21 * b13 + a22 * b23 + a23;
	}

	/** Pre-multiplies the 3x4 at o by a turn of {@code angle} about +Y through the point (px, *, pz). */
	private static void turnAboutUp(float[] m, int o, float angle, float px, float pz) {
		float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
		for (int col = 0; col < 3; col++) {
			float x = m[o + col], z = m[o + 8 + col];
			m[o + col] = c * x + s * z;
			m[o + 8 + col] = -s * x + c * z;
		}
		float x = m[o + 3] - px, z = m[o + 11] - pz;
		m[o + 3] = px + c * x + s * z;
		m[o + 11] = pz - s * x + c * z;
	}

	/** Pre-multiplies the 3x4 at o by a turn of {@code angle} about +X through its own origin (+ swings -Y towards -Z). */
	private static void turnAboutSide(float[] m, int o, float angle) {
		float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
		for (int col = 0; col < 3; col++) {
			float y = m[o + 4 + col], z = m[o + 8 + col];
			m[o + 4 + col] = c * y - s * z;
			m[o + 8 + col] = s * y + c * z;
		}
	}
}
