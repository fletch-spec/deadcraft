package dev.deadcraft.server.match;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LootTest {
	@Test
	void everyItemIsDistinct() {
		var ids = new HashSet<String>();
		var icons = new HashSet<String>();
		for (var item : Loot.ITEMS) {
			assertTrue(ids.add(item.id()), item.id());
			assertTrue(icons.add(item.icon()), item.icon());
		}
		assertEquals(20, ids.size());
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
		assertEquals(Loot.ITEMS.size(), seen.size(), "everything can be found");
	}
}
