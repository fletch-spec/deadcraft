package dev.deadcraft.server.match;

import static org.junit.jupiter.api.Assertions.*;

import dev.deadcraft.fight.Boost;
import dev.deadcraft.server.match.Gear.Sort;
import java.util.HashSet;
import java.util.Random;
import org.junit.jupiter.api.Test;

class GearTest {
	private static Gear gear(Sort sort, int quality, int enchant) {
		return new Gear(sort, quality, enchant);
	}

	@Test
	void twoAlikeMakeTheNextBetter() {
		assertEquals("golden_sword", Gear.together(gear(Sort.SWORD, 1, 0), gear(Sort.SWORD, 1, 0)).item());
		assertEquals(gear(Sort.SWORD, 3, 3), Gear.together(gear(Sort.SWORD, 2, 2), gear(Sort.SWORD, 2, 2)));
		// The better one takes the other's place, with the better enchantment of the two.
		assertEquals(gear(Sort.BOOTS, 3, 2), Gear.together(gear(Sort.BOOTS, 1, 2), gear(Sort.BOOTS, 3, 0)));
		assertNull(Gear.together(gear(Sort.BOOTS, 3, 2), gear(Sort.BOOTS, 1, 0)), "nothing to gain");
		assertNull(Gear.together(gear(Sort.SWORD, 4, 5), gear(Sort.SWORD, 4, 5)), "nor beyond the best");
		assertNull(Gear.together(gear(Sort.SWORD, 1, 0), gear(Sort.AXE, 1, 0)), "different things");
	}

	@Test
	void bowsHaveOnlyTheirEnchantments() {
		assertEquals(1, gear(Sort.BOW, 4, 1).quality());
		assertEquals(gear(Sort.BOW, 1, 2), Gear.together(gear(Sort.BOW, 1, 1), gear(Sort.BOW, 1, 1)));
		assertNull(Gear.together(gear(Sort.BOW, 1, 0), gear(Sort.BOW, 1, 0)));
	}

	@Test
	void betterIsBetter() {
		for (var sort : Sort.values()) for (int q = 1; q <= 4; q++) for (int e = 0; e < 5; e++) {
			assertTrue(gear(sort, q, e + 1).worth() > gear(sort, q, e).worth());
			assertFalse(gear(sort, q, e).tells().isEmpty());
			if (sort.place != Gear.Place.HAND) assertTrue(gear(sort, q, e + 1).adds(Boost.BULLET_ARMOUR) > gear(sort, q, e).adds(Boost.BULLET_ARMOUR));
			if (sort.shoots()) assertTrue(gear(sort, 1, e + 1).damage(1) / gear(sort, 1, e + 1).every() > gear(sort, 1, e).damage(1) / gear(sort, 1, e).every());
		}
		double suit = 0;
		for (var sort : Sort.values()) suit += gear(sort, 4, 5).adds(Boost.ABILITY_ARMOUR);
		assertTrue(suit > 0.35 && suit < 0.45, "the best suit there is takes off " + suit);
	}

	@Test
	void everyCampHasItsOwnPiece() {
		var camps = new City().layout().places("camp");
		var names = new HashSet<String>();
		for (var camp : camps) {
			String name = camp.more().get("piece");
			assertNotNull(Gear.PIECES.get(name), "a piece for " + camp);
			assertTrue(names.add(name), name + " twice");
			assertNull(Gear.together(Gear.PIECES.get(name), Gear.PIECES.get(name)), "never put together");
		}
		assertEquals(24, names.size());
		assertEquals(names, Gear.PIECES.keySet());
	}

	@Test
	void anyIsWithinBounds() {
		var random = new Random(1);
		for (int i = 0; i < 500; i++) for (var sort : Sort.values()) {
			var g = Gear.any(sort, 1 + i % 4, i % 2 == 0, random);
			assertTrue(g.enchant() <= Gear.MOST && g.quality() <= Gear.BEST);
			assertTrue(i % 2 != 0 || g.enchant() > 0, "an enhanced one is enchanted");
		}
	}
}
