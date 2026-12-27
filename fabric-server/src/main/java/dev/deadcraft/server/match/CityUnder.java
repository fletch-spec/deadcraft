package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.HALF;
import static dev.deadcraft.server.match.CityBlocks.mix;

import dev.deadcraft.server.match.CityBlocks.Paint;
import java.util.BitSet;

/** The Undertow, under the {@link City}: a chamber below Candlebridge, and tunnels from it to every part of the city. */
final class CityUnder {
	/** The chamber's floor, and half its width. */
	static final int DEEP = -16, ROOM = 14;
	private static final Paint WALL = mix(0.3, "deepslate_bricks", "cracked_deepslate_bricks", "deepslate_tiles", "polished_deepslate"), FLOOR = mix(0.35, "deepslate_tiles", "cracked_deepslate_tiles", "polished_blackstone_bricks", "cobbled_deepslate"),
		CEILING = mix(0.3, "deepslate_tiles", "deepslate_bricks", "smooth_basalt");

	private final City c;
	private final CityBlocks b;
	/** What's been dug out: no wall goes there any more. */
	private final BitSet dug = new BitSet();

	CityUnder(City c) {
		this.c = c;
		b = c.b;
	}

	private static int index(int x, int y, int z) {
		return ((y + 40) * 400 + z + 200) * 400 + x + 200;
	}

	private void wall(int x, int y, int z, Paint paint) {
		// The streets stay as they are.
		if (!dug.get(index(x, y, z)) && y < Math.floorDiv(c.level(x, z), 2) - 1) b.set(x, y, z, paint.at(x, y, z));
	}

	private void dig(int x, int y, int z) {
		dug.set(index(x, y, z));
		b.set(x, y, z, null);
	}

	/** A room from its floor up, with walls, floor and ceiling round it where nothing else has been dug. */
	void room(int x0, int y, int z0, int x1, int z1, int high) {
		for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) for (int up = -2; up <= high; up++) {
			boolean in = x >= x0 && x <= x1 && z >= z0 && z <= z1;
			if (in && up >= 0 && up < high) dig(x, y + up, z);
			else wall(x, y + up, z, up < 0 ? FLOOR : up == high ? CEILING : WALL);
		}
	}

	/**
	 * A tunnel straight on for {@code far} blocks from (x, z), its floor going evenly from {@code y0} to {@code y1}; {@code wide} an odd number.
	 * {@code ribs}: an arch and a lamp every so many blocks, or 0.
	 */
	void tunnel(int x, int z, int dx, int dz, int far, int y0, int y1, int wide, int high, int ribs) {
		int half = wide / 2;
		for (int i = 0; i < far; i++) {
			int halves = (int) Math.round(2 * (y0 + (y1 - y0) * (i + 0.5) / far)), y = Math.floorDiv(halves, 2);
			boolean rib = ribs > 0 && i % ribs == ribs / 2;
			for (int a = -half - 1; a <= half + 1; a++) for (int up = -2; up <= high + 1; up++) {
				int bx = x + dx * i - dz * a, bz = z + dz * i + dx * a;
				// The ceiling is lower at the sides.
				boolean in = Math.abs(a) <= half && up >= 0 && up < (Math.abs(a) == half ? high - 1 : high);
				if (in) {
					dig(bx, y + up, bz);
					if (rib && (Math.abs(a) == half || up == high - 1)) b.set(bx, y + up, bz, up == high - 1 && a == 0 ? "ochre_froglight" : up < high - 1 && Math.abs(a) == half ? "polished_blackstone_bricks" : "polished_blackstone_bricks");
				} else wall(bx, y + up, bz, up < 0 ? FLOOR : up >= high - 1 ? CEILING : WALL);
				if (up == 0 && halves % 2 != 0 && Math.abs(a) <= half && b.air(bx, y, bz)) b.set(bx, y, bz, "deepslate_tile_slab[type=bottom]");
			}
		}
	}

	/** Stairs up, one for each block along, {@code wide} to the right of the way up, with a ceiling as long as they're under ground. */
	void stairs(int x, int y, int z, int dx, int dz, int wide, int high, int roofed) {
		for (int i = 0; i < high; i++) for (int w = -1; w <= wide; w++) {
			int bx = x + dx * i - dz * w, bz = z + dz * i + dx * w;
			boolean in = w >= 0 && w < wide;
			for (int up = -2; up <= 5; up++) {
				int by = y + i + up;
				if (by >= roofed && !(in && up <= 0)) {
					if (in) dig(bx, by, bz);
					continue;
				}
				if (in && up == 0) {
					dig(bx, by, bz);
					b.set(bx, by, bz, CityHouses.TILE.up(dx, dz));
				} else if (in && up > 0 && up < 5) dig(bx, by, bz);
				else wall(bx, by, bz, up < 0 ? FLOOR : WALL);
			}
		}
	}

	void lantern(int x, int y, int z, boolean soul) {
		b.set(x, y, z, (soul ? "soul_lantern" : "lantern") + "[hanging=true]");
	}

	void build() {
		chamber();
		// North, to the crypt under the cathedral.
		tunnel(0, -ROOM - 1, 0, -1, 48, DEEP, -8, 7, 6, 8);
		// South, to the baths under the hotel.
		tunnel(-1, ROOM, 0, 1, 50, DEEP, -8, 7, 6, 8);
		// West, on to the theatre and the park.
		tunnel(-ROOM - 1, 0, -1, 0, 84, DEEP, -9, 7, 6, 8);
		room(-107, -9, -5, -98, 5, 7);
		tunnel(-102, -6, 0, -1, 62, -9, -6, 5, 5, 8);
		tunnel(-102, 6, 0, 1, 28, -9, -7, 5, 5, 8);
		stairs(-104, -7, 34, 0, 1, 5, 7, -1);
		// East, under the canal to the harbour and the yard.
		tunnel(ROOM, 0, 1, 0, 70, DEEP, -13, 7, 5, 8);
		room(84, -13, -5, 95, 5, 5);
		tunnel(90, -6, 0, -1, 32, -13, -7, 5, 5, 8);
		stairs(88, -7, -38, 0, -1, 5, 7, -1);
		tunnel(90, 6, 0, 1, 40, -13, -7, 5, 5, 8);
		room(80, -7, 46, 100, 56, 5);
		stairs(84, -7, 57, 0, 1, 5, 7, -1);
		// From the quays straight down into the chamber.
		for (int side = -1; side <= 1; side += 2) {
			int z = side < 0 ? -17 : 16, x = side < 0 ? 30 : -31;
			room(Math.min(x, x - side * 4), -5, Math.min(z, side < 0 ? -19 : 13), Math.max(x, x - side * 4), Math.max(z, side < 0 ? -14 : 18), 4);
			// In from the quay, two steps down.
			for (int a = 0; a < 5; a++) {
				int at = x - side * a, wall = side < 0 ? -13 : 12;
				dig(at, -3, wall);
				dig(at, -2, wall);
				b.set(at, -5, wall + side, "deepslate_tiles");
				b.set(at, -4, wall + side, CityHouses.TILE.up(0, -side));
				b.set(at, -5, wall + 2 * side, CityHouses.TILE.up(0, -side));
			}
			stairs(x + side * 11, DEEP, z + side, -side, 0, 3, 11, 99);
			room(side < 0 ? 10 : -19, DEEP, z - 2, side < 0 ? 18 : -11, z + 2, 5);
			room(side < 0 ? 10 : -13, DEEP, side < 0 ? -16 : 13, side < 0 ? 12 : -11, side < 0 ? -14 : 15, 5);
		}
		crypt();
		baths();
		lights();
		fill();
	}

	/** Earth between what's dug and the streets, so there's no hollow to get stuck in. */
	private void fill() {
		for (int x = -HALF + 1; x < HALF - 1; x++) for (int z = -HALF + 1; z < HALF - 1; z++) {
			int low = 99;
			for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = DEEP - 1; y < low && y < 0; y++) if (dug.get(index(x + dx, y, z + dz))) low = y;
			for (int y = low - 1; y < Math.floorDiv(c.level(x, z), 2) - 1; y++) if (!dug.get(index(x, y, z))) b.add(x, y, z, "deepslate");
		}
	}

	private void chamber() {
		room(-ROOM, DEEP, -ROOM, ROOM - 1, ROOM - 1, 9);
		// Piers along the walls, so the square itself stays free.
		for (int i = -1; i <= 1; i += 2) for (int a = -10; a <= 9; a += 19) for (int up = 0; up < 9; up++) for (int w = 0; w < 2; w++) {
			b.set(i < 0 ? -ROOM : ROOM - 1, DEEP + up, a - (a < 0 ? w : -w), up % 4 == 3 ? "polished_blackstone" : "polished_blackstone_bricks");
			b.set(a - (a < 0 ? w : -w), DEEP + up, i < 0 ? -ROOM : ROOM - 1, up % 4 == 3 ? "polished_blackstone" : "polished_blackstone_bricks");
		}
		for (int x = -ROOM; x < ROOM; x++) for (int z = -ROOM; z < ROOM; z++) {
			double d = Math.hypot(x + 0.5, z + 0.5);
			if (d < 13 && CityBlocks.chance(x, 1, z) < 0.55 - d * 0.03) b.set(x, DEEP - 1, z, "sculk");
			// A vault: lower towards the corners.
			if (d > 16.5) b.set(x, DEEP + 8, z, "deepslate_tiles");
		}
		c.seal(0, 0, DEEP - 1, 11, 7, 3, "crying_obsidian", "amethyst_block");
		for (int i = 0; i < 8; i++) {
			double a = Math.toRadians(45 * i + 22.5);
			int x = (int) Math.round(9 * Math.cos(a)), z = (int) Math.round(9 * Math.sin(a));
			b.set(x, DEEP + 8, z, "iron_chain[axis=y]");
			lantern(x, DEEP + 7, z, true);
		}
		c.place("boss", 0, DEEP, 0, "name", "warden", "half", 12, "high", 8);
		c.place("district", 0, DEEP, 0, "name", "The Undertow", "radius", 40);
	}

	private void crypt() {
		int y = -8;
		room(-13, y, -91, 12, -63, 7);
		for (int x : new int[] {-8, 7}) for (int z = -86; z <= -66; z += 5) {
			b.box(x, y, z, x, y + 6, z, "polished_blackstone_bricks");
			b.set(x, y, z - 1, CityHouses.BLACK.up(0, 1));
			b.set(x, y, z + 1, CityHouses.BLACK.up(0, -1));
		}
		// The dead lie along the sides.
		for (int z = -83; z <= -66; z += 5) for (int side = -1; side <= 1; side += 2) {
			int x = side < 0 ? -11 : 10;
			b.box(x, y, z, x + 1, y, z + 2, "chiseled_deepslate");
			for (int i = 0; i < 3; i++) for (int w = 0; w < 2; w++) b.set(x + w, y + 1, z + i, "polished_deepslate_slab[type=bottom]");
			b.set(x, y + 2, z + 1, null);
		}
		c.seal(0, -77, y - 1, 6, 5, 2, "gilded_blackstone", "crying_obsidian");
		for (int x = -4; x <= 3; x += 7) for (int z = -84; z <= -70; z += 7) lantern(x, y + 6, z, z == -77);
	}

	private void baths() {
		int y = -8;
		room(-18, y, 64, 17, 92, 6);
		for (int x = -18; x <= 17; x++) for (int z = 64; z <= 92; z++) b.set(x, y - 1, z, (x + z) % 2 == 0 ? "dark_prismarine" : "polished_diorite");
		// The pool is empty: something has drawn on its bottom.
		for (int x = -10; x <= 9; x++) for (int z = 70; z <= 81; z++) {
			dig(x, y - 1, z);
			b.set(x, y - 2, z, "prismarine_bricks");
			b.set(x, y - 3, z, "deepslate_tiles");
			if (x == -10 || x == 9 || z == 70 || z == 81) b.set(x, y - 1, z, "prismarine_slab[type=bottom]");
		}
		c.seal(0, 76, y - 2, 5, 5, 2, "red_nether_bricks", "crying_obsidian");
		for (int x = -14; x <= 13; x += 9) for (int z : new int[] {67, 85}) b.box(x, y, z, x, y + 5, z, "quartz_pillar[axis=y]");
		for (int x = -9; x <= 8; x += 17) for (int z = 72; z <= 80; z += 8) lantern(x, y + 5, z, false);
	}

	/** Candles and lanterns, so nobody has to feel their way. */
	private void lights() {
		int[][] halls = {{-103, -9, 0}, {89, -13, 0}, {85, -7, 51}, {95, -7, 51}, {28, -3, -16}, {-29, -3, 15}, {13, DEEP, -17}, {-14, DEEP, 17}, {-103, -9, -4}, {90, -13, 4}};
		for (int[] h : halls) {
			int up = 0;
			while (up < 9 && b.air(h[0], h[1] + up, h[2])) up++;
			if (up > 2) lantern(h[0], h[1] + up - 1, h[2], CityBlocks.chance(h[0], 0, h[2]) < 0.3);
		}
	}

	/** Whether that's under the streets. */
	static boolean below(int y) {
		return y < -5;
	}

	/** Whether anything has been dug there. */
	boolean open(int x, int y, int z) {
		return Math.abs(x) < HALF && Math.abs(z) < HALF && y > -40 && y < 100 && dug.get(index(x, y, z));
	}
}
