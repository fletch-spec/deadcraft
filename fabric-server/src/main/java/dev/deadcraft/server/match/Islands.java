package dev.deadcraft.server.match;

import dev.deadcraft.server.match.TestArena.Chest;
import dev.deadcraft.server.match.TestArena.Kind;
import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Floating islands over nothing (no Minecraft in here). Y 0 is the first layer above the main island's ground.
 * Round the main island: six where players start, all alike; between those, six islets; further out, three high ones.
 * Pillars lead from each start to the main island and on to the islets, near enough to jump. Those from the starts to the
 * islets and up to the high ones are further apart: for a dash and a double jump.
 */
public final class Islands implements Plan {
	/** Goes up with every change to the blocks: islands built by an older version are built again. */
	public static final int VERSION = 4;
	public static final String NAME = "Floating Islands";
	private static final int HALF = 80, LOBBY_Z = -128, LOBBY_Y = 14, LOBBY_RADIUS = 9;
	private static final int BOTTOM = -36, TOP = 90, FALL_BELOW = -30;
	private static final int MAIN = 24, START_AT = 56, START = 10, ISLET_AT = 38, ISLET = 5, ISLET_Y = 3, HIGH_AT = 69, HIGH = 5, HIGH_Y = 10;
	/** Blocks of nothing between pillars: anyone can jump the first. */
	private static final double JUMP = 2.4, DASH = 7;
	private static final int PILLAR = 3;
	/** The lobby's tree, from its middle. */
	private static final int TREE_X = -5, TREE_Z = -4;

	private record Island(int x, int z, int y) {}

	private final Map<Pos, Kind> blocks = new LinkedHashMap<>();
	private final Map<Long, Integer> surface = new HashMap<>();
	private final List<Spot> starts = new ArrayList<>();
	private final List<Chest> chests = new ArrayList<>();

	public Islands() {
		var main = island(0, 0, 0, MAIN, 0.4);
		var outer = new ArrayList<Island>();
		var islets = new ArrayList<Island>();
		var high = new ArrayList<Island>();
		for (int i = 0; i < 6; i++) {
			outer.add(around(START_AT, 60 * i, i % 2 == 0 ? 2 : -2, START));
			islets.add(around(ISLET_AT, 60 * i + 30, ISLET_Y, ISLET));
			if (i % 2 == 0) high.add(around(HIGH_AT, 60 * i + 30, HIGH_Y, HIGH));
		}
		for (int i = 0; i < 6; i++) {
			path(outer.get(i), main, JUMP);
			path(islets.get(i), main, JUMP);
			path(outer.get(i), islets.get(i), DASH);
			path(outer.get((i + 1) % 6), islets.get(i), DASH);
			if (i % 2 == 0) {
				path(outer.get(i), high.get(i / 2), DASH);
				path(outer.get(i + 1), high.get(i / 2), DASH);
			}
		}
		dressMain();
		for (int i = 0; i < 6; i++) dressStart(outer.get(i), 60 * i);
		for (var islet : islets) {
			chest(islet.x, islet.y, islet.z, Loot.ChestKind.OUTER);
			lamp(islet, Kind.LANTERN);
		}
		for (var top : high) {
			// Hard to get to: always a machine.
			chest(top.x, top.y, top.z, Loot.ChestKind.CENTRE);
			lamp(top, Kind.SOUL);
		}
		lobby();
	}

	@Override
	public String block(int x, int y, int z) {
		var kind = blocks.get(new Pos(x, y, z));
		return kind == null ? null : kind.block;
	}

	public Map<Pos, Kind> blocks() {
		return Collections.unmodifiableMap(blocks);
	}

	@Override
	public Layout layout() {
		var extras = new Layout.Extras(
			List.of(new Layout.Practice(new Pos(-4, LOBBY_Y, LOBBY_Z + 4), 180, false), new Layout.Practice(new Pos(4, LOBBY_Y, LOBBY_Z + 4), 180, true)),
			List.of(
				new Layout.Sign(new Pos(-2, LOBBY_Y, LOBBY_Z + 4), 8, List.of("Practise here!", "Statue: shoot", "it, then pick", "1, 2 or 3")),
				new Layout.Sign(new Pos(2, LOBBY_Y, LOBBY_Z + 4), 8, List.of("Machine: four", "melee hits,", "the last one", "in the light")),
				new Layout.Sign(new Pos(0, LOBBY_Y, LOBBY_Z + 5), 8, List.of("Don't fall!", "Below the", "islands, you're", "out")),
				new Layout.Sign(new Pos(6, LOBBY_Y, LOBBY_Z + 3), 8, List.of("Jump again in", "the air. Press", "Left Shift", "to dash")),
				new Layout.Sign(new Pos(TREE_X + 1, LOBBY_Y, LOBBY_Z + TREE_Z + 1), 12, List.of("Ready?", "Press a button", "on this tree", ""))),
			List.of(), FALL_BELOW, true, List.of());
		return new Layout(NAME, starts, chests, new Spot(0, LOBBY_Y, LOBBY_Z - 3, 0), new Spot(0, 20, -30, 0), 0, 0, HALF * 2, 24, 10_000,
			new Pos(-HALF, BOTTOM, LOBBY_Z - LOBBY_RADIUS * 2), new Pos(HALF, TOP, HALF), extras);
	}

	private void set(int x, int y, int z, Kind kind) {
		blocks.put(new Pos(x, y, z), kind);
	}

	private void chest(int x, int y, int z, Loot.ChestKind kind) {
		set(x, y, z, Kind.CHEST);
		chests.add(new Chest(new Pos(x, y, z), kind));
	}

	private static long key(int x, int z) {
		return (long) x << 32 | z & 0xFFFFFFFFL;
	}

	/** The first free layer above an island's or a pillar's ground here, or null over nothing. */
	Integer surface(int x, int z) {
		return surface.get(key(x, z));
	}

	private Island around(int from, double degrees, int y, int radius) {
		double a = Math.toRadians(degrees);
		return island((int) Math.round(from * Math.cos(a)), (int) Math.round(from * Math.sin(a)), y, radius, a);
	}

	/** Grass on earth on rock, thinning out downwards; {@code turn} turns its uneven outline. */
	private Island island(int cx, int cz, int y, int radius, double turn) {
		int depth = (int) (radius * 0.75) + 3, reach = (int) (radius * 1.25) + 1;
		for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
			double a = Math.atan2(z, x) - turn, edge = radius * (1 + 0.1 * Math.sin(3 * a) + 0.06 * Math.sin(7 * a + 1)), d = Math.hypot(x, z);
			if (d > edge) continue;
			// Rough underneath, the same every time.
			int rough = Math.floorMod((x * 7349 + z * 9151) ^ (x * z * 31), 3);
			int down = Math.max(1, (int) (depth * (1 - Math.pow(d / edge, 1.7))) + rough);
			for (int i = 1; i <= down; i++) set(cx + x, y - i, cz + z, i == 1 ? Kind.GRASS : i <= 3 ? Kind.DIRT : Kind.STONE);
			surface.put(key(cx + x, cz + z), y);
		}
		return new Island(cx, cz, y);
	}

	/** Floating pillars from one island's edge to the other's, at most {@code gap} apart, rising evenly. */
	private void path(Island a, Island b, double gap) {
		double length = Math.hypot(b.x - a.x, b.z - a.z), dx = (b.x - a.x) / length, dz = (b.z - a.z) / length;
		double from = 0, to = length;
		while (over(a, dx, dz, from + 0.25)) from += 0.25;
		while (over(a, dx, dz, to - 0.25)) to -= 0.25;
		double nothing = to - from;
		int n = Math.max(0, (int) Math.ceil((nothing - gap) / (PILLAR + gap)));
		// No higher than one block a jump, or three with a double jump.
		n = Math.max(n, (int) Math.ceil(Math.abs(b.y - a.y) / (gap == JUMP ? 1.0 : 3.0)) - 1);
		double between = (nothing - n * PILLAR) / (n + 1);
		for (int i = 0; i < n; i++) {
			double t = from + between * (i + 1) + PILLAR * (i + 0.5);
			pillar((int) Math.round(a.x + dx * t), (int) Math.round(a.z + dz * t), a.y + (int) Math.round((b.y - a.y) * (i + 1.0) / (n + 1)), gap == JUMP);
		}
	}

	private boolean over(Island a, double dx, double dz, double t) {
		return surface((int) Math.round(a.x + dx * t), (int) Math.round(a.z + dz * t)) != null;
	}

	private void pillar(int cx, int cz, int y, boolean easy) {
		int length = 6 + Math.floorMod(cx * 31 + cz * 17, 6);
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
			boolean corner = x != 0 && z != 0;
			for (int i = 1; i <= (corner ? 2 : x == 0 && z == 0 ? length : length - 3); i++) set(cx + x, y - i, cz + z, i == 1 && !easy ? Kind.GOLD : Math.floorMod(x + z + i, 3) == 0 ? Kind.MOSSY : Kind.STONE_BRICK);
			surface.put(key(cx + x, cz + z), y);
		}
		// A light underneath, to be seen by at night.
		set(cx, y - length - 1, cz, Kind.LIGHT);
	}

	private void tree(int x, int y, int z) {
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
			if (Math.abs(dx) + Math.abs(dz) < 4) for (int h = 4; h <= 5; h++) set(x + dx, y + h, z + dz, Kind.LEAVES);
			if (Math.abs(dx) + Math.abs(dz) < 2) set(x + dx, y + 6, z + dz, Kind.LEAVES);
		}
		for (int h = 0; h <= 5; h++) set(x, y + h, z, Kind.LOG);
		for (int side = -1; side <= 1; side += 2) set(x + side, y + 3, z + side, Kind.HANGING);
	}

	/** A lantern on a post, two blocks up. */
	private void post(int x, int y, int z, Kind light) {
		for (int h = 0; h < 2; h++) set(x, y + h, z, Kind.POST);
		set(x, y + 2, z, light);
	}

	/** On the side away from the middle, where no path arrives. */
	private void lamp(Island at, Kind light) {
		double far = Math.hypot(at.x, at.z);
		post(at.x + (int) Math.round(3 * at.x / far), at.y, at.z + (int) Math.round(3 * at.z / far), light);
	}

	/** A ruin with the best machine, walls to hide behind, and trees. */
	private void dressMain() {
		for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
			double d = Math.hypot(x, z);
			if (d < 4.5) set(x, 0, z, Kind.STONE_BRICK);
			else if (d < 5.6) set(x, 0, z, Kind.SLAB);
			if (d < 6.6) set(x, -1, z, Kind.PATH);
		}
		for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) chest(x, 1, z, Loot.ChestKind.CENTRE);
		// Pillars of the ruin, some broken off.
		int[] tall = {6, 3, 6, 2, 5, 6, 1, 4};
		for (int i = 0; i < 8; i++) {
			double a = Math.toRadians(45 * i + 22.5);
			int x = (int) Math.round(9 * Math.cos(a)), z = (int) Math.round(9 * Math.sin(a));
			for (int y = 0; y < tall[i]; y++) set(x, y, z, y % 3 == 1 ? Kind.MOSSY : Kind.STONE_BRICK);
			set(x, tall[i], z, tall[i] == 6 ? Kind.LIGHT : Kind.LANTERN);
		}
		for (int i = 0; i < 6; i++) {
			// Clear of the paths, which arrive every 30 degrees.
			double a = Math.toRadians(60 * i + 15);
			int x = (int) Math.round(18 * Math.cos(a)), z = (int) Math.round(18 * Math.sin(a));
			chest(x, 0, z, Loot.ChestKind.OUTER);
			// A wall on the side of the middle.
			for (int side = -2; side <= 2; side++) {
				int wx = (int) Math.round(15 * Math.cos(a) - side * Math.sin(a)), wz = (int) Math.round(15 * Math.sin(a) + side * Math.cos(a));
				for (int y = 0; y < (Math.abs(side) == 2 ? 1 : 2); y++) set(wx, y, wz, y == 0 ? Kind.MOSSY : Kind.STONE_BRICK);
			}
			double b = Math.toRadians(60 * i + 45);
			tree((int) Math.round(16 * Math.cos(b)), 0, (int) Math.round(16 * Math.sin(b)));
			post((int) Math.round(12 * Math.cos(b)), 0, (int) Math.round(12 * Math.sin(b)), Kind.LANTERN);
			// At the edge, where the pillars from the starts arrive, clear of the way.
			double edge = Math.toRadians(60 * i + 8);
			post((int) Math.round(20 * Math.cos(edge)), 0, (int) Math.round(20 * Math.sin(edge)), Kind.LANTERN);
		}
	}

	/** Where someone starts: two things to break, a tree and a wall, laid out alike seen from the middle. */
	private void dressStart(Island at, double degrees) {
		double a = Math.toRadians(degrees), outX = Math.cos(a), outZ = Math.sin(a);
		set(at.x, at.y, at.z, Kind.PEDESTAL);
		starts.add(new Spot(at.x, at.y + 1, at.z, (float) Math.toDegrees(Math.atan2(at.x, -at.z))));
		for (int side = -1; side <= 1; side += 2)
			chest(at.x + (int) Math.round(2 * outX - side * 6 * outZ), at.y, at.z + (int) Math.round(2 * outZ + side * 6 * outX), Loot.ChestKind.OUTER);
		tree(at.x + (int) Math.round(6 * outX), at.y, at.z + (int) Math.round(6 * outZ));
		for (int side = 2; side <= 4; side++) for (int y = 0; y < 2; y++)
			set(at.x + (int) Math.round(-5 * outX - side * outZ), at.y + y, at.z + (int) Math.round(-5 * outZ + side * outX), Kind.MOSSY);
		set(at.x + (int) Math.round(-5 * outX - 3 * outZ), at.y + 2, at.z + (int) Math.round(-5 * outZ + 3 * outX), Kind.LANTERN);
	}

	/** An island of its own, outside the border, looking over the others. */
	private void lobby() {
		island(0, LOBBY_Z, LOBBY_Y, LOBBY_RADIUS + 2, 0);
		int tz = LOBBY_Z + TREE_Z;
		tree(TREE_X, LOBBY_Y, tz);
		set(TREE_X, LOBBY_Y + 1, tz - 1, Kind.BUTTON_NORTH);
		set(TREE_X, LOBBY_Y + 1, tz + 1, Kind.BUTTON_SOUTH);
		set(TREE_X - 1, LOBBY_Y + 1, tz, Kind.BUTTON_WEST);
		set(TREE_X + 1, LOBBY_Y + 1, tz, Kind.BUTTON_EAST);
		// On the wall.
		for (int i = 0; i < 8; i++) {
			double a = Math.toRadians(45 * i + 22.5);
			set((int) Math.round(LOBBY_RADIUS * Math.cos(a)), LOBBY_Y + 1, LOBBY_Z + (int) Math.round(LOBBY_RADIUS * Math.sin(a)), Kind.LANTERN);
		}
		set(6, LOBBY_Y, LOBBY_Z - 4, Kind.LIGHT);
		int reach = LOBBY_RADIUS + 1;
		for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
			double d = Math.hypot(x, z);
			if (d > LOBBY_RADIUS - 1 && d <= LOBBY_RADIUS + 0.5) for (int y = 0; y < 9; y++) {
				var pos = new Pos(x, LOBBY_Y + y, LOBBY_Z + z);
				blocks.putIfAbsent(pos, y == 0 ? Kind.MOSSY : Kind.BARRIER);
			}
			if (d <= LOBBY_RADIUS + 0.5) blocks.putIfAbsent(new Pos(x, LOBBY_Y + 9, LOBBY_Z + z), Kind.BARRIER);
		}
	}
}
