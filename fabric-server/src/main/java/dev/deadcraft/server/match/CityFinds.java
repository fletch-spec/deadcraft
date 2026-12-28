package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.BOTTOM;
import static dev.deadcraft.server.match.CityBlocks.HALF;
import static dev.deadcraft.server.match.CityBlocks.SIDES;
import static dev.deadcraft.server.match.CityBlocks.TOP;

import dev.deadcraft.server.match.TestArena.Chest;
import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

/** Where in the finished {@link City} the small things go: statues and machines, crates, what's to pick up. Only where someone can get to from a start. */
final class CityFinds {
	private static final int CHESTS = 60, CRATES = 250, PICKUPS = 16, FROGS = 24;
	/** Frogs keep to the water's edge: that near to somewhere dry, blocks. */
	private static final int EDGE = 3;
	/** How far up someone surely gets in one go. */
	private static final int CLIMB = 3;

	private final City c;
	private final CityBlocks b;
	private final List<Spot> starts;
	private final List<Chest> chests;
	private final List<Layout.Place> places;
	private final BitSet reached = new BitSet();
	private final List<Pos> spots = new ArrayList<>();

	CityFinds(City c, List<Spot> starts, List<Chest> chests, List<Layout.Place> places, List<int[]> kept) {
		this.c = c;
		b = c.b;
		this.starts = starts;
		this.chests = chests;
		this.places = places;
	}

	void find() {
		reach();
		Collections.shuffle(spots, new Random(77));
		for (var m : chests) put(m.pos());
		// Statues: spread evenly over everything, with room to stand all round.
		var statues = spread(CHESTS - chests.size(), 40, chests.stream().map(Chest::pos).toList(), p -> flat(p, 1) && !busy(p, 6));
		for (var p : statues) {
			chests.add(new Chest(p, Loot.ChestKind.OUTER));
			put(p);
		}
		var all = new ArrayList<>(chests.stream().map(Chest::pos).toList());
		for (var p : spread(PICKUPS, 90, List.of(), p -> p.y() >= 5 && flat(p, 1) && !busy(p, 4) && far(all, p, 6))) {
			places.add(new Layout.Place("pickup", p, 0, Map.of()));
			all.add(p);
		}
		// Crates stand against something, two of three of them in the streets.
		for (var p : spread(CRATES, 24, all, p -> flat(p, 0) && !busy(p, 3) && beside(p))) places.add(new Layout.Place("crate", p, 0, Map.of()));
	}

	/** Where frogs may come: spread over all the water there is. */
	void frogs() {
		for (var p : spread(FROGS, 60, List.of(), waters(), p -> !busy(p, 4))) places.add(new Layout.Place("frog", p, 0, Map.of()));
	}

	private void put(Pos p) {
		b.set(p.x(), p.y(), p.z(), "chest[facing=south]");
	}

	private static boolean far(List<Pos> from, Pos p, double far) {
		for (var o : from) if (Math.hypot(Math.hypot(o.x() - p.x(), o.z() - p.z()), 2 * (o.y() - p.y())) < far) return false;
		return true;
	}

	/** That many, as far apart as that many can be. */
	private List<Pos> spread(int n, double apart, List<Pos> others, Predicate<Pos> good) {
		return spread(n, apart, others, spots, good);
	}

	private static List<Pos> spread(int n, double apart, List<Pos> others, List<Pos> spots, Predicate<Pos> good) {
		var fit = spots.stream().filter(good).toList();
		for (; apart > 3; apart *= 0.93) {
			var taken = new ArrayList<>(others);
			var found = new ArrayList<Pos>();
			for (var p : fit) {
				if (found.size() >= n) break;
				if (!far(taken, p, apart)) continue;
				taken.add(p);
				found.add(p);
			}
			if (found.size() >= n) return found;
		}
		throw new IllegalStateException("no room for " + n);
	}

	/** On any water, at its edge: the canal, the harbour and the park's pond. */
	private List<Pos> waters() {
		var found = new ArrayList<Pos>();
		for (int y : new int[] {City.WATER + 1, -1}) for (int x = -HALF + 6; x < HALF - 6; x++) for (int z = -HALF + 6; z < HALF - 6; z++) {
			if (!City.SEA.equals(b.get(x, y - 1, z)) || !b.air(x, y, z) || !b.air(x, y + 1, z) || !b.air(x, y + 2, z)) continue;
			boolean edge = false;
			for (int[] s : SIDES) for (int far = 1; far <= EDGE; far++) edge |= dry(x + s[0] * far, y, z + s[1] * far);
			if (edge) found.add(new Pos(x, y, z));
		}
		Collections.shuffle(found, new Random(78));
		return found;
	}

	/** Whether there's ground beside water: as high as it, or a step up. */
	private boolean dry(int x, int y, int z) {
		for (int h = 0; h <= 1; h++) if (stands(x, y + h, z) && !City.SEA.equals(b.get(x, y + h - 1, z))) return true;
		return false;
	}

	/** Near something else that needs the room. */
	private boolean busy(Pos p, int far) {
		if (c.kept(p.x(), p.z()) && p.y() < 4 && p.y() > -5) return true;
		for (var place : places) {
			double at = place.kind().equals("boss") ? place.number("half", 12) + 2 : place.kind().equals("district") || place.kind().equals("roof") ? 2 : far;
			if (Math.abs(place.at().y() - p.y()) < 5 && Math.max(Math.abs(place.at().x() - p.x()), Math.abs(place.at().z() - p.z())) < at) return true;
		}
		return false;
	}

	/** Level ground {@code r} blocks round it, with nothing on it. */
	private boolean flat(Pos p, int r) {
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			if (!b.full(p.x() + x, p.y() - 1, p.z() + z)) return false;
			for (int h = 0; h < 3; h++) if (!b.air(p.x() + x, p.y() + h, p.z() + z)) return false;
		}
		return true;
	}

	/** Against a wall, but not in anyone's way: at most two sides closed. */
	private boolean beside(Pos p) {
		int walls = 0;
		for (int[] s : SIDES) if (b.full(p.x() + s[0], p.y(), p.z() + s[1])) walls++;
		if (walls != 1 && walls != 2) return false;
		// Not on a window sill or a ledge.
		int floor = 0;
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (stands(p.x() + x, p.y(), p.z() + z)) floor++;
		return floor >= 5;
	}

	private static int index(int x, int y, int z) {
		return ((y - BOTTOM) * HALF * 2 + z + HALF) * HALF * 2 + x + HALF;
	}

	/** Whether someone's feet can be in that block. */
	private boolean stands(int x, int y, int z) {
		if (x <= -HALF || z <= -HALF || x >= HALF - 1 || z >= HALF - 1 || y <= BOTTOM || y > TOP - 3) return false;
		String under = b.get(x, y - 1, z);
		if (under == null || under.startsWith("barrier") && y != City.WATER + 1 || !free(x, y, z) || !free(x, y + 1, z)) return false;
		return b.full(x, y - 1, z) || under.contains("slab") || under.contains("stairs") || under.endsWith("_grate") || under.contains("glass") && !under.contains("pane") || under.startsWith("barrier");
	}

	private boolean free(int x, int y, int z) {
		String at = b.get(x, y, z);
		return at == null || at.contains("grass") || at.contains("fern") || at.contains("shrub") || at.contains("blossom") || at.contains("torch") || at.contains("slab[type=bottom");
	}

	private void reach() {
		var queue = new ArrayDeque<Pos>();
		for (var s : starts) {
			queue.add(new Pos(s.x(), s.y(), s.z()));
			reached.set(index(s.x(), s.y(), s.z()));
		}
		while (!queue.isEmpty()) {
			var p = queue.poll();
			spots.add(p);
			for (int[] s : SIDES) {
				int x = p.x() + s[0], z = p.z() + s[1];
				for (int y = p.y() + CLIMB; y > p.y() - 16; y--) {
					if (!stands(x, y, z)) continue;
					boolean open = true;
					for (int h = p.y() + 2; h <= y + 1; h++) open &= free(p.x(), h, p.z());
					for (int h = y + 2; h <= p.y() + 1; h++) open &= free(x, h, z);
					if (!open || reached.get(index(x, y, z))) continue;
					reached.set(index(x, y, z));
					queue.add(new Pos(x, y, z));
				}
			}
		}
	}
}
