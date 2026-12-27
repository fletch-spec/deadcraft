package dev.deadcraft.move;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deadcraft.move.HeroMove.Keys;
import dev.deadcraft.move.HeroMove.Mode;
import java.util.function.BooleanSupplier;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Against what heroes did in three recorded matches (tick by tick, Deadlock's units) and what Deadlock did when it moved the player
 * here (logs of October 2026, Celeste; blocks a second and seconds), and that every part of the course can be done.
 */
class HeroMoveTest {
	private static final double B = 64, T = HeroMove.STEP;
	private static final Solids FLAT = (x0, y0, z0, x1, y1, z1, each) -> {
		if (y0 <= 0) each.box(-1e6, -B, -1e6, 1e6, 0, 1e6);
	};

	private HeroMove m = new HeroMove(new Feel());
	private Solids world = FLAT;
	private double wx = 1, wz;
	private boolean jump, crouch;
	private int seen;

	private void on(Solids solids, double x, double y, double z) {
		world = solids;
		m.place(x * B, y * B, z * B);
		boolean j = jump, c = crouch;
		double kx = wx;
		jump = crouch = false;
		wx = 0;
		run(0.2);
		wx = kx;
		jump = j;
		crouch = c;
		assertTrue(m.grounded, "it stands");
		seen = 0;
	}

	private void step(boolean jumped, boolean dashed) {
		double l = Math.hypot(wx, wz);
		m.step(T, new Keys(l == 0 ? 0 : wx / l, l == 0 ? 0 : wz / l, 1, 0, jump || jumped, crouch, jumped, dashed), world);
		seen |= m.happened;
	}

	private void run(double seconds) {
		for (int i = 0; i < Math.round(seconds / T); i++) step(false, false);
	}

	/** Seconds until it is so. */
	private double until(BooleanSupplier so) {
		for (int i = 1; i < 640; i++) {
			step(false, false);
			if (so.getAsBoolean()) return i * T;
		}
		throw new AssertionError("never: at " + m.x / B + ", " + m.y / B + ", " + m.z / B + " " + m.mode + " " + m.vx / B);
	}

	private double speed() {
		return m.speed() / B;
	}

	@Test
	void runsUpToSpeedAsDeadlockDid() {
		on(FLAT, 0, 0, 0);
		until(() -> speed() >= 1.25);
		// Seconds after the log first says it moves, and the speed the logs show then.
		double[][] log = {{0.06, 2.1}, {0.1, 2.75}, {0.15, 3.4}, {0.23, 4.2}, {0.28, 4.6}, {0.34, 4.8}, {1, 4.8}};
		double at = 0;
		for (double[] l : log) {
			// What the log says was a tick old.
			run(l[0] - T - at);
			at = l[0] - T;
			assertEquals(l[1], speed(), 0.25, l[0] + " s");
		}
		wx = 0;
		assertTrue(until(() -> speed() < 0.1) < 0.7, "and stops");
	}

	@Test
	void jumpsLastAsLong() {
		on(FLAT, 0, 0, 0);
		wx = 0;
		step(true, false);
		assertEquals(0.97, until(() -> m.grounded), 0.03);
		// Running, keys held: 4.8 blocks/s to 4.0 on landing.
		wx = 1;
		run(1);
		step(true, false);
		until(() -> m.grounded);
		assertEquals(4.0, speed(), 0.15);
		// From standing, steered: to about 1.9.
		wx = 0;
		run(1);
		step(true, false);
		wx = 1;
		until(() -> m.grounded);
		assertEquals(1.9, speed(), 0.15);
		// With an air jump after 0.45 s: 1.84 more.
		wx = 0;
		run(1);
		step(true, false);
		run(0.45);
		step(true, false);
		assertTrue((seen & HeroMove.AIR_JUMPED) != 0);
		assertEquals(1.84, until(() -> m.grounded), 0.06);
		assertEquals(3, m.stamina, 0.5);
	}

	@Test
	void fallsOffABlock() {
		on((x0, y0, z0, x1, y1, z1, each) -> {
			each.box(-1e4, -B, -1e4, 0, 0, 1e4);
			each.box(-1e4, -2 * B, -1e4, 1e4, -B, 1e4);
		}, -2, 0, 0);
		until(() -> !m.grounded);
		assertEquals(0.455, until(() -> m.grounded), 0.03);
	}

	@Test
	void dashes() {
		on(FLAT, 0, 0, 0);
		run(1);
		double from = m.x;
		step(false, true);
		run(0.3);
		assertEquals(9.9, speed(), 0.1);
		double took = 0.3 + T + until(() -> m.mode != Mode.DASH);
		assertEquals(0.62, took, 0.03);
		assertEquals(10 * Feel.METRE / B, (m.x - from) / B, 0.3);
		run(0.4);
		assertEquals(4.8, speed(), 0.1);
		assertEquals(3 + 1.02 * 0.18867, m.stamina, 0.05);
		// No key held: it goes the way the hero looks, and slows as after running.
		wx = 0;
		run(1);
		step(false, true);
		run(1.4);
		assertTrue(speed() < 0.1, "still " + speed());
	}

	@Test
	void dashJumps() {
		on(FLAT, 0, 0, 0);
		run(1);
		step(false, true);
		run(0.44);
		step(true, false);
		assertTrue((seen & HeroMove.DASH_JUMPED) != 0);
		assertEquals(1.42, until(() -> m.grounded), 0.03);
		assertEquals(2.4, m.stamina, 0.3);
		// Too early: an ordinary jump, slowly.
		run(2);
		seen = 0;
		step(false, true);
		run(0.1);
		step(true, false);
		assertFalse((seen & HeroMove.DASH_JUMPED) != 0);
		assertTrue(speed() < 4);
	}

	@Test
	void dashesInTheAir() {
		on(FLAT, 0, 0, 0);
		run(1);
		step(true, false);
		run(0.3);
		step(false, true);
		until(() -> m.grounded);
		step(true, false);
		run(0.2);
		seen = 0;
		step(false, true);
		run(0.5);
		step(false, true);
		assertEquals(HeroMove.AIR_DASHED, seen & ~HeroMove.LANDED, "one in each jump");
	}

	/** Speeds every so many ticks from now on, against the middle one of all those in the replays. */
	private void like(String what, int every, double most, double... speeds) {
		for (int i = 0; i < speeds.length; i++) {
			if (i > 0) run(every * T);
			assertEquals(speeds[i], m.speed(), most, what + " after " + i * every + " ticks");
		}
	}

	private void hero(String name) {
		m = new HeroMove(Feel.of(name));
	}

	@Test
	void runsAndStopsAsInTheReplays() {
		hero("atlas");
		on(FLAT, 0, 0, 0);
		until(() -> m.speed() > 40);
		// The last of it, from running to sprinting, takes most of them a few ticks longer; October's logs are as quick as this.
		like("running up", 3, 30, 44, 95, 148, 190, 220, 244, 262, 282, 299, 305, 311, 316);
		wx = 0;
		like("stopping", 2, 6, 316, 278, 244, 214, 190, 165, 144, 125, 110, 96, 84, 71, 59, 46, 34, 21, 9);
	}

	@Test
	void jumpsAsInTheReplays() {
		// Seconds, how high and how far a dash jump goes, in blocks.
		for (String who : new String[] {"unicorn", "atlas", "haze", "gigawatt"}) {
			boolean celeste = who.equals("unicorn");
			hero(who);
			wx = 0;
			on(FLAT, 0, 0, 0);
			double[] top = {0};
			step(true, false);
			assertEquals(celeste ? 0.97 : 0.73, until(() -> {
				top[0] = Math.max(top[0], m.y);
				return m.grounded;
			}), 0.03, who);
			assertEquals(celeste ? 1.11 : 0.84, top[0] / B, 0.03, who);
			if (celeste) continue;
			wx = 1;
			run(1);
			step(false, true);
			run(0.4);
			double from = m.x;
			step(true, false);
			assertEquals(700, m.speed(), 5, who);
			assertEquals(1.05, until(() -> m.grounded), 0.03, who);
			assertEquals(10.4, (m.x - from) / B, 0.6, who);
		}
	}

	@Test
	void dashesAsInTheReplays() {
		String[] who = {"gigawatt", "atlas", "haze", "unicorn"};
		int[] lasts = {43, 45, 39, 39};
		double[][] after = {{579, 509, 447, 393, 350}, {547, 513, 451, 396, 350}, {635, 558, 491, 431, 385}, {635, 558, 490, 431, 379}};
		for (int i = 0; i < who.length; i++) {
			hero(who[i]);
			on(FLAT, 0, 0, 0);
			run(1);
			step(false, true);
			run(0.4);
			assertEquals(after[i][0], m.speed(), 1.5, who[i]);
			run((lasts[i] - 1) * T - 0.4);
			assertEquals(Mode.DASH, m.mode, who[i]);
			until(() -> m.mode == Mode.MOVE);
			if (m.speed() > after[i][1] + 15) run(T);  // which tick they were read on
			like(who[i] + " after a dash", 2, 12, java.util.Arrays.copyOfRange(after[i], 1, 5));
		}
	}

	@Test
	void airDashesAsInTheReplays() {
		// The speed before, and at its fastest, early in a match.
		Object[][] seen = {{"gigawatt", 80, 534}, {"gigawatt", 203, 561}, {"gigawatt", 323, 593}, {"atlas", 104, 514}, {"atlas", 238, 551}, {"atlas", 388, 565},
			{"haze", 80, 571}, {"haze", 310, 642}, {"unicorn", 116, 601}, {"unicorn", 255, 624}, {"unicorn", 401, 675}};
		for (Object[] s : seen) {
			hero((String) s[0]);
			wx = 0;
			on(FLAT, 0, 0, 0);
			step(true, false);
			run(0.2);
			wx = 1;
			m.vx = (int) s[1];
			step(false, true);
			double most = (int) s[2];
			run(7 * T);
			assertEquals(most, m.speed(), 26, s[0] + " from " + s[1]);
			assertEquals(0, m.vy, s[0] + " goes level");
		}
		// Tick by tick: a single dash of each, early in a match.
		Object[][] each = {{"atlas", 80, new double[] {137.9, 194.4, 249.4, 303.1, 355.3, 406.1, 455.5, 503.5, 501.9, 500.3}},
			{"unicorn", 115.2, new double[] {195.3, 273.1, 348.6, 421.7, 492.5, 561, 604.7, 602.8, 600.9}},
			{"gigawatt", 80, new double[] {142.8, 203.9, 263.4, 321.2, 377.3, 431.8, 484.6, 535.7, 534}},
			{"haze", 359.2, new double[] {427.9, 494.6, 559.3, 621.9, 647.3, 645.3, 643.2}}};
		for (Object[] e : each) {
			hero((String) e[0]);
			wx = 0;
			on(FLAT, 0, 0, 0);
			step(true, false);
			run(0.2);
			wx = 1;
			m.vx = ((Number) e[1]).doubleValue();
			double[] then = (double[]) e[2];
			for (int i = 0; i < then.length; i++) {
				step(false, i == 0);
				assertEquals(then[i], m.vx, 1, e[0] + " tick " + i);
			}
		}
		// What it had across the dash stays.
		hero("atlas");
		wx = 0;
		on(FLAT, 0, 0, 0);
		step(true, false);
		run(0.1);
		m.vz = 250;
		wx = 1;
		step(false, true);
		run(0.3);
		assertEquals(240, m.vz, 8);
		// The whole of one: its fall begins with the end.
		hero("gigawatt");
		wx = 0;
		on(FLAT, 0, 0, 0);
		wx = 1;
		m.vx = 371;
		step(true, false);
		run(0.3);
		m.vx = 371;
		step(false, true);
		run(5 * T);
		like("air dash", 2, 14, 603, 603, 599, 594, 591, 587, 582, 578, 574, 571, 567);
		until(() -> m.vy < 0);
		assertEquals(-248, m.vy - 800 * 18 * T, 30);
	}

	@Test
	void slidesAsInTheReplays() {
		// Out of a dash.
		hero("gigawatt");
		on(FLAT, 0, 0, 0);
		run(1);
		step(false, true);
		run(0.4);
		crouch = true;
		step(false, false);
		run(2 * T);
		like("dash slide", 4, 6, 629, 603, 577, 553, 529, 507, 486, 465, 445, 427, 409, 391);
		// Landing fast.
		crouch = false;
		run(1);
		m.vx = 515;
		crouch = true;
		run(2 * T);
		like("slide", 4, 8, 509, 503, 498, 492, 486, 480, 475, 469, 464);
	}

	/** Slid 0.2 s out of a dash, on the flat: its speed as the jump starts, before and after. */
	private double[] jumpOutOfASlide(double into, Solids where, double x) {
		hero("atlas");
		crouch = false;
		wx = 1;
		on(where, x, 0, 0);
		run(1);
		step(false, true);
		run(into);
		crouch = true;
		run(0.2);
		assertEquals(Mode.SLIDE, m.mode);
		double before = m.speed();
		crouch = false;
		step(true, false);
		assertFalse(m.grounded);
		return new double[] {before, m.speed()};
	}

	/** 238 of the 263 that lost a quarter had been on the flat all along; 189 of the 192 that didn't had been down a slope. */
	@Test
	void aJumpOutOfADashSlideLosesAQuarter() {
		double[] flat = jumpOutOfASlide(0.4, FLAT, 0);
		assertEquals(0.748, flat[1] / flat[0], 0.01);
		// A slide that wasn't a dash keeps it all.
		crouch = false;
		wx = 1;
		on(FLAT, 0, 0, 0);
		run(1);
		m.vx = 515;
		crouch = true;
		run(0.2);
		assertEquals(Mode.SLIDE, m.mode);
		double before = m.speed();
		crouch = false;
		step(true, false);
		assertEquals(before, m.speed(), 5);
	}

	/** Crouch pressed within 0.3 s of a dash: 450 instead of 650. None of the 208 in the replays was a full one; from 0.3 s on they are. */
	@Test
	void crouchingTooEarlyInADashSlidesSlowly() {
		for (double[] c : new double[][] {{0.2, 445}, {0.27, 445}, {0.33, 643}, {0.5, 643}}) {
			crouch = false;
			hero("haze");
			on(FLAT, 0, 0, 0);
			run(1);
			step(false, true);
			run(c[0]);
			crouch = true;
			run(T);
			assertEquals(Mode.SLIDE, m.mode, c[0] + " s");
			assertEquals(c[1], m.speed(), 5, c[0] + " s");
		}
		// Held since before the dash: the proper one, as soon as there is one.
		crouch = false;
		hero("haze");
		on(FLAT, 0, 0, 0);
		run(1);
		crouch = true;
		step(false, false);
		step(false, true);
		until(() -> m.mode == Mode.SLIDE);
		assertEquals(643, m.speed(), 8);
	}

	/** An air jump adds 200 the way the keys point, but not past what the hero runs at. */
	@Test
	void anAirJumpStopsAtRunningSpeed() {
		for (Object[] c : new Object[][] {{"unicorn", 283.0, 306.0}, {"unicorn", 107.0, 306.0}, {"atlas", 290.0, 312.0}, {"atlas", 101.0, 299.0}, {"unicorn", 407.0, 406.0}}) {
			hero((String) c[0]);
			wx = 0;
			on(FLAT, 0, 0, 0);
			step(true, false);
			run(0.2);
			wx = 1;
			m.vx = (double) c[1];
			step(true, false);
			assertEquals((double) c[2], m.vx, 3, c[0] + " from " + c[1]);
		}
	}

	@Test
	void steersInTheAirAsInTheReplays() {
		hero("atlas");
		wx = 0;
		on(FLAT, 0, 0, 0);
		step(true, false);
		wx = 1;
		run(T);
		assertEquals(12.5, m.speed(), 0.1);
		run(0.4);
		assertEquals(80, m.speed(), 1);
		// An air jump turns it more, and less the faster it already goes that way.
		step(true, false);
		assertEquals(280, m.speed(), 15);
		hero("unicorn");
		wx = 0;
		on(FLAT, 0, 0, 0);
		step(true, false);
		wx = 1;
		run(T);
		assertEquals(20, m.speed(), 0.1);
		run(0.5);
		assertEquals(116, m.speed(), 1);
	}

	@Test
	void climbsAsInTheReplays() {
		// The ledge's height in blocks. Up in the time its height takes, then 13 ticks over it.
		for (int[] c : new int[][] {{1}, {2}}) {
			hero("atlas");
			Solids ledge = (x0, y0, z0, x1, y1, z1, each) -> {
				each.box(-1e4, -B, -1e4, 1e4, 0, 1e4);
				each.box(0, 0, -1e4, 1e4, c[0] * B, 1e4);
			};
			on(ledge, -0.4, 0, 0);
			jump = true;
			step(true, false);
			until(() -> m.mode == Mode.CLIMB);
			double low = c[0] * B - m.y, x = m.x;
			int up = (int) Math.round(until(() -> m.x > x + 1) / T), over = up + (int) Math.round(until(() -> m.mode != Mode.CLIMB) / T);
			assertEquals(Feel.climbTime(low) / T, up, 2, c[0] + " up");
			assertEquals(13, over - up, 2, c[0] + " over");
			assertTrue(m.speed() > 170 && m.speed() < 200, "and on at " + m.speed());
			jump = false;
		}
	}

	/** Crouch held as a climb ends: 163 times in the replays, always on at 540, and hardly slower half a second later. */
	@Test
	void slidesOutOfAClimb() {
		for (int high = 1; high <= 2; high++) {
			hero("atlas");
			double top = high * B;
			on((x0, y0, z0, x1, y1, z1, each) -> {
				each.box(-1e4, -B, -1e4, 1e4, 0, 1e4);
				each.box(0, 0, -1e4, 1e4, top, 1e4);
			}, -0.4, 0, 0);
			jump = true;
			step(true, false);
			until(() -> m.mode == Mode.CLIMB);
			jump = false;
			crouch = true;
			double stamina = m.stamina;
			until(() -> m.mode != Mode.CLIMB);
			assertEquals(Mode.SLIDE, m.mode);
			assertEquals(540, m.vx, 1);
			assertTrue((seen & HeroMove.SLID) != 0 && m.grounded && m.stamina >= stamina, "a slide on the ledge, for nothing");
			run(0.5);
			assertEquals(490, m.speed(), 15);
			crouch = false;
			run(0.1);
			assertEquals(Mode.MOVE, m.mode);
		}
	}

	@Test
	void feetInTheFloorComeOutOnTop() {
		Solids floor = (x0, y0, z0, x1, y1, z1, each) -> each.box(-640, -64, -640, 640, 0, 640);
		for (double deep : new double[] {1, 8, 40, 63}) {
			var h = new HeroMove(Feel.of("atlas"));
			h.place(0, -deep, 0);
			for (int i = 0; i < 64; i++) h.step(HeroMove.STEP, HeroMove.keys(0, 0), floor);
			assertEquals(0, h.y, 0.1, "from " + deep);
			assertTrue(h.grounded);
		}
		// Not up through a ceiling, and not when there's no room above.
		Solids low = (x0, y0, z0, x1, y1, z1, each) -> {
			each.box(-640, -64, -640, 640, 0, 640);
			each.box(-640, 80, -640, 640, 144, 640);
		};
		var h = new HeroMove(Feel.of("atlas"));
		h.place(0, -8, 0);
		assertFalse(h.standUp(low));
		assertEquals(-8, h.y);
	}

	@Test
	void theOthersCanDoTheCourseToo() {
		for (String who : new String[] {"atlas", "haze", "inferno", "wraith", "gigawatt"}) {
			hero(who);
			var course = Course.solids();
			on(course, 40, 0, 0);
			until(() -> m.x > 50 * B || m.x > 44.3 * B && m.grounded && m.speed() < 5);
			jump = true;
			step(true, false);
			until(() -> m.x > 47.5 * B);
			jump = false;
			until(() -> m.grounded && m.x > 50 * B);
			jump = true;
			step(true, false);
			until(() -> m.x > 51.5 * B && m.grounded);
			jump = false;
			assertEquals(2, m.y / B, 0.1, who);
			until(() -> m.x > (Course.GAP - 0.1) * B && m.grounded);
			step(true, false);
			until(() -> m.grounded || m.y < -3 * B);
			assertTrue(m.y > -1, who + " fell into the first gap at " + m.x / B);
			m.stamina = 3;
			until(() -> m.x > (Course.FAR_GAP - 4) * B);
			step(false, true);
			run(0.38);
			step(true, false);
			until(() -> m.grounded || m.y < -3 * B);
			assertTrue(m.y > -1, who + " fell into the second at " + m.x / B);
			wx = 0;
			on(course, 149.8, -Course.DOWN, 1.6);
			m.stamina = 3;
			wz = 1;
			run(0.1);
			step(true, false);
			run(0.15);
			step(true, false);
			assertTrue((seen & HeroMove.WALL_JUMPED) != 0, who);
			wz = 0;
			wx = 1;
			for (int i = 0; i < 640 && !Course.finished(m.x / B, m.y / B); i++) {
				jump = m.vy < 60;
				step(!m.grounded && m.vy < 0 && m.vy > -13, false);
			}
			jump = false;
			assertTrue(Course.finished(m.x / B, m.y / B), who + " can't get up the shaft: " + m.x / B + ", " + m.y / B);
		}
	}

	@Test
	void slides() {
		on(FLAT, 0, 0, 0);
		run(1);
		// Running isn't fast enough: it crouches.
		crouch = true;
		run(0.5);
		assertEquals(Mode.MOVE, m.mode);
		assertEquals(4.75 * Feel.METRE / B, speed(), 0.1);
		crouch = false;
		run(1);
		// Out of a dash: 9.9 blocks/s; the logs' speeds after so long.
		step(false, true);
		run(0.45);
		crouch = true;
		step(false, false);
		assertEquals(Mode.SLIDE, m.mode);
		assertEquals(Feel.CROUCHED, m.height());
		double at = 0;
		for (double[] l : new double[][] {{0.16, 8.8}, {0.25, 8.4}, {0.33, 7.9}, {0.45, 7.3}, {0.63, 6.4}, {1.14, 2.9}}) {
			run(l[0] - at);
			at = l[0];
			assertEquals(l[1], speed(), 0.65, l[0] + " s");
		}
		until(() -> m.mode == Mode.MOVE);
		assertTrue(speed() < 3);
	}

	@Test
	void stairsAreASlope() {
		var course = Course.solids();
		on(course, Course.STAIRS - 8, 0, 0);
		assertEquals(0, m.slope(course, 1, 0));
		run(0.9);
		crouch = true;
		until(() -> m.mode == Mode.SLIDE);
		double top = speed();
		double steep = 0;
		boolean off = false;
		while (m.x < (Course.STAIRS + Course.DOWN - 1) * B) {
			step(false, false);
			steep = Math.max(steep, m.slope(course, 1, 0));
			off |= !m.grounded;
		}
		assertEquals(45, steep, 1);
		assertFalse(off, "it stays on the stairs");
		assertTrue(speed() > top + 2, "faster at the bottom: " + top + " to " + speed());
		until(() -> m.x > (Course.SLOT + 2) * B);
		// And up again on foot.
		crouch = false;
		m.place((Course.STAIRS + Course.DOWN + 2) * B, -Course.DOWN * B, 0);
		wx = -1;
		until(() -> m.x < (Course.STAIRS - 1) * B);
		assertEquals(0, m.y / B, 0.01);
		assertTrue((seen & HeroMove.JUMPED) == 0);
	}

	@Test
	void doesTheRestOfTheCourse() {
		var course = Course.solids();
		on(course, 40, 0, 0);
		// Onto a block, over it, and up two.
		until(() -> m.x > 43.5 * B);
		jump = true;
		step(true, false);
		until(() -> m.x > 46 * B && m.y >= B);
		jump = false;
		until(() -> m.x > 49.8 * B);
		seen = 0;
		jump = true;
		step(true, false);
		until(() -> m.x > 51.5 * B && m.grounded && m.y >= 2 * B);
		assertTrue((seen & HeroMove.CLIMBED) != 0);
		jump = false;
		// A running jump over the first gap, a dash jump over the second; running jumps alone don't do the second.
		until(() -> m.x > (Course.GAP - 0.1) * B && m.grounded);
		step(true, false);
		until(() -> m.grounded);
		assertTrue(m.x > (Course.GAP + Course.GAP_WIDE - 0.4) * B && m.y > -1);
		until(() -> m.x > (Course.FAR_GAP - 5) * B);
		step(false, true);
		run(0.42);
		step(true, false);
		until(() -> m.grounded || m.y < -10 * B);
		assertTrue(m.y > -1, "fell short, at " + m.x / B);
		on(course, Course.FAR_GAP - 5, 0, 0);
		until(() -> m.x > (Course.FAR_GAP - 0.1) * B);
		step(true, false);
		until(() -> m.y < -2 * B);
		assertTrue(m.x < (Course.FAR_GAP + Course.FAR_GAP_WIDE) * B);
		// Nor with an air jump; with an air dash as well, they do.
		on(course, Course.FAR_GAP - 5, 0, 0);
		until(() -> m.x > (Course.FAR_GAP + 0.1) * B);
		step(true, false);
		until(() -> m.vy < 20);
		step(true, false);
		until(() -> m.vy < 0);
		step(false, true);
		until(() -> m.grounded || m.y < -10 * B);
		assertTrue(m.y > -1, "fell short, at " + m.x / B);
	}

	@Test
	void wallJumpsUpTheShaft() {
		var course = Course.solids();
		wx = 0;
		on(course, Course.SHAFT_END - 1, -Course.DOWN, 0);
		m.stamina = 4;
		wz = 1;
		until(() -> m.z > 1.6 * B);
		jump = true;
		step(true, false);
		run(0.3);
		step(true, false);
		assertTrue((seen & HeroMove.WALL_JUMPED) != 0);
		assertTrue(m.vz < -200, "away from the wall");
		assertEquals(4, m.stamina, 0.01, "the first is free");
		assertTrue(m.vy > 480);
		wz = 0;
		wx = 1;
		// Then towards the ledge, jumping whenever it starts to fall.
		int jumps = 0;
		while (!Course.finished(m.x / B, m.y / B)) {
			boolean now = !m.grounded && m.vy < 0 && m.vy > -10;
			if (now) jumps++;
			step(now, false);
			assertTrue(m.y > (-Course.DOWN + 1) * B && jumps < 6, "fell back, after " + jumps + " more jumps, at " + m.x / B + ", " + m.y / B + ", " + m.z / B);
		}
		assertTrue((seen & HeroMove.CLIMBED) != 0);
	}

	@Test
	void theShaftWithTheKeysTheScriptedClientUses() {
		var course = Course.solids();
		wx = 0;
		on(course, 149.8, -Course.DOWN, 1.6);
		wz = 1;
		boolean held = false;
		for (int in = 0; in < 200; in++) {
			boolean want = in >= 2 && in < 5 || in == 8;
			if (in > 8) {
				wz = 0;
				wx = 1;
				want = m.vy < 60;
			}
			jump = want;
			for (int i = 0; i < 3; i++) step(want && !held && i == 0, false);
			held = want;
			if (Course.finished(m.x / B, m.y / B)) return;
		}
		throw new AssertionError("never");
	}

	@Test
	void framesInBetweenSayTheSame() {
		on(FLAT, 0, 0, 0);
		run(0.5);
		var keys = new Keys(1, 0, 1, 0, true, false, true, false);
		var half = m.ahead(T / 2, keys, FLAT);
		assertTrue((half.happened & HeroMove.JUMPED) != 0);
		var whole = m.ahead(T, keys, FLAT);
		assertTrue(m.grounded, "it hasn't moved itself");
		m.step(T, keys, FLAT);
		assertEquals(whole.y, m.y);
		assertEquals(whole.x, m.x);
		assertTrue(half.y > 0 && half.y < m.y && half.x < m.x);
		// Twice the steps, the same jump.
		var fine = new HeroMove(new Feel());
		fine.place(0, SKIN, 0);
		var rough = new HeroMove(new Feel());
		rough.place(0, SKIN, 0);
		for (int i = 0; i < 200; i++) rough.step(T, new Keys(1, 0, 1, 0, false, false, i == 60, i == 80), FLAT);
		for (int i = 0; i < 400; i++) fine.step(T / 2, new Keys(1, 0, 1, 0, false, false, i == 120, i == 160), FLAT);
		assertEquals(rough.x / B, fine.x / B, 0.15);
	}

	private static final double SKIN = 0.01;

	@Test
	void neverGoesThroughAnything() {
		// A room of random blocks, random keys: never inside one, never outside.
		var r = new Random(7);
		int n = 14;
		boolean[][][] full = new boolean[n][8][n];
		for (int i = 0; i < n; i++) for (int j = 0; j < 8; j++) for (int k = 0; k < n; k++)
			full[i][j][k] = i == 0 || k == 0 || j == 0 || j == 7 || i == n - 1 || k == n - 1 || j < 5 && r.nextInt(6) == 0 && !(Math.abs(i - 7) < 2 && Math.abs(k - 7) < 2);
		Solids room = (x0, y0, z0, x1, y1, z1, each) -> {
			for (int i = Math.max(0, (int) Math.floor(x0 / B)); i <= Math.min(n - 1, x1 / B); i++)
				for (int j = Math.max(0, (int) Math.floor(y0 / B)); j <= Math.min(7, y1 / B); j++)
					for (int k = Math.max(0, (int) Math.floor(z0 / B)); k <= Math.min(n - 1, z1 / B); k++)
						if (full[i][j][k]) each.box(i * B, j * B, k * B, (i + 1) * B, (j + 1) * B, (k + 1) * B);
		};
		on(room, 7.5, 1, 7.5);
		int all = 0;
		for (int i = 0; i < 60_000; i++) {
			if (i % 20 == 0) {
				wx = r.nextInt(3) - 1;
				wz = r.nextInt(3) - 1;
				jump = r.nextBoolean();
				crouch = r.nextInt(3) == 0;
				m.stamina = 4;
			}
			step(r.nextInt(25) == 0, r.nextInt(40) == 0);
			all |= m.happened;
			boolean climbing = m.mode == Mode.CLIMB;
			double h = m.height();
			boolean[] in = {false};
			room.near(m.x - 20, m.y, m.z - 20, m.x + 20, m.y + h, m.z + 20, (x0, y0, z0, x1, y1, z1) ->
				in[0] |= x0 < m.x + 19.9 && x1 > m.x - 19.9 && y0 < m.y + h - 0.1 && y1 > m.y + 0.1 && z0 < m.z + 19.9 && z1 > m.z - 19.9);
			assertFalse(in[0] && !climbing, "inside a block after " + i + " steps, at " + m.x / B + ", " + m.y / B + ", " + m.z / B + " " + m.mode);
			assertTrue(m.x > B && m.x < (n - 1) * B && m.z > B && m.z < (n - 1) * B && m.y > B - 1 && m.y < 7 * B, "outside after " + i + ", at " + m.x / B + ", " + m.y / B + ", " + m.z / B + " " + m.mode);
		}
		int moves = HeroMove.JUMPED | HeroMove.AIR_JUMPED | HeroMove.WALL_JUMPED | HeroMove.DASHED | HeroMove.AIR_DASHED | HeroMove.SLID | HeroMove.CLIMBED;
		assertEquals(moves, all & moves, "all of it was tried");
	}

	@Test
	void numbersCanBeTriedOut() {
		var f = new Feel();
		f.set("gravity", 700);
		assertEquals(700, f.get("gravity"));
		assertTrue(Feel.names().contains("airControl"));
		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> f.set("METRE", 1));
	}
}
