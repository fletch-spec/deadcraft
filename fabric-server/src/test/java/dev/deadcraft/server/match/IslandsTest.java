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

class IslandsTest {
	private final Islands islands = new Islands();
	private final Layout layout = islands.layout();

	private boolean solid(int x, int y, int z) {
		return islands.blocks().containsKey(new Pos(x, y, z));
	}

	private boolean stands(int x, int y, int z) {
		return solid(x, y - 1, z) && !solid(x, y, z) && !solid(x, y + 1, z);
	}

	/** Everywhere (where feet are) that jumps over {@code gap} blocks of nothing get to, up one block at most. Falling off isn't a way. */
	private Set<Pos> reachable(TestArena.Spot from, int gap) {
		var seen = new HashSet<Pos>();
		var queue = new ArrayDeque<Pos>();
		var start = new Pos(from.x(), from.y(), from.z());
		assertTrue(stands(start.x(), start.y(), start.z()), "room to stand at " + from);
		seen.add(start);
		queue.add(start);
		while (!queue.isEmpty()) {
			Pos p = queue.remove();
			for (int dx = -gap - 1; dx <= gap + 1; dx++) for (int dz = -gap - 1; dz <= gap + 1; dz++) {
				if (Math.hypot(dx, dz) > gap + 1) continue;
				for (int y = p.y() + 1; y >= p.y() - 3; y--) if (stands(p.x() + dx, y, p.z() + dz)) {
					var next = new Pos(p.x() + dx, y, p.z() + dz);
					if (seen.add(next)) queue.add(next);
				}
			}
		}
		return seen;
	}

	private static boolean beside(Set<Pos> reached, Pos chest) {
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 1; dy++)
			if (Math.abs(dx) + Math.abs(dz) == 1 && reached.contains(new Pos(chest.x() + dx, chest.y() + dy, chest.z() + dz))) return true;
		return false;
	}

	@Test
	void everyIslandButTheHighOnesCanBeJumpedTo() {
		for (var spot : layout.pedestals()) {
			var reached = reachable(spot, 3);
			for (var chest : layout.chests()) {
				boolean high = chest.pos().y() > 8;
				assertEquals(!high, beside(reached, chest.pos()), "from " + spot + " to " + chest);
			}
		}
	}

	@Test
	void startsAreAlike() {
		assertEquals(Match.MAX_PLAYERS, layout.pedestals().size());
		for (var spot : layout.pedestals()) {
			assertEquals(56, Math.hypot(spot.x(), spot.z()), 1);
			double yaw = Math.toRadians(spot.yaw());
			assertEquals(1, (-spot.x() * -Math.sin(yaw) + -spot.z() * Math.cos(yaw)) / Math.hypot(spot.x(), spot.z()), 1e-3, "faces the middle");
			for (int y = spot.y(); y < 90; y++) assertFalse(solid(spot.x(), y, spot.z()), "open sky over " + spot);
			assertEquals(2, layout.chests().stream().filter(c -> Math.hypot(c.pos().x() - spot.x(), c.pos().z() - spot.z()) < 10).count());
		}
	}

	@Test
	void thingsToBreakHaveRoomAndArentMerged() {
		for (var chest : layout.chests()) {
			var p = chest.pos();
			assertEquals(Kind.CHEST, islands.blocks().get(p));
			boolean side = stands(p.x() + 1, p.y(), p.z()) || stands(p.x() - 1, p.y(), p.z()) || stands(p.x(), p.y(), p.z() + 1) || stands(p.x(), p.y(), p.z() - 1);
			assertTrue(side, "somewhere to stand beside " + p);
			assertTrue(solid(p.x(), p.y() - 1, p.z()) && !solid(p.x(), p.y() + 1, p.z()) && !solid(p.x(), p.y() + 2, p.z()), "room for a machine at " + p);
		}
		// One in the middle, six round it, two at each start, an islet each, three high ones.
		assertEquals(1 + 6 + 12 + 6 + 3, Clusters.of(layout.chests(), 7).size());
	}

	@Test
	void fitsItsBoxAndFallingIsFalling() {
		int low = 0;
		for (Pos p : islands.blocks().keySet()) {
			assertTrue(p.x() >= layout.from().x() && p.y() >= layout.from().y() && p.z() >= layout.from().z()
				&& p.x() < layout.to().x() && p.y() < layout.to().y() && p.z() < layout.to().z(), p.toString());
			low = Math.min(low, p.y());
		}
		assertTrue(layout.extras().fallBelow() < low, "nobody stands lower than " + low);
	}

	@Test
	void nobodyLeavesTheLobby() {
		var reached = reachable(layout.lobbySpot(), 3);
		assertTrue(reached.stream().allMatch(p -> p.z() < -110), "a way out of the lobby");
		for (var practice : layout.extras().practice()) {
			var p = practice.at();
			assertTrue(reached.contains(p) && !solid(p.x(), p.y() + 2, p.z()), "practice at " + p);
		}
		for (var sign : layout.extras().signs()) {
			assertTrue(reached.contains(sign.at()), "sign at " + sign.at());
			for (var line : sign.text()) assertTrue(line.length() <= 16, line);
		}
	}

	/** Seen from above, lighter is higher: build/islands.png. */
	@Test
	void preview() throws Exception {
		int scale = 5, w = layout.to().x() - layout.from().x(), h = layout.to().z() - layout.from().z();
		var image = new BufferedImage(w * scale, h * scale, BufferedImage.TYPE_INT_RGB);
		for (int x = 0; x < w; x++) for (int z = 0; z < h; z++) {
			int y = 30;
			Kind kind = null;
			while ((kind == null || kind == Kind.BARRIER) && y > layout.from().y()) kind = islands.blocks().get(new Pos(x + layout.from().x(), --y, z + layout.from().z()));
			Color c = kind == null ? new Color(150, 190, 235) : switch (kind) {
				case GRASS -> new Color(70, 125, 55);
				case LOG, LEAVES -> new Color(30, 80, 30);
				case GOLD -> new Color(190, 150, 40);
				case PEDESTAL -> new Color(60, 90, 220);
				case CHEST -> new Color(255, 60, 200);
				default -> new Color(110, 110, 110);
			};
			float lift = kind == null ? 1 : 1 + y * 0.03f;
			int rgb = new Color(Math.clamp((int) (c.getRed() * lift), 0, 255), Math.clamp((int) (c.getGreen() * lift), 0, 255), Math.clamp((int) (c.getBlue() * lift), 0, 255)).getRGB();
			for (int i = 0; i < scale * scale; i++) image.setRGB(x * scale + i % scale, z * scale + i / scale, rgb);
		}
		var file = new File("build/islands.png");
		file.getParentFile().mkdirs();
		ImageIO.write(image, "png", file);
	}
}
