package dev.deadcraft.server;

import com.mojang.authlib.GameProfile;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.Match.Phase;
import dev.deadcraft.server.match.TestArena;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * Whole matches on a real (headless) server, with stand-in players. One test, step by step: a server has one
 * arena and one match at a time.
 */
public class MatchGameTest {
	private static final Match.Rules QUICK = new Match.Rules(40, 20, 60, 40, 100, 20);
	private static final BlockPos ORIGIN = new BlockPos(0, 150, 0);

	private GameTestHelper test;
	private MatchRunner runner;
	private final List<ServerPlayer> players = new ArrayList<>();
	private int joined;

	private void check(boolean ok, String what) {
		test.assertTrue(ok, what);
	}

	/** A plain server player on a connection that goes nowhere. (GameTestHelper's own mock always says it's in creative.) */
	private ServerPlayer join() {
		var level = test.getLevel();
		var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "player" + ++joined), false);
		var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		var connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		players.add(player);
		return player;
	}

	private void leave(ServerPlayer player) {
		test.getLevel().getServer().getPlayerList().remove(player);
		players.remove(player);
	}

	private void hit(ServerPlayer target, ServerPlayer by, float damage) {
		target.hurtServer(test.getLevel(), test.getLevel().damageSources().playerAttack(by), damage);
	}

	private void type(ServerPlayer player, String command) {
		test.getLevel().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
	}

	private static final net.minecraft.world.level.block.state.BlockState BARREL = net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState()
		.setValue(net.minecraft.world.level.block.BarrelBlock.FACING, net.minecraft.core.Direction.UP);

	private int itemsInChests() {
		int n = 0;
		for (var chest : runner.arena().layout().chests()) {
			var box = (ChestBlockEntity) test.getLevel().getBlockEntity(runner.arena().at(chest.pos()));
			for (int i = 0; i < box.getContainerSize(); i++) if (!DeadlockItems.idOf(box.getItem(i)).isEmpty()) n++;
		}
		return n;
	}

	private net.minecraft.world.entity.projectile.Projectile snowball, arrow;
	private net.minecraft.world.entity.Entity aimed;

	private static int things(ServerPlayer player) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) n += player.getInventory().getItem(i).getCount();
		return n;
	}

	/** Lets it fall on something, far from whoever threw it. */
	private void drop(net.minecraft.world.entity.projectile.Projectile shot, net.minecraft.world.entity.Entity on) {
		// Stand-in players don't keep the world round them going.
		test.getLevel().setChunkForced(on.blockPosition().getX() >> 4, on.blockPosition().getZ() >> 4, true);
		shot.setPos(on.getX(), on.getY() + 3, on.getZ());
		shot.setDeltaMovement(0, -1, 0);
		test.getLevel().addFreshEntity(shot);
	}

	private double heightAboveArena(ServerPlayer p) {
		return p.getY() - ORIGIN.getY();
	}

	/** The arena as tools/arena-map reads it: every solid block once, half slabs as halves, stairs known as stairs. */
	private void exportsItsShape(ArenaWorld arena) {
		var level = test.getLevel();
		try {
			var file = java.nio.file.Path.of("arena-export", "dhg_test_arena.json");
			var result = ArenaExport.write(arena, file);
			check(result.solid() == new TestArena().blocks().size(), "every arena block is solid: " + result.solid() + " of " + new TestArena().blocks().size());
			var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
			var runs = json.getAsJsonArray("blocks");
			int cells = 0, solid = 0;
			for (int i = 0; i < runs.size(); i += 2) {
				cells += runs.get(i + 1).getAsInt();
				if (runs.get(i).getAsInt() != 0) solid += runs.get(i + 1).getAsInt();
			}
			check(solid == result.solid() && cells == 96 * 96 * (TestArena.TOP - TestArena.BOTTOM), "the runs cover the whole box, " + cells);
			check(json.getAsJsonArray("spawns").size() == 7, "the lobby and six pedestals");
			check(json.getAsJsonArray("shapes").toString().contains("{\"boxes\":[[0,0,0,16,8,16]]}"), "slabs are half blocks");

			// The commands, too.
			var server = level.getServer();
			var home = ArenaExport.directory();
			check(home.toString().contains("gameTest"), "tests write to the build folder, not " + home);
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg arena export");
			check(java.nio.file.Files.readString(home.resolve("dhg_test_arena.json")).equals(java.nio.file.Files.readString(file)), "/dhg arena export writes the same");
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPosition(new net.minecraft.world.phys.Vec3(0.5, 150, 0.5)),
				"dhg arena export -5 148 -5 5 152 5 middle");
			check(java.nio.file.Files.exists(home.resolve("middle.json")), "any box can be exported");
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPosition(new net.minecraft.world.phys.Vec3(0.5, 190, 0.5)),
				"dhg arena export -5 148 -5 5 152 5 outside");
			check(!java.nio.file.Files.exists(home.resolve("outside.json")), "but only from inside it");

			// A row of awkward blocks, away from the arena: for the converter's own checks too.
			var row = new BlockPos(0, 220, 0);
			var facing = net.minecraft.world.level.block.StairBlock.FACING;
			var half = net.minecraft.world.level.block.StairBlock.HALF;
			var stairs = Blocks.OAK_STAIRS.defaultBlockState();
			level.setBlock(row, stairs.setValue(facing, net.minecraft.core.Direction.EAST), 2);
			level.setBlock(row.offset(2, 0, 0), stairs.setValue(half, net.minecraft.world.level.block.state.properties.Half.TOP), 2);
			level.setBlock(row.offset(4, 0, 0), Blocks.OAK_FENCE.defaultBlockState(), 2);
			level.setBlock(row.offset(6, 0, 0), Blocks.SHORT_GRASS.defaultBlockState(), 2);
			var odd = java.nio.file.Path.of("arena-export", "odd_blocks.json");
			var r = ArenaExport.write(level, row.offset(7, 1, 1), row.offset(-1, -1, -1), row, List.of(new ArenaExport.Spawn(0.5, 221, 0.5, 90)), odd);
			check(r.solid() == 3 && r.shapes() == 3, "grass isn't solid, the rest is: " + r);
			String text = java.nio.file.Files.readString(odd);
			check(text.contains("\"stairs\":\"east\"") && text.split("stairs").length == 2, "only the upright stairs are stairs");
			check(text.contains("24,"), "a fence reaches above its block: " + text);
			for (int x = 0; x < 8; x++) level.setBlock(row.offset(x, 0, 0), Blocks.AIR.defaultBlockState(), 2);
			check(ArenaExport.problem(BlockPos.ZERO, new BlockPos(600, 0, 0)) != null, "too wide");
			check(ArenaExport.problem(BlockPos.ZERO, new BlockPos(499, 200, 499)) != null, "too many blocks");
			check(ArenaExport.problem(BlockPos.ZERO, new BlockPos(499, 90, 499)) == null, "a big arena is fine");
		} catch (java.io.IOException e) {
			test.fail(e.toString());
		}
	}

	/** Minutes each, for when their numbers change: only when asked for by name. A whole round still has every boss in it. */
	private static final java.util.Set<String> LONG = java.util.Set.of("bosses", "cost", "pace", "tune");

	/**
	 * What's tested besides matches, by name. With DEADCRAFT_TESTS set to some of the names ("haze, wraith"), only those: about 20 seconds
	 * instead of minutes.
	 */
	private static void others(GameTestHelper helper, GameTestSequence play, java.util.function.Predicate<String> which) {
		SpellGameTest.clock(helper);
		if (which.test("fights")) new FightGameTest(helper).fights(play);
		if (which.test("back")) new BackGameTest(helper).back(play);
		if (which.test("gear")) new GearGameTest(helper).gear(play);
		if (which.test("haze")) new HazeGameTest(helper).fights(play);
		if (which.test("creatures")) new CreaturesGameTest(helper).fights(play);
		if (which.test("bosses")) new CreaturesGameTest(helper).bosses(play);
		if (which.test("round")) new CreaturesGameTest(helper).round(play);
		if (which.test("stages")) new StagesGameTest(helper).stages(play);
		if (which.test("incity")) new CreaturesGameTest(helper).inCity(play);
		if (which.test("cost")) new CreaturesGameTest(helper).cost(play);
		if (which.test("pace")) new CreaturesGameTest(helper).pace(play);
		if (which.test("abrams")) new AbramsGameTest(helper).fights(play);
		if (which.test("infernus")) new InfernusGameTest(helper).fights(play);
		if (which.test("seven")) new SevenGameTest(helper).fights(play);
		if (which.test("wraith")) new WraithGameTest(helper).fights(play);
		if (which.test("celeste")) new CelesteGameTest(helper).fights(play);
		if (which.test("tune")) new TuneGameTest(helper).matches(play);
		if (which.test("city")) new CityGameTest(helper).builds(play);
	}

	@GameTest(maxTicks = 20_000_000)
	public void matchesPlayFromLobbyToWinner(GameTestHelper helper) {
		test = helper;
		String only = System.getenv("DEADCRAFT_TESTS");
		boolean part = only != null && !only.isBlank();
		// "match": the match below, without the rest after it.
		if (part && !only.trim().equals("match")) {
			var some = helper.startSequence();
			others(helper, some, java.util.Set.of(only.trim().split("[ ,]+"))::contains);
			some.thenSucceed();
			return;
		}
		var level = helper.getLevel();
		var server = level.getServer();
		var border = level.getWorldBorder();
		ServerPlayer[] p = new ServerPlayer[3];

		// A connected player's own tick (border damage, for one) comes from their connection, which these don't have.
		EachTick.run(() -> List.copyOf(players).forEach(ServerPlayer::doTick));
		var play = helper.startSequence();
		play.thenExecute(() -> {
			check(DhgServer.runner() == null, "nothing happens in a world without an arena");
			var inTheWay = ORIGIN.offset(5, 0, 5);
			level.setBlock(inTheWay, Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
			try {
				ArenaWorld.build(server, ORIGIN, false);
				helper.fail("built over somebody's blocks");
			} catch (ArenaWorld.CantBuild expected) {
				check(level.getBlockState(inTheWay).is(Blocks.DIAMOND_BLOCK), "and left them alone");
			}
			check(ArenaWorld.load(server) == null, "a refused arena isn't remembered");
			level.setBlock(inTheWay, Blocks.AIR.defaultBlockState(), 3);
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg arena build");
			check(DhgServer.runner() != null, "an operator can build the arena");
			var loaded = ArenaWorld.load(server);
			check(loaded != null && loaded.origin().equals(ORIGIN), "the arena is remembered");
			runner = DhgServer.use(server, loaded, QUICK);
			check(!runner.heroesOn(), "machines and statues unless told otherwise");
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg play heroes");
			check(runner.heroesOn(), "an operator can have chests instead");
			check(itemsInChests() == 0, "chests are empty in the lobby");
			exportsItsShape(loaded);

			for (int i = 0; i < 3; i++) p[i] = join();
			for (var player : p) {
				check(player.gameMode() == GameType.ADVENTURE, "joined in adventure mode, not " + player.gameMode());
				check(heightAboveArena(player) == runner.arena().layout().lobbySpot().y(), "joined in the lobby");
			}
			type(p[0], "dhg hero haze");
			type(p[0], "dhg start");
			type(p[0], "dhg arena build 0 150 0 force");
			check(runner.match().phase() == Phase.LOBBY && DhgServer.runner() == runner, "only operators start matches or build");
			type(p[0], "dhg ready");
			type(p[1], "dhg ready");
			check(runner.match().phase() == Phase.LOBBY, "waits for everyone");
			type(p[2], "dhg ready");
			check(runner.match().phase() == Phase.COUNTDOWN, "starts when everyone is ready");
			check(runner.hero(p[0].getUUID()) == Hero.HAZE && runner.hero(p[1].getUUID()) != null, "everyone has a hero, theirs if picked");
			var spots = new HashSet<BlockPos>();
			for (var player : p) spots.add(player.blockPosition());
			check(spots.size() == 3, "a pedestal each");
			check(itemsInChests() >= 16 * 2 + 4 * 3, "chests are full");
			p[0].teleportTo(ORIGIN.getX(), ORIGIN.getY() + 1, ORIGIN.getZ() + 4);
		}).thenIdle(3).thenExecute(() -> {
			check(Math.hypot(p[0].getX() - ORIGIN.getX(), p[0].getZ() - ORIGIN.getZ()) > 15, "put back on the pedestal");
			hit(p[0], p[1], 5);
			check(p[0].getHealth() == p[0].getMaxHealth(), "no damage in the countdown");
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.RUNNING, "released")).thenExecute(() -> {
			hit(p[0], p[1], 5);
			check(p[0].getHealth() == p[0].getMaxHealth(), "no damage in the grace period");
			var floor = ORIGIN.offset(20, -1, 20);
			p[0].teleportTo(ORIGIN.getX() + 20, ORIGIN.getY(), ORIGIN.getZ() + 22);
			p[0].gameMode.destroyBlock(floor);
			check(!level.getBlockState(floor).isAir(), "players can't break the arena");
			p[0].getInventory().add(DeadlockItems.stack(dev.deadcraft.server.match.Loot.ITEMS.getFirst()));
			runner.arena().emptyChests();
		}).thenWaitUntil(() -> check(runner.match().fighting(), "fighting")).thenIdle(45).thenExecute(() -> {
			check(border.getSize() < TestArena.HALF * 2, "the border closes, now " + border.getSize());
			check(itemsInChests() > 0, "chests were refilled");
			hit(p[0], p[1], 5);
			check(p[0].getHealth() < p[0].getMaxHealth(), "players can hurt each other");
			hit(p[0], p[1], 1000);
			check(p[0].gameMode() == GameType.SPECTATOR && p[0].isAlive(), "the fallen watch, with no death screen");
			var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(p[0].blockPosition()).inflate(4));
			check(drops.stream().anyMatch(d -> DeadlockItems.idOf(d.getItem()).equals("upgrade_clip_size")), "and drop what they carried");
		}).thenIdle(2).thenExecute(() -> {
			check(runner.match().alive().size() == 2 && runner.match().phase() == Phase.RUNNING, "two left");
			var late = join();
			check(late.gameMode() == GameType.SPECTATOR, "a late joiner watches");
			leave(p[1]);
		}).thenIdle(2).thenExecute(() -> {
			check(runner.match().phase() == Phase.ENDED, "leaving counts as falling, so the last one wins");
			check(runner.match().alive().equals(java.util.Set.of(p[2].getUUID())), "the right one");
			hit(p[2], p[0], 1000);
			check(p[2].gameMode() == GameType.ADVENTURE, "the winner can't be hurt");
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "back to the lobby")).thenExecute(() -> {
			for (var player : players) {
				check(player.gameMode() == GameType.ADVENTURE && heightAboveArena(player) > 30, "everyone is back in the lobby");
				check(player.getInventory().isEmpty(), "with empty hands");
			}
			check(border.getSize() > TestArena.HALF * 2, "the border is open again");
			check(itemsInChests() == 0, "chests are empty again");
			check(level.getEntitiesOfClass(ItemEntity.class, new AABB(ORIGIN).inflate(60)).isEmpty(), "nothing is left lying about");

			// Alone, for testing.
			for (var player : List.copyOf(players)) if (player != p[2]) leave(player);
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg start");
			check(runner.match().phase() == Phase.COUNTDOWN, "an operator can start, with one player");
		}).thenWaitUntil(() -> check(runner.match().shrinking(), "the border closes for one too")).thenExecute(() ->
			p[2].teleportTo(ORIGIN.getX() + 3, ORIGIN.getY() + 1, ORIGIN.getZ())
		).thenIdle(80).thenExecute(() -> {
			check(p[2].getHealth() == p[2].getMaxHealth(), "the last circle is safe");
			check(runner.match().phase() == Phase.RUNNING, "and the match goes on");
			p[2].teleportTo(ORIGIN.getX() + 40, ORIGIN.getY(), ORIGIN.getZ());
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.ENDED, "the border takes out whoever it leaves behind"))
			.thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "back to the lobby"))
			.thenExecute(() -> {
				leave(p[2]);
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg play minecraft");
				level.setBlockAndUpdate(runner.arena().at(runner.arena().layout().chests().getFirst().pos()), BARREL);
				p[0] = join();
				p[1] = join();
				check(runner.start() == null, "a plain match starts");
				check(java.nio.file.Files.exists(runner.arena().folder().resolve("deadcraft-swapped.json")), "what to put back is noted");
				int chests = 0;
				for (var chest : runner.arena().layout().chests()) if (level.getBlockEntity(runner.arena().at(chest.pos())) != null) chests++;
				check(chests == 0 && runner.props().standing() > 8, chests + " chests left, " + runner.props().standing() + " machines and statues");
			}).thenWaitUntil(() -> check(runner.match().fighting(), "fighting")).thenExecute(() -> {
				p[0].teleportTo(ORIGIN.getX(), ORIGIN.getY() + 1, ORIGIN.getZ() + 4);
				p[1].teleportTo(ORIGIN.getX() + 20, ORIGIN.getY(), ORIGIN.getZ() + 20);
			}).thenWaitUntil(() -> check(runner.props().box(false) != null && runner.props().box(true) != null, "something to punch near players")).thenIdle(20).thenExecute(() -> {
				int standing = runner.props().standing();
				check(things(p[0]) == 0, "empty hands at the start: " + things(p[0]));
				var statue = runner.props().box(false);
				runner.punched(p[0], statue);
				check(runner.props().standing() == standing - 1 && runner.rolls().open(p[0].getUUID()) == 0, "a fist breaks a statue, for no roll");
				snowball = new net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball(level, p[0], new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SNOWBALL));
				drop(snowball, aimed = runner.props().box(false));
			}).thenWaitUntil(() -> check(aimed.isRemoved(), "so does a snowball")).thenExecute(() -> {
				runner.rolls().offer(p[0], "A roll", "machine", () -> Prize.items(Carried.roll(p[0], dev.deadcraft.server.match.Loot.From.MACHINE, true, 0, new java.util.Random(1))));
				// The border has them, and what's thrown takes its time.
				p[1].setHealth(p[1].getMaxHealth());
				check(snowball.isRemoved(), "the snowball is gone");
				check(Todo.of(p[0]) == Payloads.Todo.STATUE && Todo.of(p[1]) == 0, "a statue's ticked off: " + Todo.of(p[0]));
				check(things(p[0]) == 0, "nothing yet");
				check(runner.take(p[0], 0, 7) != null, "there is no eighth thing");
				type(p[0], "dhg pick 2");
				check(things(p[0]) == 1 && Carried.of(p[0]).size() == 1 && runner.rolls().open(p[0].getUUID()) == 0, "picked");
				check(runner.take(p[0], 0, 0) != null, "only once");
				arrow = new net.minecraft.world.entity.projectile.arrow.Arrow(level, p[0], new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
				drop(arrow, aimed = runner.props().box(false));
			}).thenWaitUntil(() -> check(aimed.isRemoved(), "so does an arrow")).thenExecute(() -> {
				p[1].setHealth(p[1].getMaxHealth());
				check(!arrow.isRemoved(), "which can be picked up");
				// It may be an axe, which is slower than the hits below: with a fist, then.
				p[0].getInventory().setSelectedSlot(8);
			}).thenIdle(12).thenExecute(() -> runner.punched(p[0], runner.props().box(true)))
			.thenIdle(12).thenExecute(() -> runner.punched(p[0], runner.props().box(true)))
			.thenIdle(12).thenExecute(() -> runner.punched(p[0], runner.props().box(true)))
			.thenExecute(() -> check(runner.rolls().open(p[0].getUUID()) == 0, "three hits don't break a machine"))
			.thenIdle(12).thenExecute(() -> {
				runner.punched(p[0], runner.props().box(true));
				check(runner.rolls().open(p[0].getUUID()) == 1, "four do");
				check(Todo.of(p[0]) == (Payloads.Todo.STATUE | Payloads.Todo.MACHINE), "and a machine: " + Todo.of(p[0]));
				p[1].setHealth(p[1].getMaxHealth());
				hit(p[0], p[1], 1);
			}).thenIdle(70).thenExecute(() -> {
				check(runner.rolls().open(p[0].getUUID()) == 0, "attacked for three seconds: picked for them");
				p[1].getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
				p[1].setHealth(p[1].getMaxHealth());
				hit(p[1], p[0], 1000);
				check(level.getEntitiesOfClass(ItemEntity.class, new AABB(p[1].blockPosition()).inflate(4)).isEmpty(), "what a beaten player had goes to the other's roll, not the ground");
			}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "back to the lobby")).thenExecute(() -> {
				int chests = 0;
				for (var chest : runner.arena().layout().chests()) if (level.getBlockEntity(runner.arena().at(chest.pos())) instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity) chests++;
				check(level.getBlockState(runner.arena().at(runner.arena().layout().chests().getFirst().pos())) == BARREL, "the barrel is a barrel, the same way up");
				var swapped = runner.arena().folder().resolve("deadcraft-swapped.json");
				check(!java.nio.file.Files.exists(swapped), "nothing left to put back");
				// As after a crash in the middle of a match.
				var first = runner.arena().at(runner.arena().layout().chests().getFirst().pos());
				level.setBlockAndUpdate(first, net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState());
				try {
					java.nio.file.Files.writeString(swapped, "[{\"at\":" + first.asLong() + ",\"block\":" + net.minecraft.world.level.block.state.BlockState.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, BARREL).getOrThrow() + "}]");
				} catch (java.io.IOException e) {
					throw new java.io.UncheckedIOException(e);
				}
				Props.repair(runner.arena());
				check(level.getBlockState(first) == BARREL && !java.nio.file.Files.exists(swapped), "a crash loses nothing");
				check(chests == runner.arena().layout().chests().size(), "the chests are back");
				check(level.getEntitiesOfClass(net.minecraft.world.entity.Interaction.class, new AABB(ORIGIN).inflate(60)).isEmpty(), "and nothing to punch is left");
				check(p[0].getInventory().isEmpty(), "empty hands");
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg map islands");
				runner = DhgServer.runner();
				check(!runner.arena().isTestArena(), "on the islands");
				check(ArenaWorld.load(server).layout().name().equals(runner.arena().layout().name()), "and after a restart too");
				long day = level.getOverworldClockTime();
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg night on");
				check(Night.on() && level.getOverworldClockTime() != day, "night falls");
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg night off");
				check(!Night.on() && level.getOverworldClockTime() == day, "and the day comes back as it was");
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg night on");
				BlockPos button = null;
				for (var each : BlockPos.betweenClosed(runner.arena().at(new dev.deadcraft.server.match.TestArena.Pos(-8, 14, -136)), runner.arena().at(new dev.deadcraft.server.match.TestArena.Pos(0, 17, -128))))
					if (level.getBlockState(each).is(Blocks.STONE_BUTTON)) button = each.immutable();
				check(button != null, "a button on the tree");
				var click = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(button), net.minecraft.core.Direction.UP, button, false);
				for (int i = 0; i < 2; i++) {
					p[i].teleportTo(button.getX() + 0.5, button.getY(), button.getZ() + 0.5);
					check(runner.match().phase() == Phase.LOBBY, "one press readies one player");
					p[i].gameMode.useItemOn(p[i], level, net.minecraft.world.item.ItemStack.EMPTY, net.minecraft.world.InteractionHand.MAIN_HAND, click);
					check(level.getBlockState(button).getValue(net.minecraft.world.level.block.ButtonBlock.POWERED), "and the button goes in");
				}
				check(runner.match().phase() == Phase.COUNTDOWN, "a match on the islands starts once both have pressed, the second while it's still in");
				check(p[0].getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty(), "with no wings");
				check(runner.props().standing() == 28, "every place on the islands is used: " + runner.props().standing());
			}).thenWaitUntil(() -> check(runner.match().fighting(), "fighting on the islands")).thenExecute(() -> {
				var o = runner.arena().origin();
				p[0].teleportTo(o.getX(), o.getY() + 1, o.getZ() + 8);
				p[1].teleportTo(o.getX() + 130, o.getY() + 1, o.getZ() + 8);
				check(Night.hides(p[1], p[0]) && Night.hides(p[0], p[1]), "too far to see each other");
				p[1].teleportTo(o.getX() + 2, o.getY() + 1, o.getZ() + 8);
				check(!Night.hides(p[1], p[0]), "near enough");
				hit(p[1], p[0], 1);
				p[1].teleportTo(o.getX() + 45, o.getY() - 40, o.getZ() + 25);
			}).thenIdle(3).thenExecute(() -> {
				check(p[1].isSpectator() && !runner.match().isAlive(p[1].getUUID()), "whoever falls off is out");
				check(!runner.arena().fallenOff(p[1]), "and watches from above");
				check(!Night.hides(p[0], p[1]), "with no fog");
				check(runner.rolls().open(p[0].getUUID()) == 1 || runner.match().phase() == Phase.ENDED, "it counts for who knocked them off");
			}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "back to the islands' lobby")).thenExecute(() -> {
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg night off");
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg map own");
				check(DhgServer.runner().arena().isTestArena(), "and back to this world's own arena");
				leave(p[0]);
				leave(p[1]);
			});
		if (!part) others(helper, play, name -> !LONG.contains(name));
		play.thenSucceed();
	}
}
