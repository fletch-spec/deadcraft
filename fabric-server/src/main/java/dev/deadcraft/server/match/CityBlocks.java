package dev.deadcraft.server.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The blocks of the {@link City} while it's drawn, by Minecraft's own names for them, and the shapes everything is drawn with. X goes east, z
 * south, and y 0 is the first layer above most streets. Boxes hold both their corners.
 */
final class CityBlocks {
	static final int HALF = 168, BOTTOM = -20, TOP = 62, NORTH = -232;
	private static final int WIDE = HALF * 2, HIGH = TOP - BOTTOM, DEEP = HALF - NORTH;
	static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
	private static final String[] NAMES = {"north", "east", "south", "west"};
	/** What doesn't fill its block: nothing joins on to it, and nothing hides behind it. */
	private static final Pattern THIN = Pattern.compile("(.*_)?(slab|stairs|wall|fence|pane|bars|candle|chain|rail|carpet|button|trapdoor|skull|head|rod|torch|sign|banner|cluster|bud|leaves|roots|statue|grate)|air|(soul_|.*copper_)?lantern|light|barrier|glass|.*_glass|"
		+ "potted_.*|flower_pot|short_grass|fern|.*bush|.*shrub|.*eyeblossom|cobweb|lectern|enchanting_table|anvil|bell|chest|cauldron|end_portal_frame|leaf_litter|decorated_pot|conduit|stonecutter|grindstone|pale_hanging_moss|dragon_egg|heavy_core");

	/** Ways to pick a block by its place, so walls aren't all of one. */
	interface Paint {
		String at(int x, int y, int z);
	}

	/** A block and what's cut from it. */
	record Stuff(String full, String slab, String stairs, String wall) {
		/** {@code name}: as its slab has it ("stone_brick"); {@code full}: as the block has it ("stone_bricks"). */
		static Stuff of(String name, String full) {
			return new Stuff(full, name + "_slab", name + "_stairs", name + "_wall");
		}

		String low() {
			return slab + "[type=bottom]";
		}

		String high() {
			return slab + "[type=top]";
		}

		/** A stair whose high side is that way. */
		String up(int dx, int dz) {
			return stairs + "[facing=" + way(dx, dz) + ",half=bottom]";
		}

		/** The same upside down. */
		String under(int dx, int dz) {
			return stairs + "[facing=" + way(dx, dz) + ",half=top]";
		}
	}

	private final short[] cells = new short[WIDE * HIGH * DEEP];
	private final List<String> names = new ArrayList<>(List.of("air"));
	private final Map<String, Short> ids = new HashMap<>(Map.of("air", (short) 0));

	static String way(int dx, int dz) {
		return NAMES[dz < 0 ? 0 : dx > 0 ? 1 : dz > 0 ? 2 : 3];
	}

	/** 0 to 1, the same every time for the same place. */
	static double chance(int x, int y, int z) {
		int h = x * 374761393 + y * 668265263 + z * 1274126177;
		h = (h ^ h >>> 13) * 1103515245;
		return ((h ^ h >>> 16) & 0xFFFFFF) / (double) 0x1000000;
	}

	/** Mostly the first, now and then one of the others. */
	static Paint mix(double others, String first, String... more) {
		return (x, y, z) -> {
			double c = chance(x, y, z);
			return c >= others ? first : more[(int) (c / others * more.length)];
		};
	}

	static boolean inside(int x, int y, int z) {
		return x >= -HALF && x < HALF && y >= BOTTOM && y < TOP && z >= NORTH && z < HALF;
	}

	private static int index(int x, int y, int z) {
		return ((y - BOTTOM) * DEEP + z - NORTH) * WIDE + x + HALF;
	}

	/** Null takes away what's there. */
	void set(int x, int y, int z, String block) {
		if (!inside(x, y, z)) return;
		cells[index(x, y, z)] = block == null ? 0 : ids.computeIfAbsent(block, b -> {
			names.add(b);
			return (short) (names.size() - 1);
		});
	}

	/** Only where there's nothing yet. */
	void add(int x, int y, int z, String block) {
		if (air(x, y, z)) set(x, y, z, block);
	}

	/** Null for air. */
	String get(int x, int y, int z) {
		int id = inside(x, y, z) ? cells[index(x, y, z)] : 0;
		return id == 0 ? null : names.get(id);
	}

	boolean air(int x, int y, int z) {
		return !inside(x, y, z) || cells[index(x, y, z)] == 0;
	}

	/** Whether it fills its block. */
	boolean full(int x, int y, int z) {
		if (full.length < names.size()) know();
		return !air(x, y, z) && full[cells[index(x, y, z)]];
	}

	private boolean[] full = {false};

	private static boolean fills(String block) {
		return !THIN.matcher(block.replaceAll("\\[.*", "")).matches();
	}

	/** Works out {@link #full} for every kind of block so far. */
	void know() {
		full = new boolean[names.size()];
		for (int i = 0; i < full.length; i++) full[i] = fills(names.get(i));
	}

	void box(int x0, int y0, int z0, int x1, int y1, int z1, Paint paint) {
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) set(x, y, z, paint.at(x, y, z));
	}

	void box(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
		box(x0, y0, z0, x1, y1, z1, (x, y, z) -> block);
	}

	void clear(int x0, int y0, int z0, int x1, int y1, int z1) {
		box(x0, y0, z0, x1, y1, z1, (String) null);
	}

	/** The four sides of a box, {@code thick} blocks of them. */
	void walls(int x0, int y0, int z0, int x1, int y1, int z1, int thick, Paint paint) {
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++)
			if (x < x0 + thick || x > x1 - thick || z < z0 + thick || z > z1 - thick) set(x, y, z, paint.at(x, y, z));
	}

	/** Everything between {@code from} and {@code to} blocks from the middle of a block. */
	void ring(double cx, double cz, double from, double to, int y0, int y1, Paint paint) {
		int r = (int) Math.ceil(to);
		for (int x = (int) Math.floor(cx) - r; x <= cx + r; x++) for (int z = (int) Math.floor(cz) - r; z <= cz + r; z++) {
			double d = Math.hypot(x - cx, z - cz);
			if (d >= from && d <= to) for (int y = y0; y <= y1; y++) set(x, y, z, paint.at(x, y, z));
		}
	}

	void disc(double cx, double cz, double r, int y0, int y1, Paint paint) {
		ring(cx, cz, 0, r, y0, y1, paint);
	}

	/** On the floor there, changing what's solid already and nothing else. */
	void line(double x0, double z0, double x1, double z1, int y, double wide, Paint paint) {
		double far = Math.hypot(x1 - x0, z1 - z0);
		for (double t = 0; t <= far; t += 0.25) {
			double x = x0 + (x1 - x0) * t / far, z = z0 + (z1 - z0) * t / far;
			for (double a = -wide / 2; a <= wide / 2; a += 0.5) {
				int bx = (int) Math.round(x - (z1 - z0) / far * a), bz = (int) Math.round(z + (x1 - x0) / far * a);
				if (!air(bx, y, bz)) set(bx, y, bz, paint.at(bx, y, bz));
			}
		}
	}

	/** A pointed roof on a circle, {@code steep} blocks up for each one in; its first layer is at {@code y}. How high its tip is. */
	int cone(double cx, double cz, double r, int y, double steep, Paint paint) {
		int up = 0;
		for (; r - up / steep > 0.3; up++) disc(cx, cz, r - up / steep, y + up, y + up, paint);
		return y + up;
	}

	/** Half a ball over a circle. */
	void dome(double cx, double cz, double r, int y, double flat, Paint paint) {
		for (int up = 0; up * flat < r; up++) {
			double at = Math.sqrt(r * r - up * flat * up * flat), above = (up + 1) * flat < r ? Math.sqrt(r * r - (up + 1) * flat * (up + 1) * flat) : 0;
			ring(cx, cz, Math.max(0, Math.min(above, at) - 1.5), at, y + up, y + up, paint);
		}
	}

	/** Half blocks up round something round that stands at {@code y}, {@code rounds} times round it to {@code high}; {@code from} and {@code to} from its middle. */
	void winding(int cx, int cz, int y, double from, double to, int high, int rounds) {
		int r = (int) Math.ceil(to);
		for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
			double d = Math.hypot(x - cx, z - cz);
			if (d <= from || d > to) continue;
			double turn = (Math.toDegrees(Math.atan2(z - cz, x - cx)) + 360) % 360 / 360;
			for (int round = 0; round < rounds; round++) {
				int halves = (int) Math.floor((round + turn) / rounds * (high * 2 + 1)), at = y + halves / 2;
				if (halves == 0) continue;
				set(x, at - 1, z, "stone_bricks");
				for (int h = 0; h < 3; h++) set(x, at + h, z, null);
				if (halves % 2 != 0) set(x, at, z, "stone_brick_slab[type=bottom]");
			}
		}
	}

	/**
	 * One side of a building, seen from the street: {@code u} blocks along it from the left, {@code h} up, and {@code d} out of it. Its outermost
	 * layer is 0; less is inside.
	 */
	final class Face {
		final int x, y, z, dx, dz, ox, oz, wide;

		/** The side of that box facing (ox, oz). */
		Face(int x0, int y, int z0, int x1, int z1, int ox, int oz) {
			this.y = y;
			this.ox = ox;
			this.oz = oz;
			dx = oz;
			dz = -ox;
			x = ox > 0 ? x1 : ox < 0 ? x0 : dx > 0 ? x0 : x1;
			z = oz > 0 ? z1 : oz < 0 ? z0 : dz > 0 ? z0 : z1;
			wide = ox == 0 ? x1 - x0 + 1 : z1 - z0 + 1;
		}

		int x(int u, int d) {
			return x + dx * u + ox * d;
		}

		int z(int u, int d) {
			return z + dz * u + oz * d;
		}

		void set(int u, int h, int d, String block) {
			CityBlocks.this.set(x(u, d), y + h, z(u, d), block);
		}

		void add(int u, int h, int d, String block) {
			CityBlocks.this.add(x(u, d), y + h, z(u, d), block);
		}

		String get(int u, int h, int d) {
			return CityBlocks.this.get(x(u, d), y + h, z(u, d));
		}

		boolean air(int u, int h, int d) {
			return CityBlocks.this.air(x(u, d), y + h, z(u, d));
		}

		void box(int u0, int h0, int d0, int u1, int h1, int d1, String block) {
			for (int h = h0; h <= h1; h++) for (int d = d0; d <= d1; d++) for (int u = u0; u <= u1; u++) set(u, h, d, block);
		}

		/** Whether there's nothing in all of it. */
		boolean clear(int u0, int h0, int d0, int u1, int h1, int d1) {
			for (int h = h0; h <= h1; h++) for (int d = d0; d <= d1; d++) for (int u = u0; u <= u1; u++) if (!air(u, h, d)) return false;
			return true;
		}

		/** Stairs whose high side is to the wall, away from it, to the right or to the left. */
		String in(Stuff s) {
			return s.up(-ox, -oz);
		}

		String out(Stuff s) {
			return s.up(ox, oz);
		}

		String right(Stuff s) {
			return s.up(dx, dz);
		}

		String left(Stuff s) {
			return s.up(-dx, -dz);
		}

		/** Upside down, its high side to the wall. */
		String under(Stuff s) {
			return s.under(-ox, -oz);
		}

		String facing() {
			return way(ox, oz);
		}
	}

	// ---- what depends on the neighbours ------------------------------------------------------

	private static final class Stair {
		final int facing;
		final boolean top;

		Stair(String block) {
			int f = 0;
			for (int i = 0; i < 4; i++) if (block.contains("facing=" + NAMES[i])) f = i;
			facing = f;
			top = block.contains("half=top");
		}
	}

	/** Corners of stairs, and how panes, bars, fences and walls join: the game would only do that for blocks a player puts down. */
	void join() {
		know();
		int n = names.size();
		var stairs = new Stair[n];
		var joins = new boolean[n];
		for (int i = 0; i < n; i++) {
			String name = names.get(i);
			if (name.contains("_stairs[")) stairs[i] = new Stair(name);
			joins[i] = name.endsWith("_pane") || name.endsWith("_bars") || name.endsWith("_fence") || name.endsWith("_wall");
		}
		var before = cells.clone();
		for (int y = BOTTOM; y < TOP; y++) for (int z = NORTH; z < HALF; z++) for (int x = -HALF; x < HALF; x++) {
			int id = before[index(x, y, z)];
			if (stairs[id] != null) {
				String shape = shape(before, stairs, x, y, z, stairs[id]);
				if (shape != null) set(x, y, z, names.get(id).replace("]", ",shape=" + shape + "]"));
			} else if (joins[id]) {
				String name = names.get(id);
				boolean wall = name.endsWith("_wall");
				var to = new boolean[4];
				for (int i = 0; i < 4; i++) {
					int nx = x + SIDES[i][0], nz = z + SIDES[i][1], other = inside(nx, y, nz) ? before[index(nx, y, nz)] : 0;
					String o = names.get(other);
					to[i] = full[other] || joins[other] && (o.endsWith("_fence") == name.endsWith("_fence"));
				}
				var said = new StringBuilder(name).append('[');
				boolean above = inside(x, y + 1, z) && before[index(x, y + 1, z)] != 0;
				for (int i = 0; i < 4; i++) said.append(NAMES[i]).append('=').append(wall ? to[i] ? above ? "tall" : "low" : "none" : String.valueOf(to[i])).append(i < 3 || wall ? "," : "]");
				if (wall) said.append("up=").append(above || !(to[0] && to[2] && !to[1] && !to[3] || to[1] && to[3] && !to[0] && !to[2])).append(']');
				set(x, y, z, said.toString());
			}
		}
		know();
	}

	private static Stair at(short[] cells, Stair[] stairs, int x, int y, int z, int side) {
		int nx = x + SIDES[side & 3][0], nz = z + SIDES[side & 3][1];
		return inside(nx, y, nz) ? stairs[cells[index(nx, y, nz)]] : null;
	}

	private static boolean free(short[] cells, Stair[] stairs, int x, int y, int z, int side, Stair me) {
		var s = at(cells, stairs, x, y, z, side);
		return s == null || s.facing != me.facing || s.top != me.top;
	}

	/** As Minecraft works it out; null for straight. */
	private static String shape(short[] cells, Stair[] stairs, int x, int y, int z, Stair me) {
		var front = at(cells, stairs, x, y, z, me.facing);
		if (front != null && front.top == me.top && (front.facing - me.facing & 1) == 1 && free(cells, stairs, x, y, z, front.facing + 2, me)) return (front.facing - me.facing & 3) == 3 ? "outer_left" : "outer_right";
		var back = at(cells, stairs, x, y, z, me.facing + 2);
		if (back != null && back.top == me.top && (back.facing - me.facing & 1) == 1 && free(cells, stairs, x, y, z, back.facing, me)) return (back.facing - me.facing & 3) == 3 ? "inner_left" : "inner_right";
		return null;
	}

	/** How many kinds of block there are, and how many blocks: for tests. */
	int[] count() {
		int n = 0;
		var used = new boolean[names.size()];
		for (short c : cells) if (c != 0) {
			n++;
			used[c] = true;
		}
		int kinds = 0;
		for (boolean u : used) if (u) kinds++;
		return new int[] {kinds, n};
	}

	/** Every kind there is. */
	List<String> kinds() {
		return names.subList(1, names.size());
	}

	/** The highest block in a column at or under {@code y} that isn't a barrier or light, or less than {@link #BOTTOM}. */
	int top(int x, int y, int z) {
		for (; y >= BOTTOM; y--) {
			String b = get(x, y, z);
			if (b != null && !b.startsWith("barrier") && !b.startsWith("light[")) return y;
		}
		return y;
	}

	@Override
	public String toString() {
		return Arrays.toString(count());
	}
}
