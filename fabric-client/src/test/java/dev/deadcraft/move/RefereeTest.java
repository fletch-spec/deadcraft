package dev.deadcraft.move;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** A player and a server on the course, with the connection between them slow and uneven. */
class RefereeTest {
	private static final int HZ = 64;

	private record Batch(int first, List<Press> presses, float x, float y, float z, int heard) {}

	private record Told(int order, int step, double[] state, double[] fight) {}

	private record Mail<T>(double at, T what) {}

	private static final class Line<T> {
		final ArrayDeque<Mail<T>> on = new ArrayDeque<>();
		final Random random;
		double last;

		Line(long seed) {
			random = new Random(seed);
		}

		/** 50 ms, unevenly, never overtaking; now and then held up for a third of a second. */
		void send(double now, T what) {
			last = Math.max(last, now + 0.05 + random.nextDouble() * 0.03 + (random.nextInt(400) == 0 ? 0.3 : 0));
			on.add(new Mail<>(last, what));
		}

		T next(double now) {
			return on.isEmpty() || on.peek().at > now ? null : on.remove().what;
		}
	}

	/** What a cheat's game does to its own hero after each step, and how many steps it makes at a time. */
	private interface Cheat {
		int step(int n, HeroMove hero);
	}

	private static final class Game {
		final String hero;
		final Feel feel;
		/** Shots, by both. */
		int shotMine, shotTheirs;
		final Solids solids = Course.solids();
		final Predictor mine;
		final Referee theirs;
		final Line<Batch> up = new Line<>(1);
		final Line<Told> down = new Line<>(2);
		final List<Integer> happened = new ArrayList<>();
		double now, farthest, worst;
		/** The server does nothing at all in between. */
		double stands = -1, goesOn = -1;

		Game(String hero) {
			feel = Feel.of(hero);
			var a = new HeroMove(feel);
			a.place(32, 0, 32);
			var b = new HeroMove(feel);
			b.place(32, 0, 32);
			mine = new Predictor(a);
			theirs = new Referee(b);
			mine.fighter = new Fighter(hero, 7);
			theirs.fighter = new Fighter(hero, 7);
			this.hero = hero;
		}

		private void made(HeroMove h) {
			happened.add(h.happened);
			if ((theirs.fighter.happened & Fighter.FIRED) != 0) shotTheirs++;
		}

		void play(double seconds, long seed, Cheat cheat) {
			var keys = new Random(seed);
			int held = 0, before = 0, hands = 0;
			float yaw = -90;
			var presses = new ArrayList<Press>();
			for (int n = 0; n < seconds * HZ; n++) {
				now += HeroMove.STEP;
				for (Told t; (t = down.next(now)) != null; ) {
					double x = mine.hero.x, z = mine.hero.z;
					var fighter = new Fighter(hero, 7);
					fighter.state(t.fight);
					mine.told(t.order, t.step, t.state, feel, fighter, solids);
					worst = Math.max(worst, Math.hypot(mine.hero.x - x, mine.hero.z - z));
				}
				// Mostly east, along the course, with every key there is.
				if (n % 7 == 0) {
					held = HeroMove.AHEAD | (keys.nextInt(3) == 0 ? HeroMove.JUMP : 0) | (keys.nextInt(4) == 0 ? HeroMove.CROUCH : 0) | (keys.nextInt(5) == 0 ? HeroMove.LEFT : 0) | (keys.nextInt(5) == 0 ? HeroMove.RIGHT : 0);
					yaw = -90 + (float) keys.nextGaussian() * 25;
				}
				// And the hands: shooting, melee of both kinds, reloading, parrying.
				if (n % 40 == 0) hands = switch (keys.nextInt(6)) {
					case 0, 1, 2 -> Press.FIRE;
					case 3 -> Press.MELEE;
					default -> 0;
				};
				int once = keys.nextInt(200) == 0 ? Press.RELOAD : keys.nextInt(200) == 0 ? Press.PARRY : keys.nextInt(200) == 0 ? Press.MELEE : 0;
				int pressed = hands | once | held | ((held & ~before & HeroMove.JUMP) != 0 ? HeroMove.JUMP_PRESSED : 0) | (keys.nextInt(90) == 0 ? HeroMove.DASH_PRESSED : 0);
				before = held;
				int times = cheat == null ? 1 : cheat.step(n, mine.hero);
				for (int i = 0; i < times; i++) {
					var press = new Press(yaw, pressed, yaw, 5);
					mine.press(press, solids);
					presses.add(press);
					if ((mine.fighter.happened & Fighter.FIRED) != 0) shotMine++;
				}
				if (presses.size() >= 2) {
					var h = mine.hero;
					up.send(now, new Batch(mine.step() - presses.size() + 1, List.copyOf(presses), (float) h.x, (float) h.y, (float) h.z, mine.heard()));
					presses.clear();
				}
				if (now >= stands && now < goesOn) continue;
				for (Batch b; (b = up.next(now)) != null; ) {
					theirs.take(b.first, b.presses, new double[b.presses.size()], b.x, b.y, b.z, b.heard, null);
					theirs.run(now, solids, this::made);
				}
				theirs.run(now, solids, this::made);
				if (theirs.tell()) down.send(now, new Told(theirs.order(), theirs.step(), theirs.hero.state(), theirs.fighter.state()));
				farthest = Math.max(farthest, theirs.hero.x / 64);
			}
		}
	}

	@Test
	void anHonestPlayerIsNeverPutBack() {
		for (String hero : List.of("unicorn", "atlas", "haze", "inferno", "gigawatt", "wraith")) for (long seed = 0; seed < 8; seed++) {
			var g = new Game(hero);
			g.play(40, seed, null);
			assertEquals(0, g.theirs.wrong(), hero + " " + seed);
			assertEquals(0, g.theirs.dropped(), hero + " " + seed);
			assertEquals(0, g.theirs.hung(), hero + " " + seed);
			assertEquals(0, g.theirs.order());
			assertTrue(g.farthest > 20, "got along: " + g.farthest);
			assertTrue(g.shotTheirs > 5 && Math.abs(g.shotMine - g.shotTheirs) <= 3, g.shotMine + " shots, and " + g.shotTheirs + " on the server");
		}
	}

	@Test
	void whatTheServerDoesReachesThePlayer() {
		var g = new Game("atlas");
		g.play(3, 1, null);
		g.theirs.hero.push(300, 500, 200);
		g.theirs.changed();
		g.play(5, 2, null);
		assertEquals(1, g.theirs.order());
		assertEquals(0, g.theirs.wrong(), "told once, and right from then on");
		assertEquals(1, g.mine.heard());
		// Put somewhere else altogether.
		g.theirs.hero.place(20 * 64, 0, 32);
		g.theirs.changed();
		g.play(3, 3, null);
		assertEquals(0, g.theirs.wrong());
		assertEquals(2, g.theirs.order());
	}

	/** A frog, and four more, and then a fall: each reaches the player as something the server did, and none of their steps is wrong. */
	@Test
	void fasterFromTheServerPutsNobodyBack() {
		for (String hero : List.of("atlas", "haze", "unicorn")) {
			var g = new Game(hero);
			g.play(3, 1, null);
			for (int n = 1; n <= 6; n++) {
				g.theirs.fighter.boost(dev.deadcraft.fight.Boost.SPEED, n == 6 ? 0 : 0.05 * n);
				g.theirs.changed();
				g.play(5, n, null);
				assertEquals(n == 6 ? 0 : 0.05 * n, g.mine.fighter.boost(dev.deadcraft.fight.Boost.SPEED), 1e-9, hero);
				assertEquals(n, g.theirs.order(), hero);
				assertEquals(0, g.theirs.wrong(), hero + " after " + n);
			}
		}
	}

	@Test
	void heldPlayersOnlyLook() {
		var g = new Game("haze");
		g.theirs.hero.held = true;
		g.theirs.changed();
		g.play(2, 1, null);
		double x = g.theirs.hero.x;
		g.play(2, 2, null);
		assertEquals(x, g.theirs.hero.x, 1e-9);
		assertEquals(x, g.mine.hero.x, 1e-9);
		g.theirs.hero.held = false;
		g.theirs.changed();
		g.play(2, 3, null);
		assertNotEquals(x, g.theirs.hero.x, 64);
		assertEquals(0, g.theirs.wrong());
	}

	@Test
	void fasterStepsGetNobodyFurther() {
		var honest = new Game("atlas");
		honest.play(20, 5, (n, h) -> 1);
		var cheat = new Game("atlas");
		cheat.play(20, 5, (n, h) -> 3);
		assertTrue(cheat.theirs.dropped() > 1000, "steps there was no time for: " + cheat.theirs.dropped());
		// A second and two hundredths more than there was, at most.
		assertTrue(cheat.theirs.step() - cheat.theirs.dropped() <= 20 * HZ * 1.02 + 65, "made " + (cheat.theirs.step() - cheat.theirs.dropped()));
	}

	@Test
	void aClaimMovesNobody() {
		var g = new Game("atlas");
		g.play(10, 5, (n, h) -> {
			if (n % 200 == 100) h.x += 640;
			return 1;
		});
		assertTrue(g.theirs.wrong() >= 2, "noticed: " + g.theirs.wrong());
		assertTrue(g.worst > 500, "and put back: " + g.worst);
	}

	@Test
	void jumpsThatArentThereDontHappen() throws ReflectiveOperationException {
		var used = HeroMove.class.getDeclaredField("airJumps");
		used.setAccessible(true);
		var g = new Game("atlas");
		g.play(20, 5, (n, h) -> {
			try {
				used.set(h, 0);
			} catch (IllegalAccessException e) {
				throw new AssertionError(e);
			}
			h.stamina = 3;
			return 1;
		});
		int inAir = 0;
		for (int what : g.happened) {
			if ((what & HeroMove.LANDED) != 0) inAir = 0;
			if ((what & HeroMove.AIR_JUMPED) != 0) inAir++;
			assertTrue(inAir <= 1, "one air jump each time");
		}
		assertTrue(g.theirs.wrong() > 0);
	}

	@Test
	void nobodyHangsInTheAir() {
		var g = new Game("atlas");
		g.theirs.hero.place(32, 600, 32);
		g.theirs.changed();
		g.play(0.3, 1, null);
		double high = g.theirs.hero.y;
		assertTrue(high > 300, "still up: " + high);
		g.play(6, 1, (n, h) -> 0);  // it had just jumped again
		assertTrue(g.theirs.hero.grounded, "fell without keys, to " + g.theirs.hero.y);
		assertTrue(g.theirs.hung() > 0);
	}

	/** Standing there without a word doesn't stop the time for what's on them. */
	@Test
	void nothingLastsForWhoeverSendsNothing() {
		var g = new Game("haze");
		g.play(1, 1, null);
		g.theirs.fighter.put(dev.deadcraft.fight.Effect.INVISIBLE, 1, 3);
		g.play(6, 1, (n, h) -> 0);
		assertTrue(g.theirs.hero.grounded && !g.theirs.fighter.has(dev.deadcraft.fight.Effect.INVISIBLE), "still invisible");
	}

	/** A game that leaves out a step now and then is a slow computer's. */
	@Test
	void aSlowGameIsntPutBack() {
		var g = new Game("haze");
		g.play(30, 1, (n, h) -> n % 40 == 0 ? 0 : 1);
		assertEquals(0, g.theirs.hung());
		assertEquals(0, g.theirs.wrong());
	}

	@Test
	void missingStepsDontStopIt() {
		var g = new Game("atlas");
		g.play(2, 1, null);
		g.up.on.pollLast();
		g.play(3, 2, null);
		assertEquals(1, g.theirs.wrong());
		assertEquals(g.theirs.order(), g.mine.heard());
	}

	/** A server that builds a map for three seconds, or a paused game, isn't the player's doing. */
	@Test
	void aServerThatStandsStillDropsNobody() {
		var g = new Game("atlas");
		g.theirs.hero.place(32, 1500, 32);
		g.theirs.changed();
		g.play(0.5, 1, null);
		double high = g.theirs.hero.y;
		g.theirs.run(g.now + 3, g.solids, h -> {});
		assertEquals(high, g.theirs.hero.y, 1e-9);
		assertEquals(0, g.theirs.hung());
	}

	@Test
	void stepsThatWaitedForTheServerAreAllMade() {
		for (double seconds : new double[] {0.5, 1.5, 3, 8}) {
			var g = new Game("haze");
			g.stands = 4;
			g.goesOn = 4 + seconds;
			g.play(20, 5, null);
			assertEquals(0, g.theirs.dropped(), seconds + " s");
			assertEquals(0, g.theirs.wrong(), seconds + " s");
			assertEquals(0, g.theirs.order(), seconds + " s");
		}
	}

	/** A field that's forgotten would put players back now and then, with nothing to show why. */
	@Test
	void theStateIsWhole() throws ReflectiveOperationException {
		var all = Arrays.stream(HeroMove.class.getDeclaredFields()).filter(f -> !Modifier.isStatic(f.getModifiers()) && !f.getName().equals("feel") && !f.getName().equals("happened")
			// Set by the fighter before each step.
			&& !List.of("pace", "fall", "airSlow", "sprints", "dashes", "carried", "moreStamina", "staminaPace").contains(f.getName())).toList();
		var a = new HeroMove(Feel.of("haze"));
		assertEquals(all.size(), a.state().length);
		int i = 1;
		for (var f : all) {
			f.setAccessible(true);
			if (f.getType() == double.class) f.setDouble(a, i++ + 0.5);
			else if (f.getType() == int.class) f.setInt(a, i++);
			else if (f.getType() == boolean.class) f.setBoolean(a, true);
			else f.set(a, HeroMove.Mode.CLIMB);
		}
		var b = new HeroMove(Feel.of("haze"));
		b.state(a.state());
		for (var f : all) assertEquals(f.get(a), f.get(b), f.getName());
		assertArrayEquals(a.state(), b.state());
	}
}
