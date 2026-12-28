package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.HALF;
import static dev.deadcraft.server.match.CityBlocks.mix;

import dev.deadcraft.server.match.CityBlocks.Face;
import dev.deadcraft.server.match.CityBlocks.Paint;
import dev.deadcraft.server.match.CityBlocks.Stuff;

/** The canal and its bridges, and what's south of them: the market, Hotel Corvane on its square, and the houses round it. */
final class CitySouth {
	private static final int WEST = -67, EAST = 111, DECK = 5, X0 = -20, X1 = 19, Z0 = 66, Z1 = 97;
	private static final Paint WALL = mix(0.2, "deepslate_bricks", "stone_bricks", "cracked_deepslate_bricks", "mossy_stone_bricks"), QUAY = mix(0.3, "stone_bricks", "polished_andesite", "mossy_stone_bricks"),
		PLASTER = mix(0.1, "quartz_bricks", "calcite", "smooth_quartz");
	private static final Stuff STONE = CityHouses.STONE;

	private CitySouth() {}

	static void plan(City c) {
		c.level(WEST, -12, EAST, 11, -6, QUAY);
		c.level(-60, -8, EAST, 7, -8, City.WATERS);
		var h = c.houses;
		h.taken(X0, Z0, X1, Z1, 12);
		h.row(-46, 23, -11, 44, 0, 9, 12, City.RICH);
		h.row(10, 23, 45, 44, 0, 9, 12, City.RICH);
		h.row(-46, 64, -33, 120, 0, 9, 15, City.RICH);
		h.row(32, 64, 45, 120, 0, 9, 15, City.RICH);
		h.row(-46, 128, -5, 167, 0, 9, 15, City.OLD);
		h.row(4, 128, 45, 167, 0, 9, 15, City.OLD);
	}

	/** Its walls, the quays' stairs, and what carries streets over it. */
	static void canal(City c) {
		var b = c.b;
		for (int side = -1; side <= 1; side += 2) {
			int z = side < 0 ? -13 : 12;
			for (int x = WEST; x <= EAST; x++) {
				for (int y = -6; y < 0; y++) b.set(x, y, z, Math.floorMod(x, 8) == 0 ? "polished_deepslate" : WALL.at(x, y, z));
				b.set(x, 0, z, Math.floorMod(x, 8) == 0 ? "polished_deepslate" : STONE.low());
				if (Math.floorMod(x, 16) == 0) b.set(x, 1, z, "lantern");
				if (Math.floorMod(x, 8) == 4) b.set(x, -2, z, City.LAMP);
			}
			// Boats' rings, and bollards along the water.
			for (int x = WEST + 5; x < EAST; x += 11) b.set(x, -3, side < 0 ? -9 : 8, "polished_blackstone_slab[type=bottom]");
			for (int x : new int[] {-44, -18, 40, 70, 104}) {
				// Along the wall, up to the street.
				for (int i = 0; i < 3; i++) for (int w = 0; w < 2; w++) {
					int bz = side < 0 ? -12 + w : 11 - w;
					b.set(x + i, -3 + i, bz, STONE.up(1, 0));
					for (int y = -4; y < -3 + i; y++) b.set(x + i, y, bz, "stone_bricks");
					b.box(x + 3 + w, -4, bz, x + 3 + w, -1, bz, "stone_bricks");
				}
				b.clear(x + 3, 0, z, x + 4, 1, z);
			}
		}
		bridge(b, -60, 10);
		bridge(b, 51, 10);
		bridge(b, 92, 8);
		candlebridge(c);
	}

	/** An ordinary one: up a little, across, and down. */
	private static void bridge(CityBlocks b, int x0, int wide) {
		for (int z = -17; z <= 16; z++) {
			int out = z < 0 ? -z - 1 : z, halves = Math.max(0, Math.min(4, 17 - out)), top = Math.floorDiv(halves, 2);
			for (int x = x0; x < x0 + wide; x++) {
				boolean edge = x == x0 || x == x0 + wide - 1;
				b.clear(x, 0, z, x, 3, z);
				b.set(x, top - 1, z, edge ? "polished_deepslate" : "stone_bricks");
				if (out < 13 && top == 2) b.set(x, 0, z, out > 9 || edge ? "stone_bricks" : null);
				if (halves % 2 != 0) b.set(x, top, z, STONE.low());
				if (edge && halves > 1) b.set(x, top, z, out % 6 == 0 ? "polished_deepslate" : STONE.low());
				if (edge && halves > 1 && out % 12 == 0) b.set(x, top + 1, z, "lantern");
			}
		}
	}

	/** The one in the middle: high, on one arch, with a gate on it. */
	private static void candlebridge(City c) {
		var b = c.b;
		for (int z = -22; z <= 21; z++) {
			int out = z < 0 ? -z - 1 : z, halves = Math.max(0, Math.min(DECK * 2, 22 - out)), top = Math.floorDiv(halves, 2);
			double under = -4 + 7 * Math.sqrt(Math.max(0, 1 - out * out / 144.0));
			for (int x = -8; x <= 7; x++) {
				boolean edge = x == -8 || x == 7;
				b.clear(x, 0, z, x, 4, z);
				for (int y = -6; y < top; y++) if (out >= 12 || y >= under) b.set(x, y, z, edge ? y > under + 1.2 || out >= 12 ? WALL.at(x, y, z) : "polished_blackstone_bricks" : y == top - 1 ? (x + z) % 5 == 0 ? "polished_deepslate" : "deepslate_tiles" : "stone_bricks");
				if (halves % 2 != 0) b.set(x, top, z, CityHouses.TILE.low());
				if (edge && halves > 1) {
					b.set(x, top, z, "polished_blackstone_bricks");
					if (halves == DECK * 2) b.set(x, top + 1, z, out % 4 == 3 ? "candle[candles=" + (1 + out % 4) + ",lit=true]" : out % 8 == 1 ? "lantern" : null);
				}
			}
		}
		// The gate: a passage with rooms over it, and stairs up on both sides.
		int y = DECK, top = y + 9;
		Paint wall = mix(0.15, "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "gilded_blackstone");
		b.box(-8, y, -4, 7, top - 1, 3, wall);
		b.clear(-4, y, -4, 3, y + 5, 3);
		b.clear(-3, y + 6, -4, 2, y + 6, 3);
		for (int side = -1; side <= 1; side += 2) {
			var f = b.new Face(-8, y, -4, 7, 3, 0, side);
			c.eye(f, 7, 8, 3, "shroomlight", "red_nether_bricks");
			for (int u : new int[] {1, 14}) {
				f.set(u, 3, 0, "glass_pane");
				f.set(u, 4, 0, "glass_pane");
				f.box(u, 3, -1, u, 4, -1, City.LAMP);
			}
			// Up on the bridge's edge, 9 steps.
			for (int i = 0; i < 9; i++) for (int w = 0; w < 2; w++) {
				int x = side < 0 ? -8 + w : 7 - w, z = side < 0 ? -13 + i : 12 - i;
				b.set(x, y + i, z, CityHouses.BLACK.up(0, -side));
				for (int d = y; d < y + i; d++) if (d > y + i - 3 || i % 4 == 3) b.set(x, d, z, "polished_blackstone_bricks");
				b.clear(x, y + i + 1, z, x, y + i + 4, z);
			}
		}
		b.box(-8, top - 1, -4, 7, top - 1, 3, "deepslate_tiles");
		for (int x = -8; x <= 7; x++) for (int z = -4; z <= 3; z++) if (x == -8 || x == 7 || z == -4 && x > -7 || z == 3 && x < 6) b.set(x, top, z, CityHouses.BLACK.low());
		for (int i = 0; i < 2; i++) {
			int x = i == 0 ? 6 : -7, z = i == 0 ? -3 : 2;
			b.disc(x, z, 1.5, top, top + 3, wall);
			b.set(x, top + 2, z + (i == 0 ? -1 : 1), City.LAMP);
			b.cone(x, z, 2.2, top + 4, 2, (bx, by, bz) -> "waxed_oxidized_cut_copper");
		}
		b.set(-1, y + 5, 0, "soul_lantern[hanging=true]");
		b.set(-1, y + 6, 0, "polished_blackstone_bricks");
		c.roof("Candlebridge Gate", 0, top, 0, 7);
		c.place("district", 0, DECK, 0, "name", "Candlebridge", "radius", 28);
	}

	static void build(City c) {
		hotel(c);
		square(c);
		c.start(0, 0, 112);
		c.seal(0, 112, -1, 7, 6, 2, "polished_blackstone", "shroomlight");
		c.place("district", 0, 0, 84, "name", "Hotel Corvane", "radius", 48);
		c.place("camp", 0, 0, 55, "strength", 3, "radius", 9, "piece", "Do Not Disturb");
		c.place("camp", -27, 0, 106, "strength", 1, "radius", 8, "piece", "Room Service");
		c.place("camp", 0, -8, 88, "strength", 3, "radius", 8, "piece", "Caution: Wet Floor");
		c.place("camp", 0, 0, 148, "strength", 1, "radius", 8, "piece", "Late Checkout");
		c.place("camp", 0, 0, 32, "strength", 3, "radius", 8, "piece", "The Toll Collector's Trousers");
		c.place("urn", 0, 0, 124);
		c.machine(0, 36, 82);
		c.machine(-14, -8, 90);
	}

	/** Three boxes on one another, each smaller, with light between their ribs. */
	private static void hotel(City c) {
		var b = c.b;
		tier(b, X0, 0, Z0, X1, Z1, 12, true);
		tier(b, X0 + 6, 12, Z0 + 5, X1 - 6, Z1 - 5, 12, false);
		tier(b, X0 + 11, 24, Z0 + 10, X1 - 11, Z1 - 10, 12, false);
		// The hall, open from the square to the yard behind.
		b.clear(X0 + 3, 0, Z0 + 3, X1 - 3, 7, Z1 - 3);
		b.box(X0 + 3, -1, Z0 + 3, X1 - 3, -1, Z1 - 3, (x, y, z) -> (x / 2 + z / 2) % 2 == 0 ? "polished_blackstone" : "calcite");
		b.clear(-4, 0, Z0, 3, 5, Z0 + 2);
		b.clear(-4, 0, Z1 - 2, 3, 5, Z1);
		b.clear(X0, 0, 80, X0 + 2, 3, 82);
		b.clear(X1 - 2, 0, 80, X1, 3, 82);
		for (int x : new int[] {-12, 11}) for (int z = 72; z <= 90; z += 6) {
			b.box(x, 0, z, x, 7, z, "quartz_pillar[axis=y]");
			b.set(x, 6, z, City.LAMP);
		}
		for (int z : new int[] {74, 80}) {
			b.set(-1, 7, z, "iron_chain[axis=y]");
			b.ring(-1, z, 0, 2.3, 6, 6, (x, y, bz) -> (x + bz) % 2 == 0 ? City.LAMP : "waxed_cut_copper_slab[type=top]");
		}
		b.box(8, 0, 84, 9, 0, 91, "dark_oak_planks");
		for (int z = 84; z <= 91; z++) b.set(8, 1, z, "polished_blackstone_slab[type=bottom]");
		c.seal(0, 76, -1, 4, 5, 2, "gilded_blackstone", "crying_obsidian");
		// Down to the baths, in both back corners.
		c.under.stairs(-10, -8, 88, -1, 0, 3, 8, -1);
		c.under.stairs(9, -8, 74, 1, 0, 3, 8, -1);
		// Ways up outside, from roof to roof.
		var east = b.new Face(X0, 0, Z0, X1, Z1, 1, 0);
		c.houses.escape(east, 20, 12, CityHouses.COPPER, "waxed_copper_grate");
		c.houses.escape(b.new Face(X0, 0, Z0, X1, Z1, -1, 0), 3, 12, CityHouses.COPPER, "waxed_copper_grate");
		c.houses.escape(b.new Face(X0 + 6, 12, Z0 + 5, X1 - 6, Z1 - 5, 0, 1), 10, 12, CityHouses.COPPER, "waxed_copper_grate");
		c.houses.escape(b.new Face(X0 + 11, 24, Z0 + 10, X1 - 11, Z1 - 10, -1, 0), 2, 12, CityHouses.COPPER, "waxed_copper_grate");
		// The eye over the door, seen from the bridge, and a mast.
		c.eye(b.new Face(X0 + 6, 12, Z0 + 5, X1 - 6, Z1 - 5, 0, -1), 14, 6, 7, "shroomlight", "purple_concrete");
		for (int h = 36; h < 46; h++) b.set(-1, h, 86, h < 40 ? "waxed_copper_block" : "waxed_lightning_rod[facing=up]");
		for (int i = 0; i < 4; i++) b.set(-1 + (i % 2 * 2 - 1) * (i / 2), 40, 86 + (i % 2 * 2 - 1) * (1 - i / 2), "shroomlight");
		// Pots with little trees on the terraces.
		for (int[] at : new int[][] {{-17, 69}, {16, 69}, {-17, 94}, {16, 94}}) {
			b.box(at[0], 12, at[1], at[0], 12, at[1], "waxed_cut_copper");
			for (int h = 13; h < 16; h++) b.set(at[0], h, at[1], "dark_oak_leaves[persistent=true]");
		}
		c.roof("Hotel terrace", 0, 12, 69, 14);
		c.roof("Hotel Corvane", 0, 36, 79, 8);
		c.roof("Hotel shoulder", 0, 24, 73, 12);
	}

	private static void tier(CityBlocks b, int x0, int y, int z0, int x1, int z1, int high, boolean ground) {
		b.box(x0, y - 1, z0, x1, y + high - 1, z1, PLASTER);
		for (int[] s : CityBlocks.SIDES) {
			var f = b.new Face(x0, y, z0, x1, z1, s[0], s[1]);
			int mid = f.wide / 2;
			for (int u = 0; u < f.wide; u++) {
				int in = Math.min(u, f.wide - 1 - u) % 4;
				boolean dark = CityBlocks.chance(f.x(u, 0) / 2, y, f.z(u, 0) / 2) < 0.35;
				for (int h = ground ? 7 : 1; h < high - 2; h++) {
					if (in == 0) f.set(u, h, 0, "smooth_quartz");
					else if (in == 2) f.set(u, h, 0, h % 4 == 3 ? "waxed_cut_copper" : "polished_blackstone");
					else {
						f.set(u, h, 0, h % 4 == 3 ? "waxed_cut_copper" : "glass_pane");
						if (h % 4 != 3) f.set(u, h, -1, dark || CityBlocks.chance(f.x(u, 0), h / 4, f.z(u, 0)) < 0.25 ? "black_concrete" : City.LAMP);
					}
				}
				f.set(u, high - 2, 0, u % 2 == 0 ? "waxed_copper_block" : "waxed_cut_copper");
				f.set(u, high - 1, 0, "smooth_quartz");
				f.set(u, high, 0, in == 0 ? "waxed_cut_copper" : "smooth_quartz_slab[type=bottom]");
				if (ground) {
					f.set(u, 0, 0, "polished_blackstone");
					f.set(u, 6, 0, u % 4 == 1 ? "shroomlight" : "waxed_copper_block");
					if (in == 2 && Math.abs(u - mid) > 6) for (int h = 1; h < 5; h++) {
						f.set(u, h, 0, "glass_pane");
						f.set(u, h, -1, City.LAMP);
					}
				}
			}
		}
		b.box(x0 + 1, y + high - 1, z0 + 1, x1 - 1, y + high - 1, z1 - 1, (x, h, z) -> (x + z) % 2 == 0 ? "polished_andesite" : "polished_deepslate");
	}

	/** In front of the hotel: a seal, someone in stone, lamps, and stalls towards the bridge. */
	private static void square(City c) {
		var b = c.b;
		c.seal(0, 54, -1, 8, 7, 3, "polished_blackstone", "crying_obsidian");
		for (int side = -1; side <= 1; side += 2) {
			c.statue(side * 20, 0, 54, -side, 0, 7, "polished_blackstone", "shroomlight");
			for (int z = 48; z <= 60; z += 12) c.lamp(side * 12, 0, z);
			// A roof over the hotel's door.
			for (int x = 0; x < 6; x++) for (int d = 1; d <= 3; d++) {
				b.set(side < 0 ? -1 - x : x, 6, Z0 - d, (x + d) % 2 == 0 ? City.LAMP : "waxed_cut_copper");
				b.set(side < 0 ? -1 - x : x, 6, Z1 + d, (x + d) % 2 == 0 ? City.LAMP : "waxed_cut_copper");
			}
		}
		String[] cloth = {"red_wool", "purple_wool", "orange_wool", "green_wool"};
		for (int i = 0; i < 4; i++) {
			int x = i % 2 == 0 ? -9 : 5, z = 24 + i * 5;
			for (int dx = 0; dx < 4; dx++) for (int dz = 0; dz < 3; dz++) b.set(x + dx, 3, z + dz, (dx % 2 == 0 ? cloth[i] : "white_wool") + "_slab[type=bottom]");
			for (int p = 0; p < 4; p++) b.box(x + p % 2 * 3, 0, z + p / 2 * 2, x + p % 2 * 3, 2, z + p / 2 * 2, "dark_oak_fence");
			b.box(x + 1, 0, z + 1, x + 2, 0, z + 1, "spruce_planks");
			b.set(x + 1, 1, z + 1, "candle[candles=3,lit=true]");
			b.set(x + 2, 2, z + 1, "lantern[hanging=true]");
		}
	}
}
