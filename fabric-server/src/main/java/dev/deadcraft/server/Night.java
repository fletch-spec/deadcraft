package dev.deadcraft.server;

import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.mixin.ChunkMapAccess;
import dev.deadcraft.server.mixin.TrackedEntityAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Night with fog, on any map: everyone in the match sees equally far. Wide in the lobby and while they fly in, then it closes. Whoever is
 * further away isn't sent to a player's client, so taking the fog away shows nobody. Those who watch have no fog.
 */
public final class Night {
	/** Blocks. */
	static final int VIEW = 58, WIDE = 112;
	/** From "Go!": how long it stays wide, and how long it takes to close. */
	static final int WIDE_TICKS = 20 * Match.SECOND, CLOSING = 10 * Match.SECOND;
	/** Players come into view just inside the thickest of it, never out of nothing. */
	private static final int MARGIN = 4, EVERY_TICKS = 4;
	private static final long MIDNIGHT = 18_000;
	private static final String FILE = "deadcraft-night.properties";

	private static boolean on;
	private static double view;
	private static final Map<UUID, Payloads.Fog> told = new HashMap<>();

	private Night() {}

	static boolean on() {
		return on;
	}

	/** As it was when the world was last open. */
	static void load(MinecraftServer server) {
		var p = read(server);
		on = p.containsKey("day");
		view = WIDE;
		told.clear();
		// Matches are at night until someone says otherwise.
		if (p.isEmpty() && ArenaWorld.isMatchWorld(server)) set(server, true);
	}

	static void left(ServerPlayer player) {
		told.remove(player.getUUID());
	}

	/** The time of day goes back to what it was afterwards. */
	static void set(MinecraftServer server, boolean night) {
		if (night == on) return;
		var clock = server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
		var file = file(server);
		var p = new Properties();
		try {
			if (night) {
				p.setProperty("day", "" + server.overworld().getOverworldClockTime());
				try (var out = Files.newBufferedWriter(file)) {
					p.store(out, "Deadcraft: it's night; the time of day to go back to");
				}
				server.clockManager().setTotalTicks(clock, MIDNIGHT);
			} else {
				server.clockManager().setTotalTicks(clock, Long.parseLong(read(server).getProperty("day", "6000")));
				p.setProperty("off", "true");
				try (var out = Files.newBufferedWriter(file)) {
					p.store(out, "Deadcraft: day was chosen");
				}
			}
		} catch (IOException | NumberFormatException e) {
			DhgServer.LOG.warn("Deadcraft: night isn't remembered in {}: {}", file, e.getMessage());
		}
		on = night;
	}

	private static Path file(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(FILE);
	}

	private static Properties read(MinecraftServer server) {
		var p = new Properties();
		if (Files.exists(file(server))) try (var in = Files.newBufferedReader(file(server))) {
			p.load(in);
		} catch (IOException e) {
			DhgServer.LOG.warn("Deadcraft: can't read {}: {}", file(server), e.getMessage());
		}
		return p;
	}

	/** {@code since}: ticks since "Go!", or -1 with no match running. */
	static void tick(MinecraftServer server, int since, boolean onFoot) {
		int wide = onFoot ? 0 : WIDE_TICKS;
		boolean closing = since >= wide;
		view = !closing ? WIDE : Math.max(VIEW, WIDE - (WIDE - VIEW) * (double) (since - wide) / CLOSING);
		for (var player : server.getPlayerList().getPlayers()) {
			if (!ServerPlayNetworking.canSend(player, Payloads.Fog.TYPE)) {
				if (on && since == 0) player.sendSystemMessage(Component.literal("It's a night match, but your Deadcraft is too old to show the fog. Players far away are hidden all the same.").withStyle(ChatFormatting.YELLOW));
				continue;
			}
			// Someone who comes later gets what's left of the closing.
			int left = Math.clamp(wide + CLOSING - since, 0, CLOSING);
			var now = !on || player.isSpectator() ? new Payloads.Fog(0, 0) : new Payloads.Fog(closing ? VIEW : WIDE, closing ? left : 0);
			var before = told.get(player.getUUID());
			if (before != null && before.blocks() == now.blocks()) continue;
			told.put(player.getUUID(), now);
			ServerPlayNetworking.send(player, now);
		}
		if (server.getTickCount() % EVERY_TICKS == 0) update(server);
	}

	/** Minecraft looks again who sees whom only when someone enters another 16-block section. */
	private static void update(MinecraftServer server) {
		if (!on && !hiding) return;
		hiding = on;
		for (var player : server.getPlayerList().getPlayers()) {
			var tracked = ((ChunkMapAccess) player.level().getChunkSource().chunkMap).deadcraft$entities().get(player.getId());
			if (tracked == null) continue;
			for (var viewer : player.level().players()) if (viewer != player) ((TrackedEntityAccess) tracked).deadcraft$updatePlayer(viewer);
		}
	}

	/** Whether someone was hidden last time, so turning night off shows them again. */
	private static boolean hiding;

	public static boolean hides(ServerPlayer player, ServerPlayer viewer) {
		if (!on || viewer.isSpectator() || player == viewer) return false;
		double far = view + MARGIN;
		return player.distanceToSqr(viewer) > far * far;
	}

	/** Whether that's farther away than they can see. */
	static boolean hides(net.minecraft.world.phys.Vec3 at, ServerPlayer viewer) {
		double far = view + MARGIN;
		return on && !viewer.isSpectator() && viewer.position().distanceToSqr(at) > far * far;
	}
}
