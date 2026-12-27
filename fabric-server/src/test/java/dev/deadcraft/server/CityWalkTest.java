package dev.deadcraft.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.deadcraft.server.match.City;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The city, with the shapes Minecraft gives its blocks: whether everyone can get everywhere, and back. */
class CityWalkTest {
	private static final double[] NONE = {};
	private static final Map<String, double[]> SHAPES = new ConcurrentHashMap<>();
	private static City city;

	@BeforeAll
	static void build() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		city = new City();
	}

	private static double[] shape(String block) {
		try {
			var boxes = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, block, false).blockState().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
			return boxes.stream().flatMapToDouble(b -> Arrays.stream(new double[] {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ})).toArray();
		} catch (CommandSyntaxException e) {
			throw new AssertionError(block, e);
		}
	}

	private static BotPaths paths() {
		return new BotPaths((x, y, z) -> {
			String block = city.block(x, y, z);
			return block == null ? NONE : SHAPES.computeIfAbsent(block, CityWalkTest::shape);
		}, city.layout().from().y(), city.layout().to().y());
	}

	private static BotPaths.Spot spot(BotPaths paths, Pos p) {
		return paths.spot(p.x() + 0.5, p.y(), p.z() + 0.5);
	}

	@Test
	void everythingStandsWhereItCan() {
		var paths = paths();
		var l = city.layout();
		var wrong = new ArrayList<String>();
		for (var place : l.extras().places()) {
			var at = place.at();
			if (!paths.floor(at.x() + 0.5, at.y(), at.z() + 0.5, 0.1) || city.block(at.x(), at.y(), at.z()) != null) wrong.add("nothing to stand on, or something in the way: " + place + " " + city.block(at.x(), at.y() - 1, at.z()) + " " + city.block(at.x(), at.y(), at.z()));
			if (!place.kind().equals("boss")) continue;
			// Level, open, and with a little to step behind.
			int cover = 0;
			int half = (int) place.number("half", 0), high = (int) place.number("high", 0);
			for (int x = -half; x <= half; x++) for (int z = -half; z <= half; z++) {
				String under = city.block(at.x() + x, at.y() - 1, at.z() + z);
				if (under == null || shape(under).length == 0) wrong.add(place + " has a hole at " + x + " " + z);
				String foot = city.block(at.x() + x, at.y(), at.z() + z);
				boolean covered = foot != null && shape(foot).length != 0 && Math.hypot(x, z) > 5;
				if (covered) cover++;
				for (int y = 0; y < high && !covered; y++) {
					String in = city.block(at.x() + x, at.y() + y, at.z() + z);
					if (in != null && shape(in).length != 0 && !in.contains("lantern[") && !in.contains("chain")) wrong.add(place.more().get("name") + ": " + in + " at " + x + " " + y + " " + z);
				}
			}
			if (cover < 8 || cover > 30) wrong.add(place.more().get("name") + "'s square has " + cover + " blocks of cover");
		}
		for (var chest : l.chests()) {
			var at = chest.pos();
			int sides = 0;
			for (int[] s : new int[][] {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) if (paths.floor(at.x() + s[0] + 0.5, at.y(), at.z() + s[1] + 0.5, 0.1)) sides++;
			if (sides < 2 || city.block(at.x(), at.y() + 1, at.z()) != null || city.block(at.x(), at.y() + 2, at.z()) != null || !paths.floor(at.x() + 0.5, at.y() + 1, at.z() + 0.5, 0.2)) wrong.add("no room for " + chest + ", " + sides + " sides, on " + city.block(at.x(), at.y() - 1, at.z()));
		}
		wrong.stream().limit(60).forEach(System.out::println);
		assertEquals(0, wrong.size());
		for (int i = 0; i < 6; i++) for (int j = 0; j < i; j++) {
			Spot a = l.pedestals().get(i), b = l.pedestals().get(j);
			assertTrue(Math.hypot(a.x() - b.x(), a.z() - b.z()) > 90, a + " " + b);
		}
	}

	/** From every start to everything, and from everywhere someone can get to, back to a start. */
	@Test
	void nobodyIsTrapped() {
		var paths = paths();
		var l = city.layout();
		var start = l.pedestals().stream().map(s -> spot(paths, new Pos(s.x(), s.y(), s.z()))).toList();
		var from = new HashMap<Long, List<BotPaths.Spot>>();
		var seen = new HashMap<Long, BotPaths.Spot>();
		var queue = new ArrayDeque<BotPaths.Spot>();
		queue.add(start.getFirst());
		seen.put(start.getFirst().key(), start.getFirst());
		while (!queue.isEmpty()) {
			var at = queue.poll();
			for (var to : paths.next(at)) {
				from.computeIfAbsent(to.key(), k -> new ArrayList<>()).add(at);
				if (seen.put(to.key(), to) == null) queue.add(to);
			}
		}
		var back = new HashSet<Long>();
		queue.add(start.getFirst());
		back.add(start.getFirst().key());
		while (!queue.isEmpty()) for (var before : from.getOrDefault(queue.poll().key(), List.of())) if (back.add(before.key())) queue.add(before);
		var traps = seen.values().stream().filter(s -> !back.contains(s.key())).toList();
		System.out.println("city: " + seen.size() + " places to stand, " + traps.size() + " with no way back");
		// One of each group.
		var left = new HashSet<>(traps);
		while (!left.isEmpty()) {
			var first = left.iterator().next();
			var group = left.stream().filter(s -> s.far(first) < 12).toList();
			left.removeAll(group);
			System.out.println(group.size() + " near " + first + " " + city.block(first.x(), first.y() - 1, first.z()));
		}
		for (var s : start) assertTrue(seen.containsKey(s.key()) && back.contains(s.key()), "" + s);
		var never = new ArrayList<Place>();
		for (var p : l.extras().places()) {
			var at = spot(paths, p.at());
			if (at == null || !seen.containsKey(at.key())) never.add(p);
		}
		System.out.println("never reached: " + never);
		assertEquals(List.of(), never);
		assertEquals(0, traps.size());
	}

	/** What mobs, bosses, crates and the urn want of their places. */
	@Test
	void placesSuitWhatComesThere() {
		var paths = paths();
		var l = city.layout();
		var wrong = new ArrayList<String>();
		for (var p : l.extras().places()) {
			var at = p.at();
			String in = city.block(at.x(), at.y(), at.z()), under = city.block(at.x(), at.y() - 1, at.z());
			if (List.of("crate", "pickup").contains(p.kind()) && (in != null || under == null || shape(under).length != 6 || shape(under)[4] < 1)) wrong.add(p + " is in " + in + " on " + under);
			if (p.kind().equals("camp")) {
				// Mobs walk: up a block at most, down three.
				int radius = (int) p.number("radius", 10), ground = 0, reached = 0, low = 0;
				var first = spot(paths, at);
				var seen = new HashMap<Long, BotPaths.Spot>(Map.of(first.key(), first));
				var queue = new ArrayDeque<>(List.of(first));
				while (!queue.isEmpty()) {
					var s = queue.poll();
					for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int dy = 1; dy >= -3; dy--) {
						if (!paths.floor(s.x() + d[0] + 0.5, s.y() + dy, s.z() + d[1] + 0.5, 0.1)) continue;
						var to = spot(paths, new Pos(s.x() + d[0], s.y() + dy, s.z() + d[1]));
						if (to != null && to.x() == s.x() + d[0] && to.z() == s.z() + d[1] && Math.hypot(to.x() - at.x(), to.z() - at.z()) <= radius && seen.put(to.key(), to) == null) queue.add(to);
						break;
					}
				}
				for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) if (Math.hypot(x, z) <= radius) ground++;
				reached = seen.size();
				for (var s : seen.values()) if (city.block(s.x(), s.y() + 2, s.z()) != null && !city.block(s.x(), s.y() + 2, s.z()).startsWith("light[")) low++;
				double off = seen.values().stream().filter(s -> Math.abs(s.y() - at.y()) > 2).count() / (double) reached;
				String said = String.format("camp %s strength %.0f: %d of %d reached on foot, %.0f%% more than 2 up or down, %d under 3 high", at, p.number("strength", 1), reached, ground, off * 100, low);
				System.out.println(said);
				if (reached < ground * 0.4 || off > 0.3 || p.number("strength", 1) >= 3 && low > reached * 0.1) wrong.add(said);
			}
			if (p.kind().equals("boss")) {
				int half = (int) p.number("half", 12), high = (int) p.number("high", 5), solid = 0, holes = 0, headroom = 99;
				for (int x = -half; x <= half; x++) for (int z = -half; z <= half; z++) {
					boolean stands = false;
					for (int y = -1; y <= 1; y++) stands |= paths.floor(at.x() + x + 0.5, at.y() + y, at.z() + z + 0.5, 0.1);
					if (stands) solid++;
					boolean hole = true;
					for (int y = 2; y >= -4; y--) hole &= city.block(at.x() + x, at.y() + y, at.z() + z) == null;
					if (hole) holes++;
					int up = 1;
					while (up < 60 && (city.block(at.x() + x, at.y() + up, at.z() + z) == null || city.block(at.x() + x, at.y() + up, at.z() + z).startsWith("light["))) up++;
					if (stands) headroom = Math.min(headroom, up);
				}
				int all = (2 * half + 1) * (2 * half + 1);
				String said = "boss " + p.more().get("name") + " at " + at + ": " + solid + " of " + all + " to stand on, " + holes + " holes, headroom " + headroom + " of " + high;
				System.out.println(said);
				if (solid < all * 0.85 || holes > 0) wrong.add(said);
			}
		}
		var off = l.places("dropoff");
		for (var urn : l.places("urn")) System.out.printf("urn %s: %.0f and %.0f to the drop-offs%n", urn.at(), far(urn, off.get(0)), far(urn, off.get(1)));
		System.out.printf("drop-offs %.0f apart%n", far(off.get(0), off.get(1)));
		if (far(off.get(0), off.get(1)) < 150) wrong.add("the drop-offs are too near each other");
		wrong.forEach(System.out::println);
		assertEquals(0, wrong.size());
	}

	private static double far(Place a, Place b) {
		return Math.hypot(a.at().x() - b.at().x(), a.at().z() - b.at().z());
	}

	/** With their feet: heroes by turns from the starts to every place, as a bot goes. DEADCRAFT_TESTS=city: from every start to each, some minutes; otherwise from one. */
	@Test
	void theyWalkEverywhere() {
		var starts = city.layout().pedestals();
		var places = city.layout().extras().places();
		boolean all = "city".equals(System.getenv("DEADCRAFT_TESTS"));
		ConcurrentLinkedQueue<String> again = new ConcurrentLinkedQueue<>(), never = new ConcurrentLinkedQueue<>();
		var took = new ConcurrentLinkedQueue<Double>();
		int threads = Math.min(4, Runtime.getRuntime().availableProcessors());
		IntStream.range(0, threads).parallel().forEach(t -> {
			var paths = paths();
			for (int i = t; i < places.size() * starts.size(); i += threads) {
				var to = places.get(i / starts.size());
				var start = starts.get(i % starts.size());
				// Crates always from one start each: there are many.
				if ((to.kind().equals("crate") || !all) && i / starts.size() % starts.size() != i % starts.size()) continue;
				// A bot now and then goes in circles till its time is up: then another hero tries the same way.
				double s = -1;
				for (int go = 0; go < 2 && s < 0; go++) {
					var hero = Hero.values()[(i / starts.size() + i + go) % Hero.values().length];
					var log = new StringBuilder();
					s = BotWalkTest.walk(paths, hero, start.x() + 0.5, start.y(), start.z() + 0.5, to.at().x() + 0.5, to.at().y(), to.at().z() + 0.5, 260, log);
					if (s < 0) (go == 0 ? again : never).add(hero + " from " + start + " to " + to + "\n" + log.substring(Math.max(0, log.length() - 260)));
				}
				if (s >= 0) took.add(s);
			}
		});
		System.out.printf("city: %d walks arrived, %.0f s on average, the longest %.0f; %d of them at the second go, %d never%n", took.size(), took.stream().mapToDouble(d -> d).average().orElse(0), took.stream().mapToDouble(d -> d).max().orElse(0), again.size() - never.size(), never.size());
		never.forEach(System.out::println);
		assertEquals(0, never.size());
		assertTrue(again.size() < 0.03 * took.size());
	}
}
