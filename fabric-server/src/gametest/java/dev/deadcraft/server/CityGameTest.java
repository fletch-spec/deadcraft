package dev.deadcraft.server;

import com.mojang.authlib.GameProfile;
import dev.deadcraft.server.match.City;
import dev.deadcraft.server.match.Match;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.LightLayer;

/** The city goes up while the server runs on, and a match can be played in it. */
final class CityGameTest {
	/** Seconds it may take, and milliseconds of any tick meanwhile: several times what they are, for a slow or busy machine. */
	private static final int MOST_SECONDS = 60, MOST_MS = 250;

	private static final City CITY = new City();
	private final GameTestHelper test;
	private final MinecraftServer server;
	private final List<ServerPlayer> players = new ArrayList<>();
	private long began, took;
	private int ticks, long50;
	private long longest;
	private boolean watching;

	CityGameTest(GameTestHelper test) {
		this.test = test;
		server = test.getLevel().getServer();
	}

	private void check(boolean ok, String what) {
		test.assertTrue(ok, what);
	}

	private void command(String text) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), text);
	}

	private void join() {
		var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "citizen" + players.size()), false);
		var player = new ServerPlayer(server, test.getLevel(), cookie.gameProfile(), cookie.clientInformation());
		var connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		players.add(player);
	}

	void builds(GameTestSequence play) {
		test.onEachTick(() -> {
			if (!watching || ++ticks < 5) return;  // not the players coming in
			long last = server.getTickTimesNanos()[(server.getTickCount() - 1) % 100];
			longest = Math.max(longest, last);
			if (last > 50_000_000) long50++;
		});
		play.thenExecute(() -> {
			join();
			join();
			began = System.nanoTime();
			watching = true;
			command("dhg map city");
			check(CityBuilding.on(), "it's under way");
		}).thenIdle(30).thenExecute(() -> {
			check(CityBuilding.on() && CityBuilding.progress() != null, "it takes more than a moment");
			if (DhgServer.runner() != null) check(DhgServer.runner().start() != null, "no match before it's done");
		}).thenWaitUntil(() -> check(!CityBuilding.on(), "done")).thenExecute(() -> {
			took = System.nanoTime() - began;
			watching = false;
			DhgServer.LOG.info("Deadcraft: {} s for the city, {} ticks; the longest of them {} ms, {} over 50 ms", took / 1_000_000_000, ticks, longest / 1_000_000, long50);
			check(took < MOST_SECONDS * 1_000_000_000L, "it took " + took / 1_000_000_000 + " s");
			check(longest < MOST_MS * 1_000_000L, "a tick took " + longest / 1_000_000 + " ms");
			var arena = DhgServer.runner().arena();
			check(arena.isCity(), "it's the map now");
			check(ArenaWorld.load(server).isCity(), "and after a restart too");
		}).thenExecute(() -> {
			var arena = DhgServer.runner().arena();
			var states = new ArenaWorld.States();
			var at = new BlockPos.MutableBlockPos();
			int wrong = 0, dark = 0;
			for (int x = -168; x < 168; x += 3) for (int z = -168; z < 168; z += 3) for (int y = -20; y < 62; y++) {
				var state = test.getLevel().getBlockState(at.setWithOffset(arena.origin(), x, y, z));
				if (state != states.of(CITY.block(x, y, z))) wrong++;
				if (test.getLevel().getBrightness(LightLayer.BLOCK, at) < state.getLightEmission()) dark++;
			}
			check(dark == 0, dark + " lights don't shine");
			check(test.getLevel().getBrightness(LightLayer.SKY, arena.origin().offset(0, 0, 40)) == 15 && test.getLevel().getBrightness(LightLayer.SKY, arena.origin().offset(0, -16, 0)) == 0, "the sky's light is over the streets and not under them");
			check(wrong == 0, wrong + " blocks aren't as they were drawn");
		}).thenWaitUntil(() -> check(!CityBuilding.on(), "loaded again")).thenExecute(() -> {
			check(DhgServer.runner().start() == null, "a match starts");
			check(DhgServer.runner().match().phase() == Match.Phase.COUNTDOWN, "counting down");
			int standing = DhgServer.runner().props().standing();
			check(standing == DhgServer.runner().arena().layout().chests().size(), "every place in the city is used: " + standing);
			for (var p : players) check(DhgServer.runner().arena().inBorder(p) && !test.getLevel().getBlockState(p.blockPosition().below()).isAir(), "on a start");
			command("dhg stop");
		}).thenWaitUntil(() -> check(DhgServer.runner().match().phase() == Match.Phase.LOBBY, "back in the lobby")).thenExecute(() -> {
			command("dhg map own");
			players.forEach(server.getPlayerList()::remove);
		});
	}
}
