package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.HazeSkills.SmokeBomb;
import dev.deadcraft.server.mixin.ChunkMapAccess;
import dev.deadcraft.server.mixin.TrackedEntityAccess;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Who can't be seen. An invisible player isn't sent to the others at all, so no changed game can show them: only to whoever is near enough
 * to see them all the same, and to everyone for a moment after they've been hurt.
 */
public final class Stealth {
	private static final double NEAR = SmokeBomb.SPOTTED / 64;

	/** When they began to be invisible, and until when they can be seen all the same: by anyone, and by one other. */
	private static final Map<UUID, Double> since = new HashMap<>(), shown = new HashMap<>();
	private static final Map<UUID, Map<UUID, Double>> spotted = new HashMap<>();
	private static final Set<UUID> hidden = new HashSet<>();

	private Stealth() {}

	static void clear() {
		since.clear();
		shown.clear();
		spotted.clear();
		hidden.clear();
	}

	/** Whether that other isn't to see them now, for whatever reason. */
	public static boolean hides(ServerPlayer player, ServerPlayer viewer) {
		return Night.hides(player, viewer) || unseen(player, viewer);
	}

	/** Whether a creature there sees them: the invisible only from half as near as a player does, or just after they've been hurt. */
	static boolean seen(ServerPlayer player, Vec3 from) {
		var since = Stealth.since.get(player.getUUID());
		double now = HeroMoves.now();
		return since == null || now < since + SmokeBomb.FADE || now < shown.getOrDefault(player.getUUID(), -1.0) || player.position().distanceTo(from) < NEAR / 2;
	}

	private static boolean unseen(ServerPlayer player, ServerPlayer viewer) {
		if (player == viewer || viewer.isSpectator()) return false;
		var from = since.get(player.getUUID());
		double now = HeroMoves.now();
		if (from == null || now < from + SmokeBomb.FADE || now < shown.getOrDefault(player.getUUID(), -1.0)) return false;
		return now >= spotted.getOrDefault(player.getUUID(), Map.of()).getOrDefault(viewer.getUUID(), -1.0);
	}

	/** They've been hurt: everyone sees where they are for a moment. */
	static void hurt(ServerPlayer player) {
		if (since.containsKey(player.getUUID())) shown.put(player.getUUID(), HeroMoves.now() + SmokeBomb.HURT_S);
	}

	static void tick(MinecraftServer server) {
		double now = HeroMoves.now();
		for (var player : server.getPlayerList().getPlayers()) {
			var id = player.getUUID();
			var f = HeroMoves.fighter(player);
			boolean invisible = f != null && f.has(Effect.INVISIBLE) && player.isAlive() && !player.isSpectator();
			if (!invisible) {
				since.remove(id);
				shown.remove(id);
				spotted.remove(id);
				if (hidden.remove(id)) look(player);
				continue;
			}
			since.putIfAbsent(id, now);
			for (var other : player.level().players())
				if (other != player && other.isAlive() && !other.isSpectator() && other.distanceTo(player) < NEAR) spotted.computeIfAbsent(id, k -> new HashMap<>()).put(other.getUUID(), now + SmokeBomb.SPOTTED_S);
			hidden.add(id);
			look(player);
		}
	}

	/** Minecraft looks again who sees them. */
	static void look(ServerPlayer player) {
		var tracked = ((ChunkMapAccess) player.level().getChunkSource().chunkMap).deadcraft$entities().get(player.getId());
		if (tracked == null) return;
		for (var viewer : player.level().players()) if (viewer != player) ((TrackedEntityAccess) tracked).deadcraft$updatePlayer(viewer);
	}
}
