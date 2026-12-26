package dev.deadcraft.server.match;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deadcraft.server.match.Machine.Result;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MachineTest {
	private static Machine readyToBreak(long seed) {
		var m = new Machine();
		var random = new Random(seed);
		for (int i = 0; i < 3; i++) assertEquals(Result.HIT, m.hit(i * Machine.GAP, 0, random));
		assertTrue(m.sweeping());
		return m;
	}

	@Test
	void onlyTheWindowIsWell() {
		for (int seed = 0; seed < 200; seed++) {
			var shape = readyToBreak(seed);
			assertTrue(shape.windowStart() > Machine.GAP, "mashing isn't good timing");
			assertTrue(shape.windowStart() + shape.window() < shape.sweep());
			for (int t = Machine.GAP; t < shape.sweep() * 2; t++) {
				int at = t % shape.sweep();
				boolean in = at >= shape.windowStart() && at <= shape.windowStart() + shape.window();
				assertEquals(in ? Result.BROKEN_WELL : Result.BROKEN, readyToBreak(seed).hit(shape.sweepStart() + t, 0, new Random()));
			}
		}
	}

	@Test
	void aSlowConnectionIsAllowedFor() {
		var m = readyToBreak(1);
		assertEquals(Result.BROKEN_WELL, m.hit(m.sweepStart() + m.windowStart() + m.window() + 3, 3, new Random()));
	}

	@Test
	void hitsNeedAGap() {
		var m = new Machine();
		assertEquals(Result.HIT, m.hit(5, 0, new Random()));
		assertEquals(Result.TOO_SOON, m.hit(9, 0, new Random()));
		assertEquals(1, m.hits());
		assertFalse(m.sweeping());
	}

	@Test
	void theRealMapHasRoomForEveryone() throws Exception {
		var chests = Layout.read(Files.readString(Path.of("../tools/maps/golden_gorge.json"))).chests();
		var groups = Clusters.of(chests, 7);
		assertEquals(chests.size(), groups.stream().mapToInt(java.util.List::size).sum());
		System.out.println(chests.size() + " chests, " + groups.size() + " places");
		assertTrue(groups.size() >= 20 && groups.size() < chests.size());
	}
}
