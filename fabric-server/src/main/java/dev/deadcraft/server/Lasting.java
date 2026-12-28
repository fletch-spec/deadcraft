package dev.deadcraft.server;

import dev.deadcraft.fight.Boost;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** What makes a hero stronger without lying in their pockets: for a boss they brought down, or an animal. Counted with their items ({@link Carried}). */
final class Lasting {
	private record One(Boost what, double amount, boolean untilDeath) {}

	/** By what it's for ("boss:warden", "cow"): the same again takes the old one's place. */
	private static final Map<UUID, Map<String, One>> all = new HashMap<>();

	private Lasting() {}

	/** {@code untilDeath}: gone with a fall; or else until the match is over. */
	static void set(ServerPlayer player, String for_, Boost what, double amount, boolean untilDeath) {
		all.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(for_, new One(what, amount, untilDeath));
	}

	static boolean has(ServerPlayer player, String for_) {
		return all.getOrDefault(player.getUUID(), Map.of()).containsKey(for_);
	}

	/** How much of it they have from that; 0 if nothing. */
	static double amount(ServerPlayer player, String for_) {
		var one = all.getOrDefault(player.getUUID(), Map.of()).get(for_);
		return one == null ? 0 : one.amount;
	}

	static double sum(ServerPlayer player, Boost what) {
		double sum = 0;
		for (var one : all.getOrDefault(player.getUUID(), Map.of()).values()) if (one.what == what) sum += one.amount;
		return sum;
	}

	static void fell(ServerPlayer player) {
		var theirs = all.get(player.getUUID());
		if (theirs != null) theirs.values().removeIf(One::untilDeath);
	}

	static void left(ServerPlayer player) {
		all.remove(player.getUUID());
	}

	static void clear() {
		all.clear();
	}
}
