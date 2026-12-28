package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.HALF;
import static dev.deadcraft.server.match.CityBlocks.mix;

import dev.deadcraft.server.match.CityBlocks.Face;
import dev.deadcraft.server.match.CityBlocks.Paint;
import dev.deadcraft.server.match.CityHouses.Look;
import dev.deadcraft.server.match.CityHouses.Roof;

/** The west: Lantern Row with its theatres north of the canal's end, and Marrow Park south of it. */
final class CityWest {
	private static final Paint LAWN = mix(0.35, "moss_block", "pale_moss_block", "moss_block", "rooted_dirt"), PATH = mix(0.4, "packed_mud", "coarse_dirt", "mud_bricks"), FIELD = mix(0.3, "pale_moss_block", "moss_block"),
		CARPET = mix(0.12, "red_nether_bricks", "cinnabar_bricks");
	/** The theatre: its box, and how high its roof and its stage tower are. */
	private static final int X0 = -122, X1 = -79, Z0 = -106, Z1 = -67, ROOF = 15, TOWER = 24;
	/** The park's box, and the field in it. */
	private static final int PX0 = -HALF, PX1 = -63, PZ0 = 26, PZ1 = HALF - 1, FX = -118, FZ = 116, FIELD_HALF = 24;

	private CityWest() {}

	static void plan(City c) {
		var h = c.houses;
		h.taken(X0, Z0, X1, Z1, ROOF);
		h.row(-168, -100, -130, -67, 0, 9, 15, City.GAY);
		h.row(-74, -100, -62, -67, 0, 9, 15, City.GAY);
		h.row(-168, -168, -119, -116, 0, 9, 15, City.OLD);
		h.row(-110, -168, -62, -116, 0, 9, 18, City.GAY);
		h.row(-162, -48, -117, -26, 0, 9, 15, City.GAY);
		h.row(-108, -48, -64, -26, 0, 9, 15, City.GAY);
		h.row(-168, -15, -108, 14, 0, 9, 15, City.OLD);
		park(c);
	}

	/** The park's ground: a field, paths, and hills towards the edges, in half steps. */
	private static void park(City c) {
		for (int x = PX0; x <= PX1; x++) for (int z = PZ0; z <= PZ1; z++) {
			double away = Math.max(Math.abs(x - FX), Math.abs(z - FZ)) - FIELD_HALF - 3;
			// Two level places in the hills, for what lives there.
			int halves = Math.hypot(x + 152, z - 78) < 6 ? hill(-152, 78) / 2 * 2 : Math.hypot(x + 154, z - 104) < 4 ? hill(-154, 104) / 2 * 2 : hill(x, z);
			boolean path = path(x, z);
			if (path && halves < 3) halves = 0;
			c.level(x, z, x, z, halves, path ? PATH : away <= 0 ? FIELD : LAWN);
		}
		// The pond.
		for (int x = -164; x <= -128; x++) for (int z = 36; z <= 72; z++) {
			double d = Math.hypot((x + 146) / 1.25, z - 54);
			if (d < 11) c.level(x, z, x, z, -2, d < 2.8 ? LAWN : City.WATERS);
			else if (d < 13) c.level(x, z, x, z, -1, mix(0.4, "mossy_stone_bricks", "mossy_cobblestone"));
			else if (d < 15) c.level(x, z, x, z, 0, PATH);
		}
	}

	/** How high the ground is there, in half blocks. */
	private static int hill(int x, int z) {
		double edge = Math.min(Math.min(x - PX0, PZ1 - z), 40), west = Math.max(0, 1 - edge / 26);
		double rough = 0.5 + 0.5 * Math.sin(x * 0.13 + 1) * Math.cos(z * 0.11), away = Math.max(Math.abs(x - FX), Math.abs(z - FZ)) - FIELD_HALF - 3;
		return (int) Math.round(Math.max(0, Math.min(west * 13 * (0.55 + 0.45 * rough), away * 1.2)));
	}

	private static boolean path(int x, int z) {
		double around = Math.max(Math.abs(x - FX), Math.abs(z - FZ));
		return around > FIELD_HALF + 1 && around < FIELD_HALF + 5 || Math.abs(z - 62 - 4 * Math.sin(x * 0.07)) < 2.5 && x > -132 || Math.abs(x + 97 - 2 * Math.sin(z * 0.1)) < 2.5 && z < 92 || z < PZ0 + 3
			|| Math.abs(x + 70 - 1.5 * Math.sin(z * 0.09)) < 2 && z > 60 || Math.abs(z - 150 + 2 * Math.sin(x * 0.1)) < 2 && x > -150;
	}

	static void build(City c) {
		theatre(c);
		row(c);
		steps(c);
		garden(c);
		c.start(-97, 0, -56);
		c.start(-97, 0, 56);
		c.place("district", -97, 0, -57, "name", "Lantern Row", "radius", 50);
		c.place("district", -112, 0, 84, "name", "Marrow Park", "radius", 60);
		c.place("boss", FX, 0, FZ, "name", "dragon", "half", FIELD_HALF, "high", 34);
		c.place("camp", -146, 0, -57, "strength", 1, "radius", 9, "piece", "Stage Fright");
		c.place("camp", -84, 0, -112, "strength", 2, "radius", 8, "piece", "The Understudy");
		c.place("camp", -101, -1, -84, "strength", 3, "radius", 8, "piece", "Standing Ovation");
		c.place("camp", -88, 0, 2, "strength", 3, "radius", 10, "piece", "Heart of Stone");
		c.place("camp", -152, hill(-152, 78) / 2, 78, "strength", 1, "radius", 9, "piece", "Keep Off the Grass");
		c.place("camp", -76, 0, 134, "strength", 1, "radius", 8, "piece", "Pigeon Proof");
		c.place("camp", -80, 0, 66, "strength", 2, "radius", 7, "piece", "Second Fiddle");
		c.place("urn", -154, hill(-154, 104) / 2, 104);
		c.place("urn", -124, 0, -57);
		c.place("dropoff", -90, 0, 14, "name", "Drowned Steps");
		c.machine(-101, 0, -101);
		c.machine(-150, 4, 150);
	}

	private static void theatre(City c) {
		var b = c.b;
		Paint wall = mix(0.12, "red_nether_bricks", "nether_bricks", "cinnabar_bricks");
		b.box(X0, -1, Z0, X1, ROOF - 1, Z1, wall);
		// The house: a floor that falls towards the stage, a balcony, a ceiling with a great lamp.
		b.clear(X0 + 2, 0, -93, X1 - 2, 12, -76);
		for (int z = -93; z <= -76; z++) for (int x = X0 + 2; x <= X1 - 2; x++) {
			int halves = -Math.max(0, Math.min(6, (-79 - z) / 2)), y = Math.floorDiv(halves, 2);
			for (int d = y; d < 0; d++) b.set(x, d, z, null);
			b.set(x, y - 1, z, CARPET.at(x, y, z));
			b.set(x, y - 2, z, "nether_bricks");
			if (halves % 2 != 0) b.set(x, y, z, "red_nether_brick_slab[type=bottom]");
			boolean aisle = Math.abs(x + 100.5) < 2 || x < X0 + 5 || x > X1 - 5;
			if (!aisle && z < -79 && z > -91 && halves % 2 == 0 && (-79 - z) % 4 == 0) b.set(x, y, z, "crimson_stairs[facing=south,half=bottom]");
		}
		// The stage, behind its arch.
		b.clear(X0 + 8, -2, -104, X1 - 8, TOWER - 3, -94);
		b.box(X0 + 8, -2, -104, X1 - 8, -1, -94, (x, y, z) -> y == -1 ? "dark_oak_planks" : "nether_bricks");
		for (int x = X0 + 8; x <= X1 - 8; x++) for (int y = 0; y <= 12; y++) {
			double a = (x + 100.5) / 12.5, top = 11 * Math.sqrt(Math.max(0, 1 - a * a * a * a));
			if (y > top) b.set(x, y, -94, y > top + 1.2 ? "red_nether_bricks" : "gold_block");
			else if (Math.abs(a) > 0.84) b.set(x, y, -94, "red_wool");
		}
		c.b.box(X0 + 8, 0, -105, X1 - 8, 12, -105, "black_concrete");
		var back = b.new Face(X0 + 8, 0, -105, X1 - 8, -105, 0, 1);
		c.eye(back, 13, 7, 9, "shroomlight", "red_nether_bricks");
		c.seal(-101, -99, -1, 4.5, 5, 2, "crimson_planks", "crying_obsidian");
		// Balcony, with stairs at both sides.
		b.box(X0 + 2, 6, -83, X1 - 2, 6, -76, "nether_bricks");
		for (int x = X0 + 2; x <= X1 - 2; x++) b.set(x, 7, -83, x % 5 == 0 ? City.LAMP : "gilded_blackstone");
		for (int side = -1; side <= 1; side += 2) {
			int x = side < 0 ? X0 + 2 : X1 - 3;
			for (int i = 0; i < 7; i++) for (int w = 0; w < 2; w++) {
				b.clear(x + w, i, -84 + i, x + w, 11, -84 + i);
				b.set(x + w, i, -84 + i, CityHouses.NETHER.up(0, 1));
				if (i > 0) b.set(x + w, i - 1, -84 + i, "nether_bricks");
			}
		}
		b.ring(-101, -86, 0, 4.4, 11, 11, (x, y, z) -> Math.hypot(x + 101, z + 86) > 3.4 ? "waxed_cut_copper" : CityBlocks.chance(x, y, z) < 0.6 ? City.LAMP : "shroomlight");
		for (int x = X0 + 5; x < X1 - 3; x += 9) b.set(x, 5, -79, "lantern[hanging=true]");
		for (int side = -1; side <= 1; side += 2) for (int z = -92; z < -84; z += 4) b.set(side < 0 ? X0 + 2 : X1 - 2, 4, z, "soul_wall_torch[facing=" + (side < 0 ? "east" : "west") + "]");
		// The hall in front, two doors to it, and out into the street.
		b.clear(X0 + 2, 0, -75, X1 - 2, 4, -69);
		b.box(X0 + 2, -1, -75, X1 - 2, -1, -69, (x, y, z) -> (x + z) % 2 == 0 ? "polished_blackstone" : "red_nether_bricks");
		for (int x = X0 + 6; x < X1 - 4; x += 8) b.set(x, 4, -72, "ochre_froglight");
		for (int x : new int[] {-113, -90}) b.clear(x, 0, -76, x + 2, 3, -75);
		for (int x : new int[] {-109, -101, -93}) b.clear(x - 1, 0, -69, x + 2, 3, Z1);
		// Stage doors in the sides, from the alleys.
		b.clear(X0, 0, -101, X0 + 8, 3, -99);
		b.clear(X1 - 8, 0, -101, X1, 3, -99);
		// Up from the tunnel, behind the stage.
		c.under.stairs(-104, -6, -96, -1, 0, 2, 6, -1);
		front(c, wall);
		top(c, wall);
	}

	private static void front(City c, Paint wall) {
		var b = c.b;
		var f = b.new Face(X0, 0, Z0, X1, Z1, 0, 1);
		for (int side = 0; side < 4; side++) {
			var s = b.new Face(X0, 0, Z0, X1, Z1, CityBlocks.SIDES[side][0], CityBlocks.SIDES[side][1]);
			for (int u = 0; u < s.wide; u++) {
				if (u % 6 == 0) for (int h = 0; h < ROOF - 1; h++) if (!s.air(u, h, 0)) s.set(u, h, 0, "polished_blackstone_bricks");
				s.set(u, ROOF - 1, 0, "polished_blackstone");
				s.set(u, ROOF - 2, 0, u % 3 == 1 && side == 2 ? City.LAMP : "gilded_blackstone");
				if (side != 2 && u % 6 == 3) for (int h = 8; h < 11; h++) {
					s.set(u, h, 0, "glass_pane");
					s.set(u, h, -1, CityBlocks.chance(u, side, 3) < 0.5 ? City.LAMP : "black_concrete");
				}
			}
		}
		// Tall windows between the piers.
		for (int i = 0; i < 7; i++) if (i != 3) for (int a = 2; a <= 4; a++) for (int h = 7; h < 12; h++) if (h < 11 || a == 3) {
			f.set(i * 6 + a + (i > 3 ? 1 : 0), h, 0, "orange_stained_glass_pane");
			f.set(i * 6 + a + (i > 3 ? 1 : 0), h, -1, City.LAMP);
		}
		// The clock that gives the house its name: it stands at thirteen.
		for (int a = -4; a <= 4; a++) for (int h = -4; h <= 4; h++) {
			double d = Math.hypot(a, h);
			if (d <= 4.4) f.set(21 + a, 11 + h, 0, d > 3.5 ? "waxed_copper_block" : a == 0 && h >= 0 || h == a && a > 0 && a < 3 ? "black_concrete" : "pearlescent_froglight");
		}
		// The roof over the door, with its rows of lamps.
		for (int u = 8; u <= 35; u++) for (int d = 1; d <= 5; d++) {
			boolean edge = u == 8 || u == 35 || d == 5;
			f.set(u, 5, d, edge ? (u + d) % 2 == 0 ? "shroomlight" : "red_concrete" : "black_concrete");
			if (edge) f.set(u, 6, d, d == 5 && u > 9 && u < 34 ? "white_concrete" : "red_concrete");
			else f.set(u, 6, d, null);
			if (!edge && (u + d) % 3 == 0) f.set(u, 5, d, City.LAMP);
		}
		// Letters nobody can quite read.
		for (int u = 11; u < 33; u++) if (CityBlocks.chance(u, 4, 4) < 0.55 && u % 6 != 5) f.set(u, 6, 5, "black_concrete");
		for (int u : new int[] {8, 35}) for (int h = 0; h < 5; h++) f.set(u, h, 5, "polished_blackstone_wall");
		for (int side = 0; side < 2; side++) c.statue(side == 0 ? X0 + 4 : X1 - 4, 0, Z1 + 4, 0, 1, 6, "gilded_blackstone", "shroomlight");
		// A gable over the front.
		for (int i = 0; i < 6; i++) for (int u = 9 + 2 * i; u <= 34 - 2 * i; u++) for (int d = -2; d <= 0; d++) f.set(u, ROOF + i, d, u < 11 + 2 * i || u > 32 - 2 * i || i == 5 ? "polished_blackstone" : wall.at(u, i, d));
		c.eye(f, 21, ROOF + 2, 3, "ochre_froglight", "red_concrete");
	}

	private static void top(City c, Paint wall) {
		var b = c.b;
		b.box(X0 + 1, ROOF - 1, Z0 + 1, X1 - 1, ROOF - 1, Z1 - 3, mix(0.3, "gray_concrete", "smooth_basalt", "cyan_terracotta"));
		// The tower over the stage.
		b.walls(X0 + 7, ROOF - 1, -106, X1 - 7, TOWER - 1, -93, 1, wall);
		b.box(X0 + 7, TOWER - 1, -106, X1 - 7, TOWER - 1, -93, "gray_concrete");
		b.walls(X0 + 7, TOWER, -106, X1 - 7, TOWER, -93, 1, (x, y, z) -> "polished_blackstone_slab[type=bottom]");
		b.walls(X0 + 7, TOWER - 2, -106, X1 - 7, TOWER - 2, -93, 1, (x, y, z) -> (x + z) % 4 == 0 ? "shroomlight" : "gilded_blackstone");
		c.houses.escape(b.new Face(X0 + 7, ROOF, -106, X1 - 7, -93, 0, 1), 3, TOWER - ROOF, CityHouses.SMOOTH, "waxed_oxidized_copper_grate");
		// The dome over the seats: low, of copper, with a ring of light.
		b.ring(-101, -80, 6, 7.4, ROOF, ROOF, (x, y, z) -> (x + z) % 3 == 0 ? City.LAMP : "polished_blackstone");
		b.dome(-101, -80, 6.4, ROOF + 1, 1.5, (x, y, z) -> "waxed_oxidized_cut_copper");
		b.disc(-101, -80, 6, ROOF, ROOF, (x, y, z) -> "waxed_oxidized_cut_copper");
		for (int side = -1; side <= 1; side += 2) {
			var f = b.new Face(X0, 0, Z0, X1, Z1, side, 0);
			c.houses.escape(f, side < 0 ? 24 : 8, ROOF, CityHouses.SMOOTH, "waxed_oxidized_copper_grate");
		}
		c.roof("Palace of Hours", -101, ROOF, -72, 14);
		c.roof("Stage tower", -101, TOWER, -99, 8);
	}

	/** The street of the theatres: lamps on strings, signs, a seal under the start. */
	private static void row(City c) {
		var b = c.b;
		c.seal(-97, -56, -1, 7, 6, 2, "polished_blackstone", "shroomlight");
		for (int x = -160; x <= -66; x += 12) {
			if (Math.abs(x + 97) < 9 || x > X0 - 1 && x < X1 + 1) continue;
			// Across the street from house to house, high up.
			for (int z = -66; z <= -49; z++) if (b.air(x, 8, z)) {
				b.set(x, 8, z, "iron_chain[axis=z]");
				if (z % 4 == 0) b.set(x, 7, z, CityBlocks.chance(x, 1, z) < 0.25 ? "soul_lantern[hanging=true]" : "lantern[hanging=true]");
			}
		}
		// Signs that stand out from the fronts.
		int[][] signs = {{-140, -66, 1}, {-68, -66, 1}, {-152, -49, -1}, {-128, -49, -1}, {-90, -49, -1}, {-72, -49, -1}};
		String[][] colours = {{"purple_concrete", "pearlescent_froglight"}, {"red_concrete", "shroomlight"}, {"green_concrete", "verdant_froglight"}, {"blue_concrete", "sea_lantern"}};
		for (int i = 0; i < signs.length; i++) {
			int x = signs[i][0], z = signs[i][1], out = signs[i][2];
			if (!b.air(x, 6, z) || c.houses.top(x, z - out) < 9) continue;
			var pair = colours[i % 4];
			for (int h = 5; h <= 10; h++) for (int d = 0; d < 2; d++) if (b.air(x, h, z + d * out)) b.set(x, h, z + d * out, h == 5 || h == 10 || (h + d) % 2 == 0 ? pair[0] : pair[1]);
		}
	}

	/** Where the canal ends: wide stairs down into it, and a head of stone half under water. */
	private static void steps(City c) {
		var b = c.b;
		c.steps(-73, -12, -68, 11, 1, 0, 0, -3, CityHouses.DARK);
		c.seal(-88, 0, -1, 9, 8, 3, "polished_blackstone", "crying_obsidian");
		c.statue(-80, 0, -20, 1, 0, 7, "polished_deepslate", "sea_lantern");
		c.statue(-80, 0, 19, 1, 0, 7, "polished_deepslate", "sea_lantern");
		for (int x = -58; x <= -50; x++) for (int z = -5; z <= 4; z++) for (int y = -5; y <= 0; y++) {
			double d = Math.hypot(Math.hypot((x + 54) / 4.4, (z + 0.5) / 4.6), (y + 4) / 4.6);
			if (d < 1) b.set(x, y, z, x < -56 && y >= -3 && y <= -2 && (z == -3 || z == 2) ? "sea_lantern" : mix(0.4, "mossy_stone_bricks", "mossy_cobblestone", "stone_bricks").at(x, y, z));
		}
	}

	private static void garden(City c) {
		var b = c.b;
		c.keep(FX - FIELD_HALF - 1, FZ - FIELD_HALF - 1, FX + FIELD_HALF, FZ + FIELD_HALF);
		c.seal(FX, FZ, -1, 18, 9, 4, "smooth_basalt", "crying_obsidian");
		// Standing stones round the field, some with a stone across.
		for (int i = 0; i < 16; i++) {
			double a = Math.toRadians(22.5 * i + 8);
			double r = 28 / Math.max(Math.abs(Math.cos(a)), Math.abs(Math.sin(a)));
			int x = FX + (int) Math.round(r * Math.cos(a)), z = FZ + (int) Math.round(r * Math.sin(a)), y = Math.floorDiv(c.level(x, z) + 1, 2);
			int high = 5 + i * 7 % 3;
			b.box(x, y - 1, z, x + 1, y + high - 1, z + 1, mix(0.4, "polished_deepslate", "deepslate", "cobbled_deepslate"));
			b.set(x, y + 3, z, i % 2 == 0 ? "crying_obsidian" : "chiseled_deepslate");
			b.set(x, y + high, z, "candle[candles=4,lit=true]");
		}
		palmHouse(c);
		folly(c);
		mausoleum(c);
		// The island in the pond.
		b.box(-147, -1, 53, -146, 1, 54, "polished_blackstone_bricks");
		b.set(-147, 2, 53, "crying_obsidian");
		b.set(-146, 2, 54, "candle[candles=4,lit=true]");
		// Bandstand.
		b.disc(-76, 118, 5.4, 0, 0, (x, y, z) -> "polished_blackstone_slab[type=bottom]");
		b.disc(-76, 118, 4.4, 0, 0, (x, y, z) -> "polished_blackstone_bricks");
		for (int i = 0; i < 6; i++) {
			double a = Math.toRadians(60 * i + 30);
			b.box(-76 + (int) Math.round(4 * Math.cos(a)), 1, 118 + (int) Math.round(4 * Math.sin(a)), -76 + (int) Math.round(4 * Math.cos(a)), 4, 118 + (int) Math.round(4 * Math.sin(a)), "waxed_oxidized_copper");
		}
		b.cone(-76, 118, 6, 5, 0.8, (x, y, z) -> "waxed_oxidized_cut_copper");
		b.set(-76, 4, 118, "lantern[hanging=true]");
		// The fence, with gates where paths and streets come in.
		for (int z = PZ0; z <= PZ1; z++) {
			boolean gate = Math.abs(z - 62) < 5 || Math.abs(z - 105) < 5 || Math.abs(z - 150) < 5;
			if (gate) continue;
			boolean post = z % 6 == 0;
			b.set(PX1, 0, z, "stone_bricks");
			b.set(PX1, 1, z, post ? "stone_bricks" : "iron_bars");
			if (post) b.set(PX1, 2, z, z % 12 == 0 ? "lantern" : "stone_brick_slab[type=bottom]");
		}
		for (int gate : new int[] {62, 105, 150}) for (int side = -1; side <= 1; side += 2) {
			b.box(PX1, 0, gate + side * 5, PX1, 4, gate + side * 5, "polished_blackstone_bricks");
			b.set(PX1, 5, gate + side * 5, "skeleton_skull[rotation=4]");
			for (int i = 0; i < 5; i++) b.set(PX1, i < 4 ? 5 : 6, gate + side * (4 - i), i < 4 ? "iron_bars" : "soul_lantern");
			b.set(PX1, 6, gate, "soul_lantern");
			b.set(PX1, 5, gate, "polished_blackstone");
		}
		// Trees wherever there's room for one.
		var trees = new java.util.ArrayList<int[]>();
		for (int i = 0; i < 1500 && trees.size() < 95; i++) {
			int x = PX0 + 4 + (int) (CityBlocks.chance(i, 1, 7) * (PX1 - PX0 - 8)), z = PZ0 + 5 + (int) (CityBlocks.chance(i, 2, 7) * (PZ1 - PZ0 - 8)), y = Math.floorDiv(c.level(x, z) + 1, 2);
			if (c.level(x, z) < 0 || path(x, z) || path(x + 2, z) || path(x, z + 2) || path(x - 2, z) || path(x, z - 2) || Math.max(Math.abs(x - FX), Math.abs(z - FZ)) < 34 || Math.hypot(x + 97, z - 56) < 9 || Math.hypot(x + 152, z - 78) < 8 || Math.hypot(x + 154, z - 104) < 5) continue;
			boolean room = true;
			for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int h = 2; h < 9; h += 3) room &= b.air(x + dx, y + h, z + dz);
			if (!room || trees.stream().anyMatch(t -> Math.hypot(t[0] - x, t[1] - z) < 6)) continue;
			trees.add(new int[] {x, z});
			c.tree(x, y, z, CityBlocks.chance(i, 3, 7) < 0.45 ? 1 : CityBlocks.chance(i, 4, 7) < 0.6 ? 0 : 2);
		}
		// Low growth, that nobody bumps into.
		for (int x = PX0 + 1; x < PX1; x++) for (int z = PZ0; z < PZ1; z++) {
			int h = c.level(x, z), y = Math.floorDiv(h, 2);
			String under = b.get(x, y - 1, z);
			if (h % 2 != 0 || h < 0 || !b.air(x, y, z) || under == null || !under.contains("moss_block")) continue;
			double what = CityBlocks.chance(x, 11, z);
			if (what < 0.1) b.set(x, y, z, "short_grass");
			else if (what < 0.13) b.set(x, y, z, "fern");
			else if (what < 0.145) b.set(x, y, z, "closed_eyeblossom");
			else if (what < 0.17) b.set(x, y, z, "red_shrub");
		}
		// Lamps along the paths.
		for (int[] at : new int[][] {{-120, 67}, {-108, 58}, {-84, 67}, {-93, 76}, {-101, 84}, {-93, 38}, {-101, 44}, {-74, 80}, {-74, 100}, {-66, 138}, {-88, 147}, {-108, 153}, {-128, 147}, {-90, 89}, {-146, 89}, {-90, 143}, {-146, 143}, {-160, 60}, {-132, 44}, {-118, 28}, {-146, 28}})
			if (b.air(at[0], Math.floorDiv(c.level(at[0], at[1]) + 1, 2), at[1])) c.lamp(at[0], Math.floorDiv(c.level(at[0], at[1]) + 1, 2), at[1]);
	}

	/** A hall of glass and copper, full of leaves. */
	private static void palmHouse(City c) {
		var b = c.b;
		int x0 = -90, x1 = -74, z0 = 70, z1 = 100, mid = (x0 + x1) / 2;
		for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
			int in = Math.min(x - x0, x1 - x), roof = in == 0 ? 3 : in == 1 ? 5 : in == 2 ? 6 : in < 5 ? 7 : in < 7 ? 8 : 9;
			boolean end = z == z0 || z == z1, rib = (z - z0) % 5 == 0;
			b.set(x, -1, z, Math.abs(x - mid) <= 1 ? "polished_andesite" : "moss_block");
			for (int y = 0; y <= roof; y++) {
				boolean shell = y == roof || in == 0 || in == 1 && y > 3 || end;
				b.set(x, y, z, !shell ? null : rib && !end || y == 0 || end && (x - x0) % 4 == 0 ? "waxed_oxidized_copper" : y == roof && in >= 7 ? "waxed_oxidized_cut_copper" : "glass");
			}
		}
		for (int z : new int[] {z0, z1}) b.clear(mid - 1, 0, z, mid + 1, 3, z);
		for (int z = z0 + 4; z < z1 - 2; z += 6) for (int side = -1; side <= 1; side += 2) {
			b.box(mid + side * 5, 0, z, mid + side * 5, 3, z, "jungle_log[axis=y]");
			for (int dx = -1; dx <= 1; dx++) for (int dz = -2; dz <= 2; dz++) if (Math.abs(dx) + Math.abs(dz) < 3) b.add(mid + side * 5 + dx, 4, z + dz, "jungle_leaves[persistent=true]");
			b.set(mid + side * 4, 3, z + 3, "shroomlight");
		}
		// Up onto it, by crates.
		b.box(x1 + 1, 0, 84, x1 + 1, 1, 86, "spruce_planks");
		b.box(x1 + 1, 0, 87, x1 + 1, 0, 88, "spruce_planks");
		c.roof("Palm House", mid, 10, 85, 8);
	}

	/** A round tower for nothing at all, with stairs winding up outside. */
	private static void folly(City c) {
		var b = c.b;
		int cx = -78, cz = 156, high = 18;
		int y = Math.floorDiv(c.level(cx, cz) + 1, 2);
		b.disc(cx, cz, 8.4, y - 3, y - 1, (x, h, z) -> "cobbled_deepslate");
		b.clear(cx - 8, y, cz - 8, cx + 8, y + 24, cz + 8);
		b.disc(cx, cz, 4.4, y, y + high - 1, mix(0.3, "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks"));
		b.disc(cx, cz, 5.4, y + high - 1, y + high - 1, (x, h, z) -> "stone_bricks");
		b.winding(cx, cz, y, 4.4, 6.9, high, 2);
		for (int i = 0; i < 8; i++) {
			double a = Math.toRadians(45 * i);
			int x = cx + (int) Math.round(4 * Math.cos(a)), z = cz + (int) Math.round(4 * Math.sin(a));
			if (i % 2 == 0) b.set(x, y + high, z, "soul_lantern");
		}
		for (int h = 4; h < high; h += 6) for (int[] s : CityBlocks.SIDES) if (b.air(cx + s[0] * 5, y + h, cz + s[1] * 5)) b.set(cx + s[0] * 4, y + h, cz + s[1] * 4, City.LAMP);
		c.roof("Watcher's Folly", cx, y + high, cz, 5);
	}

	private static void mausoleum(City c) {
		var b = c.b;
		int x0 = -157, x1 = -143, z0 = 143, z1 = 157, y = 3;
		for (int x = x0 - 3; x <= x1 + 3; x++) for (int z = z0 - 3; z <= z1 + 3; z++) {
			if (x >= FX - FIELD_HALF && z <= FZ + FIELD_HALF) continue;
			b.box(x, -2, z, x, y - 1, z, "mossy_stone_bricks");
			b.clear(x, y, z, x, y + 14, z);
		}
		b.walls(x0, y, z0, x1, y + 5, z1, 2, mix(0.25, "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "gilded_blackstone"));
		for (int i = 0; i < 6; i++) b.walls(x0 - 1 + i, y + 6 + i / 2, z0 - 1 + i, x1 + 1 - i, y + 6 + i / 2, z1 + 1 - i, 1, i % 2 == 0 ? (x, h, z) -> "polished_blackstone_brick_slab[type=bottom]" : (x, h, z) -> "polished_blackstone_bricks");
		b.box(x0 + 5, y + 8, z0 + 5, x1 - 5, y + 8, z1 - 5, "polished_blackstone_bricks");
		b.clear(-151, y, z0, -149, y + 3, z0 + 1);
		b.clear(x1 - 1, y, 149, x1, y + 3, 151);
		b.box(-151, y, 149, -149, y, 151, "chiseled_polished_blackstone");
		b.set(-150, y, 148, "candle[candles=4,lit=true]");
		b.set(-150, y + 5, 146, "soul_lantern[hanging=true]");
		b.set(-150, y + 6, 146, "polished_blackstone_bricks");
		b.set(-150, y + 5, 154, "soul_lantern[hanging=true]");
		b.set(-150, y + 6, 154, "polished_blackstone_bricks");
		// Steps up to its door and to its side, and a flight up to its roof.
		for (int i = 0; i < 6; i++) for (int w = -2; w <= 2; w++) {
			int halves = 6 - i;
			for (int k = 0; k < 2; k++) {
				int x = k == 0 ? -150 + w : x1 + 4 + i, z = k == 0 ? z0 - 4 - i : 150 + w;
				b.box(x, -2, z, x, Math.floorDiv(halves, 2) - 1, z, "mossy_stone_bricks");
				if (halves % 2 != 0) b.set(x, halves / 2, z, "mossy_stone_brick_slab[type=bottom]");
				b.clear(x, Math.floorDiv(halves + 1, 2), z, x, 8, z);
			}
		}
		c.flight(x1 + 2, y, 159, 0, -1, 2, 6, y - 1, CityBlocks.Stuff.of("mossy_stone_brick", "mossy_stone_bricks"), (x, h, z) -> "mossy_stone_bricks");
		c.roof("Mausoleum", -150, y + 9, 150, 7);
	}
}
