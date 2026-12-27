package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.chance;

/**
 * The glow of a city at night: Minecraft's invisible light blocks, dim, a few above each street, square and roof and up the walls, so that what's between the
 * lamps can be seen and nobody fights in the dark. Lamps and windows stay the brightest.
 */
final class CityLight {
	/** Blocks between them, along the ground and up a wall, and how high over the ground the first ones hang: over every head. */
	private static final int APART = 7, UP = 8, OVER = 4, APART_BELOW = 4;
	private static final int[] STREET = {13, 11, 9, 8, 7, 7}, BELOW = {14, 11};

	private CityLight() {}

	static void shine(CityBlocks b, int half) {
		shine(b, half, APART, STREET, -4, CityBlocks.TOP - 1);
		// Closer together in the narrow tunnels, where the stone is dark.
		shine(b, half, APART_BELOW, BELOW, CityBlocks.BOTTOM + 1, -5);
	}

	private static void shine(CityBlocks b, int half, int apart, int[] levels, int from, int to) {
		for (int gx = -half + 3; gx < half - 2; gx += apart) for (int gz = -half + 3; gz < half - 2; gz += apart) {
			int x = Math.min(half - 2, gx + (int) (chance(gx, 21, gz) * 4)), z = Math.min(half - 2, gz + (int) (chance(gz, 22, gx) * 4));
			for (int y = from; y < to; y++) {
				if (b.air(x, y, z) || !b.air(x, y + 1, z)) continue;
				int free = 0;
				while (y + 1 + free < CityBlocks.TOP && b.air(x, y + 1 + free, z)) free++;
				for (int i = 0; i < levels.length; i++) {
					// Under a low ceiling, right below it.
					int at = y + Math.min(1 + OVER, free) + i * UP;
					if (free < 3 || at - y > free) break;
					// Higher ones only where there's a wall to see by them.
					if (i == 0 || wall(b, x, at, z)) b.set(x, at, z, "light[level=" + levels[i] + "]");
				}
				y += free;
			}
		}
	}

	private static boolean wall(CityBlocks b, int x, int y, int z) {
		for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int r = 1; r <= 5; r++) if (!b.air(x + s[0] * r, y, z + s[1] * r)) return true;
		return false;
	}

	static boolean is(String block) {
		return block != null && block.startsWith("light[");
	}
}
