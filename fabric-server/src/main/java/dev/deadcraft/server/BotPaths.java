package dev.deadcraft.server;

import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.Solids;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Where a hero can stand in a map, how to get from one place to another, and whether a jump will make it. Bots share one of these; the
 * map's blocks are looked at once. No Minecraft in here.
 */
final class BotPaths implements Solids {
	private static final double B = 64;
	/** Blocks up a hero walks, climbs from a jump, and climbs from a jump in the air. */
	private static final double STEP = 0.56, CLIMB = 2.05, HIGH = 4.2;
	static final int DROP = 14;
	private static final int FAR = 10;
	/** Places one search looks at before it takes the nearest it found. */
	private static final int MOST = 60_000;
	/** How much further away a place counts than it is: the way found is a little longer, and found much sooner. */
	private static final double WEIGHT = 1.7;
	/** Ways a jump may go on: how many steps from now to jump again, and to dash; -1 for not. */
	private static final int[][] TRICKS = {{-1, -1}, {0, -1}, {12, -1}, {24, -1}, {-1, 0}, {-1, 16}, {0, 24}, {12, 40}, {0, 48}, {24, 56}};
	/** Every place within a jump's reach, as {across x, across z}. */
	private static final List<int[]> AROUND = new ArrayList<>();

	static {
		for (int x = -FAR; x <= FAR; x++) for (int z = -FAR; z <= FAR; z++) {
			double d = Math.hypot(x, z);
			if (d >= 1.9 && d <= FAR) AROUND.add(new int[] {x, z});
		}
	}

	/** The solid boxes of one block, six numbers each, 0 to 1 (a fence reaches higher); null for what nobody should stand in. */
	interface Blocks {
		double[] at(int x, int y, int z);
	}

	private static long pack(int x, int y, int z) {
		return (x & 0x3FFFFFFL) << 38 | (z & 0x3FFFFFFL) << 12 | y & 0xFFFL;
	}

	/** A place to stand: the block the feet are in, and how high the floor is there. */
	record Spot(int x, int y, int z, double floor) {
		double far(Spot o) {
			return Math.sqrt((x - o.x) * (double) (x - o.x) + (z - o.z) * (double) (z - o.z) + (floor - o.floor) * (floor - o.floor));
		}

		long key() {
			return pack(x, y, z);
		}

		/** The middle of it, Deadlock's units. */
		double ux() {
			return (x + 0.5) * B;
		}

		double uy() {
			return floor * B;
		}

		double uz() {
			return (z + 0.5) * B;
		}
	}

	/** On to there; {@code jump}: not by walking alone. */
	record Leg(Spot to, boolean jump) {}

	private static final double[] BAD = new double[0], NONE = new double[0];
	private final Blocks blocks;
	private final int low, high;
	private final Map<Long, List<Spot>> columns = new HashMap<>();
	private final Map<Long, List<Way>> ways = new HashMap<>();
	/** Places somebody couldn't be got to, and how often, up to so many: each time a longer way round is worth it, for everyone. */
	final Map<Long, Integer> barred = new HashMap<>();
	static final int MOST_BARRED = 3;
	/** Of 16 blocks each way: a map has millions of blocks, nearly all of them air. */
	private final Map<Long, double[][]> cubes = new HashMap<>();

	BotPaths(Blocks blocks, int low, int high) {
		this.blocks = blocks;
		this.low = low;
		this.high = high;
	}

	/** Those blocks aren't what they were: machines and statues come and go. */
	void changed(java.util.Collection<int[]> blocks) {
		var near = new HashSet<Long>();
		for (int[] b : blocks) {
			var cube = cubes.get(pack(b[0] >> 4, b[1] >> 4, b[2] >> 4));
			if (cube != null) cube[(b[1] & 15) << 8 | (b[2] & 15) << 4 | b[0] & 15] = null;
			var had = columns.remove((long) b[0] << 32 | b[2] & 0xFFFFFFFFL);
			if (had != null) for (var s : had) ways.remove(s.key());
			for (int x = -FAR - 1; x <= FAR + 1; x++) for (int z = -FAR - 1; z <= FAR + 1; z++) near.add((long) (b[0] + x) << 32 | (b[2] + z) & 0xFFFFFFFFL);
		}
		// By column: to look through all the ways there are would take milliseconds.
		for (long k : near) {
			var there = columns.get(k);
			if (there != null) for (var s : there) ways.remove(s.key());
		}
	}

	private final java.util.ArrayDeque<Spot> toLearn = new java.util.ArrayDeque<>();
	private final Set<Long> learnt = new HashSet<>();

	/** Looks at the map from there on, a little at a time: a way over ground that's known is found many times faster. */
	void learn(Spot from) {
		if (from != null && learnt.add(from.key())) toLearn.add(from);
	}

	/** Whether there's more to learn. */
	boolean learn(long nanoseconds) {
		for (long until = System.nanoTime() + nanoseconds; !toLearn.isEmpty() && System.nanoTime() < until;) for (var way : ways(toLearn.poll())) learn(way.to);
		return !toLearn.isEmpty();
	}

	// ---- blocks ------------------------------------------------------------------------------

	private double[] known(int x, int y, int z) {
		var cube = cubes.computeIfAbsent(pack(x >> 4, y >> 4, z >> 4), k -> new double[4096][]);
		int i = (y & 15) << 8 | (z & 15) << 4 | x & 15;
		if (cube[i] == null) {
			var found = blocks.at(x, y, z);
			cube[i] = found == null ? BAD : found.length == 0 ? NONE : found;
		}
		return cube[i];
	}

	private double[] box(int x, int y, int z) {
		var b = known(x, y, z);
		return b == BAD ? NONE : b;
	}

	@Override
	public void near(double x0, double y0, double z0, double x1, double y1, double z1, Each each) {
		int ax = (int) Math.floor(x0 / B), az = (int) Math.floor(z0 / B), bx = (int) Math.floor(x1 / B), by = (int) Math.floor(y1 / B), bz = (int) Math.floor(z1 / B);
		for (int y = (int) Math.floor(y0 / B) - 1; y <= by; y++) for (int x = ax; x <= bx; x++) for (int z = az; z <= bz; z++) {
			double[] b = box(x, y, z);
			for (int i = 0; i < b.length; i += 6) each.box((x + b[i]) * B, (y + b[i + 1]) * B, (z + b[i + 2]) * B, (x + b[i + 3]) * B, (y + b[i + 4]) * B, (z + b[i + 5]) * B);
		}
	}

	private double top(int x, int y, int z) {
		double top = 0;
		double[] b = box(x, y, z);
		for (int i = 0; i < b.length; i += 6) top = Math.max(top, b[i + 4]);
		return top;
	}

	private boolean free(int x, int y, int z) {
		return box(x, y, z).length == 0;
	}

	/** Every place to stand in that column, lowest first. */
	private List<Spot> column(int x, int z) {
		return columns.computeIfAbsent((long) x << 32 | z & 0xFFFFFFFFL, k -> {
			var spots = new ArrayList<Spot>();
			for (int y = low; y <= high; y++) {
				double here = top(x, y, z);
				if (here > STEP || !free(x, y + 1, z) || here > 0 && !free(x, y + 2, z)) continue;
				double under = here > 0 ? 1 : top(x, y - 1, z);
				if (under < 0.8 || under > 1.01 || known(x, y, z) == BAD) continue;
				spots.add(new Spot(x, y, z, here > 0 ? y + here : y - 1 + under));
			}
			return List.copyOf(spots);
		});
	}

	/** The place to stand at or under that point, looked for a little way round it too, rather that high than right there: they may stand on an edge. Null if there's none. */
	Spot spot(double x, double y, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		Spot best = null;
		double least = 1e9;
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (var s : column(bx + dx, bz + dz)) {
			double up = s.floor - y;
			if (up > 1.2) continue;
			double far = Math.hypot(s.x + 0.5 - x, s.z + 0.5 - z) * 2 + 3 * Math.abs(up);
			if (far < least) {
				least = far;
				best = s;
			}
		}
		return best;
	}

	/** Whether there's floor there, no more than that far under the feet, blocks. */
	boolean floor(double x, double y, double z, double down) {
		for (var s : column((int) Math.floor(x), (int) Math.floor(z))) if (s.floor <= y + STEP && s.floor >= y - down) return true;
		return false;
	}

	// ---- ways --------------------------------------------------------------------------------

	private boolean clear(int x, int z, double from, double to) {
		for (int y = (int) Math.floor(from + 0.01); y < Math.ceil(to - 0.01); y++) if (!free(x, y, z)) return false;
		return true;
	}

	private record Way(Spot to, boolean jump, double cost) {}

	/** From one place straight on to others, worked out once. */
	private List<Way> ways(Spot s) {
		var known = ways.get(s.key());
		if (known == null) ways.put(s.key(), known = List.copyOf(waysFrom(s)));
		return known;
	}

	/** Every place someone gets to straight from that one: to check a map with. */
	List<Spot> next(Spot s) {
		return ways(s).stream().map(Way::to).toList();
	}

	private List<Way> waysFrom(Spot s) {
		var ways = new ArrayList<Way>();
		boolean edge = false;
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			if (dx == 0 && dz == 0) continue;
			boolean across = dx != 0 && dz != 0, any = false;
			if (across && !(clear(s.x + dx, s.z, s.floor + STEP, s.floor + 1.7) && clear(s.x, s.z + dz, s.floor + STEP, s.floor + 1.7))) continue;
			for (var to : column(s.x + dx, s.z + dz)) {
				double up = to.floor - s.floor;
				if (up < -DROP || up > HIGH) continue;
				if (up <= STEP) {
					any = true;
					if (!clear(to.x, to.z, up < -STEP ? Math.ceil(to.floor - 0.01) : to.floor + STEP, Math.max(s.floor, to.floor) + 1.7)) continue;
					ways.add(new Way(to, false, (across ? 1.41 : 1) + Math.max(0, -up - 1) * 0.3));
				} else if (!across && clear(s.x, s.z, s.floor + STEP, to.floor + 1.7)) ways.add(new Way(to, true, up <= CLIMB ? 5 : 14));
			}
			edge |= !any;
		}
		if (!edge) return ways;
		for (int[] a : AROUND) {
			double far = Math.hypot(a[0], a[1]);
			for (var to : column(s.x + a[0], s.z + a[1])) {
				double up = to.floor - s.floor;
				if (up > 3.2 || up < -DROP || !over(s, to, far)) continue;
				ways.add(new Way(to, true, far * 1.5 + 8 + Math.max(0, up) * 2 + (far > 6 ? 12 : 0)));
			}
		}
		return ways;
	}

	/** Whether there's nothing but air between, and nothing to stand on: that would be walked. */
	private boolean over(Spot s, Spot to, double far) {
		double most = Math.max(s.floor, to.floor);
		// Not through a roof over it.
		if (!clear(to.x, to.z, Math.ceil(to.floor - 0.01), most + 1.7)) return false;
		int gap = 0;
		for (double d = 0.5; d < far; d += 0.5) {
			int x = (int) Math.floor(s.x + 0.5 + (to.x - s.x) * d / far), z = (int) Math.floor(s.z + 0.5 + (to.z - s.z) * d / far);
			if (x == s.x && z == s.z || x == to.x && z == to.z) continue;
			if (!clear(x, z, most + 0.01, most + 2.7)) return false;
			if (!floor(x, s.floor, z, 2)) gap++;
		}
		return gap > 0;
	}

	/** A search that goes on a little at a time. */
	final class Search {
		private record Open(Spot at, double cost, double total) {}

		private final Spot goal;
		private final Map<Long, Integer> barred;
		private final PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.total, b.total));
		private final Map<Long, Double> costs = new HashMap<>();
		private final Map<Long, Spot> before = new HashMap<>();
		private final Set<Long> jumps = new HashSet<>(), done = new HashSet<>();
		private Spot nearest;
		private int looked;
		/** Null until it's over; then the way there, or as near as there is one. */
		List<Leg> path;

		/** {@code barred}: places that couldn't be reached before, and how often. */
		Search(Spot from, Spot goal, Map<Long, Integer> barred) {
			this.goal = goal;
			this.barred = barred;
			nearest = from;
			costs.put(from.key(), 0.0);
			open.add(new Open(from, 0, WEIGHT * from.far(goal)));
		}

		int looked() {
			return looked;
		}

		void go(int most) {
			go(most, Long.MAX_VALUE);
		}

		/** {@code until}: as {@link System#nanoTime} has it. */
		void go(int most, long until) {
			for (int i = 0; path == null && i < most && System.nanoTime() < until; i++) {
				var next = open.poll();
				if (next == null || ++looked > MOST || next.at.key() == goal.key()) {
					finish(next == null || looked > MOST ? nearest : next.at);
					return;
				}
				if (!done.add(next.at.key())) continue;
				if (next.at.far(goal) < nearest.far(goal)) nearest = next.at;
				for (var way : ways(next.at)) {
					long key = way.to.key();
					double cost = next.cost + way.cost + 60 * barred.getOrDefault(key, 0);
					if (cost >= costs.getOrDefault(key, 1e18)) continue;
					costs.put(key, cost);
					before.put(key, next.at);
					if (way.jump) jumps.add(key);
					else jumps.remove(key);
					open.add(new Open(way.to, cost, cost + WEIGHT * way.to.far(goal)));
				}
			}
		}

		private void finish(Spot end) {
			var way = new ArrayList<Leg>();
			for (Spot at = end; before.containsKey(at.key()); at = before.get(at.key())) way.add(new Leg(at, jumps.contains(at.key())));
			Collections.reverse(way);
			path = way;
		}
	}

	// ---- jumps -------------------------------------------------------------------------------

	/** The keys towards a place: straight at it, and nothing once over it. */
	static int towards(HeroMove h, Spot to) {
		return Math.hypot(to.ux() - h.x, to.uz() - h.z) < 10 ? 0 : HeroMove.AHEAD;
	}

	static float yaw(HeroMove h, double x, double z) {
		return (float) Math.toDegrees(Math.atan2(-(x - h.x), z - h.z));
	}

	/** In the air, on the way there: how to go on so as to arrive, as in {@link #TRICKS}. Null if nothing will do. */
	int[] trick(HeroMove hero, Spot to) {
		for (int[] trick : TRICKS) {
			if (trick[0] >= 0 && (hero.airJumps() > 0 || hero.stamina < 1) || trick[1] >= 0 && (hero.airDashes() > 0 || hero.stamina < (trick[0] >= 0 ? 2 : 1))) continue;
			if (arrives(hero, to, trick)) return trick;
		}
		return null;
	}

	private boolean takeoff(HeroMove h, Spot to) {
		double far = Math.max(1, Math.hypot(to.ux() - h.x, to.uz() - h.z)), x = (to.ux() - h.x) / far, z = (to.uz() - h.z) / far;
		return to.uy() - h.y > 36 && far < 1.35 * B || !floor((h.x + x * 12) / B, h.y / B, (h.z + z * 12) / B, 1.2);
	}

	/** How many steps from now, running on, the edge is reached and it's time to jump; -1 if that's a while yet. */
	int run(HeroMove hero, Spot to) {
		if (takeoff(hero, to)) return 0;
		double far = Math.max(1, Math.hypot(to.ux() - hero.x, to.uz() - hero.z)), x = (to.ux() - hero.x) / far, z = (to.uz() - hero.z) / far;
		double ahead = 24 + Math.hypot(hero.vx, hero.vz) * 0.25;
		if (floor((hero.x + x * ahead) / B, hero.y / B, (hero.z + z * ahead) / B, 1.2) && !(to.uy() - hero.y > 36 && far < 1.35 * B + ahead)) return -1;
		var h = hero.ahead(0, HeroMove.Keys.NONE, this);
		for (int n = 1; n <= 40; n++) {
			h.step(HeroMove.STEP, HeroMove.keys(yaw(h, to.ux(), to.uz()), towards(h, to)), this);
			if (!h.grounded) return Math.max(0, n - 1);
			if (takeoff(h, to)) return n;
		}
		return -1;
	}

	/** Whether running on for that many steps and then jumping gets there, one way or another. */
	boolean leap(HeroMove hero, Spot to, int run) {
		var h = hero.ahead(0, HeroMove.Keys.NONE, this);
		for (int n = 0; n <= run; n++) h.step(HeroMove.STEP, HeroMove.keys(yaw(h, to.ux(), to.uz()), towards(h, to) | (n == run ? HeroMove.JUMP | HeroMove.JUMP_PRESSED : 0)), this);
		return !h.grounded && trick(h, to) != null;
	}

	private boolean arrives(HeroMove hero, Spot to, int[] trick) {
		var h = hero.ahead(0, HeroMove.Keys.NONE, this);
		h.pace = h.fall = 1;
		h.airSlow = 0;
		for (int n = 0; n < 200; n++) {
			int keys = towards(h, to) | HeroMove.JUMP | (n == trick[0] ? HeroMove.JUMP_PRESSED : 0) | (n == trick[1] ? HeroMove.DASH_PRESSED : 0);
			h.step(HeroMove.STEP, HeroMove.keys(yaw(h, to.ux(), to.uz()), keys), this);
			if (h.grounded && n > 1) return Math.abs(h.y - to.uy()) < 40 && Math.hypot(h.x - to.ux(), h.z - to.uz()) < 1.6 * B;
			if (h.y < to.uy() - 6 * B && h.y < hero.y - 3 * B) return false;
		}
		return false;
	}
}
