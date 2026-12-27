package dev.deadcraft.client.hero;

/**
 * Keeps a posed hero out of the ground. Deadlock does it while the game runs: it plants the feet, and moves coats, chains and
 * sleeves with physics. The clips alone put Abrams's coat tails 0.9 m under the floor in a slide, and his feet 0.1 m.
 *
 * <p>First the whole body goes up until the legs are out, then every other joint that still pokes through goes up by itself, so
 * cloth lies on the ground. A joint's lowest point is that of a few points around what it moves, which costs next to nothing.
 */
final class Floor {
	/** Vertices a joint moves less than this don't count as its own. */
	private static final float SHARE = 0.1f;
	/** The body goes up by at most this, metres: more is a pose that isn't meant to stand on the ground. */
	private static final float MOST = 0.35f;
	/** Cloth lies this far above the ground, or the two flicker. */
	private static final float ABOVE = 0.01f;

	private final HeroModel model;
	/** Per skinned joint: the outermost points of what it moves (x, y, z each, in the model's bind pose). */
	private final float[][] points;
	private final boolean[] legs;

	Floor(HeroModel model) {
		this.model = model;
		int joints = model.skinnedJointCount();
		points = new float[joints][];
		legs = new boolean[joints];
		boolean[] below = new boolean[model.nodeCount()];
		for (String leg : new String[] {"leg_upper_L", "leg_upper_R", "leg_lower_L", "leg_lower_R", "ankle_L", "ankle_R", "ball_L", "ball_R"}) {
			int n = model.node(leg);
			if (n >= 0) below[n] = true;
		}
		for (int j = 0; j < joints; j++) legs[j] = below[model.skinNodes[j]];

		// The furthest vertex in each of 26 directions.
		int[][] best = new int[joints][];
		float[][] far = new float[joints][];
		int d = 0;
		for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
			if (dx == 0 && dy == 0 && dz == 0) continue;
			for (int v = 0, n = model.vertexCount(); v < n; v++) {
				float at = model.positions[v * 3] * dx + model.positions[v * 3 + 1] * dy + model.positions[v * 3 + 2] * dz;
				for (int k = 0; k < HeroModel.INFLUENCES; k++) {
					if (model.weights[v * HeroModel.INFLUENCES + k] < SHARE) continue;
					int j = model.joints[v * HeroModel.INFLUENCES + k];
					if (best[j] == null) {
						best[j] = new int[26];
						far[j] = new float[26];
						java.util.Arrays.fill(far[j], Float.NEGATIVE_INFINITY);
					}
					if (at > far[j][d]) {
						far[j][d] = at;
						best[j][d] = v;
					}
				}
			}
			d++;
		}
		for (int j = 0; j < joints; j++) {
			int[] all = best[j] == null ? new int[0] : java.util.Arrays.stream(best[j]).distinct().toArray();
			points[j] = new float[all.length * 3];
			for (int i = 0; i < all.length; i++) System.arraycopy(model.positions, all[i] * 3, points[j], i * 3, 3);
		}
	}

	/** {@code share}: 1 on the ground, 0 in the air. Changes the skeleton ({@code world}) and the skinning matrices alike. */
	void apply(float share, float[] world, float[] skin) {
		if (share <= 0) return;
		float legsLow = 0;
		for (int j = 0; j < legs.length; j++) if (legs[j]) legsLow = Math.min(legsLow, lowest(j, skin));
		float up = Math.min(MOST, -legsLow) * share;
		if (up > 0) {
			for (int n = 7; n < world.length; n += 12) world[n] += up;
			for (int n = 7; n < skin.length; n += 12) skin[n] += up;
		}
		for (int j = 0; j < legs.length; j++) {
			if (legs[j]) continue;
			float low = lowest(j, skin);
			if (low >= ABOVE) continue;
			float by = (ABOVE - low) * share;
			skin[j * 12 + 7] += by;
			world[model.skinNodes[j] * 12 + 7] += by;
		}
	}

	private float lowest(int joint, float[] skin) {
		float[] p = points[joint];
		int o = joint * 12;
		float a = skin[o + 4], b = skin[o + 5], c = skin[o + 6], d = skin[o + 7], low = Float.POSITIVE_INFINITY;
		for (int i = 0; i < p.length; i += 3) low = Math.min(low, a * p[i] + b * p[i + 1] + c * p[i + 2] + d);
		return low;
	}
}
