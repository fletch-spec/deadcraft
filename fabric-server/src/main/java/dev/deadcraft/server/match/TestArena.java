package dev.deadcraft.server.match;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A plain arena to play on until there is a real map, as blocks relative to an origin (no Minecraft in here).
 * The origin is the middle of the arena at ground level: y 0 is the first layer above the ground.
 *
 * <p>96 blocks square, so all of it fits over the Deadlock void map's floor (128 blocks). Four equal quarters,
 * each turned a quarter turn from the last, round a raised middle with the best chests. Only full blocks
 * and bottom slabs: climbs are half-block steps, which Deadlock's heroes walk up.
 */
public final class TestArena implements Plan {
	public static final String NAME = "Test arena";
	/** Blocks from the middle to the outside of the wall. */
	public static final int HALF = 48;
	public static final int BOTTOM = -3, TOP = 46;
	private static final int WALL = 8, BARRIER_TOP = 24, LOBBY = 40;
	private static final double PEDESTAL_RADIUS = 18;

	/** With Minecraft's own word for each. */
	public enum Kind {
		GRASS("grass_block"), STONE("stone"), PATH("coarse_dirt"), BRICK("bricks"), SLAB("stone_brick_slab"), LOG("oak_log"), LEAVES("oak_leaves[persistent=true]"), GOLD("gold_block"),
		PEDESTAL("chiseled_quartz_block"), GLASS("glass"), LIGHT("sea_lantern"), BARRIER("barrier"), CHEST("chest"), DIRT("dirt"), MOSSY("mossy_stone_bricks"), STONE_BRICK("stone_bricks"),
		POST("spruce_fence"), LANTERN("lantern"), HANGING("lantern[hanging=true]"), SOUL("soul_lantern"),
		BUTTON_NORTH("stone_button[facing=north]"), BUTTON_SOUTH("stone_button[facing=south]"), BUTTON_WEST("stone_button[facing=west]"), BUTTON_EAST("stone_button[facing=east]");

		final String block;

		Kind(String block) {
			this.block = block;
		}

		/** As Minecraft writes it. */
		public String block() {
			return block;
		}
	}

	public record Pos(int x, int y, int z) {}

	/** Where a player stands: the middle of the block's floor, looking along {@code yaw} (Minecraft degrees). */
	public record Spot(int x, int y, int z, float yaw) {}

	public record Chest(Pos pos, Loot.ChestKind kind) {}

	private final Map<Pos, Kind> blocks = new LinkedHashMap<>();
	private final List<Spot> pedestals = new ArrayList<>();
	private final List<Chest> chests = new ArrayList<>();

	public TestArena() {
		ground();
		walls();
		middle();
		for (int turn = 0; turn < 4; turn++) quarter(turn);
		placePedestals();
		lobby();
	}

	/** What a match needs to know of it. */
	@Override
	public Layout layout() {
		return new Layout(NAME, pedestals, chests, lobbySpot(), lobbySpot(), 0, 0, HALF * 2, 12, HALF * 2 + 16, new Pos(-HALF, BOTTOM, -HALF), new Pos(HALF, TOP, HALF));
	}

	@Override
	public String block(int x, int y, int z) {
		var kind = blocks.get(new Pos(x, y, z));
		return kind == null ? null : kind.block;
	}

	/** Every block that isn't air. */
	public Map<Pos, Kind> blocks() {
		return Collections.unmodifiableMap(blocks);
	}

	public List<Spot> pedestals() {
		return Collections.unmodifiableList(pedestals);
	}

	public List<Chest> chests() {
		return Collections.unmodifiableList(chests);
	}

	/** Where players wait, above the arena. */
	public Spot lobbySpot() {
		return new Spot(0, LOBBY + 1, 0, 0);
	}

	private void set(int x, int y, int z, Kind kind) {
		blocks.put(new Pos(x, y, z), kind);
	}

	private void ground() {
		for (int x = -HALF; x < HALF; x++) {
			for (int z = -HALF; z < HALF; z++) {
				set(x, -3, z, Kind.STONE);
				set(x, -2, z, Kind.STONE);
				double r = Math.hypot(x + 0.5, z + 0.5);
				boolean path = r < 21 || Math.abs(x + 0.5) < 2 || Math.abs(z + 0.5) < 2;
				set(x, -1, z, path ? Kind.PATH : Kind.GRASS);
			}
		}
	}

	private void walls() {
		for (int i = -HALF; i < HALF; i++) {
			for (int y = 0; y < BARRIER_TOP; y++) {
				Kind kind = y < WALL ? Kind.BRICK : Kind.BARRIER;
				set(i, y, -HALF, kind);
				set(i, y, HALF - 1, kind);
				set(-HALF, y, i, kind);
				set(HALF - 1, y, i, kind);
			}
		}
	}

	private void middle() {
		for (int x = -8; x < 8; x++) {
			for (int z = -8; z < 8; z++) {
				double r = Math.hypot(x + 0.5, z + 0.5);
				if (r < 6) set(x, 0, z, Kind.GOLD);
				else if (r < 7.2) set(x, 0, z, Kind.SLAB);
			}
		}
		for (int x = -1; x < 1; x++) {
			for (int z = -1; z < 1; z++) {
				for (int y = 1; y < 5; y++) set(x, y, z, Kind.STONE);
				set(x, 5, z, Kind.LIGHT);
			}
		}
	}

	/** One quarter, laid out for x and z above 0, turned {@code turn} quarter turns. */
	private void quarter(int turn) {
		new Object() {
			void put(int x, int y, int z, Kind kind) {
				Pos p = turned(x, y, z);
				blocks.put(p, kind);
			}

			Pos turned(int x, int y, int z) {
				for (int i = 0; i < turn; i++) {
					int t = x;
					x = -z - 1;
					z = t;
				}
				return new Pos(x, y, z);
			}

			void box(int x0, int y0, int z0, int x1, int y1, int z1, Kind kind) {
				for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) put(x, y, z, kind);
			}

			void chest(int x, int y, int z, Loot.ChestKind kind) {
				put(x, y, z, Kind.CHEST);
				chests.add(new Chest(turned(x, y, z), kind));
			}

			void tree(int x, int z) {
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
					if (Math.abs(dx) + Math.abs(dz) < 4) for (int y = 4; y <= 5; y++) put(x + dx, y, z + dz, Kind.LEAVES);
					if (Math.abs(dx) + Math.abs(dz) < 2) put(x + dx, 6, z + dz, Kind.LEAVES);
				}
				for (int y = 0; y <= 5; y++) put(x, y, z, Kind.LOG);
			}

			void build() {
				chest(3, 1, 3, Loot.ChestKind.CENTRE);

				// Cover between the pedestals and the middle.
				box(9, 0, 8, 9, 1, 10, Kind.BRICK);

				// A block of high ground, 5 up, with a two-wide climb of half steps along its side.
				box(28, 0, 28, 35, 4, 35, Kind.BRICK);
				for (int step = 1; step <= 10; step++) {
					int x = 17 + step;
					for (int z = 28; z <= 29; z++) {
						for (int y = 0; y < step / 2; y++) put(x, y, z, Kind.BRICK);
						if (step % 2 == 1) put(x, step / 2, z, Kind.SLAB);
					}
				}
				box(28, 5, 35, 35, 5, 35, Kind.BRICK);  // parapet on the two outer sides
				box(35, 5, 28, 35, 5, 35, Kind.BRICK);
				chest(33, 5, 33, Loot.ChestKind.OUTER);

				// A house with a doorway at each end and a window in each side.
				box(6, 0, 34, 15, 3, 41, Kind.STONE);
				box(7, 0, 35, 14, 3, 40, null);
				box(6, 4, 34, 15, 4, 41, Kind.SLAB);
				box(6, 0, 37, 6, 2, 38, null);
				box(15, 0, 37, 15, 2, 38, null);
				box(10, 1, 34, 11, 2, 34, null);
				box(10, 1, 41, 11, 2, 41, null);
				chest(10, 0, 40, Loot.ChestKind.OUTER);

				// Low walls to fight round.
				box(34, 0, 12, 41, 1, 12, Kind.BRICK);
				box(37, 0, 5, 37, 1, 11, Kind.BRICK);
				chest(39, 0, 11, Loot.ChestKind.OUTER);

				chest(44, 0, 44, Loot.ChestKind.OUTER);

				tree(24, 10);
				tree(27, 20);
				tree(41, 24);
				tree(20, 40);
				tree(40, 41);
			}
		}.build();
		blocks.values().removeIf(k -> k == null);
	}

	private void placePedestals() {
		for (int i = 0; i < Match.MAX_PLAYERS; i++) {
			// Half a step round from the axes, so none stands nearer a path or a quarter's cover than the rest.
			double angle = Math.toRadians(60 * i + 15);
			int x = (int) Math.floor(PEDESTAL_RADIUS * Math.cos(angle)), z = (int) Math.floor(PEDESTAL_RADIUS * Math.sin(angle));
			set(x, 0, z, Kind.PEDESTAL);
			float yaw = (float) Math.toDegrees(Math.atan2(x + 0.5, -(z + 0.5)));  // towards the middle
			pedestals.add(new Spot(x, 1, z, yaw));
		}
	}

	private void lobby() {
		for (int x = -6; x < 6; x++) {
			for (int z = -6; z < 6; z++) {
				boolean edge = x == -6 || x == 5 || z == -6 || z == 5;
				set(x, LOBBY, z, Kind.GLASS);
				if (edge) for (int y = 1; y < 5; y++) set(x, LOBBY + y, z, Kind.GLASS);
				set(x, LOBBY + 5, z, Kind.BARRIER);
			}
		}
	}
}
