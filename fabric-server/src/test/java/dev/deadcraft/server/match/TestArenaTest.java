package dev.deadcraft.server.match;

import static org.junit.jupiter.api.Assertions.*;

import dev.deadcraft.server.match.TestArena.Kind;
import dev.deadcraft.server.match.TestArena.Pos;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class TestArenaTest {
	private final TestArena arena = new TestArena();

	/** Whether the half block with its floor at {@code h} half blocks is filled. */
	private boolean filled(int x, int h, int z) {
		Kind kind = arena.blocks().get(new Pos(x, Math.floorDiv(h, 2), z));
		return kind != null && (kind != Kind.SLAB || Math.floorMod(h, 2) == 0);
	}

	/** Feet at {@code h} half blocks: ground under them and two blocks of room. */
	private boolean stands(int x, int h, int z) {
		return filled(x, h - 1, z) && !filled(x, h, z) && !filled(x, h + 1, z) && !filled(x, h + 2, z) && !filled(x, h + 3, z);
	}

	/** Everywhere (x, half height, z) reachable on foot with one-block jumps and any drop. */
	private Set<Pos> reachable(TestArena.Spot from) {
		var seen = new HashSet<Pos>();
		var queue = new ArrayDeque<Pos>();
		var start = new Pos(from.x(), from.y() * 2, from.z());
		assertTrue(stands(start.x(), start.y(), start.z()), "room to stand at " + from);
		seen.add(start);
		queue.add(start);
		int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		while (!queue.isEmpty()) {
			Pos p = queue.remove();
			for (int[] way : ways) {
				int x = p.x() + way[0], z = p.z() + way[1];
				for (int h = p.y() + 2; h >= TestArena.BOTTOM * 2; h--) {
					if (stands(x, h, z)) {
						if (h > p.y() && (filled(p.x(), p.y() + 4, p.z()) || filled(p.x(), p.y() + 5, p.z()))) continue;  // no room to jump
						var next = new Pos(x, h, z);
						if (seen.add(next)) queue.add(next);
						break;
					}
					if (h <= p.y() && filled(x, h, z)) break;  // a wall, not a drop
				}
			}
		}
		return seen;
	}

	@Test
	void fitsOverTheVoidMapsFloor() {
		assertTrue(TestArena.HALF * 2 <= 128);
		for (Pos p : arena.blocks().keySet()) {
			assertTrue(p.x() >= -TestArena.HALF && p.x() < TestArena.HALF && p.z() >= -TestArena.HALF && p.z() < TestArena.HALF, p.toString());
			assertTrue(p.y() >= TestArena.BOTTOM && p.y() < TestArena.TOP, p.toString());
		}
	}

	@Test
	void pedestalsAreFair() {
		assertEquals(Match.MAX_PLAYERS, arena.pedestals().size());
		for (var spot : arena.pedestals()) {
			double x = spot.x() + 0.5, z = spot.z() + 0.5;
			assertEquals(18, Math.hypot(x, z), 1);
			double yaw = Math.toRadians(spot.yaw());
			// Minecraft looks along (-sin yaw, cos yaw).
			assertEquals(1, (-x * -Math.sin(yaw) + -z * Math.cos(yaw)) / Math.hypot(x, z), 1e-6, "faces the middle");
		}
	}

	@Test
	void everyChestOpensAndCanBeReachedFromEveryPedestal() {
		assertEquals(20, arena.chests().size());
		assertEquals(4, arena.chests().stream().filter(c -> c.kind() == Loot.ChestKind.CENTRE).count());
		for (var spot : arena.pedestals()) {
			var reached = reachable(spot);
			for (var chest : arena.chests()) {
				Pos c = chest.pos();
				assertEquals(Kind.CHEST, arena.blocks().get(c));
				assertNull(arena.blocks().get(new Pos(c.x(), c.y() + 1, c.z())), "nothing on the lid at " + c);
				assertTrue(reached.stream().anyMatch(p -> Math.abs(p.x() - c.x()) + Math.abs(p.z() - c.z()) == 1 && Math.abs(p.y() - c.y() * 2) <= 2),
					"no way from " + spot + " to " + c);
			}
		}
	}

	@Test
	void nobodyWalksOut() {
		var reached = reachable(arena.pedestals().getFirst());
		assertTrue(reached.stream().allMatch(p -> Math.abs(p.x() + 0.5) < TestArena.HALF - 1 && Math.abs(p.z() + 0.5) < TestArena.HALF - 1));
		assertTrue(reached.stream().allMatch(p -> p.y() < 40), "the lobby stays out of reach");
	}

	/** Seen from above, lighter is higher: build/arena.png, to look at after changing the arena. */
	@Test
	void preview() throws Exception {
		int scale = 8, size = TestArena.HALF * 2;
		var image = new BufferedImage(size * scale, size * scale, BufferedImage.TYPE_INT_RGB);
		for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) {
			int y = 12;
			Kind kind = null;
			while (kind == null || kind == Kind.BARRIER) kind = arena.blocks().get(new Pos(x - TestArena.HALF, --y, z - TestArena.HALF));
			Color c = switch (kind) {
				case GRASS -> new Color(60, 110, 50);
				case PATH -> new Color(120, 105, 75);
				case BRICK -> new Color(125, 75, 60);
				case SLAB -> new Color(105, 105, 125);
				case LOG, LEAVES -> new Color(30, 80, 30);
				case GOLD -> new Color(170, 140, 40);
				case PEDESTAL -> new Color(60, 90, 220);
				case CHEST -> new Color(255, 60, 200);
				default -> new Color(110, 110, 110);
			};
			float lift = 1 + Math.max(0, y + 1) * 0.12f;
			int rgb = new Color(Math.min(255, (int) (c.getRed() * lift)), Math.min(255, (int) (c.getGreen() * lift)), Math.min(255, (int) (c.getBlue() * lift))).getRGB();
			for (int i = 0; i < scale * scale; i++) image.setRGB(x * scale + i % scale, z * scale + i / scale, rgb);
		}
		var file = new File("build/arena.png");
		file.getParentFile().mkdirs();
		ImageIO.write(image, "png", file);
	}
}
