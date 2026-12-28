package dev.deadcraft.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class HeroScreenTest {
	/** Nothing hangs out of the panel or lies on something else, and there's room for the words, from the smallest screen on. */
	@Test
	void everythingHasItsPlace() {
		int[][] screens = {{640, 360}, {860, 360}, {480, 270}, {427, 240}, {320, 240}, {560, 240}, {960, 540}, {1260, 540}, {512, 384}};
		for (var s : screens) {
			var p = HeroScreen.place(s[0], s[1]);
			String what = s[0] + "x" + s[1] + ": " + p;
			int right = p.left() + p.wide(), bottom = p.top() + p.high();
			assertTrue(p.left() >= 4 && p.top() >= 4 && right <= s[0] - 4 && bottom <= s[1] - 4, what);
			assertTrue(p.cellX(5) + p.cell() < right && p.cellX(1) > p.cellX(0) + p.cell(), what);
			assertTrue(p.face() <= p.cell() - 4 && p.face() + 2 * p.line() + 4 <= p.strip(), what);
			assertTrue(p.cellY() + p.strip() < p.lower() && p.lower() + p.tall() < p.foot() && p.foot() + 20 < bottom, what);
			assertTrue(p.abilitiesX() > p.left() + p.model() && p.todoX() > p.abilitiesX() + p.abilities() && p.todoX() + p.todo() < right, what);
			// Eleven lines of what to do, and two or three for each ability.
			assertTrue(p.tall() / 11 >= 9 * p.text() && p.tall() / 4 >= 3 * p.line() + 2, what);
		}
	}

	@Test
	void everyHeroHasFourAbilitiesAndTheirLevels() {
		assertEquals(6, HeroCards.ALL.size());
		for (var card : HeroCards.ALL) {
			assertEquals(4, card.lines().size(), card.name());
			assertEquals(List.of(1, 3, 5, 8), List.of(card.level(0), card.level(1), card.level(2), card.level(3)), card.name());
			assertEquals(card, HeroCards.of(card.file()));
		}
	}
}
