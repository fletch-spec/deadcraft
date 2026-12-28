package dev.deadcraft.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SmallMapTest {
	/** Tab leaves 10 to 15% of the screen free over and under the map, the table is beside it, and nothing hangs out. On a very narrow screen the map gives way. */
	@Test
	void theMapAndTheTableFit() {
		int[][] screens = {{640, 360}, {860, 360}, {480, 270}, {427, 240}, {320, 240}, {960, 540}, {512, 384}};
		for (var s : screens) for (int[] map : new int[][] {{336, 336}, {200, 336}, {336, 200}}) for (boolean rows : new boolean[] {true, false}) {
			var p = SmallMap.place(s[0], s[1], map[0], map[1], rows);
			String what = s[0] + "x" + s[1] + " with " + map[0] + "x" + map[1] + ": " + p;
			assertTrue(p.top() >= s[1] * 0.1 && p.top() <= s[1] * 0.15 && p.top() + p.deep() <= s[1] * 0.9, what);
			assertTrue(p.left() >= 4 && (rows ? p.table() + 156 * p.scale() : p.left() + p.wide()) <= s[0] - 4, what);
			assertTrue(p.wide() > s[1] * 0.35 && Math.abs(p.wide() * map[1] - p.deep() * map[0]) <= Math.max(map[0], map[1]), what);
			if (rows) assertTrue(p.table() >= p.left() + p.wide() && p.scale() >= 0.6, what);
			// Any usual screen has room for all of it.
			if (map[0] == map[1] && s[0] * 9 >= s[1] * 16) assertTrue(p.deep() > s[1] * 0.74, what);
		}
	}

	/** The ammunition stands outside the stamina ring and over the abilities, on the smallest screen too. */
	@Test
	void theAmmunitionIsBetweenTheRingAndTheAbilities() {
		for (int high : new int[] {240, 270, 360, 540}) {
			int y = FightHud.ammoAt(high);
			assertTrue(y - high / 2.0 >= high * 62.5 / 1080 && y + 8 < high - 75, high + ": " + y);
		}
	}
}
