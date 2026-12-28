package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.HALF;
import static dev.deadcraft.server.match.CityBlocks.mix;

import dev.deadcraft.server.match.CityBlocks.Paint;

/** The east: Blackwater Harbour north of the canal's mouth, Ashline Yard south of it. */
final class CityEast {
	private static final int SHORE = 112;
	/** The turntable's middle. */
	private static final int TX = 126, TZ = 118;
	private static final Paint PLANKS = mix(0.3, "spruce_planks", "stripped_spruce_wood", "dark_oak_planks"), QUAY = mix(0.35, "stone_bricks", "polished_andesite", "cobbled_deepslate", "andesite"),
		BED = mix(0.45, "tuff", "andesite", "cobbled_deepslate", "smooth_basalt"), HULL = mix(0.18, "black_concrete", "gray_concrete", "polished_blackstone"), ROCK = mix(0.4, "deepslate", "cobbled_deepslate", "mossy_cobblestone");
	private static final String[] CARGO = {"red_terracotta", "cyan_terracotta", "orange_terracotta", "green_terracotta", "waxed_oxidized_copper", "waxed_weathered_copper"};

	private CityEast() {}

	static void plan(City c) {
		c.level(SHORE, -HALF, HALF - 1, 11, -8, City.WATERS);
		c.level(85, -HALF, SHORE - 1, -24, 0, QUAY);
		c.level(62, 52, HALF - 1, HALF - 1, 0, BED);
		c.level(62, 51, 116, 64, 0, QUAY);
		c.level(62, 91, 90, HALF - 1, 0, QUAY);
		var h = c.houses;
		h.taken(88, -166, 109, -150, 12);
		h.taken(66, 24, 111, 50, 8);
		h.row(62, -166, 83, -102, 0, 12, 15, City.WORK);
		h.row(62, -95, 83, -24, 0, 12, 15, City.WORK);
		h.row(120, 24, 167, 46, 0, 9, 15, City.WORK);
		h.row(96, 159, 167, 167, 0, 9, 9, City.WORK);
	}

	static void build(City c) {
		quay(c);
		piers(c);
		ship(c);
		customs(c);
		lighthouse(c);
		station(c);
		tracks(c);
		roundhouse(c);
		freight(c);
		c.start(97, 0, -56);
		c.start(97, 0, 56);
		c.place("district", 100, 0, -84, "name", "Blackwater Harbour", "radius", 60);
		c.place("district", 112, 0, 90, "name", "Ashline Yard", "radius", 60);
		c.place("boss", TX, 0, TZ, "name", "captain", "half", 13, "high", 12);
		c.place("camp", 97, 0, -90, "strength", 2, "radius", 9, "piece", "The Harbourmaster's Toothpick");
		c.place("camp", 99, 0, -138, "strength", 1, "radius", 9, "piece", "Undeclared Goods");
		c.place("camp", 142, -4, -40, "strength", 2, "radius", 10, "piece", "Gull Repellent");
		c.place("camp", 90, -7, 51, "strength", 3, "radius", 7, "piece", "Mind the Gap");
		c.place("camp", 78, 0, 37, "strength", 2, "radius", 9, "piece", "Delayed Until Further Notice");
		c.place("camp", 148, 0, 60, "strength", 1, "radius", 8, "piece", "The Points Lever");
		c.place("camp", 76, 0, 128, "strength", 1, "radius", 8, "piece", "Left Luggage");
		c.place("camp", 106, -4, 0, "strength", 2, "radius", 7, "piece", "Low Tide");
		c.place("urn", 140, 0, -57);
		c.place("urn", 92, 0, 152);
		c.place("dropoff", 98, 0, -112, "name", "Crane Quay");
		c.machine(126, 3, -108);
		c.machine(164, 1, -60);
		c.machine(76, 0, 112);
	}

	// ---- harbour -----------------------------------------------------------------------------

	private static void quay(City c) {
		var b = c.b;
		for (int z = -HALF; z < -12; z++) {
			for (int y = -6; y < 0; y++) b.set(SHORE - 1, y, z, Math.floorMod(z, 8) == 0 ? "polished_deepslate" : y == -1 ? "smooth_stone" : "stone_bricks");
			if (Math.floorMod(z, 8) == 4) b.set(SHORE - 1, -2, z, City.LAMP);
			if (Math.floorMod(z, 12) == 5) b.set(SHORE - 1, 0, z, "polished_blackstone_wall");
		}
		// Stairs down along the wall.
		for (int z : new int[] {-28, -80, -118, -146}) {
			b.box(SHORE, -6, z, SHORE + 2, -5, z + 5, "stone_bricks");
			for (int i = 0; i < 4; i++) for (int w = 0; w < 3; w++) {
				b.set(SHORE + w, -4 + i, z + i, CityHouses.STONE.up(0, 1));
				for (int y = -4; y < -4 + i; y++) b.set(SHORE + w, y, z + i, "stone_bricks");
			}
			b.box(SHORE, -4, z + 4, SHORE + 2, -1, z + 6, "stone_bricks");
		}
		for (int z : new int[] {-42, -100, -130}) crane(b, z);
		// What was unloaded and never fetched.
		int[][] piles = {{87, -30, 5, 4}, {105, -34, 4, 5}, {88, -74, 4, 6}, {104, -72, 4, 4}, {87, -104, 5, 4}, {106, -110, 3, 4}, {88, -124, 4, 4}, {105, -142, 4, 5}};
		for (int[] p : piles) c.goods(p[0], 0, p[1], p[2], p[3], 3);
		for (int i = 0; i < 4; i++) container(b, 87 + i % 2 * 13, 0, -92 - i / 2 * 24, true, CARGO[i]);
		c.seal(97, -56, -1, 7, 6, 2, "polished_blackstone", "sea_lantern");
	}

	/** On four legs across the quay, its arm out over the water. */
	private static void crane(CityBlocks b, int z) {
		String steel = "waxed_weathered_cut_copper";
		for (int x : new int[] {96, 108}) for (int dz : new int[] {-3, 3}) b.box(x, 0, z + dz, x, 11, z + dz, steel);
		for (int x : new int[] {96, 108}) b.box(x, 10, z - 3, x, 11, z + 3, steel);
		for (int dz : new int[] {-3, 3}) b.box(96, 11, z + dz, 108, 11, z + dz, steel);
		b.box(97, 11, z - 2, 107, 11, z + 2, "waxed_weathered_copper_grate");
		b.box(99, 12, z - 2, 103, 14, z + 1, "waxed_oxidized_copper");
		b.box(103, 13, z - 1, 103, 13, z, City.LAMP);
		b.box(99, 15, z - 2, 103, 15, z + 1, "waxed_oxidized_cut_copper_slab[type=bottom]");
		// The arm, wide enough to run out on.
		b.box(104, 14, z - 1, 128, 14, z, steel);
		for (int x = 106; x < 128; x += 4) b.set(x, 13, z, "sea_lantern");
		b.box(126, 5, z, 126, 13, z, "iron_chain[axis=y]");
		b.box(125, 3, z - 1, 127, 4, z + 1, PLANKS);
		// A stair up its back, and on over the cabin's side.
		for (int i = 0; i < 12; i++) {
			b.set(95 - 11 + i, i, z + 1, CityHouses.WORN.up(1, 0));
			b.set(95 - 11 + i, i, z + 2, CityHouses.WORN.up(1, 0));
			if (i % 4 == 3) b.box(84 + i, 0, z + 1, 84 + i, i - 1, z + 1, "waxed_weathered_copper_grate");
		}
		b.set(98, 12, z + 1, steel);
		b.set(98, 13, z, steel);
		b.set(98, 12, z, steel);
		b.set(98, 14, z - 1, steel);
		b.set(98, 13, z - 1, steel);
		b.set(98, 12, z - 1, steel);
	}

	/** Steel boxes, 6 long: along z or x. */
	private static void container(CityBlocks b, int x, int y, int z, boolean alongZ, String colour) {
		int w = alongZ ? 3 : 7, d = alongZ ? 7 : 3;
		for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) for (int h = 0; h < 3; h++) {
			int along = alongZ ? dz : dx, across = alongZ ? dx : dz;
			boolean frame = along == 0 || along == 6;
			b.set(x + dx, y + h, z + dz, frame && across != 1 ? "polished_deepslate" : frame ? "gray_concrete" : along % 2 == 0 ? colour : colour.replace("terracotta", "concrete").replace("orange_concrete", "orange_terracotta").replace("waxed_oxidized_copper", "waxed_oxidized_cut_copper").replace("waxed_weathered_copper", "waxed_weathered_cut_copper"));
		}
	}

	private static void piers(City c) {
		var b = c.b;
		int[][] piers = {{SHORE, -60, 150, -54}, {SHORE, -128, 143, -124}, {SHORE, -160, 156, -157}};
		for (int[] p : piers) {
			b.box(p[0], -1, p[1], p[2], -1, p[3], PLANKS);
			for (int x = p[0] + 4; x <= p[2]; x += 7) for (int z : new int[] {p[1], p[3]}) {
				b.box(x, -5, z, x, -2, z, "stripped_dark_oak_log[axis=y]");
				b.set(x, 0, z, "stripped_dark_oak_log[axis=y]");
				if ((x - p[0]) % 14 == 4) b.set(x, 1, z, "lantern");
			}
			// Down to the water at its end and halfway.
			for (int i = 0; i < 4; i++) for (int w = 0; w < 3; w++) {
				b.set(p[2] + 1 + i, -1 - i, p[1] + w, CityHouses.SPRUCE.up(-1, 0));
				b.set(p[0] + 18 + w, -1 - i, p[3] + 1 + i, CityHouses.SPRUCE.up(0, -1));
			}
		}
		// Boats lying about.
		int[][] boats = {{118, -46, 0}, {130, -50, 1}, {122, -140, 1}, {134, -146, 0}, {146, -72, 0}, {158, -50, 0}, {121, -20, 1}, {150, -16, 1}, {136, 4, 1}, {158, -88, 0}};
		for (int[] boat : boats) for (int i = 0; i < 7; i++) for (int w = 0; w < 3; w++) {
			if ((i == 0 || i == 6) && w != 1) continue;
			int x = boat[0] + (boat[2] == 0 ? w : i), z = boat[1] + (boat[2] == 0 ? i : w);
			boolean rim = i == 0 || i == 6 || w != 1;
			b.set(x, -4, z, rim ? "dark_oak_planks" : "spruce_slab[type=bottom]");
			if (i == 6 && w == 1) b.set(x, -3, z, "lantern");
		}
		// The mole that keeps the sea out, with a walk on it.
		b.box(HALF - 5, -6, -HALF, HALF - 2, -1, 11, ROCK);
		b.box(HALF - 5, 0, -HALF, HALF - 2, 0, 11, "stone_bricks");
		for (int z = -HALF; z <= 11; z++) {
			b.set(HALF - 2, 1, z, "stone_bricks");
			b.set(HALF - 2, 2, z, "stone_bricks");
			b.set(HALF - 2, 3, z, Math.floorMod(z, 4) < 2 ? "stone_bricks" : "stone_brick_slab[type=bottom]");
			if (Math.floorMod(z, 18) == 4) b.set(HALF - 3, 1, z, "sea_lantern");
		}
		for (int z : new int[] {-150, -96, -30, 2}) for (int i = 0; i < 5; i++) for (int w = 0; w < 4; w++) {
			b.set(HALF - 10 + i, -4 + i, z + w, CityHouses.STONE.up(1, 0));
			for (int y = -4; y < -4 + i; y++) b.set(HALF - 10 + i, y, z + w, ROCK.at(HALF - 10 + i, y, z + w));
		}
	}

	/** A steamer that hasn't left for a long time. */
	private static void ship(City c) {
		var b = c.b;
		int cx = 126, stern = -66, bow = -116, deck = 3;
		for (int z = bow; z <= stern; z++) {
			double t = (z - bow) / 14.0, half = 6.4 * Math.min(1, Math.sqrt(Math.max(0.02, t))) * (z > stern - 3 ? 1 - (z - stern + 3) * 0.12 : 1);
			for (int x = cx - 7; x <= cx + 7; x++) {
				double d = Math.abs(x - cx);
				if (d > half) continue;
				for (int y = -5; y < deck; y++) if (d <= half - (y < -2 ? 0.6 : 0)) b.set(x, y, z, y == deck - 1 ? PLANKS.at(x, y, z) : y <= -3 ? "red_terracotta" : y == 1 ? "white_concrete" : HULL.at(x, y, z));
				boolean rim = d > half - 1;
				boolean gate = z >= -90 && z <= -87;
				if (rim && !gate) b.set(x, deck, z, z % 5 == 0 ? "polished_blackstone" : "polished_blackstone_slab[type=bottom]");
			}
			if (Math.floorMod(z, 6) == 0 && z > bow + 10) for (int side = -1; side <= 1; side += 2) b.set(cx + side * 6, -1, z, City.LAMP);
		}
		// Up from the quay, and from the water on the other side.
		for (int i = 0; i < 8; i++) for (int w = 0; w < 4; w++) {
			int halves = Math.min(6, i + 1), y = halves / 2;
			b.set(SHORE + i, y - (halves % 2 == 0 ? 1 : 0), -90 + w, halves % 2 == 0 ? "spruce_planks" : "spruce_slab[type=bottom]");
			if (halves % 2 != 0 && y > 0) b.set(SHORE + i, y - 1, -90 + w, "spruce_slab[type=top]");
		}
		for (int i = 0; i < 7; i++) for (int w = 0; w < 2; w++) {
			b.set(cx + 7 + w, -4 + i, -80 - i, CityHouses.SPRUCE.up(0, -1));
			if (i > 0) b.set(cx + 7 + w, -5 + i, -80 - i, "spruce_planks");
		}
		b.box(cx + 7, 2, -89, cx + 8, 2, -87, "spruce_planks");
		// The house at the stern, its bridge on top, and the funnel.
		b.box(cx - 4, deck, -80, cx + 4, deck + 1, -70, "white_concrete");
		b.box(cx - 4, deck + 2, -81, cx + 4, deck + 2, -69, "spruce_planks");
		b.box(cx - 3, deck + 3, -79, cx + 3, deck + 5, -74, "white_concrete");
		b.box(cx - 4, deck + 6, -80, cx + 4, deck + 6, -73, "smooth_quartz_slab[type=bottom]");
		for (int x = cx - 3; x <= cx + 3; x++) for (int z = -79; z <= -74; z++) if (x == cx - 3 || x == cx + 3 || z == -79) b.set(x, deck + 4, z, Math.floorMod(x + z, 3) == 0 ? "white_concrete" : "ochre_froglight");
		for (int x = cx - 4; x <= cx + 4; x += 8) for (int z = -78; z <= -72; z += 3) b.set(x, deck + 1, z, City.LAMP);
		b.disc(cx, -71, 1.8, deck + 3, deck + 11, (x, y, z) -> y == deck + 9 ? "red_concrete" : y == deck + 11 ? "black_concrete" : HULL.at(x, y, z));
		for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 3; i++) {
			b.set(cx + side * 5, deck + i, -84 + i, CityHouses.SPRUCE.up(0, 1));
			b.set(cx + side * 4, deck + i, -84 + i, CityHouses.SPRUCE.up(0, 1));
		}
		b.box(cx - 5, deck + 3, -76, cx - 4, deck + 4, -75, "waxed_weathered_copper");
		b.set(cx - 5, deck + 3, -77, "waxed_weathered_copper");
		b.set(cx - 4, deck + 3, -77, "waxed_weathered_copper");
		// Holds and masts.
		for (int z : new int[] {-104, -96}) {
			b.box(cx - 2, deck, z, cx + 2, deck, z + 4, "polished_deepslate");
			b.box(cx - 1, deck, z + 1, cx + 1, deck, z + 3, "waxed_oxidized_copper_grate");
		}
		b.box(cx, deck, -98 - 1, cx, deck + 14, -99, "stripped_dark_oak_log[axis=y]");
		b.box(cx - 4, deck + 10, -99, cx + 4, deck + 10, -99, "stripped_dark_oak_log[axis=x]");
		for (int side = -1; side <= 1; side += 2) b.set(cx + side * 4, deck + 9, -99, "soul_lantern[hanging=true]");
		b.set(cx, deck + 15, -99, "soul_lantern");
		c.roof("The Marrowmere", cx, deck + 3, -81, 9);
	}

	/** At the north end of the quay, with a clock. */
	private static void customs(City c) {
		var b = c.b;
		int x0 = 88, x1 = 109, z0 = -166, z1 = -150, high = 12;
		Paint wall = mix(0.1, "smooth_sandstone", "cut_sandstone");
		b.box(x0, -1, z0, x1, high - 1, z1, wall);
		for (int[] s : CityBlocks.SIDES) {
			var f = b.new Face(x0, 0, z0, x1, z1, s[0], s[1]);
			for (int u = 0; u < f.wide; u++) {
				int in = u % 4;
				f.set(u, 0, 0, "polished_andesite");
				f.set(u, high - 1, 0, "polished_diorite");
				f.set(u, 5, 0, "polished_diorite");
				if (in == 0) for (int h = 1; h < high - 1; h++) if (h != 5) f.set(u, h, 0, "quartz_pillar[axis=y]");
				if (in == 2) for (int h : new int[] {2, 3, 7, 8, 9}) {
					f.set(u, h, 0, "glass_pane");
					f.set(u, h, -1, CityBlocks.chance(u, h / 6, s[0] * 3 + s[1]) < 0.5 ? City.LAMP : "black_concrete");
				}
			}
		}
		// A hall right through it.
		b.clear(x0 + 8, 0, z0 + 2, x1 - 8, 4, z1);
		b.clear(x0, 0, -160, x1, 3, -157);
		b.box(x0 + 8, 4, -156, x0 + 8, 4, -156, City.LAMP);
		b.box(x1 - 8, 4, -162, x1 - 8, 4, -162, City.LAMP);
		b.box(x0, high - 1, z0, x1, high - 1, z1, "polished_andesite");
		b.walls(x0, high, z0, x1, high, z1, 1, (x, y, z) -> CityHouses.PALE.low());
		// The tower.
		int tx = 98, tz = -160, top = 24;
		b.box(tx - 3, high, tz - 3, tx + 3, top - 1, tz + 3, wall);
		b.walls(tx - 3, top - 1, tz - 3, tx + 3, top - 1, tz + 3, 1, (x, y, z) -> "polished_diorite");
		for (int[] s : CityBlocks.SIDES) {
			var f = b.new Face(tx - 3, high, tz - 3, tx + 3, tz + 3, s[0], s[1]);
			for (int a = -2; a <= 2; a++) for (int h = -2; h <= 2; h++) {
				double d = Math.hypot(a, h);
				if (d < 2.6) f.set(3 + a, 8 + h, 0, a == 0 && h >= 0 || h == 0 && a > 0 ? "black_concrete" : "pearlescent_froglight");
			}
		}
		b.box(tx - 1, top, tz - 1, tx + 1, top + 2, tz + 1, wall);
		b.cone(tx, tz, 2.4, top + 3, 2, (x, y, z) -> "waxed_oxidized_cut_copper");
		c.houses.escape(b.new Face(tx - 3, high, tz - 3, tx + 3, tz + 3, 1, 0), 0, top - high, CityHouses.PALE, "waxed_oxidized_copper_grate");
		c.houses.escape(b.new Face(x0, 0, z0, x1, z1, 1, 0), 0, high, CityHouses.PALE, "waxed_oxidized_copper_grate");
		c.roof("Customs House", 91, high, -155, 9);
		c.roof("Customs clock", tx - 2, top, tz + 2, 4);
	}

	private static void lighthouse(City c) {
		var b = c.b;
		int cx = 151, cz = -126, high = 24;
		for (int y = -6; y < 0; y++) b.disc(cx, cz, 10.5 - Math.max(0, y + 5) * 0.5, y, y, ROCK);
		b.disc(cx, cz, 7.4, -1, -1, (x, y, z) -> "stone_bricks");
		for (int y = 0; y < high; y++) {
			int band = y / 5;
			b.disc(cx, cz, 3.7, y, y, (x, h, z) -> band % 2 == 0 ? "white_concrete" : "red_concrete");
		}
		b.disc(cx, cz, 6.4, high - 1, high - 1, (x, y, z) -> "polished_deepslate");
		b.winding(cx, cz, 0, 3.7, 6.3, high, 2);
		b.disc(cx, cz, 2.3, high, high + 3, (x, y, z) -> Math.hypot(x - cx, z - cz) < 1.5 ? "sea_lantern" : "glass");
		b.cone(cx, cz, 3.3, high + 4, 1.2, (x, y, z) -> "red_nether_bricks");
		c.roof("Blackwater Light", cx, high, cz + 4, 6);
		c.b.set(cx - 5, 0, cz - 4, "lantern");
	}

	// ---- yard --------------------------------------------------------------------------------

	private static void station(City c) {
		var b = c.b;
		int x0 = 66, x1 = 111, z0 = 24, z1 = 50, high = 8;
		Paint wall = mix(0.12, "bricks", "mud_bricks", "granite");
		b.clear(x0, 0, z0, x1, 24, z1);
		b.walls(x0, 0, z0, x1, high - 1, z1, 1, wall);
		b.box(x0, -1, z0, x1, -1, z1, (x, y, z) -> (x / 2 + z / 2) % 2 == 0 ? "polished_andesite" : "polished_deepslate");
		// Its roof: a half barrel on ribs of copper, glass along the top.
		double r = 13;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			double a = Math.abs(z - 37) / (r + 0.2);
			int y = high + (int) Math.round(9 * Math.sqrt(1 - a * a)) - 1;
			int next = Math.abs(z - 37) >= 13 ? high - 1 : high + (int) Math.round(9 * Math.sqrt(1 - Math.pow((Math.abs(z - 37) + 1) / (r + 0.2), 2))) - 1;
			boolean rib = (x - x0) % 5 == 0, end = x == x0 || x == x1;
			for (int h = Math.min(y, next + 1); h <= y; h++) b.set(x, h, z, rib || end ? "waxed_weathered_copper" : Math.abs(z - 37) < 6 ? "yellow_stained_glass" : "waxed_oxidized_cut_copper");
			if (end) for (int h = high; h < y; h++) b.set(x, h, z, Math.abs(z - 37) % 4 == 0 || h == high ? "waxed_weathered_copper" : "orange_stained_glass");
			if (rib && !end && Math.abs(z - 37) == 6) {
				b.set(x, y - 1, z, "iron_chain[axis=y]");
				b.set(x, y - 2, z, "iron_chain[axis=y]");
				b.set(x, y - 3, z, City.LAMP);
			}
		}
		for (int side = 0; side < 4; side++) {
			var f = b.new Face(x0, 0, z0, x1, z1, CityBlocks.SIDES[side][0], CityBlocks.SIDES[side][1]);
			for (int u = 0; u < f.wide; u++) {
				int in = u % 5;
				f.set(u, high - 1, 0, "stone_bricks");
				if (in == 0) f.box(u, 0, 0, u, high - 2, 0, "stone_bricks");
				else if (in == 2 || in == 3) for (int h = 2; h < 6; h++) f.set(u, h, 0, "orange_stained_glass");
			}
			// Three wide doors to the front and to the platforms, one at each end.
			for (int door = 0; door < (side % 2 == 0 ? 3 : 1); door++) {
				int u = side % 2 == 0 ? 7 + door * 14 : f.wide / 2 - 1;
				f.box(u - 1, 0, 0, u + 4, 4, 0, null);
				f.box(u, 5, 0, u + 3, 5, 0, null);
				f.set(u - 2, 3, 1, "wall_torch[facing=" + f.facing() + "]");
				f.set(u + 5, 3, 1, "wall_torch[facing=" + f.facing() + "]");
			}
		}
		// Over the street door a clock and a gable.
		var front = b.new Face(x0, 0, z0, x1, z1, 0, -1);
		for (int i = 0; i < 6; i++) front.box(15 + i, high + i, 0, 30 - i, high + i, 0, "bricks");
		for (int i = 0; i < 6; i++) for (int u : new int[] {15 + i, 30 - i}) front.set(u, high + i, 0, "stone_bricks");
		for (int a = 0; a < 4; a++) for (int h = 0; h < 4; h++) if ((a % 3 != 0 || h % 3 != 0)) front.set(21 + a, high + h, 0, a == 1 && h > 0 ? "black_concrete" : "pearlescent_froglight");
		// Benches and a kiosk.
		for (int x = x0 + 8; x < x1 - 6; x += 8) for (int z : new int[] {31, 43}) b.box(x, 0, z, x + 2, 0, z, CityHouses.OAK.up(0, z < 37 ? -1 : 1));
		b.box(87, 0, 36, 90, 2, 38, "dark_oak_planks");
		b.box(86, 3, 35, 91, 3, 39, "dark_oak_slab[type=bottom]");
		b.box(88, 1, 36, 89, 1, 36, City.LAMP);
		// Over the platform a roof of its own; from the crates there onto it, and up the barrel.
		b.box(64, 5, 51, 113, 5, 54, (x, y, z) -> z == 54 ? "waxed_weathered_cut_copper" : "waxed_oxidized_cut_copper");
		for (int x = 65; x <= 113; x += 8) b.box(x, 0, 54, x, 4, 54, "waxed_weathered_copper");
		for (int x = 69; x <= 113; x += 8) b.set(x, 4, 53, "lantern[hanging=true]");
		b.box(114, 0, 51, 116, 1, 53, PLANKS);
		b.box(114, 2, 51, 115, 3, 52, PLANKS);
		b.box(64, 0, 47, 65, 1, 50, PLANKS);
		b.box(64, 2, 49, 65, 3, 50, PLANKS);
		b.set(96, high - 1, 51, "stone_bricks");
		b.set(95, high - 1, 51, "stone_bricks");
		b.set(95, high - 2, 51, "stone_bricks");
		b.set(96, high - 2, 51, "stone_bricks");
		c.roof("Ashline Station", 88, 17, 37, 14);
	}

	private static void tracks(City c) {
		var b = c.b;
		// Rails level with the ground: nobody trips over them.
		for (int z : new int[] {68, 74, 80, 86}) for (int x = 62; x < HALF - 1; x++) for (int a = -1; a <= 1; a++)
			b.set(x, -1, z + a, a != 0 ? x % 2 == 0 ? "polished_andesite" : "iron_block" : x % 2 == 0 ? "dark_oak_planks" : "smooth_basalt");
		carriage(b, 66, 68, 3, "waxed_weathered_copper");
		carriage(b, 120, 74, 2, "red_terracotta");
		carriage(b, 142, 86, 2, "waxed_oxidized_copper");
		wagons(c, 68, 86, 3);
		wagons(c, 98, 80, 2);
		// A bridge over them for signals.
		String steel = "waxed_weathered_cut_copper";
		for (int x : new int[] {108, 111}) for (int z : new int[] {65, 77, 89}) b.box(x, 0, z, x, 7, z, steel);
		b.box(108, 7, 63, 111, 7, 91, "waxed_weathered_copper_grate");
		for (int x : new int[] {108, 111}) b.box(x, 7, 63, x, 7, 91, steel);
		for (int z : new int[] {68, 74, 80, 86}) b.set(108, 6, z, z % 3 == 0 ? "shroomlight" : "verdant_froglight");
		for (int i = 0; i < 8; i++) for (int x = 109; x <= 110; x++) {
			b.set(x, i, 55 + i, CityHouses.WORN.up(0, 1));
			b.set(x, i, 99 - i, CityHouses.WORN.up(0, -1));
			if (i > 0) {
				b.set(x, i - 1, 55 + i, "waxed_weathered_copper_grate");
				b.set(x, i - 1, 99 - i, "waxed_weathered_copper_grate");
			}
		}
		c.roof("Signal bridge", 109, 8, 77, 10);
		// Round the hole of the underpass.
		for (int z = 57; z <= 63; z++) for (int x : new int[] {79, 85}) b.set(x, 0, z, z % 6 == 3 ? "stone_bricks" : "stone_brick_slab[type=bottom]");
		for (int x = 79; x <= 85; x++) b.set(x, 0, 56, "stone_bricks");
	}

	/** Coaches in a row, light in some of their windows. */
	private static void carriage(CityBlocks b, int x0, int z, int n, String colour) {
		for (int i = 0; i < n; i++) for (int x = 0; x < 13; x++) for (int a = -1; a <= 1; a++) {
			int bx = x0 + i * 14 + x;
			b.set(bx, 0, z + a, x % 11 < 2 && a != 0 ? "black_concrete" : "polished_blackstone");
			for (int h = 1; h <= 3; h++) b.set(bx, h, z + a, h == 2 && x > 0 && x < 12 && x % 3 != 0 && a != 0 ? "glass" : h == 2 && a == 0 && x > 0 && x < 12 ? CityBlocks.chance(bx / 4, i, z) < 0.6 ? "ochre_froglight" : "black_concrete" : h == 2 ? colour.replace("copper", "cut_copper") : colour);
			b.set(bx, 4, z + a, "polished_blackstone_slab[type=bottom]");
		}
	}

	private static void wagons(City c, int x0, int z, int n) {
		for (int i = 0; i < n; i++) {
			int x = x0 + i * 9;
			c.b.box(x, 0, z - 1, x + 7, 0, z + 1, "polished_blackstone");
			c.b.walls(x, 1, z - 1, x + 7, 1, z + 1, 1, (bx, y, bz) -> "waxed_weathered_cut_copper");
			c.b.box(x + 1, 1, z, x + 6, 1, z, i % 2 == 0 ? "coal_block" : "raw_iron_block");
		}
	}

	/** The turntable, and round half of it the engines' stalls. */
	private static void roundhouse(City c) {
		var b = c.b;
		c.keep(TX - 14, TZ - 14, TX + 14, TZ + 14);
		b.disc(TX, TZ, 20.4, -1, -1, mix(0.3, "polished_deepslate", "deepslate_tiles", "smooth_basalt"));
		b.ring(TX, TZ, 18.6, 20.4, -1, -1, (x, y, z) -> "polished_andesite");
		b.ring(TX, TZ, 19.4, 20.4, -1, -1, (x, y, z) -> Math.floorMod(x * 3 + z, 9) == 0 ? City.LAMP : "polished_blackstone");
		for (int x = TX - 18; x <= TX + 18; x++) for (int a = -2; a <= 2; a++) if (!b.air(x, -1, TZ + a)) b.set(x, -1, TZ + a, Math.abs(a) == 2 ? "waxed_weathered_cut_copper" : Math.abs(a) == 1 ? "iron_block" : "dark_oak_planks");
		c.seal(TX, TZ, -1, 11, 8, 3, "red_nether_bricks", "crying_obsidian");
		Paint wall = mix(0.15, "mud_bricks", "bricks", "packed_mud");
		double from = 26, to = 40;
		for (int x = 100; x < HALF - 1; x++) for (int z = 96; z < 159; z++) {
			double d = Math.hypot(x - TX, z - TZ), turn = Math.toDegrees(Math.atan2(z - TZ, x - TX));
			if (d < from || d > to || turn < -28 || turn > 134) continue;
			// Nine stalls of 18 degrees.
			double in = Math.floorMod((int) Math.floor((turn + 28) * 100), 1800) / 100.0, side = Math.toRadians(Math.min(in, 18 - in)) * d;
			boolean post = side < 0.8, back = d > to - 1.2, endWall = turn < -28 + Math.toDegrees(1.1 / d) || turn > 134 - Math.toDegrees(1.1 / d);
			int roof = 7 + (int) ((d - from) / 14 * 4);
			for (int y = 0; y < roof; y++) {
				boolean window = back && !post && y > 1 && y < 5 && side > 2.2;
				if (window) b.set(x, y, z, "orange_stained_glass");
				else if (back || endWall || post && (d < from + 1.6 || y > 4)) b.set(x, y, z, post && !endWall ? "polished_deepslate" : wall.at(x, y, z));
				else if (d < from + 1.2 && y >= 5) b.set(x, y, z, y == 5 ? "waxed_weathered_cut_copper" : wall.at(x, y, z));
			}
			b.set(x, roof, z, d < from + 1.2 || back ? "stone_bricks" : (int) d % 5 == 0 && side > 2 ? "yellow_stained_glass" : "waxed_weathered_cut_copper");
			b.set(x, -1, z, Math.abs(side - 9 * Math.PI / 180 * d) < 0.6 ? "dark_oak_planks" : "smooth_basalt");
			if (!post && !back && d > 34 && d < 35 && Math.abs(in - 9) < 1.4) b.set(x, roof - 1, z, City.LAMP);
		}
		// Engines in three of the stalls, one of them half out.
		engine(c, 31.5, -1);
		engine(c, 31, 53);
		engine(c, 27, 89);
		// Onto its roof: a coal heap at one end.
		coal(c, 151, 97);
		coal(c, 96, 143);
		c.roof("Roundhouse", 153, 9, 132, 10);
	}

	/** Steps of coal, 7 up, solid. */
	private static void coal(City c, int cx, int cz) {
		for (int x = cx - 5; x <= cx + 5; x++) for (int z = cz - 5; z <= cz + 5; z++) {
			int high = 7 - Math.max(Math.abs(x - cx), Math.abs(z - cz)) * 2;
			for (int y = 0; y < high; y++) c.b.add(x, y, z, CityBlocks.chance(x, y, z) < 0.2 ? "black_concrete" : "coal_block");
		}
	}

	/** Blocks straight along the line from the turntable, that many degrees round. */
	private static void engine(City c, double at, double degrees) {
		var b = c.b;
		double a = Math.toRadians(degrees), ux = Math.cos(a), uz = Math.sin(a);
		for (double t = -5; t <= 5; t += 0.5) for (double s = -1.5; s <= 1.5; s += 0.5) {
			int x = (int) Math.round(TX + ux * (at + t) - uz * s), z = (int) Math.round(TZ + uz * (at + t) + ux * s);
			boolean cab = t > 2;
			b.set(x, 0, z, "black_concrete");
			for (int y = 1; y <= (cab ? 3 : 2); y++) b.set(x, y, z, cab ? y == 2 ? "ochre_froglight" : "red_nether_bricks" : (int) (t + 5) % 3 == 0 ? "waxed_copper_block" : "polished_blackstone");
		}
		int fx = (int) Math.round(TX + ux * (at - 5)), fz = (int) Math.round(TZ + uz * (at - 5));
		b.set(fx, 2, fz, "shroomlight");
		int cx = (int) Math.round(TX + ux * (at - 3)), cz = (int) Math.round(TZ + uz * (at - 3));
		b.box(cx, 3, cz, cx, 4, cz, "black_concrete");
	}

	/** Goods sheds, steel boxes in stacks, the water tower and the signal box. */
	private static void freight(City c) {
		var b = c.b;
		// The shed: open at both ends.
		b.walls(66, 0, 100, 86, 6, 124, 1, mix(0.2, "waxed_weathered_copper", "cyan_terracotta", "waxed_weathered_cut_copper"));
		for (int i = 0; i <= 5; i++) {
			b.box(66 + 2 * i, 7 + i, 99, 67 + 2 * i, 7 + i, 125, "waxed_oxidized_cut_copper");
			b.box(85 - 2 * i, 7 + i, 99, 86 - 2 * i, 7 + i, 125, "waxed_oxidized_cut_copper");
			for (int z : new int[] {100, 124}) b.box(68 + 2 * i, 7 + i, z, 84 - 2 * i, 7 + i, z, "waxed_weathered_copper");
		}
		for (int z : new int[] {100, 124}) b.clear(72, 0, z, 80, 5, z);
		for (int z = 104; z < 124; z += 8) for (int x : new int[] {70, 82}) b.set(x, 7, z, City.LAMP);
		for (int x : new int[] {66, 86}) b.clear(x, 0, 111, x, 3, 114);
		c.goods(68, 0, 103, 3, 6, 3);
		c.goods(82, 0, 116, 3, 6, 3);
		b.box(87, 0, 102, 89, 1, 106, PLANKS);
		b.box(87, 2, 102, 88, 3, 104, PLANKS);
		b.box(87, 4, 102, 87, 5, 103, PLANKS);
		c.roof("Goods shed", 76, 13, 112, 9);
		// Boxes, stacked so there's a way up them.
		int n = 0;
		for (int z = 134; z <= 158; z += 8) for (int x = 65; x <= 85; x += 5) {
			int high = (int) (CityBlocks.chance(x, 6, z) * 3.4);
			if (z == 142 && x == 75) high = 0;
			for (int h = 0; h < high; h++) container(b, x, h * 3, z, true, CARGO[(n++ * 5 + h) % CARGO.length]);
			if (high > 1) b.box(x + 3, 0, z + 1, x + 3, 1, z + 2, PLANKS);
		}
		// Water tower.
		int tx = 97, tz = 100;
		for (int x : new int[] {-3, 3}) for (int z : new int[] {-3, 3}) b.box(tx + x, 0, tz + z, tx + x, 10, tz + z, "stripped_dark_oak_log[axis=y]");
		b.disc(tx, tz, 6.4, 11, 11, (x, y, z) -> "dark_oak_planks");
		b.disc(tx, tz, 4, 12, 16, (x, y, z) -> y == 13 || y == 16 ? "waxed_oxidized_copper" : "spruce_planks");
		b.cone(tx, tz, 4.6, 17, 1, (x, y, z) -> "waxed_oxidized_cut_copper");
		for (int i = 0; i < 4; i++) b.box(tx - 3 + i * 2, 5, tz - 3, tx - 3 + i * 2, 5, tz - 3, "dark_oak_planks");
		for (int i = 0; i < 12; i++) for (int w = 0; w < 2; w++) {
			b.set(tx + 6 + w, i, tz + 6 - i, CityHouses.OAK.up(0, -1));
			if (i > 0) b.set(tx + 6 + w, i - 1, tz + 6 - i, "dark_oak_planks");
		}
		b.box(tx + 4, 11, tz - 7, tx + 7, 11, tz - 5, "dark_oak_planks");
		b.box(tx + 3, 11, tz - 6, tx + 5, 11, tz - 3, "dark_oak_planks");
		c.roof("Water tower", tx + 5, 12, tz, 6);
		// Signal box, on a base of brick.
		b.box(128, 0, 56, 135, 3, 61, "bricks");
		b.box(128, 4, 56, 135, 6, 61, "dark_oak_planks");
		b.walls(128, 5, 56, 135, 5, 61, 1, (x, y, z) -> (x + z) % 3 == 0 ? "dark_oak_planks" : "ochre_froglight");
		b.box(127, 7, 55, 136, 7, 62, "deepslate_tiles");
		b.box(136, 0, 57, 137, 1, 60, PLANKS);
		b.box(136, 2, 57, 137, 3, 58, PLANKS);
		b.box(136, 4, 57, 136, 5, 57, PLANKS);
		c.roof("Signal box", 131, 8, 58, 5);
		c.seal(97, 56, -1, 6, 6, 2, "polished_blackstone", "shroomlight");
	}
}
