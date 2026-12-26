package dev.deadcraft.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Opens a single-player world to named friends ({@code /dhg host}), with no separate server to run. Minecraft checks
 * that the names are real accounts; this checks they're the ones invited, as the port may be open to the internet.
 */
final class Hosting {
	static final int PORT = 25565;
	private static final String FILE = "deadcraft-friends.txt";

	private Hosting() {}

	static void register() {
		ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register((handler, server) -> {
			var friends = friends(server);
			String name = handler.getOwner().name();
			if (friends.isEmpty() || server.isSingleplayerOwner(new net.minecraft.server.players.NameAndId(handler.getOwner())) || friends.contains(key(name))) return;
			DhgServer.LOG.info("Deadcraft: {} isn't invited", name);
			handler.disconnect(Component.literal("You're not on this game's list. Ask the host to run /dhg host " + name));
		});
	}

	/** Adds {@code names} to those who may join, and opens the world if it isn't open. Returns what to tell the host. */
	static String host(MinecraftServer server, Collection<String> names) throws IOException {
		var friends = new TreeSet<>(friends(server));
		for (String name : names) {
			if (!name.matches("\\w{1,16}")) throw new IOException(name + " isn't a Minecraft name");
			friends.add(key(name));
		}
		if (friends.isEmpty()) throw new IOException("say who may join: /dhg host <their Minecraft names>");
		Files.write(file(server), friends);
		String who = String.join(", ", friends) + " can join";
		if (!server.isSingleplayer()) return who + ".";
		if (server.isPublished()) return who + ", on port " + server.getPort() + ".";
		// Without commands for guests: only the host starts and stops matches.
		if (!server.publishServer(MinecraftServer.MultiplayerScope.LAN, false, PORT)) throw new IOException("port " + PORT + " is in use: is another Minecraft world or server open?");
		return who + ", on port " + PORT + ". They use Multiplayer > Direct Connection with your address.";
	}

	private static List<String> friends(MinecraftServer server) {
		Path file = file(server);
		if (!Files.exists(file)) return List.of();
		try {
			return Files.readAllLines(file).stream().map(Hosting::key).filter(s -> !s.isEmpty()).toList();
		} catch (IOException e) {
			// Closed rather than open to everyone.
			DhgServer.LOG.error("Deadcraft: can't read {}, so nobody can join", file, e);
			return List.of("(nobody)");
		}
	}

	private static String key(String name) {
		return name.strip().toLowerCase(Locale.ROOT);
	}

	private static Path file(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(FILE);
	}
}
