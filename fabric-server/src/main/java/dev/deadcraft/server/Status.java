package dev.deadcraft.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.deadcraft.server.match.Match;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

/** What's going on, in a small file beside the server once a second, for the host's control panel. */
final class Status {
	static final String FILE = "deadcraft-status.json";
	private static final String MOD = FabricLoader.getInstance().getModContainer("deadcraft-server").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
	private static final AtomicBoolean writing = new AtomicBoolean();
	private static boolean complained;

	private Status() {}

	static void tick(MinecraftServer server) {
		// A world opened from someone's game has no panel.
		if (!server.isDedicatedServer() || server.getTickCount() % 20 != 0 || !writing.compareAndSet(false, true)) return;
		String json = json(server, DhgServer.runner());
		Path file = server.getServerDirectory().resolve(FILE);
		// The disk may take its time; the server doesn't wait for it.
		Thread.ofVirtual().start(() -> {
			try {
				write(file, json);
			} catch (IOException e) {
				// Perhaps it's being read just now; the next one will do.
				if (!complained) DhgServer.LOG.warn("Deadcraft: couldn't write {}: {}", file, e.toString());
				complained = true;
			} finally {
				writing.set(false);
			}
		});
	}

	/** All at once, so nobody reads half of it. */
	static void write(Path file, String json) throws IOException {
		Path next = file.resolveSibling(FILE + ".new");
		Files.writeString(next, json);
		Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
	}

	static String json(MinecraftServer server, MatchRunner runner) {
		var o = new JsonObject();
		o.addProperty("version", 1);
		o.addProperty("mod", MOD);
		o.addProperty("time", System.currentTimeMillis() / 1000);
		if (runner == null) return o.toString();
		var match = runner.match();
		o.addProperty("phase", match.phase().name());
		o.addProperty("seconds_left", match.secondsLeft());
		if (match.phase() == Match.Phase.RUNNING) o.addProperty("border", match.closed() ? "last" : match.shrinking() ? "closing" : "waiting");
		var players = new JsonArray();
		for (var p : server.getPlayerList().getPlayers()) {
			var one = new JsonObject();
			var hero = runner.hero(p);
			one.addProperty("name", p.getScoreboardName());
			if (hero != null) one.addProperty("hero", hero.displayName);
			one.addProperty("ready", runner.isReady(p));
			one.addProperty("alive", match.isAlive(p.getUUID()));
			one.addProperty("kills", runner.kills(p.getUUID()));
			players.add(one);
		}
		o.add("players", players);
		if (runner.lastWinner() != null) o.addProperty("last_winner", runner.lastWinner());
		return o.toString();
	}
}
