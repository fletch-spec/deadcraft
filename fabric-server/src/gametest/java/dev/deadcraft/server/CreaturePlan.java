package dev.deadcraft.server;

import dev.deadcraft.server.match.Layout;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Plan;
import dev.deadcraft.server.match.TestArena.Kind;
import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A meadow with one of everything there is to do on a map, and in each boss's square a tree, a glass wall and a log pile to run into. */
final class CreaturePlan implements Plan {
	static final int HALF = 56, BOTTOM = -3, TOP = 34, SQUARE = 34, SQUARE_HALF = 16;

	private final Map<Pos, Kind> blocks = new HashMap<>();
	private final List<Place> places = new ArrayList<>();

	/** {@code bosses}: with those, in their stages. {@code camps}, {@code crates}: that many more, for measuring what they cost. */
	CreaturePlan(boolean bosses, int camps, int crates) {
		for (int x = -HALF; x < HALF; x++) for (int z = -HALF; z < HALF; z++) {
			blocks.put(new Pos(x, -2, z), Kind.STONE);
			blocks.put(new Pos(x, -1, z), Kind.GRASS);
			// Nobody is to be thrown off it.
			if (x == -HALF || x == HALF - 1 || z == -HALF || z == HALF - 1) for (int y = 0; y < 20; y++) blocks.put(new Pos(x, y, z), Kind.BARRIER);
		}
		String[] names = {"captain", "warden", "wither", "dragon"};
		for (int i = 0; i < 4; i++) {
			int x = i % 2 == 0 ? -SQUARE : SQUARE, z = i < 2 ? -SQUARE : SQUARE;
			if (bosses) places.add(new Place("boss", new Pos(x, 0, z), 0, Map.of("name", names[i], "half", "" + SQUARE_HALF, "high", "22")));
			tree(x + 10, z + 10);
			for (int k = -2; k <= 2; k++) for (int y = 0; y < 3; y++) blocks.put(new Pos(x - 10, y, z + k), Kind.GLASS);
			for (int k = 0; k < 3; k++) log(x + 4 + k, 0, z - 11);
		}
		place("camp", 0, -36, Map.of("strength", "1", "radius", "10", "piece", "Room Service"));
		place("camp", -36, 0, Map.of("strength", "2", "radius", "10"));
		place("camp", 36, 0, Map.of("strength", "3", "radius", "10"));
		tree(5, -40);
		tree(-40, 5);
		tree(40, 5);
		for (int i = 0; i < 6; i++) place("crate", -10 + 4 * i, 14, Map.of());
		String[] pickups = {"fire", "speed", "health", "cooldown"};
		for (int i = 0; i < 4; i++) place("pickup", -9 + 6 * i, 24, Map.of("what", pickups[i]));
		place("urn", 0, 50, Map.of());
		place("urn", 4, 44, Map.of());
		place("dropoff", 0, -52, Map.of("name", "the north gate"));
		place("dropoff", 10, 52, Map.of("name", "the south gate"));
		place("animal", -16, -14, Map.of("what", "sheep", "name", "the green"));
		place("animal", 18, -20, Map.of("what", "cow"));
		place("animal", -14, 36, Map.of("what", "pig"));
		// No water here, but that's all they know of it.
		for (int[] at : new int[][] {{-50, -12}, {50, -12}, {-50, 14}, {50, 14}, {-14, 50}, {20, 50}, {-14, -50}, {20, -50}}) place("frog", at[0], at[1], Map.of());
		for (int i = 0; i < camps; i++) place("camp", -44 + i % 6 * 17, -44 + i / 6 * 28, Map.of("strength", "" + (1 + i % 3), "radius", "10"));
		for (int i = 0; i < crates; i++) place("crate", -52 + i % 25 * 4, -50 + i / 25 * 10, Map.of());
	}

	private void place(String kind, int x, int z, Map<String, String> more) {
		places.add(new Place(kind, new Pos(x, 0, z), 0, more));
	}

	private void log(int x, int y, int z) {
		blocks.put(new Pos(x, y, z), Kind.LOG);
		// Grass under a block turns to dirt by itself.
		if (y == 0) blocks.put(new Pos(x, -1, z), Kind.DIRT);
	}

	private void tree(int x, int z) {
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int y = 4; y < 6; y++) blocks.put(new Pos(x + dx, y, z + dz), Kind.LEAVES);
		for (int y = 0; y < 5; y++) log(x, y, z);
	}

	@Override
	public String block(int x, int y, int z) {
		var kind = blocks.get(new Pos(x, y, z));
		return kind == null ? null : kind.block();
	}

	@Override
	public Layout layout() {
		return new Layout("Creatures", List.of(new Spot(0, 0, 0, 0), new Spot(4, 0, 0, 0), new Spot(-4, 0, 0, 0), new Spot(8, 0, 0, 0), new Spot(-8, 0, 0, 0), new Spot(12, 0, 0, 0)), List.of(), new Spot(0, 0, 6, 0), new Spot(0, 8, 0, 0),
			0, 0, HALF * 2, 24, HALF * 2, new Pos(-HALF, BOTTOM, -HALF), new Pos(HALF, TOP, HALF), new Layout.Extras(List.of(), List.of(), List.of(), null, false, List.copyOf(places)));
	}
}
