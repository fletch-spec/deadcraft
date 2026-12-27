package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.HALF;
import static dev.deadcraft.server.match.CityBlocks.SIDES;
import static dev.deadcraft.server.match.CityBlocks.mix;

import dev.deadcraft.server.match.CityBlocks.Face;
import dev.deadcraft.server.match.CityBlocks.Paint;
import dev.deadcraft.server.match.CityBlocks.Stuff;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** The {@link City}'s ordinary houses: rows of them with fronts, roofs and a way up. First all are put down, then built, so each knows its neighbours. */
final class CityHouses {
	static final Stuff STONE = Stuff.of("stone_brick", "stone_bricks"), DARK = Stuff.of("deepslate_brick", "deepslate_bricks"), TILE = Stuff.of("deepslate_tile", "deepslate_tiles"),
		BLACK = Stuff.of("polished_blackstone_brick", "polished_blackstone_bricks"), SMOOTH = Stuff.of("polished_blackstone", "polished_blackstone"), TUFF = Stuff.of("tuff_brick", "tuff_bricks"),
		PALE = Stuff.of("polished_diorite", "polished_diorite"), SAND = Stuff.of("smooth_sandstone", "smooth_sandstone"), BRICK = Stuff.of("brick", "bricks"), MUD = Stuff.of("mud_brick", "mud_bricks"),
		NETHER = Stuff.of("nether_brick", "nether_bricks"), RED = Stuff.of("red_nether_brick", "red_nether_bricks"), GREEN = Stuff.of("waxed_oxidized_cut_copper", "waxed_oxidized_cut_copper"),
		COPPER = Stuff.of("waxed_cut_copper", "waxed_cut_copper"), WORN = Stuff.of("waxed_weathered_cut_copper", "waxed_weathered_cut_copper"), QUARTZ = Stuff.of("smooth_quartz", "smooth_quartz"),
		OAK = Stuff.of("dark_oak", "dark_oak_planks"), SPRUCE = Stuff.of("spruce", "spruce_planks"), SEA = Stuff.of("dark_prismarine", "dark_prismarine"), ANDESITE = Stuff.of("polished_andesite", "polished_andesite"),
		CINNABAR = Stuff.of("cinnabar_brick", "cinnabar_bricks");

	enum Roof { FLAT, GABLE, MANSARD, HIP }

	/**
	 * What a house is made of. {@code flat}: windows level with the wall, and nothing to stand on; otherwise they lie back between the piers.
	 * {@code bay}: blocks from pier to pier; {@code storey}: from floor to floor; {@code lit}: the share of windows with light; {@code awning}: null for none.
	 */
	record Look(Paint wall, String pier, Stuff trim, Paint base, Stuff roof, Paint top, boolean flat, int bay, int storey, double lit, String awning, Roof... roofs) {}

	private static final Paint GRAVELLED = mix(0.3, "smooth_basalt", "gray_concrete", "deepslate_tiles"), LEAD = mix(0.25, "gray_concrete", "cyan_terracotta", "smooth_basalt");

	static final Look TOWN = new Look(mix(0.12, "bricks", "mud_bricks", "granite"), "bricks", STONE, mix(0.2, "stone_bricks", "cracked_stone_bricks", "andesite"), TILE, GRAVELLED, false, 4, 4, 0.5, "red_wool", Roof.FLAT, Roof.MANSARD, Roof.GABLE),
		GRIM = new Look(mix(0.15, "deepslate_bricks", "cracked_deepslate_bricks", "deepslate_tiles"), "polished_deepslate", BLACK, mix(0.1, "polished_blackstone", "gilded_blackstone"), GREEN, LEAD, false, 4, 4, 0.42, "purple_wool", Roof.MANSARD, Roof.FLAT, Roof.HIP),
		FINE = new Look(mix(0.08, "smooth_sandstone", "cut_sandstone"), "smooth_sandstone", PALE, mix(0.2, "polished_andesite", "andesite"), GREEN, LEAD, true, 4, 5, 0.55, "green_wool", Roof.MANSARD, Roof.FLAT),
		MILL = new Look(mix(0.25, "mud_bricks", "packed_mud", "bricks"), "mud_bricks", BRICK, mix(0.2, "cobbled_deepslate", "deepslate"), NETHER, GRAVELLED, true, 5, 5, 0.35, null, Roof.FLAT, Roof.GABLE),
		CLAY = new Look(mix(0.2, "red_terracotta", "terracotta", "bricks"), "brown_terracotta", TUFF, mix(0.2, "tuff_bricks", "polished_tuff"), TILE, GRAVELLED, false, 5, 4, 0.5, "orange_wool", Roof.GABLE, Roof.HIP, Roof.FLAT),
		ASH = new Look(mix(0.2, "tuff_bricks", "polished_tuff", "tuff"), "polished_tuff", DARK, mix(0.2, "deepslate_bricks", "polished_deepslate"), COPPER, LEAD, false, 4, 4, 0.45, "blue_wool", Roof.FLAT, Roof.MANSARD),
		BLOOD = new Look(mix(0.1, "cinnabar_bricks", "red_nether_bricks"), "red_nether_bricks", BLACK, mix(0.2, "polished_blackstone_bricks", "gilded_blackstone"), TILE, LEAD, false, 4, 4, 0.5, "black_wool", Roof.MANSARD, Roof.FLAT, Roof.HIP),
		SHED = new Look(mix(0.2, "cyan_terracotta", "gray_concrete", "waxed_weathered_copper"), "waxed_weathered_copper", WORN, mix(0.2, "stone_bricks", "cobblestone"), WORN, GRAVELLED, true, 5, 6, 0.3, null, Roof.FLAT, Roof.GABLE);

	/** From x0, z0 to x1, z1, both in; its ground floor at {@code y}, its roof {@code high} above that. */
	static final class House {
		final int x0, z0, x1, z1, y;
		int high;
		final Look look;
		Roof roof;

		House(int x0, int z0, int x1, int z1, int y, int high, Look look, Roof roof) {
			this.x0 = x0;
			this.z0 = z0;
			this.x1 = x1;
			this.z1 = z1;
			this.y = y;
			this.high = high;
			this.look = look;
			this.roof = roof;
		}

		int top() {
			return y + high;
		}

		int narrow() {
			return Math.min(x1 - x0, z1 - z0) + 1;
		}

		boolean touches(House o) {
			return x0 <= o.x1 + 1 && o.x0 <= x1 + 1 && z0 <= o.z1 + 1 && o.z0 <= z1 + 1;
		}
	}

	private final CityBlocks b;
	private final Random random = new Random(1931);
	/** Of the roof over each place, or far below where there's no house. */
	private final int[][] tops = new int[HALF * 2][HALF * 2];
	final List<House> houses = new ArrayList<>();

	CityHouses(CityBlocks b) {
		this.b = b;
		for (var row : tops) Arrays.fill(row, -99);
	}

	int top(int x, int z) {
		return x < -HALF || z < -HALF || x >= HALF || z >= HALF ? 99 : tops[x + HALF][z + HALF];
	}

	/** Whatever else stands there up to that height, so houses leave out what nobody sees. */
	void taken(int x0, int z0, int x1, int z1, int top) {
		for (int x = Math.max(x0, -HALF); x <= Math.min(x1, HALF - 1); x++) for (int z = Math.max(z0, -HALF); z <= Math.min(z1, HALF - 1); z++) tops[x + HALF][z + HALF] = Math.max(tops[x + HALF][z + HALF], top);
	}

	House put(int x0, int z0, int x1, int z1, int y, int high, Look look, Roof roof) {
		var h = new House(x0, z0, x1, z1, y, high, look, roof);
		houses.add(h);
		return h;
	}

	/** Fills that ground with houses side by side, from {@code low} to {@code high} up, no two neighbours further apart than a climb. */
	List<House> row(int x0, int z0, int x1, int z1, int y, int low, int high, Look... looks) {
		var row = new ArrayList<House>();
		split(row, x0, z0, x1, z1, y, low, high, looks, 1);
		for (boolean again = true; again; ) {
			again = false;
			for (var one : row) for (var other : row) if (one.high > other.high + 3 && one.touches(other)) {
				one.high = other.high + 3;
				again = true;
			}
		}
		houses.addAll(row);
		return row;
	}

	private void split(List<House> row, int x0, int z0, int x1, int z1, int y, int low, int high, Look[] looks, int alleys) {
		int w = x1 - x0 + 1, d = z1 - z0 + 1, most = Math.max(w, d);
		if (most > 16 || most > 12 && w * d > 170 && random.nextInt(3) > 0) {
			boolean alley = alleys > 0 && most >= 34;
			int at = alley ? most / 2 - 2 + random.nextInt(4) : (int) (most * (0.38 + 0.24 * random.nextDouble())), gap = alley ? 4 : 0, left = alleys - (alley ? 1 : 0);
			if (w >= d) {
				split(row, x0, z0, x0 + at - 1, z1, y, low, high, looks, left);
				split(row, x0 + at + gap, z0, x1, z1, y, low, high, looks, left);
			} else {
				split(row, x0, z0, x1, z0 + at - 1, y, low, high, looks, left);
				split(row, x0, z0 + at + gap, x1, z1, y, low, high, looks, left);
			}
			return;
		}
		var look = looks[random.nextInt(looks.length)];
		int up = low + 3 * random.nextInt((high - low) / 3 + 1);
		row.add(new House(x0, z0, x1, z1, y, up, look, look.roofs[random.nextInt(look.roofs.length)]));
	}

	/** Builds every one, then a way up for each row that has none. */
	void build() {
		for (var h : houses) taken(h.x0, h.z0, h.x1, h.z1, h.top());
		for (var h : houses) {
			// Nobody wants to look at the side of a tent between two taller houses.
			if (h.narrow() > 13 && h.roof != Roof.FLAT) h.roof = Roof.MANSARD;
			if (h.narrow() < 7) h.roof = Roof.FLAT;
			body(h);
			for (int[] side : SIDES) front(h, b.new Face(h.x0, h.y, h.z0, h.x1, h.z1, side[0], side[1]));
			switch (h.roof) {
				case FLAT -> flat(h);
				case GABLE -> gable(h);
				case HIP -> hip(h);
				case MANSARD -> mansard(h);
			}
		}
		// Where a neighbour's roof comes up in front of a window there'd be a hole to fall into.
		for (var h : houses) for (int[] side : SIDES) {
			var f = b.new Face(h.x0, h.y, h.z0, h.x1, h.z1, side[0], side[1]);
			for (int u = 0; u < f.wide; u++) for (int up = 0; up < h.high; up++) if (!f.air(u, up, 1)) shut(h, f, u, up);
		}
		for (var h : houses) corner(h);
		ways();
	}

	/** Whether something as high covers that part of a side. */
	private boolean hidden(Face f, int u, int h) {
		return top(f.x(u, 1), f.z(u, 1)) > f.y + h;
	}

	private void body(House h) {
		b.box(h.x0, h.y - 1, h.z0, h.x1, h.top() - 1, h.z1, h.look.wall);
	}

	private void front(House house, Face f) {
		var k = house.look;
		int n = Math.max(1, Math.round((f.wide - 1) / (float) k.bay)), ground = k.storey + 1, high = house.high, seed = house.x0 * 31 + house.z0 * 17 + f.ox * 5 + f.oz * 3;
		int door = n / 2;
		for (int bay = 0; bay < n; bay++) {
			int from = Math.round(bay * (f.wide - 1) / (float) n), to = Math.round((bay + 1) * (f.wide - 1) / (float) n);
			for (int h = 0; h < high; h++) {
				boolean below = h < ground, top = h == high - 1;
				int in = below ? h : (h - ground) % k.storey, storey = below ? 0 : 1 + (h - ground) / k.storey, rows = below ? ground : k.storey;
				boolean course = top || below && h == ground - 1 || !k.flat && in == rows - 1;
				for (int u = from; u <= to; u++) {
					if (hidden(f, u, h) || u == from && bay > 0) continue;
					boolean pier = u == from || u == to;
					if (course) f.set(u, h, 0, k.trim.full());
					else if (h == 0) f.set(u, h, 0, k.base.at(f.x(u, 0), h, f.z(u, 0)));
					else if (pier) f.set(u, h, 0, k.pier);
				}
				if (course || h == 0 || hidden(f, (from + to) / 2, h)) continue;
				int wide = to - from - 1;
				if (wide < 1) continue;
				if (below) {
					if (bay == door) door(f, k, from + to, h, seed);
					else if (h <= 3) window(f, k, from + 1, to - 1, h, 0, seed + bay * 7, 0.7);
				} else if (!k.flat && in < rows - 1) {
					boolean room = f.y + ground + (storey - 1) * k.storey + rows - 1 <= f.y + high - 1;
					for (int u = from + 1; u < to; u++) f.set(u, h, 0, null);
					if (room && in >= 1 && in <= 2 || room && k.storey > 4 && in == 3) window(f, k, from + 1 + (wide > 3 ? 1 : 0), to - 1 - (wide > 3 ? 1 : 0), h, -1, seed + bay * 7 + storey * 13, k.lit);
				} else if (in >= 1 && in <= k.storey - 2 && h < high - 2) {
					int less = wide > 2 ? 1 : 0;
					window(f, k, from + 1 + less, to - 1 - less, h, 0, seed + bay * 7 + storey * 13, k.lit);
				}
			}
			// A shop's awning: low enough to jump on, and from there up.
			if (k.awning != null && bay != door && CityBlocks.chance(seed, bay, 5) < 0.6 && !hidden(f, from + 1, 3) && f.clear(from + 1, 3, 1, to - 1, 5, 2)) for (int u = from + 1; u < to; u++) f.set(u, 3, 1, (u - from) % 2 == 0 ? k.awning + "_slab[type=top]" : "white_wool_slab[type=top]");
		}
	}

	/** One row of a window, with a light or the dark behind it. */
	private void window(Face f, Look k, int from, int to, int h, int d, int seed, double lit) {
		double c = CityBlocks.chance(seed, 3, 7);
		String light = c >= lit ? "black_concrete" : c < lit * 0.06 ? "pearlescent_froglight" : c < lit * 0.3 ? "shroomlight" : "ochre_froglight", glass = c < lit * 0.06 ? "purple_stained_glass_pane" : "glass_pane";
		for (int u = from; u <= to; u++) {
			if (hidden(f, u, h)) continue;
			f.set(u, h, d, glass);
			f.set(u, h, d - 1, light);
		}
	}

	private void door(Face f, Look k, int twice, int h, int seed) {
		int u = twice / 2;
		if (h > 3 || hidden(f, u, h)) return;
		if (h <= 2) {
			f.set(u, h, 0, null);
			f.set(u, h, -1, h == 2 ? "ochre_froglight" : (seed & 1) == 0 ? "stripped_dark_oak_log[axis=y]" : "stripped_mangrove_log[axis=y]");
		} else f.set(u, h, 0, k.trim.full());
		if (h == 2 && f.air(u + 1, h, 1)) f.set(u + 1, h, 1, (seed & 4) == 0 ? "wall_torch[facing=" + f.facing() + "]" : "soul_wall_torch[facing=" + f.facing() + "]");
	}

	// ---- roofs -------------------------------------------------------------------------------

	private void flat(House h) {
		var k = h.look;
		int y = h.top();
		for (int x = h.x0; x <= h.x1; x++) for (int z = h.z0; z <= h.z1; z++) {
			boolean edge = false, over = false;
			for (int[] s : SIDES) {
				boolean out = x + s[0] < h.x0 || x + s[0] > h.x1 || z + s[1] < h.z0 || z + s[1] > h.z1;
				if (!out) continue;
				if (top(x + s[0], z + s[1]) < y) edge = true;
				else over = true;
			}
			if (!edge) b.set(x, y - 1, z, k.top.at(x, y, z));
			else if ((x == h.x0 || x == h.x1) && (z == h.z0 || z == h.z1) && !over) {
				b.set(x, y, z, k.trim.full());
				b.set(x, y + 1, z, CityBlocks.chance(x, y, z) < 0.3 ? "lantern" : k.trim.low());
			} else b.set(x, y, z, k.trim.low());
		}
		onRoof(h.x0 + 2, h.z0 + 2, h.x1 - 2, h.z1 - 2, y, k);
	}

	/** What stands about on a flat roof, leaving room to run past. */
	void onRoof(int x0, int z0, int x1, int z1, int y, Look k) {
		int w = x1 - x0 + 1, d = z1 - z0 + 1;
		if (w < 4 || d < 4) return;
		int what = random.nextInt(5), x = x0 + random.nextInt(Math.max(1, w - 4)), z = z0 + random.nextInt(Math.max(1, d - 4));
		switch (what) {
			case 0 -> {
				// A skylight, with the lamps on underneath.
				b.box(x, y, z, x + 3, y, z + 3, k.trim.full());
				b.box(x + 1, y - 1, z + 1, x + 2, y - 1, z + 2, "ochre_froglight");
				b.box(x + 1, y, z + 1, x + 2, y, z + 2, "yellow_stained_glass");
			}
			case 1 -> {
				// The head of the stairs.
				b.box(x, y, z, x + 3, y + 2, z + 3, k.wall);
				b.box(x, y + 3, z, x + 3, y + 3, z + 3, k.trim.low());
				var f = b.new Face(x, y, z, x + 3, z + 3, 0, 1);
				f.box(1, 0, 0, 1, 1, 0, "stripped_dark_oak_log[axis=y]");
				f.set(2, 1, 1, "wall_torch[facing=south]");
			}
			case 2 -> {
				// A water tank.
				for (int i = 0; i < 4; i++) b.box(x + i % 2 * 3, y, z + i / 2 * 3, x + i % 2 * 3, y + 1, z + i / 2 * 3, "stripped_dark_oak_log[axis=y]");
				b.box(x, y + 2, z, x + 3, y + 4, z + 3, (bx, by, bz) -> by == y + 3 ? "waxed_oxidized_copper" : "spruce_planks");
				b.disc(x + 1.5, z + 1.5, 2.2, y + 5, y + 5, (bx, by, bz) -> SPRUCE.low());
			}
			case 3 -> {
				b.box(x, y, z, x + 1, y + 1, z + 2, "waxed_weathered_copper");
				b.box(x, y + 2, z, x + 1, y + 2, z + 2, "waxed_weathered_copper_grate");
				b.box(x + 3, y, z + 1, x + 3, y, z + 2, "gray_concrete");
			}
			default -> {}
		}
		if (what != 2 && w > 6) chimney(x1, y, z1, 3 + random.nextInt(2), k);
	}

	void chimney(int x, int y, int z, int high, Look k) {
		b.box(x, y, z, x + 1, y + high - 1, z, (bx, by, bz) -> by == y + high - 1 ? k.trim.full() : "bricks");
		b.set(x, y + high, z, "flower_pot");
		b.set(x + 1, y + high, z, "flower_pot");
	}

	private void gable(House h) {
		var k = h.look;
		boolean alongX = h.x1 - h.x0 >= h.z1 - h.z0;
		int wide = h.narrow(), y = h.top();
		for (int i = 0; i < (wide + 1) / 2; i++) for (int side = 0; side < 2; side++) {
			int at = side == 0 ? i : wide - 1 - i, to = side == 0 ? 1 : -1;
			boolean ridge = i == wide - 1 - i;
			for (int a = alongX ? h.x0 : h.z0; a <= (alongX ? h.x1 : h.z1); a++) {
				int x = alongX ? a : h.x0 + at, z = alongX ? h.z0 + at : a;
				boolean end = a == (alongX ? h.x0 : h.z0) || a == (alongX ? h.x1 : h.z1);
				for (int up = 0; up < i; up++) b.set(x, y + up, z, end ? k.wall.at(x, y + up, z) : k.roof.full());
				b.set(x, y + i, z, ridge ? k.roof.low() : alongX ? k.roof.up(0, to) : k.roof.up(to, 0));
			}
		}
		// A round window in each end.
		for (int end = 0; end < 2; end++) {
			var f = alongX ? b.new Face(h.x0, y, h.z0, h.x1, h.z1, end == 0 ? -1 : 1, 0) : b.new Face(h.x0, y, h.z0, h.x1, h.z1, 0, end == 0 ? -1 : 1);
			int u = wide / 2;
			if (wide < 7 || hidden(f, u, 1)) continue;
			for (int side = wide % 2 == 0 ? -1 : 0; side <= 0; side++) {
				f.set(u + side, 1, 0, "glass_pane");
				f.set(u + side, 1, -1, "ochre_froglight");
			}
		}
		if (wide > 6) {
			int x = alongX ? h.x0 + 3 : h.x0 + 2, z = alongX ? h.z0 + 2 : h.z0 + 3;
			chimney(x, y + 1, z, wide / 2 + 1, k);
		}
	}

	private void hip(House h) {
		var k = h.look;
		int y = h.top();
		for (int i = 0; i < (h.narrow() + 1) / 2; i++) hoop(h.x0 + i, h.z0 + i, h.x1 - i, h.z1 - i, y + i, k.roof, i);
		int x = (h.x0 + h.x1) / 2, z = (h.z0 + h.z1) / 2;
		b.add(x, b.top(x, y + 12, z) + 1, z, "waxed_lightning_rod[facing=up]");
	}

	/** One round of stairs up to a roof, with that many solid blocks under it. */
	private void hoop(int x0, int z0, int x1, int z1, int y, Stuff s, int under) {
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			if (x > x0 && x < x1 && z > z0 && z < z1) {
				b.set(x, y, z, s.full());
				continue;
			}
			int dx = x == x0 ? 1 : x == x1 ? -1 : 0, dz = z == z0 ? 1 : z == z1 ? -1 : 0;
			b.set(x, y, z, x0 == x1 || z0 == z1 ? s.low() : dx != 0 && dz == 0 ? s.up(dx, 0) : s.up(0, dz));
		}
	}

	/** Steep for four blocks, with windows in it, then flat. */
	private void mansard(House h) {
		var k = h.look;
		int y = h.top();
		for (int i = 0; i < 2; i++) {
			b.box(h.x0 + i, y + 2 * i, h.z0 + i, h.x1 - i, y + 2 * i, h.z1 - i, k.roof.full());
			hoop(h.x0 + i, h.z0 + i, h.x1 - i, h.z1 - i, y + 2 * i + 1, k.roof, 0);
		}
		int top = y + 4;
		b.box(h.x0 + 2, top - 1, h.z0 + 2, h.x1 - 2, top - 1, h.z1 - 2, k.top);
		for (int[] side : SIDES) {
			var f = b.new Face(h.x0, y, h.z0, h.x1, h.z1, side[0], side[1]);
			int n = Math.max(1, (f.wide - 3) / 5);
			for (int i = 0; i < n; i++) {
				int u = 2 + (int) ((i + 0.5) * (f.wide - 4) / n);
				if (hidden(f, u, 3)) continue;
				f.box(u - 1, 0, -2, u + 1, 2, 0, k.trim.full());
				boolean lit = CityBlocks.chance(f.x(u, 0), y, f.z(u, 0)) < k.lit;
				for (int up = 0; up < 2; up++) {
					f.set(u, up, 0, "glass_pane");
					f.set(u, up, -1, lit ? "ochre_froglight" : "black_concrete");
				}
				for (int a = -1; a <= 1; a++) for (int d = -1; d <= 0; d++) f.set(u + a, 3, d, k.roof.low());
			}
		}
		if (h.narrow() > 8) onRoof(h.x0 + 3, h.z0 + 3, h.x1 - 3, h.z1 - 3, top, k);
	}

	/** Some corners on a street have a round tower with a pointed roof. */
	private void corner(House h) {
		if (h.high < 9 || CityBlocks.chance(h.x0, h.high, h.z0) > 0.45) return;
		for (int i = 0; i < 4; i++) {
			int x = i % 2 == 0 ? h.x0 : h.x1, z = i / 2 == 0 ? h.z0 : h.z1, ox = i % 2 == 0 ? -1 : 1, oz = i / 2 == 0 ? -1 : 1;
			boolean open = true;
			for (int a = -2; a <= 4; a++) open &= top(x + ox * a, z + oz) < h.y && top(x + ox, z + oz * a) < h.y;
			if (!open) continue;
			turret(x, z, h.y + h.look.storey, h.top() + 3, h.look);
			return;
		}
	}

	private void turret(int x, int z, int from, int to, Look k) {
		b.disc(x, z, 1.5, from - 1, from - 1, (bx, by, bz) -> k.trim.full());
		b.disc(x, z, 2.3, from, to - 1, (bx, by, bz) -> {
			int in = Math.floorMod(by - from, k.storey);
			boolean middle = bx == x || bz == z;
			return by == from || by == to - 1 || in == k.storey - 1 ? k.trim.full() : middle && Math.hypot(bx - x, bz - z) > 1.5 && in > 0 ? "glass_pane" : Math.hypot(bx - x, bz - z) <= 1.5 ? "ochre_froglight" : k.pier;
		});
		int tip = b.cone(x, z, 2.8, to, 1.6, (bx, by, bz) -> k.roof.full());
		b.set(x, tip, z, "waxed_lightning_rod[facing=up]");
	}

	// ---- ways up -----------------------------------------------------------------------------

	/** Of each group of houses that touch, two get stairs outside: the lowest that has room for them, and one on another side. */
	private void ways() {
		var left = new ArrayList<>(houses);
		while (!left.isEmpty()) {
			var group = new ArrayList<House>(List.of(left.removeFirst()));
			for (int i = 0; i < group.size(); i++) {
				var one = group.get(i);
				left.removeIf(o -> o.touches(one) && Math.abs(o.top() - one.top()) <= 4 && group.add(o));
			}
			group.sort(java.util.Comparator.comparingInt(h -> h.high));
			int made = 0, last = -1;
			for (int pass = 0; pass < 2; pass++) for (var h : group) for (int side = 0; side < 4 && made < 2; side++) {
				if (side == last && pass == 0) continue;
				if (!climb(h, side)) continue;
				last = side;
				made++;
				break;
			}
			if (made == 0) throw new IllegalStateException("no way up at " + group.getFirst().x0 + " " + group.getFirst().z0);
		}
	}

	private boolean climb(House h, int side) {
		var f = b.new Face(h.x0, h.y, h.z0, h.x1, h.z1, SIDES[side][0], SIDES[side][1]);
		for (int u = 1; u + 7 < f.wide; u++) {
			// Room for it, and to walk past.
			if (!f.clear(u - 1, 0, 1, u + 7, h.high + 2, 4)) {
				boolean awnings = true;
				for (int a = u - 1; a <= u + 7; a++) for (int d = 1; d <= 4; d++) for (int up = 0; up <= h.high + 2; up++) awnings &= f.air(a, up, d) || up <= 3 && d <= 2;
				if (!awnings) continue;
			}
			boolean floor = true;
			for (int a = u; a <= u + 6; a++) floor &= !hidden(f, a, 0) && !f.air(a, -1, 1) && !f.air(a, -1, 2);
			if (!floor) continue;
			f.box(u - 1, 0, 1, u + 7, h.high + 2, 2, null);
			// Nobody gets out of a window or a door behind them.
			for (int a = u - 1; a <= u + 7; a++) for (int up = 0; up < h.high; up++) shut(h, f, a, up);
			escape(f, u, h.high, h.look.flat ? WORN : SMOOTH, h.look.flat ? "waxed_weathered_copper_grate" : "waxed_oxidized_copper_grate");
			return true;
		}
		return false;
	}

	/** Fills the hollow of a window or a door, if there's one. */
	private static void shut(House h, Face f, int u, int up) {
		if (!f.air(u, up, 0)) return;
		String in = f.get(u, up, -1);
		boolean window = in != null && in.endsWith("_pane");
		f.set(u, up, 0, window ? in : h.look.wall.at(u, up, 0));
		if (window) f.set(u, up, -1, f.get(u, up, -2));
	}

	/** Stairs to and fro up a wall, 7 blocks along it and 2 deep, a landing every 3 blocks up. */
	void escape(Face f, int u0, int high, Stuff s, String deck) {
		int flights = (high + 2) / 3;
		for (int k = 0; k < flights; k++) {
			boolean right = k % 2 == 0;
			int d = 1 + k % 2, from = Math.min(3 * k, high - 3);
			for (int i = 0; i < 3; i++) f.set(right ? u0 + 2 + i : u0 + 4 - i, from + i, d, right ? f.right(s) : f.left(s));
			f.box(right ? u0 + 5 : u0, from + 2, 1, right ? u0 + 6 : u0 + 1, from + 2, 2, deck);
		}
	}
}
