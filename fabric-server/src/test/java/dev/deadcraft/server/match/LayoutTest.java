package dev.deadcraft.server.match;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LayoutTest {
	private static String goldenGorge() throws IOException {
		return Files.readString(Path.of("..", "tools", "maps", "golden_gorge.json"));
	}

	@Test
	void goldenGorgeHasRoomForEveryone() throws IOException {
		var map = Layout.read(goldenGorge());
		assertTrue(map.pedestals().size() >= Match.MAX_PLAYERS);
		assertEquals(map.chests().size(), map.chests().stream().map(TestArena.Chest::pos).distinct().count());
		assertEquals(4, map.chests().stream().filter(c -> c.kind() == Loot.ChestKind.CENTRE).count());
		double half = map.borderSize() / 2;
		for (var s : map.pedestals()) {
			assertTrue(Math.abs(s.x() - map.borderX()) < half && Math.abs(s.z() - map.borderZ()) < half);
			// Everyone starts facing the middle.
			double a = Math.toRadians(s.yaw()), dx = 94 - s.x(), dz = 34 - s.z();
			assertTrue((-Math.sin(a) * dx + Math.cos(a) * dz) / Math.hypot(dx, dz) > 0.95, s.toString());
		}
		for (var c : map.chests()) assertTrue(Math.abs(c.pos().x() + 0.5 - map.borderX()) < half && Math.abs(c.pos().z() + 0.5 - map.borderZ()) < half, c.toString());
	}

	@Test
	void lobbyShowsHowToPlay() throws IOException {
		var extras = Layout.read(goldenGorge()).extras();
		assertEquals(1, extras.practice().stream().filter(Layout.Practice::machine).count());
		assertEquals(2, extras.practice().size());
		// About what fits on a sign.
		for (var sign : extras.signs()) for (var line : sign.text()) assertTrue(line.length() <= 16, line);
	}

	@Test
	void placesAreFoundByKind() throws IOException {
		assertEquals(0, Layout.read(goldenGorge()).places("boss").size());
		var map = Layout.read(goldenGorge().replaceFirst("\\{", "{\"places\": [{\"kind\": \"boss\", \"at\": [1, 2, 3], \"turn\": 90, \"mob\": \"warden\", \"souls\": 500}, {\"kind\": \"urn\", \"at\": [4, 5, 6]}],"));
		assertEquals(java.util.List.of(new Layout.Place("boss", new TestArena.Pos(1, 2, 3), 90, java.util.Map.of("mob", "warden", "souls", "500"))), map.places("boss"));
		assertEquals(1, map.places("urn").size());
	}

	@Test
	void saysWhatIsWrong() throws IOException {
		assertThrows(IllegalArgumentException.class, () -> Layout.read("{}"));
		assertThrows(IllegalArgumentException.class, () -> Layout.read("not a map"));
		String few = goldenGorge().replaceAll("(?s)\"starts\": \\[.*?\\n \\]", "\"starts\": [[0, 1, 2, 3]]");
		assertTrue(assertThrows(IllegalArgumentException.class, () -> Layout.read(few)).getMessage().contains("start spots"));
	}
}
