package dev.deadcraft.server;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.move.Feel;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Islands;
import dev.deadcraft.server.match.Plan;
import dev.deadcraft.server.match.TestArena;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.Test;

/** Bots getting about by themselves, over the maps' own blocks. */
class BotWalkTest {
	private static final int WAYS = 60, SECONDS = 180;
	private static final double[] CUBE = {0, 0, 0, 1, 1, 1}, SLAB = {0, 0, 0, 1, 0.5, 1}, LAMP = {0.3, 0, 0.3, 0.7, 0.6, 0.7}, NONE = {};

	private static BotPaths paths(Plan plan) {
		return new BotPaths((x, y, z) -> {
			String name = plan.block(x, y, z);
			return name == null ? NONE : name.contains("slab") ? SLAB : name.contains("lantern") && !name.contains("sea") ? LAMP : CUBE;
		}, plan.layout().from().y(), plan.layout().to().y());
	}

	/** In a match they change their minds on the way, in the middle of a jump too, and look elsewhere: 200 minutes of that. Before they finished a jump they'd begun, 50 fell. */
	@Test
	void changingTheirMindsTheyStayOnTheIslands() {
		var plan = new Islands();
		var starts = plan.layout().pedestals();
		var chests = plan.layout().chests();
		int moves = HeroMove.AHEAD | HeroMove.BACK | HeroMove.LEFT | HeroMove.RIGHT, each = 34;
		var falls = new java.util.concurrent.atomic.AtomicInteger();
		Arrays.stream(Hero.values()).parallel().forEach(hero -> {
			var paths = paths(plan);
			for (int i = 0; i < each; i++) {
				var random = new java.util.Random(i * 31 + hero.ordinal());
				var start = starts.get(i % starts.size());
				var h = new HeroMove(Feel.of(hero.fileName()));
				var f = new Fighter(hero.fileName(), 1);
				h.place((start.x() + 0.5) * 64, start.y() * 64, (start.z() + 0.5) * 64);
				var walk = new BotWalk(paths);
				BotPaths.Spot goal = null;
				int planned = 0, change = 0;
				float look = 0;
				for (int n = 0; n < 64 * 60; n++) {
					if (n >= change) {
						var to = chests.get(random.nextInt(chests.size())).pos();
						goal = paths.spot(to.x() + 1.5, to.y(), to.z() + 0.5);
						change = n + 64 + random.nextInt(64 * 5);
						planned = -999;
						if (random.nextInt(3) == 0) walk.stop();
					}
					if (!walk.search(300, Long.MAX_VALUE / 4) && h.grounded && n - planned > (walk.to() == null ? 32 : 96)) {
						var from = paths.spot(h.x / 64, h.y / 64, h.z / 64);
						if (from != null) walk.go(from, goal);
						planned = n;
					}
					int way = walk.keys(h), keys = Math.max(0, way);
					var to = walk.to();
					if (n % 128 == 0) look = random.nextInt(360) - 180;
					float yaw = to == null ? look : BotPaths.yaw(h, to.ux(), to.uz());
					if (n / 128 % 2 == 1 && way >= 0 && !walk.jumps() && h.grounded) {
						keys = way & ~HeroMove.AHEAD | ((way & HeroMove.AHEAD) == 0 ? 0 : BotWalk.along(yaw - look));
						yaw = look;
					}
					int hold = walk.hold(h, yaw);
					if (hold != 0) keys = keys & ~(moves | HeroMove.JUMP | HeroMove.JUMP_PRESSED) | hold;
					Fighter.step(f, h, new Press(yaw, keys), paths, Fighter.Near.NOBODY);
					if (h.y / 64 < -12) {
						falls.incrementAndGet();
						break;
					}
				}
			}
		});
		assertTrue(falls.get() <= 4, falls + " fell");
	}

	/** Seconds it took; -1 if it fell off, -2 if it never got there. */
	static double walk(BotPaths paths, Hero as, double x, double y, double z, double tx, double ty, double tz, int seconds, StringBuilder log) {
		var h = new HeroMove(Feel.of(as.fileName()));
		var f = new Fighter(as.fileName(), 1);
		h.place(x * 64, y * 64, z * 64);
		var walk = new BotWalk(paths);
		var goal = paths.spot(tx, ty, tz);
		int planned = -99;
		for (int n = 0; n < 64 * seconds; n++) {
			if (!walk.search(300, Long.MAX_VALUE / 4) && h.grounded && n - planned > (walk.to() == null ? 32 : 96)) {
				var from = paths.spot(h.x / 64, h.y / 64, h.z / 64);
				if (from != null && from.far(goal) < 1.5) return n / 64.0;
				if (from != null) walk.go(from, goal);
				planned = n;
			}
			int keys = walk.keys(h);
			var to = walk.to();
			float yaw = to == null ? 0 : BotPaths.yaw(h, to.ux(), to.uz());
			Fighter.step(f, h, new Press(yaw, walk.hold(h, yaw) != 0 ? walk.hold(h, yaw) : Math.max(0, keys)), paths, Fighter.Near.NOBODY);
			if (h.happened != 0 && log != null) log.append(String.format("%.2f: %.1f %.1f %.1f, did %d, to %s%n", n / 64.0, h.x / 64, h.y / 64, h.z / 64, h.happened, to));
			if (h.y / 64 < Math.min(y, ty) - 25) return -1;
		}
		log.append(String.format("ends at %.2f %.2f %.2f, %s, stamina %.1f, on to %s, goal %s, stands on %s%n", h.x / 64, h.y / 64, h.z / 64, h.mode, h.stamina, walk.to(), goal, paths.spot(h.x / 64, h.y / 64, h.z / 64)));
		return -2;
	}

	/** Walks from the starts to the chests, for every hero. How many out of all of them came to nothing. */
	private static double failures(Plan plan) {
		var starts = plan.layout().pedestals();
		var chests = plan.layout().chests();
		var said = new ConcurrentLinkedQueue<String>();
		// Each hero with paths of their own: one isn't for several threads.
		Arrays.stream(Hero.values()).parallel().forEach(hero -> {
			var paths = paths(plan);
			for (int i = 0; i < WAYS; i++) {
				var from = starts.get(i % starts.size());
				var to = chests.get(i * 7 % chests.size()).pos();
				var log = new StringBuilder();
				double took = walk(paths, hero, from.x() + 0.5, from.y(), from.z() + 0.5, to.x() + 1.5, to.y(), to.z() + 0.5, SECONDS, log);
				if (took < 0) said.add(hero + " from " + from + " to " + to + (took == -1 ? " fell" : " never got there") + "\n" + log.substring(Math.max(0, log.length() - 600)));
			}
		});
		System.out.println(said.size() + " came to nothing");
		said.stream().limit(9).forEach(System.out::println);
		return said.size() / (double) (WAYS * Hero.values().length);
	}

	@Test
	void theyCrossTheIslands() {
		assertTrue(failures(new Islands()) < 0.03);
	}

	@Test
	void theyGetAboutTheArena() {
		assertTrue(failures(new TestArena()) == 0);
	}
}
