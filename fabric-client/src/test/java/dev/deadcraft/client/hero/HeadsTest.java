package dev.deadcraft.client.hero;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Shots;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;

/** Heads are where they're drawn, for the heroes exported on this computer. */
class HeadsTest {
	/** Model metres to Deadlock's units, as heroes are drawn; the joint is at the neck, and a head's middle this far above it. */
	private static final double UNITS = 1.2 * 39.37, ABOVE = 6;

	@Test
	void headsAreWhereTheyreDrawn() throws Exception {
		for (String hero : new String[] {"unicorn", "haze", "inferno", "atlas", "gigawatt", "wraith"}) {
			var file = HeroRenderer.heroFile(hero + ".dchero");
			if (!Files.exists(file)) continue;
			HeroModel m = HeroModel.load(file);
			for (String how : new String[] {"idle", "run", "back", "crouchrun", "slide"}) {
				boolean crouch = how.equals("crouchrun"), slide = how.equals("slide");
				double speed = switch (how) {
					case "run" -> 5;
					case "back" -> -5;
					case "crouchrun" -> 3;
					case "slide" -> 9;
					default -> 0;
				};
				var anim = new HeroAnimator(m);
				double[] at = new double[3];
				int joint = m.node("head"), n = 0;
				for (int i = 0; i < 240; i++) {
					// Standing first: how they crouch depends on having stood.
					boolean low = (crouch || slide) && i > 60;
					anim.update(new HeroAnimator.Input(speed, 0, 0, true, low && crouch ? 55 : 86, low ? 64 : 112, HeroAnimator.Wall.NONE, 0, speed == 0 ? 0 : 1, false), 1 / 60f);
					if (i < 120) continue;
					for (int k = 0; k < 3; k++) at[k] += anim.lastWorld()[joint * 12 + 3 + k * 4];
					n++;
				}
				// Looking along z.
				var head = new Shots.Body(0, 0, 0, 0, speed * 64, 0, crouch, slide).head(Arms.of(hero));
				assertEquals(at[1] / n * UNITS + ABOVE, head.y(), 10, hero + " " + how + ": height");
				assertEquals(at[2] / n * UNITS, head.z(), 14, hero + " " + how + ": ahead");
			}
		}
	}
}
