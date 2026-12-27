package dev.deadcraft.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deadcraft.move.Feel;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.Solids;
import dev.deadcraft.net.Payloads.Sight;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Someone runs, jumps, dashes and slides about; another sees it over a slow and uneven connection. */
class PlaybackTest {
	private static final Solids FLOOR = (x0, y0, z0, x1, y1, z1, each) -> {
		if (y0 <= 0) each.box(-1e6, -64, -1e6, 1e6, 0, 1e6);
		if (x1 >= 1280) each.box(1280, 0, -1e6, 1344, 640, 1e6);
	};

	private record Mail(double at, List<Sight> sights) {}

	/** What came of watching: how far off, at most and nearly always, how late, and how much of what happened was seen. */
	private record Watched(double worst, double most, double late, int happened, int seen, double jerk) {}

	private static Watched watch(double delay, double jitter, long seed) {
		var random = new Random(seed);
		var hero = new HeroMove(Feel.of("haze"));
		var path = new ArrayList<double[]>();
		path.add(new double[] {0, 0, 0});
		var line = new ArrayDeque<Mail>();
		var playback = new Playback();
		var batch = new ArrayList<Sight>();
		var off = new ArrayList<Double>();
		double last = 0, now = 5, late = 0, jerk = 0, wasX = 0, wasZ = 0;
		int since = 0, pressed = 0, frames = 0;
		var happened = new ArrayList<Integer>();
		var seen = new ArrayList<Integer>();
		float yaw = 0;
		for (int n = 1; n <= 64 * 40; n++) {
			now += HeroMove.STEP;
			if (n % 9 == 0) {
				pressed = random.nextInt(16) | (random.nextInt(3) == 0 ? HeroMove.CROUCH : 0);
				yaw += (float) random.nextGaussian() * 40;
			}
			hero.step(HeroMove.STEP, HeroMove.keys(yaw, pressed | (random.nextInt(30) == 0 ? HeroMove.JUMP | HeroMove.JUMP_PRESSED : 0) | (random.nextInt(60) == 0 ? HeroMove.DASH_PRESSED : 0)), FLOOR);
			path.add(new double[] {hero.x, hero.y, hero.z});
			if (hero.happened != 0) happened.add(n);
			if (hero.happened != 0 || ++since >= 3) {
				since = 0;
				batch.add(new Sight(n, (float) hero.x, (float) hero.y, (float) hero.z, (float) hero.vx, (float) hero.vy, (float) hero.vz, yaw % 360, 0, hero.mode.ordinal(), hero.grounded, hero.crouched, false, hero.happened, 0, 0, dev.deadcraft.net.Payloads.Act.NONE));
			}
			if (n % 2 == 0 && !batch.isEmpty()) {
				last = Math.max(last, now + delay + random.nextDouble() * jitter);
				line.add(new Mail(last, List.copyOf(batch)));
				batch.clear();
			}
			while (!line.isEmpty() && line.peek().at <= now) playback.add(line.remove().sights, now);
			if (!playback.frame(now, s -> {
				if (s.happened() != 0) seen.add(s.step());
			})) continue;
			double step = playback.step();
			int i = Math.clamp((int) step, 0, path.size() - 2);
			double part = step - i;
			double[] a = path.get(i), b = path.get(i + 1);
			double x = a[0] + (b[0] - a[0]) * part, y = a[1] + (b[1] - a[1]) * part, z = a[2] + (b[2] - a[2]) * part;
			off.add(Math.sqrt((playback.x - x) * (playback.x - x) + (playback.y - y) * (playback.y - y) + (playback.z - z) * (playback.z - z)) / 64);
			if (++frames > 200) {
				late = Math.max(late, (n - step) * HeroMove.STEP);
				jerk = Math.max(jerk, Math.hypot(playback.x - wasX, playback.z - wasZ) / 64);
			}
			wasX = playback.x;
			wasZ = playback.z;
		}
		off.sort(null);
		// What hasn't been shown yet, at the very end, isn't missing.
		happened.removeIf(n -> n > playback.step());
		return new Watched(off.getLast(), off.get((int) (off.size() * 0.99)), late, happened.size(), seen.size(), jerk);
	}

	@Test
	void othersAreShownWhereTheyWere() {
		for (long seed = 0; seed < 12; seed++) {
			var w = watch(0.05, 0.03, seed);
			assertTrue(w.worst < 0.3, "never as much as 0.3 blocks off: " + w);
			assertTrue(w.most < 0.1, "nearly always closer: " + w);
			assertTrue(w.late < 0.05 + 0.03 + 0.09, "no later than it must be: " + w);
			assertEquals(w.happened, w.seen, "every jump, dash and landing is seen: " + w);
			assertTrue(w.jerk < 0.6, "never leaps: " + w);
		}
	}

	@Test
	void aBetterConnectionIsShownSooner() {
		// The way, three steps between places, two to a message, the spare, and a frame.
		var w = watch(0.02, 0.005, 1);
		assertTrue(w.late < 0.02 + 0.005 + 5 * HeroMove.STEP + 0.005 + 0.016, "" + w);
	}

	@Test
	void beingPutSomewhereIsntFlownTo() {
		var p = new Playback();
		var at = new Sight(3, 0, 0, 0, 0, 0, 0, 0, 0, 0, true, false, false, 0, 0, 0, dev.deadcraft.net.Payloads.Act.NONE);
		var there = new Sight(9, 6400, 0, 0, 0, 0, 0, 0, 0, 0, true, false, true, 0, 0, 0, dev.deadcraft.net.Payloads.Act.NONE);
		p.add(List.of(at), 1);
		p.add(List.of(there), 1.1);
		for (double now = 1.1; now < 1.6; now += 0.005) {
			p.frame(now, s -> {});
			assertTrue(p.x == 0 || p.x == 6400, "either place, never between: " + p.x);
		}
		assertEquals(6400, p.x);
	}
}
