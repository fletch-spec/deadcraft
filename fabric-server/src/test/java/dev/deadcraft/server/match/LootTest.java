package dev.deadcraft.server.match;

import static org.junit.jupiter.api.Assertions.*;

import dev.deadcraft.fight.Boost;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LootTest {
	@Test
	void everyKindIsAsLikely() {
		var random = new java.util.Random(7);
		var of = new int[Loot.Slot.values().length];
		int alike = 0, rolls = 6000;
		for (int i = 0; i < rolls; i++) {
			var three = Loot.three(Loot.From.MACHINE, false, i % 16, List.of(), 0, random);
			for (var h : three) of[h.item().slot().ordinal()]++;
			if (three.stream().map(h -> h.item().slot()).distinct().count() == 1) alike++;
		}
		for (int n : of) assertTrue(n > 0.27 * 3 * rolls && n < 0.4 * 3 * rolls, "a third each: " + java.util.Arrays.toString(of));
		assertTrue(alike < 0.13 * rolls, "seldom three of a kind: " + alike);
	}

	@Test
	void everyItemIsDistinct() {
		var ids = new HashSet<String>();
		var icons = new HashSet<String>();
		for (var item : Loot.ITEMS) {
			assertTrue(ids.add(item.id()), item.id());
			assertTrue(icons.add(item.icon()), item.icon());
		}
		assertTrue(ids.size() >= 40, ids.size() + " items");
	}

	@Test
	void chestsHoldTheRightTiersAndNothingTwice() {
		var random = new Random(1);
		var seen = new HashSet<Loot.Item>();
		for (int i = 0; i < 2000; i++) {
			var outer = Loot.roll(Loot.ChestKind.OUTER, random);
			var centre = Loot.roll(Loot.ChestKind.CENTRE, random);
			assertTrue(outer.size() >= 2 && outer.size() <= 3 && centre.size() >= 3 && centre.size() <= 4);
			assertEquals(outer.size(), new HashSet<>(outer).size());
			assertEquals(centre.size(), new HashSet<>(centre).size());
			assertTrue(outer.stream().allMatch(x -> x.tier() <= 2) && centre.stream().allMatch(x -> x.tier() >= 2));
			seen.addAll(outer);
			seen.addAll(centre);
		}
		assertEquals(Loot.ITEMS.stream().filter(i -> i.tier() < 4).count(), seen.size(), "everything but the best can be found");
	}

	@Test
	void threeToChooseFromAreNewToThemAndBetterLater() {
		var random = new Random(2);
		var had = new java.util.ArrayList<Loot.Had>();
		for (var i : Loot.ITEMS) if (i.tier() == 1) had.add(new Loot.Had(i, false));
		double early = 0, late = 0;
		for (int n = 0; n < 1000; n++) {
			var three = Loot.three(Loot.From.MACHINE, false, 0, List.of(), 0, random);
			assertEquals(3, three.stream().map(Loot.Had::item).distinct().count());
			early += three.stream().mapToInt(h -> h.item().tier()).average().orElseThrow();
			late += Loot.three(Loot.From.MACHINE, false, 14, List.of(), 0, random).stream().mapToInt(h -> h.item().tier()).average().orElseThrow();
			assertTrue(Loot.three(Loot.From.MACHINE, false, 0, had, 0, random).stream().allMatch(h -> h.item().tier() > 1), "none they have");
			assertTrue(Loot.three(Loot.From.MACHINE, false, 0, List.of(), 6, random).stream().allMatch(h -> h.worth() >= 6), "nothing worse than what they'd give up");
			assertTrue(Loot.three(Loot.From.MACHINE, true, 0, had, 0, random).stream().allMatch(Loot.Had::enhanced));
		}
		assertEquals(1.8, early / 1000, 0.05);
		assertEquals(2.8, late / 1000, 0.05);
	}

	@Test
	void nothingIsLeftToChooseForWhoeverHasItAll() {
		var all = Loot.ITEMS.stream().map(i -> new Loot.Had(i, true)).toList();
		assertEquals(List.of(), Loot.three(Loot.From.BOSS, true, 20, all, 0, new Random(3)));
	}

	@Test
	void itemsAddUpButResistancesTakeTheirShareOfWhatsLeft() {
		var vest = new Loot.Had(Loot.of("upgrade_regenerating_bullet_shield"), false);
		var resilience = new Loot.Had(Loot.of("upgrade_improved_bullet_armor"), false);
		var health = new Loot.Had(Loot.of("upgrade_health"), true);
		var stamina = new Loot.Had(Loot.of("upgrade_improved_stamina"), true);
		var had = List.of(vest, resilience, health, stamina);
		assertEquals(1 - 0.82 * 0.65, Loot.sum(had, Boost.BULLET_ARMOUR), 1e-9);
		assertEquals(8, Loot.sum(had, Boost.MORE_REGEN), 1e-9);
		assertEquals(315, Loot.sum(had, Boost.MORE_HEALTH), 1e-9);
		assertEquals(2, Loot.sum(had, Boost.STAMINA), "whole ones");
		assertEquals(List.of("+315 health"), Loot.tells(health));
		assertEquals(-0.13, Loot.sum(List.of(new Loot.Had(Loot.of("upgrade_glass_cannon"), true)), Boost.HEALTH), 1e-9, "what's bad isn't enhanced");
		for (var i : Loot.ITEMS) assertFalse(Loot.tells(new Loot.Had(i, false)).isEmpty());
	}
}
