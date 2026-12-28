package dev.deadcraft.fight;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deadcraft.fight.Shots.Point;
import dev.deadcraft.move.Feel;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.Solids;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntUnaryOperator;
import org.junit.jupiter.api.Test;

/** Guns, melee and the parry, step by step on a flat floor. */
class FightTest {
	static final List<String> HEROES = List.of("unicorn", "haze", "inferno", "atlas", "gigawatt", "wraith");
	private static final Solids FLOOR = (x0, y0, z0, x1, y1, z1, each) -> each.box(-99999, -64, -99999, 99999, 0, 99999);

	private static final class Ground {
		final HeroMove hero;
		final Fighter fighter;
		int step;
		/** Each thing that happened: when, seconds, and what. */
		final List<double[]> happened = new ArrayList<>();

		Ground(String name) {
			hero = new HeroMove(Feel.of(name));
			fighter = new Fighter(name, 5);
			play(0.5, n -> 0);
			happened.clear();
			step = 0;
		}

		void play(double seconds, IntUnaryOperator keys) {
			for (int n = 0; n < Math.round(seconds * 64); n++) {
				Fighter.step(fighter, hero, new Press(0, keys.applyAsInt(n)), FLOOR, Fighter.Near.NOBODY);
				step++;
				for (int bit = 1; bit <= Fighter.PARRIES; bit <<= 1) if ((fighter.happened & bit) != 0) happened.add(new double[] {step / 64.0, bit});
			}
		}

		List<Double> when(int what) {
			return happened.stream().filter(h -> h[1] == what).map(h -> h[0]).toList();
		}
	}

	@Test
	void aMagazineLastsAsLongAsInDeadlock() {
		for (String name : HEROES) {
			var g = new Ground(name);
			var gun = g.fighter.arms.gun();
			g.play(20, n -> Press.FIRE);
			var shots = g.when(Fighter.FIRED);
			double reloads = g.when(Fighter.RELOADS).getFirst();
			int first = (int) shots.stream().filter(t -> t < reloads).count();
			assertEquals(gun.magazine(), first, name);
			int gaps = 0, between = 0;
			for (int i = 1; i < first; i++) if (i % gun.burst() == 0) between++; else gaps++;
			assertEquals(between * gun.cycle() + gaps * gun.burstGap(), shots.get(first - 1) - shots.getFirst(), 0.032, name);
			// Held down, one that's loaded one by one goes on with the first shell.
			assertEquals(gun.single() ? gun.firstShell() : gun.reload(), shots.get(first) - reloads, 0.05, name);
		}
	}

	@Test
	void shellsGoInOneByOne() {
		var g = new Ground("atlas");
		g.play(6.5, n -> g.fighter.ammo() > 4 ? Press.FIRE : 0);
		assertEquals(4, g.fighter.ammo());
		g.play(0.1, n -> n == 0 ? Press.RELOAD : 0);
		g.play(0.7, n -> 0);
		assertEquals(5, g.fighter.ammo());
		g.play(0.36, n -> 0);
		assertEquals(6, g.fighter.ammo());
		g.play(3, n -> 0);
		assertEquals(9, g.fighter.ammo());
		assertEquals(-1, g.fighter.reload());
		assertEquals(1, g.when(Fighter.RELOADED).size());
	}

	@Test
	void slidesShootForNothingAndDashesNotAtAll() {
		var g = new Ground("haze");
		g.play(1, n -> HeroMove.AHEAD);
		g.play(0.2, n -> HeroMove.AHEAD | (n == 0 ? HeroMove.DASH_PRESSED : Press.FIRE));
		assertEquals(HeroMove.Mode.DASH, g.hero.mode);
		assertEquals(0, g.when(Fighter.FIRED).size());
		g.play(0.5, n -> HeroMove.AHEAD | HeroMove.CROUCH);
		assertEquals(HeroMove.Mode.SLIDE, g.hero.mode);
		int before = g.fighter.ammo();
		g.play(0.3, n -> HeroMove.AHEAD | HeroMove.CROUCH | Press.FIRE);
		assertTrue(g.when(Fighter.FIRED).size() >= 2);
		assertEquals(before, g.fighter.ammo());
	}

	@Test
	void shootingSlowsThem() {
		var g = new Ground("atlas");
		g.play(3, n -> HeroMove.AHEAD);
		double running = g.hero.speed();
		g.play(2, n -> HeroMove.AHEAD | Press.FIRE);
		assertEquals(g.hero.feel.get("base") * 0.75, g.hero.speed(), 4);
		assertTrue(running > g.hero.speed() * 1.3);
		g.play(4, n -> HeroMove.AHEAD);
		assertEquals(running, g.hero.speed(), 1);
	}

	@Test
	void aTapIsALightMeleeAndHoldingAHeavyOne() {
		var g = new Ground("atlas");
		g.play(1, n -> n < 5 ? Press.MELEE : 0);
		assertEquals(1, g.when(Fighter.HITS_LIGHT).size());
		assertEquals(0, g.when(Fighter.HITS_HEAVY).size());
		var h = new Ground("atlas");
		h.play(2, n -> n < 60 ? Press.MELEE : 0);
		assertEquals(0, h.when(Fighter.HITS_LIGHT).size());
		double lunged = h.when(Fighter.LUNGED).getFirst(), hit = h.when(Fighter.HITS_HEAVY).getFirst();
		assertEquals(Fighter.WIND_UP, lunged - h.when(Fighter.WINDS_UP).getFirst(), 0.02);
		assertEquals(0.36, hit - lunged, 0.03);
		assertTrue(h.hero.z > 200 && h.hero.z < 330, "the way there: " + h.hero.z);
	}

	@Test
	void aLungeEndsAtWhoeverItReaches() {
		var hero = new HeroMove(Feel.of("atlas"));
		var fighter = new Fighter("atlas", 1);
		var other = new Shots.Body(0, 0, 160, 0, 0, 0, false, false);
		double at = -1;
		for (int n = 0; n < 128; n++) {
			Fighter.step(fighter, hero, new Press(0, n < 60 ? Press.MELEE : 0), FLOOR, (h, x, z) -> Shots.touches(h, x, z, other));
			if ((fighter.happened & Fighter.HITS_HEAVY) != 0) {
				at = hero.z;
				assertTrue(Shots.reaches(hero, 0, other, FLOOR));
			}
		}
		assertTrue(at > 80 && at < 130, "stopped at " + at);
	}

	@Test
	void parriesLastAndComeBack() {
		var g = new Ground("wraith");
		g.play(0.1, n -> n == 0 ? Press.PARRY : 0);
		assertTrue(g.fighter.parrying());
		g.play(0.7, n -> 0);
		assertFalse(g.fighter.parrying());
		assertEquals(3.7, g.fighter.parryIn(), 0.05);
		g.play(1, n -> n == 0 ? Press.PARRY : 0);
		assertEquals(1, g.when(Fighter.PARRIES).size(), "not again yet");
		g.play(3, n -> n == 180 ? Press.PARRY : 0);
		assertEquals(2, g.when(Fighter.PARRIES).size());
		g.fighter.parryWon();
		g.play(0.1, n -> n == 1 ? Press.PARRY : 0);
		assertEquals(3, g.when(Fighter.PARRIES).size(), "at once, if it caught someone");
	}

	@Test
	void theStunnedDoNothing() {
		var g = new Ground("haze");
		g.fighter.put(Effect.STUN, 1, 1);
		g.play(0.9, n -> Press.FIRE | HeroMove.AHEAD);
		assertEquals(0, g.when(Fighter.FIRED).size());
		assertEquals(0, g.hero.speed(), 1);
		g.play(0.5, n -> Press.FIRE | HeroMove.AHEAD);
		assertTrue(g.when(Fighter.FIRED).size() > 1);
		var slow = new Ground("haze");
		slow.fighter.put(Effect.SLOW, 0.5, 9);
		slow.fighter.put(Effect.SLOW, 0.5, 9);
		assertEquals(0.75, slow.fighter.amount(Effect.SLOW), 1e-9);
	}

	/** Damage of one bullet to a body, by Deadlock's data: full up to its near range, a tenth from its far one on. */
	@Test
	void damageFallsOffAsInTheData() {
		//                                      5 blocks, 15 blocks, 30 blocks
		assertArrayEquals(new double[] {18.72, 17.663, 6.8519}, at("unicorn"), 0.001);
		assertArrayEquals(new double[] {5.26, 4.4602, 0.526}, at("haze"), 0.001);
		assertArrayEquals(new double[] {5.72, 4.8318, 1.4391}, at("inferno"), 0.001);
		assertArrayEquals(new double[] {3.78, 2.6878, 0.378}, at("atlas"), 0.001);
		assertArrayEquals(new double[] {11.23, 10.0462, 3.477}, at("gigawatt"), 0.001);
		assertArrayEquals(new double[] {5.64, 4.6869, 1.0465}, at("wraith"), 0.001);
	}

	/** The guns here are those of the player's own Deadlock, if its heroes have been exported on this computer. */
	@Test
	void theNumbersAreDeadlocks() throws java.io.IOException {
		for (String name : HEROES) {
			var file = dev.deadcraft.client.hero.HeroRenderer.heroFile(name + ".json");
			if (!java.nio.file.Files.exists(file)) continue;
			var w = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject().getAsJsonObject("weapon");
			// Written by an exporter from before it wrote these.
			if (!w.has("reloadTime")) continue;
			var g = Arms.of(name).gun();
			java.util.function.BiConsumer<String, Double> same = (key, mine) -> assertEquals(w.get(key).getAsDouble(), mine, 1e-6, name + " " + key);
			same.accept("damage", g.damage());
			same.accept("pellets", (double) g.pellets());
			same.accept("cycleTime", g.cycle());
			same.accept("burst", (double) g.burst());
			same.accept("burstCycleTime", g.burstGap());
			same.accept("magazine", (double) g.magazine());
			same.accept("reloadTime", g.reload());
			same.accept("falloffStart", g.near());
			same.accept("falloffEnd", g.far());
			same.accept("falloffEndScale", Arms.FAR_SHARE);
			same.accept("bulletSpeed", g.speed());
			same.accept("gravityScale", g.gravity() / 800);
			same.accept("lifetime", g.life());
			same.accept("radius", g.radius());
			same.accept("spread", g.spread());
			assertEquals(w.get("reloadsSingly").getAsBoolean(), g.single(), name);
		}
	}

	private static double[] at(String hero) {
		var gun = Arms.of(hero).gun();
		return new double[] {gun.damage(5 * 64, 1), gun.damage(15 * 64, 1), gun.damage(30 * 64, 1)};
	}

	@Test
	void bulletsMeetBodiesAndHeads() {
		var arms = Arms.of("atlas");
		var body = new Shots.Body(0, 0, 640, 0, 0, 180, false, false);
		var head = body.head(arms);
		var hit = Shots.hit(body, arms, new Point(0, 60, 0), new Point(0, 60, 700), 3);
		assertNotNull(hit);
		assertFalse(hit.head());
		assertEquals(620 / 700.0, hit.t(), 0.01);
		assertTrue(Shots.hit(body, arms, new Point(head.x(), head.y() + 6, 0), new Point(head.x(), head.y() + 6, 700), 3).head());
		assertNull(Shots.hit(body, arms, new Point(0, head.y() + 20, 0), new Point(0, head.y() + 20, 700), 3));
		assertNull(Shots.hit(body, arms, new Point(30, 60, 0), new Point(30, 60, 700), 3));
		assertNull(Shots.hit(body, arms, new Point(0, 60, 0), new Point(0, 60, 600), 3), "not there yet");
	}

	@Test
	void bouncesGoToWhoeverIsNearestTheWay() {
		var bounce = Arms.of("unicorn").gun().bounce();
		var at = new Point(0, 50, 0);
		var on = Shots.bounce(bounce, at, new Point(0, 0, 1), null, List.of(new Point(60, 50, 300), new Point(20, 50, 300), new Point(0, 50, -300)), (a, b, c, d, e, f, g) -> {});
		assertEquals(20 / Math.hypot(20, 300), on.x(), 1e-6);
		assertNull(Shots.bounce(bounce, at, new Point(0, 0, 1), null, List.of(new Point(300, 50, 300)), (a, b, c, d, e, f, g) -> {}));
		assertNotNull(Shots.bounce(bounce, at, new Point(0, 0, 1), new Point(0, 0, -1), List.of(new Point(0, 50, -300)), (a, b, c, d, e, f, g) -> {}), "back off a wall");
	}

	/** A field that's forgotten would put players back now and then, with nothing to show why. */
	@Test
	void theStateIsWhole() throws ReflectiveOperationException {
		var g = new Ground("gigawatt");
		g.fighter.put(Effect.SLOW, 0.3, 20);
		g.fighter.put(Effect.WEAK, 0.25, 9);
		g.fighter.boost(Boost.MAGAZINE, 0.5);
		g.play(3, n -> Press.FIRE | HeroMove.AHEAD);
		g.play(0.7, n -> Press.MELEE | HeroMove.AHEAD);
		same(g.fighter, new Fighter("gigawatt", 5), 0.3, 0.25);
		var h = new Ground("haze");
		h.fighter.level(Arms.LEVEL_MOST);
		h.play(1.3, n -> n == 0 ? Press.ABILITY << 1 : n == 40 ? Press.ABILITY << 3 : 0);
		assertTrue(h.fighter.casting(3) && h.fighter.castIn(1) > 0);
		same(h.fighter, new Fighter("haze", 5), -1, -1);
	}

	private static void same(Fighter one, Fighter back, double first, double second) throws ReflectiveOperationException {
		back.state(one.state());
		assertArrayEquals(one.state(), back.state());
		for (var f : Fighter.class.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers()) || f.getName().equals("happened") || f.getName().equals("arms") || f.getName().equals("skills")) continue;
			f.setAccessible(true);
			Object a = f.get(one), b = f.get(back);
			if (a instanceof double[] d) assertArrayEquals(d, (double[]) b, f.getName());
			else if (a instanceof int[] n) assertArrayEquals(n, (int[]) b, f.getName());
			else if (a instanceof Object[] slots) {
				for (int i = 0; i < slots.length; i++) for (var in : slots[i].getClass().getDeclaredFields()) {
					in.setAccessible(true);
					Object x = in.get(slots[i]), y = in.get(((Object[]) b)[i]);
					if (x instanceof double[] d) assertArrayEquals(d, (double[]) y, in.getName());
					else assertEquals(x, y, in.getName());
				}
			}
			else assertEquals(a, b, f.getName());
		}
		if (first > 0) assertEquals(2, Arrays.stream(back.state()).filter(d -> d == first || d == second).count());
	}

	/** Every ability there is, with every upgrade: it takes effect after its delay, once for a press, and comes back when it should. */
	@Test
	void abilitiesTakeEffectAndComeBack() {
		for (String name : HEROES) for (int i = 0; i < 4; i++) {
			var g = new Ground(name);
			var f = g.fighter;
			f.level(Arms.LEVEL_MOST);
			var skill = f.skills[i];
			if (skill == null || skill.passive()) continue;
			int key = Press.ABILITY << i, slot = i;
			var cast = new ArrayList<Double>();
			double due = Double.NaN;
			for (int n = 0; n < 64 * 6; n++) {
				// Let go of once: some are held to aim.
				int now = n;
				g.play(1 / 64.0, k -> now < 20 ? key : 0);
				if ((f.happened & Fighter.CAST << slot) != 0) {
					cast.add(g.step / 64.0);
					due = f.castIn(slot);
				}
			}
			assertEquals(1, cast.size(), name + " " + skill.name);
			assertEquals((skill.aims() ? 20 / 64.0 : 0) + skill.delay(f), cast.getFirst(), 0.04, name + " " + skill.name);
			assertTrue(due > 0 || f.castIn(slot) > 0 || f.casting(slot), name + " " + skill.name + " could be used again at once");
		}
	}

	@Test
	void sixteenLevelsBringFourAbilitiesAndTwelveUpgrades() {
		int[] first = {1, 3, 5, 8};
		for (String name : HEROES) {
			var f = new Fighter(name, 0);
			var had = new int[] {-1, -1, -1, -1};
			for (int level = 1; level <= Arms.LEVEL_MOST; level++) {
				f.level(level);
				int more = 0, news = 0;
				for (int i = 0; i < 4; i++) {
					more += f.tier(i) - had[i];
					if (had[i] < 0 && f.tier(i) >= 0) news++;
					had[i] = f.tier(i);
				}
				assertEquals(1, more, name + " at level " + level);
				int at = level;
				assertEquals(Arrays.stream(first).anyMatch(l -> l == at) ? 1 : 0, news, name + " at level " + level);
			}
			assertArrayEquals(new int[] {3, 3, 3, 3}, had, name);
		}
	}

	/** With an urn on their back: they run and jump, and do nothing else until it's gone; it can't be shaken off. */
	@Test
	void theLadenOnlyRun() {
		var g = new Ground("haze");
		g.fighter.level(16);
		g.play(1, n -> HeroMove.AHEAD | Press.FIRE);
		assertTrue(g.when(Fighter.FIRED).size() > 3);
		g.fighter.put(Effect.LADEN, 1, 30);
		g.fighter.cleanse();
		g.happened.clear();
		int all = Press.FIRE | Press.RELOAD | Press.MELEE | Press.ABILITY * 15;
		for (int i = 0; i < 6; i++) {
			g.play(0.25, n -> HeroMove.AHEAD | (n < 2 ? all | HeroMove.DASH_PRESSED : Press.FIRE));
			assertTrue(g.hero.mode == HeroMove.Mode.MOVE, "no dash: " + g.hero.mode);
		}
		assertEquals(0, g.happened.size());
		assertEquals(0, g.fighter.doing() & ~Fighter.RELOADING);
		assertTrue(g.hero.speed() > g.hero.feel.get("base") * 0.9);
		g.play(0.1, n -> n == 0 ? Press.PARRY : 0);
		assertEquals(1, g.when(Fighter.PARRIES).size());
		g.fighter.take(Effect.LADEN);
		g.play(1.5, n -> 0);
		g.play(1, n -> Press.FIRE);
		assertTrue(g.when(Fighter.FIRED).size() > 3);
	}

	@Test
	void pickupsHealAndShortenCooldowns() {
		var f = new Fighter("haze", 0);
		double regen = f.boost(Boost.MORE_REGEN), cooldown = f.boost(Boost.COOLDOWN);
		f.put(Effect.MENDING, 6, 120);
		f.put(Effect.READY, 0.25, 120);
		assertEquals(regen + 6, f.boost(Boost.MORE_REGEN));
		assertEquals(cooldown + 0.25, f.boost(Boost.COOLDOWN));
	}
}
