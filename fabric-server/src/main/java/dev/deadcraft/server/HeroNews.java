package dev.deadcraft.server;

import dev.deadcraft.net.Payloads;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Tells everyone's Deadcraft client who plays which hero, so it can draw them. */
final class HeroNews {
	private static final int EVERY_TICKS = 5;

	private static Map<UUID, String> sent = Map.of();
	/** Players here whose client speaks our version; any other would be thrown out by a message it can't read. */
	private static final Set<UUID> listening = new HashSet<>();

	private HeroNews() {}

	static void register() {
		Payloads.register();
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Hello.TYPE, (hello, context) -> {
			var player = context.player();
			DhgServer.LOG.info("Deadcraft: {} has the client mod (version {}, files for {} heroes)", player.getScoreboardName(), hello.version(), hello.heroes());
			if (hello.version() != Payloads.VERSION) {
				player.sendSystemMessage(Component.literal("Your Deadcraft is " + (hello.version() < Payloads.VERSION ? "older" : "newer")
					+ " than this server's, so you won't see heroes, machines or statues. Everyone needs the same version.").withStyle(ChatFormatting.RED));
				return;
			}
			listening.add(player.getUUID());
			ServerPlayNetworking.send(player, new Payloads.Heroes(heroes(context.server())));
			if (DhgServer.runner() != null) DhgServer.runner().listening(player);
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Pick.TYPE, (pick, context) -> {
			if (DhgServer.runner() != null) DhgServer.runner().take(context.player(), pick.id(), pick.index());
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Moved.TYPE, (moved, context) -> {
			if (DhgServer.runner() != null) DhgServer.runner().moved(context.player(), moved.dash());
		});
	}

	static void joined(ServerPlayer player) {
		if (DhgServer.runner() != null && !ServerPlayNetworking.canSend(player, Payloads.Heroes.TYPE))
			player.sendSystemMessage(Component.literal("You don't have the Deadcraft mod, so you won't see heroes, machines or statues.").withStyle(ChatFormatting.YELLOW));
	}

	/** Whether their client can be sent our messages. */
	static boolean listening(ServerPlayer player) {
		return listening.contains(player.getUUID());
	}

	static void left(ServerPlayer player) {
		listening.remove(player.getUUID());
	}

	/** Sends the list when it has changed: picks, players coming and going. */
	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY_TICKS != 0) return;
		var now = heroes(server);
		if (now.equals(sent)) return;
		sent = now;
		var news = new Payloads.Heroes(now);
		for (ServerPlayer player : server.getPlayerList().getPlayers())
			if (listening.contains(player.getUUID())) ServerPlayNetworking.send(player, news);
	}

	private static Map<UUID, String> heroes(MinecraftServer server) {
		var runner = DhgServer.runner();
		if (runner == null || !runner.heroesOn()) return Map.of();
		var now = new HashMap<UUID, String>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			var hero = runner.hero(player.getUUID());
			if (hero != null) now.put(player.getUUID(), hero.fileName());
		}
		return Map.copyOf(now);
	}
}
