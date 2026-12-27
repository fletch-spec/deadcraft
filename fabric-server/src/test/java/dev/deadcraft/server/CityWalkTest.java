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
			// Level, and nothing in it but air.
			int half = (int) place.number("half", 0), high = (int) place.number("high", 0);
			for (int x = -half; x <= half; x++) for (int z = -half; z <= half; z++) {
				String under = city.block(at.x() + x, at.y() - 1, at.z() + z);
				if (under == null || shape(under).length == 0) wrong.add(place + " has a hole at " + x + " " + z);
				for (int y = 0; y < high; y++) {
					String in = city.block(at.x() + x, at.y() + y, at.z() + z);
					if (in != null && shape(in).length != 0 && !in.contains("lantern[") && !in.contains("chain")) wrong.add(place.more().get("name") + ": " + in + " at " + x + " " + y + " " + z);
				}
			}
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

	/** With their feet: each hero from a start to places, as a bot goes. */
	@Test
	void theyWalkEverywhere() {
		var starts = city.layout().pedestals();
		var places = city.layout().extras().places();
		var said = new ConcurrentLinkedQueue<String>();
		var took = new ConcurrentLinkedQueue<Double>();
		int threads = Math.min(4, Runtime.getRuntime().availableProcessors());
		IntStream.range(0, threads).parallel().forEach(t -> {
			var paths = paths();
			for (int i = t; i < places.size() * starts.size(); i += threads) {
				var to = places.get(i / starts.size());
				var start = starts.get(i % starts.size());
				// Crates from one start each: there are many.
				if (to.kind().equals("crate") && i / starts.size() % starts.size() != i % starts.size()) continue;
				var hero = Hero.values()[(i / starts.size() + i) % Hero.values().length];
				var log = new StringBuilder();
				double s = BotWalkTest.walk(paths, hero, start.x() + 0.5, start.y(), start.z() + 0.5, to.at().x() + 0.5, to.at().y(), to.at().z() + 0.5, log);
				if (s < 0) said.add(hero + " from " + start + " to " + to + "\n" + log.substring(Math.max(0, log.length() - 260)));
				else took.add(s);
			}
		});
		System.out.printf("city: %d walks arrived, %.0f s on average, the longest %.0f; %d came to nothing%n", took.size(), took.stream().mapToDouble(d -> d).average().orElse(0), took.stream().mapToDouble(d -> d).max().orElse(0), said.size());
		said.stream().limit(40).forEach(System.out::println);
		assertTrue(said.size() < 0.03 * took.size());
	}
}
