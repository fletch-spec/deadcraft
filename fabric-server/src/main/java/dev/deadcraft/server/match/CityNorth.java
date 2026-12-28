package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.mix;

import dev.deadcraft.server.match.CityBlocks.Face;
import dev.deadcraft.server.match.CityBlocks.Paint;
import dev.deadcraft.server.match.CityBlocks.Stuff;
import java.util.ArrayList;

/** North of the canal: the cathedral on its hill, with a cloister to the west of it, graves to the east, and houses behind. */
final class CityNorth {
	private static final int HILL = 6, AISLE = HILL + 12, ROOF = HILL + 20, BELLS = HILL + 32;
	private static final Paint WALL = mix(0.18, "stone_bricks", "tuff_bricks", "cracked_stone_bricks", "polished_tuff"), DARK = mix(0.15, "deepslate_bricks", "cracked_deepslate_bricks", "polished_deepslate"),
		PAVING = mix(0.4, "polished_andesite", "stone_bricks", "polished_tuff", "andesite"), LAWN = mix(0.3, "pale_moss_block", "moss_block", "rooted_dirt", "podzol");
	private static final Stuff STONE = CityHouses.STONE, TILE = CityHouses.TILE;

	private CityNorth() {}

	static void plan(City c) {
		c.level(-46, -132, 45, -34, HILL * 2, PAVING);
		c.level(25, -112, 45, -50, HILL * 2, LAWN);
		c.level(-42, -98, -29, -66, HILL * 2, LAWN);
		var h = c.houses;
		h.taken(-24, -110, 23, -47, ROOF);
		// Canal street, on both sides of the great stairs.
		h.row(-46, -32, -21, -23, 0, 9, 12, City.OLD);
		h.row(20, -32, 45, -23, 0, 9, 12, City.OLD);
		h.row(-46, -168, -6, -147, 0, 9, 15, City.OLD);
		h.row(5, -168, 45, -147, 0, 9, 15, City.OLD);
	}

	static void build(City c) {
		hill(c);
		cathedral(c);
		cloister(c);
		graves(c);
		c.start(0, HILL, -118);
		c.place("district", 0, HILL, -80, "name", "Cathedral Hill", "radius", 60);
		c.place("camp", 0, HILL, -40, "strength", 3, "radius", 8, "piece", "Thou Shalt Not");
		c.place("camp", 34, HILL, -72, "strength", 2, "radius", 9, "piece", "Gravedigger's Overtime");
		c.place("camp", -36, HILL, -118, "strength", 1, "radius", 9, "piece", "Vow of Silence");
		c.place("camp", 0, -8, -77, "strength", 3, "radius", 9, "piece", "Rude Awakening");
		c.place("urn", 34, HILL, -118);
		c.machine(0, HILL + 1, -93);
		c.machine(-19, BELLS, -53);
	}

	/** The walls that hold the hill up, and the ways onto it. */
	private static void hill(City c) {
		var b = c.b;
		int[][] sides = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
		for (int[] s : sides) {
			var f = b.new Face(-46, 0, -132, 45, -34, s[0], s[1]);
			for (int u = 0; u < f.wide; u++) {
				if (!f.air(u, 2, 1)) continue;
				for (int h = 0; h < HILL; h++) f.set(u, h, 0, u % 7 == 0 ? "polished_deepslate" : h == HILL - 1 ? "stone_bricks" : DARK.at(u, h, s[0]));
				if (u % 7 != 0 && u % 7 != 1 && u % 7 != 6) f.set(u, 2, 0, u % 7 == 3 && u % 2 == 0 ? City.LAMP : "polished_blackstone_bricks");
				if (u % 7 == 0) {
					f.set(u, HILL, 0, "stone_bricks");
					f.set(u, HILL + 1, 0, u % 14 == 0 ? "lantern" : STONE.low());
				} else f.set(u, HILL, 0, STONE.low());
			}
		}
		// The great stairs down to the bridge.
		c.steps(-16, -34, 15, -23, 0, 1, HILL, 0, STONE);
		for (int side = -1; side <= 1; side += 2) {
			int x = side < 0 ? -18 : 16;
			for (int i = 0; i < 12; i += 4) {
				int y = HILL - i / 2;
				b.box(x, 0, -34 + i, x + 1, y, -31 + i, "polished_deepslate");
				b.box(x, y + 1, -34 + i, x + 1, y + 1, -31 + i, TILE.low());
			}
			c.statue(x + (side < 0 ? 0 : 1), HILL, -37, 0, 1, 6, "polished_blackstone", "shroomlight");
		}
		b.clear(-16, HILL, -34, 15, HILL + 1, -34);
		// Along the walls, west, east and north.
		for (int side = -1; side <= 1; side += 2) {
			int x = side < 0 ? -47 : 46;
			for (int z : new int[] {-62, -104}) {
				c.flight(side < 0 ? x : x + 2, 0, z, 0, -1, 3, HILL, 0, STONE, DARK);
				b.box(side < 0 ? x - 2 : x, 0, z - HILL - 2, side < 0 ? x : x + 2, HILL - 1, z - HILL, DARK);
				b.clear(side < 0 ? -46 : 45, HILL, z - HILL - 2, side < 0 ? -46 : 45, HILL + 1, z - HILL);
			}
		}
		c.flight(3, 0, -138, 0, 1, 8, HILL, 0, STONE, DARK);
		b.clear(-4, HILL, -132, 3, HILL + 1, -132);
		c.seal(0, -41, HILL - 1, 6, 7, 2, "polished_blackstone", "gilded_blackstone");
	}

	private static void pointed(City c, Face f, int u, int h, int wide, int high, int d, String light, String... glass) {
		int half = wide / 2;
		for (int a = -half; a <= half; a++) for (int up = 0; up < high; up++) {
			// Narrower at the top, for a pointed arch.
			if (up > high - 1 - half && Math.abs(a) > high - 1 - up) continue;
			boolean lead = up % 4 == 3 || wide > 3 && a == 0 && up < high - half;
			f.set(u + a, h + up, d, lead ? "iron_bars" : glass[(int) (CityBlocks.chance(u + a, h + up, 5) * glass.length)]);
			if (light != null) f.set(u + a, h + up, d - 1, light);
		}
	}

	private static void cathedral(City c) {
		var b = c.b;
		String[] colours = {"purple_stained_glass", "magenta_stained_glass", "blue_stained_glass", "red_stained_glass", "orange_stained_glass"};
		// Floor, walls, aisles, nave.
		b.box(-22, HILL - 1, -100, 21, HILL - 1, -50, (x, y, z) -> Math.floorMod(x, 4) < 2 == Math.floorMod(z, 4) < 2 ? "polished_blackstone" : "polished_andesite");
		b.walls(-22, HILL, -99, 21, AISLE - 1, -50, 1, WALL);
		b.box(-21, AISLE - 1, -98, 20, AISLE - 1, -51, "deepslate_tiles");
		b.walls(-14, HILL, -99, 13, ROOF - 1, -50, 1, WALL);
		b.clear(-13, HILL, -98, 12, ROOF - 2, -51);
		b.box(-14, ROOF - 1, -99, 13, ROOF - 1, -50, mix(0.3, "deepslate_tiles", "polished_deepslate", "cracked_deepslate_tiles"));
		// Between nave and aisles: piers and arches; above them the great windows.
		for (int side = -1; side <= 1; side += 2) {
			var nave = b.new Face(-14, HILL, -99, 13, -50, side, 0);
			var aisle = b.new Face(-22, HILL, -99, 21, -50, side, 0);
			for (int i = 0; i < 6; i++) {
				int u = 4 + i * 8, at = side < 0 ? u : nave.wide - 1 - u;
				for (int a = -3; a <= 3; a++) for (int up = 0; up < 9; up++) if (up < 9 - Math.max(0, Math.abs(a) - 1)) nave.set(at + a, up, 0, null);
				pointed(c, nave, at, 13, 5, 6, 0, null, colours);
				if (i != 3) pointed(c, aisle, at, 3, 3, 7, 0, null, colours);
				else {
					// A door in each side.
					aisle.box(at - 1, 0, 0, at + 1, 3, 0, null);
					aisle.set(at - 2, 2, 1, "soul_wall_torch[facing=" + aisle.facing() + "]");
					aisle.set(at + 2, 2, 1, "soul_wall_torch[facing=" + aisle.facing() + "]");
				}
			}
			// Buttresses: a pier for each, and a stair in the air from the aisle's edge up to the nave's roof.
			for (int i = 0; i <= 6; i++) {
				int z = -99 + i * 8 + (i == 6 ? 0 : 0), x = side < 0 ? -24 : 22;
				if (i > 0) {
					b.box(x, HILL, z, x + 1, AISLE, z, "tuff_bricks");
					b.set(x, AISLE + 1, z, "chiseled_tuff_bricks");
					b.set(x + 1, AISLE + 1, z, "chiseled_tuff_bricks");
					b.set(side < 0 ? x + 1 : x, AISLE + 2, z, "lantern");
				}
				if (i < 1 || i > 5) continue;
				for (int s = 0; s < 7; s++) for (int w = 0; w < 2; w++) {
					int bx = side < 0 ? -21 + s : 20 - s;
					b.set(bx, AISLE + s, z + w, STONE.up(-side, 0));
					b.set(bx, AISLE + s - 1, z + w, s == 0 ? "deepslate_tiles" : STONE.under(side, 0));
				}
			}
			// Stairs outside, from the hill onto the aisle's roof.
			int x = side < 0 ? -25 : 26;
			for (int i = 0; i < 12; i++) for (int w = 0; w < 3; w++) {
				int bx = (side < 0 ? -27 : 24) + w, z = -61 - i;
				b.set(bx, HILL + i, z, STONE.up(0, -1));
				for (int y = HILL; y < HILL + i; y++) if (i % 6 == 0 || y > HILL + i - 3) b.set(bx, y, z, WALL.at(bx, y, z));
			}
			b.box(side < 0 ? -27 : 22, AISLE - 1, -76, side < 0 ? -23 : 26, AISLE - 1, -73, "stone_bricks");
			for (int z = -76; z <= -73; z += 3) b.box(side < 0 ? -27 : 26, HILL, z, side < 0 ? -27 : 26, AISLE - 2, z, "tuff_bricks");
			// The aisles' roof edge.
			for (int z = -99; z <= -50; z++) if (z < -76 || z > -73) b.set(side < 0 ? -22 : 21, AISLE, z, STONE.low());
		}
		apse(c, colours);
		towers(c, colours);
		inside(c);
		// The roof: a low edge, and pinnacles outside the square.
		for (int x = -14; x <= 13; x++) for (int z = -99; z <= -58; z++) {
			if (x != -14 && x != 13) continue;
			b.set(x, ROOF, z, Math.floorMod(z + 99, 8) == 4 ? "stone_bricks" : STONE.low());
			if (Math.floorMod(z + 99, 8) == 4) {
				b.set(x, ROOF + 1, z, "stone_brick_wall");
				b.set(x, ROOF + 2, z, "stone_brick_wall");
				b.set(x, ROOF + 3, z, "soul_lantern");
			}
		}
		c.seal(0, -80, ROOF - 1, 11, 6, 2, "polished_blackstone", "crying_obsidian");
		c.place("boss", 0, ROOF, -80, "name", "wither", "half", 12, "high", 12);
		c.roof("Cathedral roof", 0, ROOF, -66, 16);
	}

	private static void apse(City c, String[] colours) {
		var b = c.b;
		double cx = -0.5, cz = -99, r = 13.4;
		for (int x = -14; x <= 13; x++) for (int z = -113; z < -99; z++) {
			double d = Math.hypot(x - cx, z - cz);
			if (d > r) continue;
			b.set(x, HILL - 1, z, "polished_blackstone");
			boolean wall = d > r - 1.2;
			for (int y = HILL; y < ROOF; y++) {
				double turn = Math.toDegrees(Math.atan2(z - cz, x - cx));
				boolean window = Math.abs(Math.floorMod(Math.round(turn), 36) - 18) < 6 && (y >= HILL + 3 && y < HILL + 9 || y >= HILL + 12 && y < HILL + 18);
				if (wall) b.set(x, y, z, window ? colours[(int) (CityBlocks.chance(x, y, z) * colours.length)] : WALL.at(x, y, z));
				else b.set(x, y, z, y == ROOF - 1 ? "deepslate_tiles" : null);
			}
		}
		b.clear(-12, HILL, -99, 11, ROOF - 3, -99);
		// Its roof, behind the nave's: a steep half cone.
		for (int up = 0; up < 15; up++) {
			double at = 13 - up * 0.9;
			for (int x = -14; x <= 13; x++) for (int z = -113; z <= -100; z++) if (Math.hypot(x - cx, z - cz) <= at) b.set(x, ROOF + up, z, "waxed_oxidized_cut_copper");
		}
		b.set(-1, ROOF + 15, -100, "waxed_lightning_rod[facing=up]");
	}

	private static void towers(City c, String[] colours) {
		var b = c.b;
		for (int side = -1; side <= 1; side += 2) {
			boolean whole = side < 0;
			int x0 = whole ? -25 : 13, x1 = x0 + 11, z0 = -58, z1 = -47, top = whole ? BELLS : HILL + 26;
			b.box(x0, HILL - 1, z0, x1, top - 1, z1, WALL);
			for (int[] s : CityBlocks.SIDES) {
				var f = b.new Face(x0, HILL, z0, x1, z1, s[0], s[1]);
				for (int u : new int[] {0, 11}) for (int h = 0; h < top - HILL; h++) f.set(u, h, 0, h % 6 == 5 ? "chiseled_stone_bricks" : "polished_tuff");
				for (int h = 11; h < top - HILL; h += 8) f.box(1, h, 0, 10, h, 0, "chiseled_tuff_bricks");
				for (int h = 13; h + 6 < top - HILL; h += 8) for (int u : new int[] {3, 8}) if (f.air(u, h, 1) && f.air(u, h + 5, 1)) pointed(c, f, u, h, 3, 6, 0, h % 16 == 13 ? "pearlescent_froglight" : City.LAMP, "purple_stained_glass", "purple_stained_glass", "blue_stained_glass");
			}
			if (whole) {
				// The bells, open on all sides, and the spire over them.
				b.box(x0, top - 1, z0, x1, top - 1, z1, "deepslate_tiles");
				for (int i = 0; i < 4; i++) {
					int x = i % 2 == 0 ? x0 : x1 - 1, z = i / 2 == 0 ? z0 : z1 - 1;
					b.box(x, top, z, x + 1, top + 6, z + 1, "tuff_bricks");
					b.cone(x + 0.5, z + 0.5, 1.6, top + 9, 2.5, (bx, by, bz) -> "waxed_oxidized_cut_copper");
				}
				b.box(x0, top + 7, z0, x1, top + 8, z1, "tuff_bricks");
				for (int up = 0; up < 15; up++) {
					int in = (int) (up / 2.6);
					if (x0 + 1 + in > x1 - 1 - in) break;
					b.box(x0 + 1 + in, top + 9 + up, z0 + 1 + in, x1 - 1 - in, top + 9 + up, z1 - 1 - in, "waxed_oxidized_cut_copper");
				}
				b.box(-20, top + 5, -53, -19, top + 6, -52, "stripped_dark_oak_log[axis=y]");
				b.box(-21, top + 3, -54, -18, top + 4, -51, "waxed_copper_block");
				b.set(-20, top + 2, -53, "waxed_cut_copper");
				for (int x = x0 + 2; x < x1 - 1; x++) for (int z : new int[] {z0, z1}) b.set(x, top, z, STONE.low());
				c.roof("Bell tower", -20, top, -53, 8);
			} else {
				// Its upper half fell long ago, and something lives in what's left.
				for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
					boolean rim = x == x0 || x == x1 || z == z0 || z == z1;
					int high = rim ? (int) (CityBlocks.chance(x / 2, 8, z / 2) * 5) : 0;
					if (x > x0 + 4 && x < x1 - 3) high = 0;
					for (int h = 0; h < high; h++) b.set(x, top + h, z, WALL.at(x, h, z));
					if (!rim && CityBlocks.chance(x, 5, z) < 0.12) b.set(x, top - 1, z, "crying_obsidian");
				}
				c.roof("Broken tower", 18, top, -53, 8);
			}
			// Outside stairs, from the nave's roof.
			var back = b.new Face(x0, ROOF, z0, x1, z1, 0, -1);
			int high = top - ROOF;
			back.box(0, 0, 1, 11, high + 2, 2, null);
			if (whole) c.houses.escape(back, 0, high, STONE, "waxed_oxidized_copper_grate");
			else c.houses.escape(back, 3, high, STONE, "waxed_oxidized_copper_grate");
		}
		// The front between them: three doors, a round window, a gable.
		b.box(-13, HILL, -51, 12, ROOF - 1, -49, WALL);
		var f = b.new Face(-13, HILL, -51, 12, -49, 0, 1);
		for (int door = 0; door < 3; door++) {
			int u = 4 + door * 9 - (door > 1 ? 1 : 0) - (door == 0 ? 0 : 0), half = door == 1 ? 3 : 2, high = door == 1 ? 9 : 7;
			for (int a = -half - (door == 1 ? 0 : 0); a <= half; a++) for (int h = 0; h < high; h++) {
				if (h > high - 1 - half && Math.abs(a) > high - 1 - h) continue;
				f.box(u + a, h, -2, u + a, h, 0, null);
				b.clear(f.x(u + a, -3), HILL + h, f.z(u + a, -3), f.x(u + a, -3), HILL + h, f.z(u + a, -3));
			}
		}
		for (int a = -6; a <= 6; a++) for (int h = -6; h <= 6; h++) {
			double d = Math.hypot(a, h), turn = Math.toDegrees(Math.atan2(h, a));
			if (d > 5.8) continue;
			boolean spoke = d > 1.6 && Math.abs(Math.floorMod(Math.round(turn), 45) - 22) > 18 && d < 5;
			f.set(12 + a, 14 + h, 0, d > 4.8 ? "chiseled_tuff_bricks" : spoke ? "polished_blackstone" : d < 1.6 ? "red_stained_glass" : colours[Math.floorMod(Math.round(turn / 45f), 5)]);
			f.set(12 + a, 14 + h, -1, d > 4.8 ? "stone_bricks" : City.LAMP);
			f.set(12 + a, 14 + h, -2, d > 4.8 ? "stone_bricks" : "polished_blackstone");
		}
		for (int i = 0; i < 9; i++) for (int u = i; u < 26 - i; u++) for (int d = -2; d <= 0; d++) f.set(u, 20 + i, d, u == i || u == 25 - i ? "chiseled_tuff_bricks" : WALL.at(u, i, d));
		// Down the gable's back onto the roof.
		c.eye(f, 12, 23, 4, "shroomlight", "red_stained_glass");
	}

	private static void inside(City c) {
		var b = c.b;
		for (int z = -90; z <= -58; z += 8) for (int side = -1; side <= 1; side += 2) {
			int x = side < 0 ? -11 : 10;
			// Pews, with a way down the middle and along the sides.
			if (z > -86 && z < -60) for (int i = 0; i < 2; i++) for (int a = 0; a < 5; a++) b.set(side < 0 ? -8 + a : 3 + a, HILL, z + i * 4, CityHouses.OAK.up(0, 1));
		}
		for (int z = -92; z <= -60; z += 8) for (int x : new int[] {-1}) {
			for (int h = 13; h < 19; h++) b.set(x, HILL + h, z, "iron_chain[axis=y]");
			b.ring(x, z, 1.6, 2.6, HILL + 12, HILL + 12, (bx, by, bz) -> "waxed_cut_copper_slab[type=top]");
			b.ring(x, z, 1.9, 2.6, HILL + 13, HILL + 13, (bx, by, bz) -> CityBlocks.chance(bx, by, bz) < 0.7 ? "candle[candles=4,lit=true]" : null);
			b.set(x, HILL + 12, z, City.LAMP);
		}
		for (int x : new int[] {-18, 17}) for (int z = -94; z <= -58; z += 8) {
			b.set(x, AISLE - 2, z, "iron_chain[axis=y]");
			b.set(x, AISLE - 3, z, "soul_lantern[hanging=true]");
		}
		// The altar.
		b.box(-7, HILL, -97, 6, HILL, -92, "polished_blackstone_bricks");
		for (int x = -7; x <= 6; x++) b.set(x, HILL, -91, CityHouses.BLACK.up(0, -1));
		b.box(-2, HILL + 1, -96, 1, HILL + 1, -95, "chiseled_polished_blackstone");
		for (int x : new int[] {-2, 1}) b.set(x, HILL + 2, -95, "candle[candles=4,lit=true]");
		c.statue(-1, HILL, -106, 0, 1, 10, "polished_blackstone", "shroomlight");
		// Down to the crypt, at the end of each aisle.
		for (int side = -1; side <= 1; side += 2) c.under.stairs(side < 0 ? -18 : 20, -8, -76, 0, -1, 3, 14, HILL - 1);
		for (int side = -1; side <= 1; side += 2) c.under.room(side < 0 ? -20 : 14, -8, -78, side < 0 ? -14 : 20, -73, 4);
	}

	/** A walk with arches round a garden. */
	private static void cloister(City c) {
		var b = c.b;
		int x0 = -44, z0 = -100, x1 = -29, z1 = -66;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			int in = Math.min(Math.min(x - x0, x1 - x), Math.min(z - z0, z1 - z));
			if (in > 3) continue;
			boolean post = in == 3 && (Math.floorMod(x - x0, 3) == 0 && Math.floorMod(z - z0, 3) != 1 || Math.floorMod(z - z0, 4) == 3), corner = in == 0 && Math.floorMod(x + z, 5) == 0;
			b.set(x, HILL - 1, z, (x + z) % 2 == 0 ? "polished_andesite" : "polished_deepslate");
			for (int h = 0; h < 5; h++) if (h == 4 || post || corner) b.set(x, HILL + h, z, h == 4 ? "stone_bricks" : post ? "polished_tuff" : "tuff_bricks");
			b.set(x, HILL + 5, z, in == 0 || in == 3 ? TILE.low() : null);
			if (in == 1 && Math.floorMod(x + z, 9) == 0) b.set(x, HILL + 3, z, "lantern[hanging=true]");
		}
		c.tree(-37, HILL, -83, 0);
		c.seal(-37, -83, HILL - 1, 4, 5, 2, "smooth_basalt", "crying_obsidian");
		b.set(-37, HILL - 1, -83, "rooted_dirt");
		// Boxes to its roof.
		b.box(-28, HILL, -84, -28, HILL + 1, -81, "spruce_planks");
		b.box(-28, HILL, -80, -28, HILL, -79, "spruce_planks");
		c.roof("Cloister", -43, HILL + 5, -82, 8);
	}

	private static void graves(City c) {
		var b = c.b;
		var trees = new ArrayList<int[]>();
		for (int z = -108; z <= -54; z += 5) for (int x = 29; x <= 43; x += 4) {
			double what = CityBlocks.chance(x, 2, z);
			if (Math.hypot(x - 34, z + 72) < 6 || z > -106 && z < -90 && x > 30) continue;
			if (what < 0.2) trees.add(new int[] {x, z});
			else if (what < 0.8) {
				b.set(x, HILL, z, what < 0.4 ? "chiseled_deepslate" : what < 0.6 ? "mossy_cobblestone" : "polished_tuff");
				if (what > 0.35) b.set(x, HILL + 1, z, "polished_deepslate_slab[type=bottom]");
				b.set(x, HILL - 1, z + 1, "rooted_dirt");
				if (what > 0.7) b.set(x, HILL, z + 1, "candle[candles=2,lit=true]");
			}
		}
		for (int[] t : trees) c.tree(t[0], HILL, t[1], 0);
		// A family's house of the dead, with a way round it and steps up its back.
		b.box(32, HILL, -103, 42, HILL + 5, -93, DARK);
		b.box(31, HILL + 6, -104, 43, HILL + 6, -92, TILE.low());
		b.box(34, HILL + 6, -101, 40, HILL + 7, -95, "deepslate_tiles");
		var f = b.new Face(32, HILL, -103, 42, -93, 0, 1);
		f.box(4, 0, -4, 6, 3, 0, null);
		f.box(4, 0, -4, 6, 0, -4, "chiseled_deepslate");
		f.set(5, 1, -4, "candle[candles=4,lit=true]");
		for (int u : new int[] {1, 9}) f.box(u, 0, 1, u, 5, 1, "polished_deepslate");
		b.box(32, HILL, -106, 34, HILL + 1, -104, DARK);
		b.box(35, HILL, -106, 36, HILL + 3, -104, DARK);
		c.roof("House of the Dead", 37, HILL + 8, -98, 6);
	}
}
