package dev.deadcraft.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.deadcraft.client.hero.HeroRenderer;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;

class MoveSoundsTest {
	@Test
	void eachCueSoundsOnce() {
		assertTrue(MoveSounds.passed(-1, 0, 0, false), "right at the start");
		assertTrue(MoveSounds.passed(0.3f, 0.5f, 0.5f, false));
		assertFalse(MoveSounds.passed(0.5f, 0.6f, 0.5f, false), "not again");
		assertTrue(MoveSounds.passed(0.9f, 0.1f, 0.95f, true), "round the end of a run");
		assertTrue(MoveSounds.passed(0.9f, 0.1f, 0.05f, true));
		assertFalse(MoveSounds.passed(0.9f, 0.1f, 0.5f, true));
	}

	/** On a real export (skipped without one: {@code tools/hero-export all --sounds}): every sound the movement asks for is there. */
	@Test
	void theExportHasThemAll() throws Exception {
		var file = HeroRenderer.heroFile("movement.dcsounds");
		assumeTrue(Files.exists(file), "no exported sounds on this machine");
		var shared = MoveSounds.Pack.read("movement", file);
		for (String event : "jump dash_jump air_jump wall_jump dash air_dash slide_start slide_loop slide_stop ground_concrete ground_dirt ground_wood ground_metal ground_snow ground_glass".split(" "))
			whole(shared, event);
		for (String hero : "unicorn atlas haze inferno gigawatt wraith".split(" ")) {
			var own = MoveSounds.Pack.read(hero, HeroRenderer.heroFile(hero + ".dcsounds"));
			for (String event : "footstep jumpland mvmt_short mantle".split(" ")) whole(own, event);
			assertEquals(2, own.cues().get("out_of_combat_run_n").stream().filter(c -> c.event().equals("footstep")).count(), hero + " takes two steps a stride");
			for (var cues : own.cues().values()) for (var cue : cues) assertTrue(cue.at() >= 0 && cue.at() <= 1);
		}
	}

	private static void whole(MoveSounds.Pack pack, String event) {
		var layers = pack.events().get(event);
		assertTrue(layers != null && !layers.isEmpty(), pack.name() + " has no " + event);
		for (var layer : layers) for (int clip : layer.clips()) assertTrue(pack.clips()[clip].length > 2000, pack.name() + " " + event + " is empty");
	}
}
