package dev.deadcraft.server;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Match;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Deadcraft Hunger Games on a Minecraft server. Does nothing until {@code /dhg arena build} is run in a world, or
 * the world has a map's file ({@link dev.deadcraft.server.match.Layout#FILE}): from then on that world is for matches (everyone who joins goes to the lobby, and starting a match empties
 * their inventory).
 */
public final class DhgServer implements ModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("deadcraft-server");
	/** Clear of a superflat world's ground and of most terrain. */
	private static final BlockPos DEFAULT_ORIGIN = new BlockPos(0, 150, 0);

	private static MatchRunner runner;

	/** The match in the world that's open, or null if it has no arena. */
	public static MatchRunner runner() {
		return runner;
	}

	/** Something shot or thrown reached an entity. Whether it broke a statue. */
	public static boolean shot(net.minecraft.world.entity.projectile.Projectile shot, net.minecraft.world.entity.Entity at) {
		return runner != null && Props.isProp(at) && shot.getOwner() instanceof ServerPlayer player && runner.shot(player, at);
	}

	@Override
	public void onInitialize() {
		HeroNews.register();
		HeroMoves.register();
		HazeSpells.register();
		AbramsSpells.register();
		InfernusSpells.register();
		SevenSpells.register();
		WraithSpells.register();
		CelesteSpells.register();
		Hosting.register();
		Feedback.register();
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			var arena = ArenaWorld.load(server);
			Night.load(server);
			if (arena != null) use(server, arena);
		});
		// Before the world is saved: the chests go back where machines stand.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (runner != null) runner.close();
		});
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!Props.isProp(entity)) return InteractionResult.PASS;
			if (runner != null && player instanceof ServerPlayer p) runner.punched(p, entity);
			return InteractionResult.SUCCESS;
		});
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) ->
			player instanceof ServerPlayer p && Supplies.used(p, hand) ? InteractionResult.SUCCESS : InteractionResult.PASS);
		// The button itself goes in as always.
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (runner != null && hand == net.minecraft.world.InteractionHand.MAIN_HAND && player instanceof ServerPlayer p) runner.pressed(p, hit.getBlockPos());
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.AFTER_SAVE.register((server, flush, force) -> ArenaWorld.saved());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			runner = null;
			CityBuilding.clear();
			ArenaWorld.stopped();
			HeroMoves.clear(server);
			Bots.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			CityBuilding.tick();
			if (runner != null) {
				runner.tick();
				Night.tick(server, runner.sinceGo(), runner.arena().layout().extras().onFoot());
			}
			HeroNews.tick(server);
			Bots.tick(server);
			HeroMoves.tick(server);
			Status.tick(server);
		});
		ServerPlayerEvents.JOIN.register(player -> {
			if (runner != null) runner.joined(player);
			HeroNews.joined(player);
		});
		ServerPlayerEvents.LEAVE.register(player -> {
			if (runner != null) runner.left(player);
			Feedback.left(player);
			Night.left(player);
			HeroNews.left(player);
			HeroMoves.left(player);
			Bots.left(player);
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> {
			if (runner != null) runner.respawned(player);
			else if (!alive) Combat.fresh(player);
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			runner == null || !(entity instanceof ServerPlayer player) || runner.allowDamage(player, source));
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) ->
			runner == null || !(entity instanceof ServerPlayer player) || runner.allowDeath(player, source));
		// Adventure mode already stops players in a match; this keeps the arena whole for everyone but builders.
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) ->
			runner == null || player.isCreative() || !runner.arena().contains(level, pos));
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("dhg")
			.executes(c -> reply(c.getSource(), runner == null ? "No arena in this world. /dhg arena build makes one." : runner.status()))
			.then(Commands.literal("hero").then(Commands.argument("name", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Hero.values()).map(Hero::id), b))
				.executes(c -> {
					String name = StringArgumentType.getString(c, "name");
					var hero = Arrays.stream(Hero.values()).filter(h -> h.id().equalsIgnoreCase(name)).findFirst();
					if (hero.isEmpty()) return fail(c.getSource(), "No hero called " + name + ".");
					var player = c.getSource().getPlayerOrException();
					String now = "You're " + hero.get().displayName + ".";
					if (runner != null) return act(c.getSource(), r -> r.pick(player, hero.get()), now);
					if (!HeroMoves.on()) return fail(c.getSource(), "Nobody plays as a hero in this world yet. /dhg course takes you to the movement course.");
					HeroMoves.pick(player, hero.get());
					return reply(c.getSource(), now);
				})))
			// An operator builds it; once it's there, everyone can go.
			.then(Commands.literal("course").requires(source -> HeroMoves.course() || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(source)).executes(c -> {
				if (runner != null) return fail(c.getSource(), "This world is for matches: the course goes in another one.");
				try {
					String problem = HeroMoves.course(c.getSource().getPlayerOrException());
					return problem != null ? fail(c.getSource(), problem) : reply(c.getSource(), "The movement course. /dhg hero changes your hero.");
				} catch (IOException e) {
					return fail(c.getSource(), "The course couldn't be made: " + e.getMessage());
				}
			}))
			.then(Commands.literal("ready").executes(c -> {
				var player = c.getSource().getPlayerOrException();
				return act(c.getSource(), r -> r.ready(player), null);
			}))
			// For players without our client; with it, the roll is on screen.
			.then(Commands.literal("pick").then(Commands.argument("number", IntegerArgumentType.integer(1, 3)).executes(c -> {
				var player = c.getSource().getPlayerOrException();
				return act(c.getSource(), r -> r.take(player, 0, IntegerArgumentType.getInteger(c, "number") - 1), null);
			})))
			.then(Commands.literal("play").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("minecraft").executes(c -> act(c.getSource(), r -> r.play(false), "Matches have machines and statues, which give Deadlock's items.")))
				.then(Commands.literal("heroes").executes(c -> act(c.getSource(), r -> r.play(true), "Matches have chests of Deadlock's items."))))
			.then(Commands.literal("map").executes(c -> maps(c.getSource()))
				.then(Commands.literal("city").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> city(c.getSource())))
				.then(Commands.literal("islands").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> map(c.getSource(), true)))
				.then(Commands.literal("own").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> map(c.getSource(), false))))
			.then(Commands.literal("night").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("on").executes(c -> night(c.getSource(), true)))
				.then(Commands.literal("off").executes(c -> night(c.getSource(), false))))
			.then(Commands.literal("bots").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> reply(c.getSource(), Bots.count() + " bots here, " + Bots.strength().name().toLowerCase(java.util.Locale.ROOT) + ". /dhg bots and a number, 0 to " + (Match.MAX_PLAYERS - 1) + ", changes that; easy, normal or hard after it, how good they are."))
				.then(Commands.argument("how many", IntegerArgumentType.integer(0, Match.MAX_PLAYERS)).executes(c -> bots(c.getSource(), IntegerArgumentType.getInteger(c, "how many"), null))
					.then(Commands.argument("how good", StringArgumentType.word())
						.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Bots.Strength.values()).map(s -> s.name().toLowerCase(java.util.Locale.ROOT)), b))
						.executes(c -> bots(c.getSource(), IntegerArgumentType.getInteger(c, "how many"), StringArgumentType.getString(c, "how good"))))))
			.then(Commands.literal("souls").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("how many", IntegerArgumentType.integer(-100_000, 100_000)).executes(c -> {
					var player = c.getSource().getPlayerOrException();
					Combat.souls(player, IntegerArgumentType.getInteger(c, "how many"));
					return reply(c.getSource(), "You're level " + Combat.level(player) + " now.");
				})))
			.then(MapLife.command())
			// Opens this world to friends, by name.
			.then(Commands.literal("host").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> host(c.getSource(), List.of()))
				.then(Commands.argument("names", StringArgumentType.greedyString())
					.executes(c -> host(c.getSource(), List.of(StringArgumentType.getString(c, "names").strip().split("[ ,]+"))))))
			.then(Commands.literal("start").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> act(c.getSource(), MatchRunner::start, "Match starting.")))
			.then(Commands.literal("stop").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> act(c.getSource(), r -> r.match().stop() ? null : "No match is on.", "Match stopped.")))
			.then(Commands.literal("arena").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("build")
					.executes(c -> build(c.getSource(), DEFAULT_ORIGIN, false))
					.then(Commands.argument("middle", BlockPosArgument.blockPos())
						.executes(c -> build(c.getSource(), BlockPosArgument.getBlockPos(c, "middle"), false))
						.then(Commands.literal("force")
							.executes(c -> build(c.getSource(), BlockPosArgument.getBlockPos(c, "middle"), true)))))
				// The solid shape of this arena, or of any box of the world, for tools/arena-map to make a Deadlock map from.
				.then(Commands.literal("export")
					.executes(c -> export(c.getSource()))
					.then(Commands.argument("from", BlockPosArgument.blockPos())
						.then(Commands.argument("to", BlockPosArgument.blockPos())
							.then(Commands.argument("name", StringArgumentType.word())
								.executes(c -> export(c.getSource(), BlockPosArgument.getBlockPos(c, "from"), BlockPosArgument.getBlockPos(c, "to"),
									StringArgumentType.getString(c, "name"))))))))));
	}

	/** With the times that suit it. */
	static MatchRunner use(MinecraftServer server, ArenaWorld arena) {
		return use(server, arena, arena.layout().places("boss").isEmpty() ? Match.Rules.DEFAULT : Match.Rules.LONG);
	}

	/** Makes {@code arena} the one matches are played in. */
	static MatchRunner use(MinecraftServer server, ArenaWorld arena, Match.Rules rules) {
		if (runner != null) runner.close();
		if (!arena.isCity()) CityBuilding.release();
		Props.repair(arena);
		arena.dressLobby();
		runner = new MatchRunner(server, arena, rules);
		arena.settle();
		arena.emptyChests();
		server.getPlayerList().getPlayers().forEach(runner::joined);
		LOG.info("Deadcraft: {} at {}", arena.layout().name(), arena.origin().toShortString());
		return runner;
	}

	private static int night(CommandSourceStack source, boolean on) {
		if (runner == null) return fail(source, "No arena in this world. /dhg arena build makes one.");
		if (runner.match().phase() != Match.Phase.LOBBY) return fail(source, "Stop the match first.");
		Night.set(source.getServer(), on);
		return reply(source, on ? "Night: everyone sees " + Night.VIEW + " blocks once the match has begun." : "Day: no fog.");
	}

	private static int maps(CommandSourceStack source) {
		var own = ArenaWorld.own(source.getServer());
		String playing = "Playing on: " + (runner == null ? "nothing" : runner.arena().layout().name()) + ". ";
		// Minecraft hides the rest from everyone else, as if it didn't exist.
		if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(source)) return reply(source, playing + "Only a server operator can change it: the host types op and your name in the server's console.");
		if (CityBuilding.on()) playing += CityBuilding.progress() + " ";
		return reply(source, playing + "/dhg map city: The City. /dhg map islands: Floating Islands."
			+ (own == null ? "" : " /dhg map own: " + own.layout().name() + "."));
	}

	/** The city: built or loaded first, while everyone stays where they are. */
	private static int city(CommandSourceStack source) {
		if (runner != null && runner.match().phase() != Match.Phase.LOBBY) return fail(source, "Stop the match first.");
		if (CityBuilding.on()) return fail(source, CityBuilding.progress());
		if (runner != null && runner.arena().isCity()) return reply(source, "You're on it.");
		var server = source.getServer();
		boolean heroes = runner != null && runner.heroesOn();
		ArenaWorld.city(server, (arena, problem) -> {
			if (problem != null) {
				source.sendFailure(Component.literal(problem));
				return;
			}
			use(server, arena).play(heroes);
			reply(source, "The map is " + arena.layout().name() + ".");
		});
		return reply(source, "The city will be ready in a moment. /dhg map says how far it is.");
	}

	/** The islands, or the map this world came with. */
	private static int map(CommandSourceStack source, boolean islands) {
		if (runner != null && runner.match().phase() != Match.Phase.LOBBY) return fail(source, "Stop the match first.");
		var server = source.getServer();
		boolean heroes = runner != null && runner.heroesOn();
		try {
			long began = System.nanoTime();
			var arena = islands ? ArenaWorld.islands(server) : ArenaWorld.own(server);
			if (arena == null) return fail(source, "This world has no map of its own.");
			if (!islands) ArenaWorld.chooseOwn(server);
			LOG.info("Deadcraft: map ready in {} ms", (System.nanoTime() - began) / 1_000_000);
			use(server, arena).play(heroes);
			return reply(source, "The map is " + arena.layout().name() + ".");
		} catch (ArenaWorld.CantBuild e) {
			return fail(source, e.getMessage());
		}
	}

	private static int build(CommandSourceStack source, BlockPos origin, boolean force) {
		if (runner != null && runner.match().phase() != Match.Phase.LOBBY) return fail(source, "Stop the match first.");
		try {
			use(source.getServer(), ArenaWorld.build(source.getServer(), origin, force), Match.Rules.DEFAULT);
		} catch (ArenaWorld.CantBuild e) {
			return fail(source, e.getMessage());
		}
		return reply(source, "Arena built at " + origin.toShortString() + ". This world is now for matches: starting one empties players' inventories.");
	}

	private static int export(CommandSourceStack source) {
		if (runner == null) return fail(source, "No arena in this world. /dhg arena build makes one, or give two corners and a name.");
		if (!runner.arena().isTestArena()) return fail(source, "This is " + runner.arena().layout().name() + ", not the test arena: give two corners and a name.");
		try {
			return exported(source, ArenaExport.write(runner.arena(), ArenaExport.directory().resolve("dhg_test_arena.json")));
		} catch (IOException e) {
			return fail(source, "Couldn't write the export: " + e.getMessage());
		}
	}

	private static int export(CommandSourceStack source, BlockPos a, BlockPos b, String name) {
		if (!name.matches("[a-z0-9_]+")) return fail(source, "Use a name of small letters, digits and _ (it becomes the Deadlock map's name).");
		String problem = ArenaExport.problem(a, b);
		if (problem != null) return fail(source, problem);
		BlockPos from = BlockPos.min(a, b), to = BlockPos.max(a, b);
		var anchor = new BlockPos((from.getX() + to.getX() + 1) / 2, from.getY(), (from.getZ() + to.getZ() + 1) / 2);
		// Heroes appear where the command was run (inside the box, or they'd fall out of the Deadlock map).
		var at = source.getPosition();
		if (!AABB.encapsulatingFullBlocks(from, to).contains(at)) return fail(source, "Stand inside the box, where heroes should appear.");
		try {
			return exported(source, ArenaExport.write(source.getLevel(), from, to, anchor,
				List.of(new ArenaExport.Spawn(at.x, at.y, at.z, source.getRotation().y)), ArenaExport.directory().resolve(name + ".json")));
		} catch (IOException e) {
			return fail(source, "Couldn't write the export: " + e.getMessage());
		}
	}

	private static int exported(CommandSourceStack source, ArenaExport.Result r) {
		return reply(source, r.solid() + " solid blocks, " + r.shapes() + " shapes: " + r.file() + ". Next, tools/arena-map makes the Deadlock map.");
	}

	private static int host(CommandSourceStack source, List<String> names) {
		try {
			return reply(source, Hosting.host(source.getServer(), names));
		} catch (IOException e) {
			return fail(source, "Not open: " + e.getMessage() + ".");
		}
	}

	private static int bots(CommandSourceStack source, int n, String good) {
		var strength = good == null ? Bots.strength() : Bots.Strength.of(good);
		if (strength == null) return fail(source, "Bots are easy, normal or hard.");
		String problem = Bots.set(source.getServer(), n);
		if (problem != null) return fail(source, problem);
		Bots.strength(strength);
		return reply(source, n == 0 ? "No bots." : n + (n == 1 ? " bot plays" : " bots play") + " in the next match, " + strength.name().toLowerCase(java.util.Locale.ROOT) + ".");
	}

	private static int act(CommandSourceStack source, Function<MatchRunner, String> action, String done) {
		if (runner == null) return fail(source, "No arena in this world. /dhg arena build makes one.");
		String problem = action.apply(runner);
		if (problem != null) return fail(source, problem);
		return done == null ? 1 : reply(source, done);
	}

	private static int reply(CommandSourceStack source, String text) {
		source.sendSuccess(() -> Component.literal(text), false);
		return 1;
	}

	private static int fail(CommandSourceStack source, String text) {
		source.sendFailure(Component.literal(text));
		return 0;
	}
}
