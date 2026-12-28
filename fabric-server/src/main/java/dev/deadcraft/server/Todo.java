package dev.deadcraft.server;

import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Match.Phase;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** What everyone has done in this match of the things a match is made of: their own screen ticks them off. It stays until the next match begins. */
final class Todo {
	private static final Map<UUID, Integer> done = new HashMap<>();

	private Todo() {}

	/** {@code what}: one of {@link Payloads.Todo}'s. Counts only while a match is on. */
	static void did(ServerPlayer player, int what) {
		var runner = DhgServer.runner();
		if (runner != null && runner.match().phase() == Phase.RUNNING) add(player, what);
	}

	private static void add(ServerPlayer player, int what) {
		int before = of(player), now = before | what;
		if (now == before) return;
		done.put(player.getUUID(), now);
		tell(player);
	}

	static void level(ServerPlayer player, int level) {
		if (level >= 5) did(player, Payloads.Todo.LEVEL_5);
		if (level >= 10) did(player, Payloads.Todo.LEVEL_10);
	}

	/** They had a part in bringing that one down. */
	static void boss(ServerPlayer player, Bosses.Boss boss) {
		did(player, switch (boss) {
			case Captain c -> Payloads.Todo.CAPTAIN;
			case Gaoler g -> Payloads.Todo.WARDEN;
			case Withered w -> Payloads.Todo.WITHER;
			case Wyrm w -> Payloads.Todo.DRAGON;
			default -> 0;
		});
	}

	/** {@code winner}: null for nobody; they may have left. */
	static void won(MinecraftServer server, UUID winner) {
		var player = winner == null ? null : server.getPlayerList().getPlayer(winner);
		if (player != null) add(player, Payloads.Todo.WIN);
	}

	static int of(ServerPlayer player) {
		return done.getOrDefault(player.getUUID(), 0);
	}

	static void tell(ServerPlayer player) {
		HeroNews.send(player, new Payloads.Todo(of(player)));
	}

	/** Another match: nobody has done anything yet. */
	static void clear(MinecraftServer server) {
		done.clear();
		server.getPlayerList().getPlayers().forEach(Todo::tell);
	}
}
