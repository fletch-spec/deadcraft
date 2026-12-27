package dev.deadcraft.server;

import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.Match.Event;
import dev.deadcraft.server.match.Match.Phase;
import dev.deadcraft.server.match.TestArena;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.GameType;

/**
 * Plays {@link Match} in the arena: moves players, fills chests, closes the border, says what happens.
 *
 * <p>How heroes fight is in {@link Combat} and {@link Hits}.
 */
public final class MatchRunner {
	private static final double PEDESTAL_LEASH = 0.6;
	/** Blocks a tick: some 40 blocks up, enough to glide from. */
	private static final double LAUNCH = 3.2, LAUNCH_HEIGHT = 44;
	/** Things up to this far overhead are started from above. */
	private static final int CLEARABLE = 30;
	private static final int LANDING = 40 * Match.SECOND, STOOD = 10;

	private final MinecraftServer server;
	private final ArenaWorld arena;
	private final Match match;
	private final Random random = new Random();
	private final Map<UUID, Hero> heroes = new HashMap<>();
	private final Set<UUID> ready = new LinkedHashSet<>();
	private final Map<UUID, TestArena.Spot> pedestals = new HashMap<>();
	/** Who still can't be hurt by landing, until time is up or they've stood a moment, and for how many ticks they have. */
	private final Map<UUID, Integer> landing = new HashMap<>();
	/** Who was given wings, and so is thrown into the air at the start. */
	private final Set<UUID> flying = new HashSet<>();
	private final Props props;
	private final Rolls rolls;
	private final MapLife life;
	/** Chests of Deadlock items, and fists; or machines and statues, and Minecraft's weapons. Everyone is a hero in both. */
	private boolean heroesOn;
	private int started;
	/** Names as the match began, for messages about players who have left. */
	private final Map<UUID, String> names = new HashMap<>();
	/** In the match that's on, or was last. */
	private final Map<UUID, Integer> kills = new HashMap<>();
	private String lastWinner;
	private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS);

	MatchRunner(MinecraftServer server, ArenaWorld arena, Match.Rules rules) {
		this.server = server;
		this.arena = arena;
		this.match = new Match(rules);
		bar.setVisible(false);
		props = new Props(arena, random);
		rolls = new Rolls(random);
		life = new MapLife(this, arena, random);
		props.practice();
	}

	boolean heroesOn() {
		return heroesOn;
	}

	/** Returns why not, or null. */
	String play(boolean heroes) {
		if (match.phase() != Phase.LOBBY) return "Stop the match first.";
		heroesOn = heroes;
		return null;
	}

	Props props() {
		return props;
	}

	Rolls rolls() {
		return rolls;
	}

	MapLife life() {
		return life;
	}

	/** Their client has just said it can hear us. */
	void listening(ServerPlayer player) {
		props.tell(player, server.getTickCount());
		sendGround(player);
	}

	/** The small map, as soon as it's drawn. */
	private void sendGround(ServerPlayer player) {
		arena.ground().thenAcceptAsync(ground -> {
			if (DhgServer.runner() == this && !player.hasDisconnected()) HeroNews.send(player, ground);
		}, server);
	}

	String take(ServerPlayer player, int id, int index) {
		return match.isAlive(player.getUUID()) || match.phase() == Phase.LOBBY ? rolls.pick(player, id, index) : "You're not in the match.";
	}

	/** Something they shot or threw reached a statue, however far away. Whether it broke. */
	boolean shot(ServerPlayer player, net.minecraft.world.entity.Entity box) {
		if (!canBreak(player, box)) return false;
		var broken = props.shot(box, server.getTickCount());
		if (broken != null) reward(player, broken, Props.isPractice(box));
		return broken != null;
	}

	private boolean canBreak(ServerPlayer player, net.minecraft.world.entity.Entity box) {
		return Props.isPractice(box) ? match.phase() == Phase.LOBBY : match.phase() == Phase.RUNNING && match.isAlive(player.getUUID());
	}

	/** Someone punched a machine or a statue. */
	void punched(ServerPlayer player, net.minecraft.world.entity.Entity box) {
		if (!canBreak(player, box)) return;
		if (!Props.isMachine(box)) player.sendOverlayMessage(Component.literal("Statues break from a distance: throw or shoot something at it.").withStyle(ChatFormatting.GOLD));
		var broken = props.hit(player, box, server.getTickCount());
		if (broken != null) reward(player, broken, Props.isPractice(box));
	}

	private void reward(ServerPlayer player, Props.Broken broken, boolean practice) {
		if (practice) {
			rolls.practice(player, broken.well() ? "Practice, perfect timing" : "Practice", Gear.roll(broken.machine(), broken.well(), random, server.registryAccess()));
			return;
		}
		rolls.offer(player, broken.well() ? "Perfect timing: enhanced" : broken.machine() ? "Sinner's Sacrifice" : "Golden statue", broken.machine() ? "machine" : "statue",
			Gear.roll(broken.machine(), broken.well(), random, server.registryAccess()));
	}

	public Match match() {
		return match;
	}

	public ArenaWorld arena() {
		return arena;
	}

	public Hero hero(UUID player) {
		return heroes.get(player);
	}

	/** Drops the match and everything on screen; for a new arena or the server stopping. */
	void close() {
		life.clear();
		props.close();
		bar.removeAllPlayers();
	}

	// ---- the lobby ----

	void joined(ServerPlayer player) {
		bar.addPlayer(player);
		if (HeroNews.listening(player)) sendGround(player);
		give(player);
		if (match.phase() == Phase.LOBBY) {
			toLobby(player);
			welcome(player);
		} else {
			watch(player);
			player.sendSystemMessage(Component.literal("A match is on: you're watching until it ends.").withStyle(ChatFormatting.GRAY));
		}
	}

	void left(ServerPlayer player) {
		bar.removePlayer(player);
		ready.remove(player.getUUID());
		if (match.isAlive(player.getUUID())) {
			rolls.drop(player);
			player.getInventory().dropAll();
			match.eliminate(player.getUUID(), null);
		}
	}

	/** Their hero; if they haven't picked, one nobody here has, so everyone looks like someone from the start. */
	private Hero give(ServerPlayer player) {
		return heroes.computeIfAbsent(player.getUUID(), id -> {
			var free = new ArrayList<>(List.of(Hero.values()));
			for (ServerPlayer other : server.getPlayerList().getPlayers()) if (free.size() > 1) free.remove(heroes.get(other.getUUID()));
			return free.get(random.nextInt(free.size()));
		});
	}

	private void welcome(ServerPlayer player) {
		heroes(player);
		if (!heroesOn) player.sendSystemMessage(Component.literal("Shoot golden statues for items, from as far as you like. Hit Sinner's Sacrifice machines four times in melee (").append(HeroNews.listening(player) ? Component.keybind("key.deadcraft.melee") : Component.literal("full punches")).append(") for better ones. Land the last one in the bright window for an enhanced item. Try both here first. F6 sends feedback, F7 adds a picture.").withStyle(ChatFormatting.GRAY));
		var extras = arena.layout().extras();
		if (HeroNews.listening(player)) player.sendSystemMessage(Component.literal("You move as in Deadlock: ").append(Component.keybind("key.deadcraft.dash")).append(" dashes, ").append(Component.keybind("key.sneak"))
			.append(" crouches and slides, and jumping again in the air goes higher" + (heroesOn || extras.onFoot() ? "." : ", or opens your wings if you wear them.") + (extras.fallBelow() != null ? " Falling off means you're out." : "")).withStyle(ChatFormatting.GRAY));
		else player.sendSystemMessage(Component.literal("Without this server's Deadcraft you move as in Minecraft, and the others don't: get Setup from the host.").withStyle(ChatFormatting.YELLOW));
		player.sendSystemMessage(Component.literal("When you're set: ").append(button("I'm ready", "/dhg ready", "The match starts when everyone is ready", ChatFormatting.GREEN))
			.append(arena.layout().extras().onFoot() ? " or press a button on the tree." : ""));
	}

	private void heroes(ServerPlayer player) {
		MutableComponent line = Component.literal("You're " + give(player).displayName + ". Change: ");
		for (Hero hero : Hero.values())
			line.append(button(hero.displayName, "/dhg hero " + hero.id(), "Play as " + hero.displayName, ChatFormatting.AQUA)).append(" ");
		player.sendSystemMessage(line);
	}

	private static Component button(String text, String command, String hint, ChatFormatting colour) {
		return Component.literal("[" + text + "]").withStyle(s -> s.withColor(colour)
			.withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Component.literal(hint))));
	}

	/** Returns why not, or null. */
	String pick(ServerPlayer player, Hero hero) {
		if (match.phase() != Phase.LOBBY) return "Heroes are picked in the lobby.";
		heroes.put(player.getUUID(), hero);
		return null;
	}

	/** Returns why not, or null. Starts the match once everyone here is ready. */
	String ready(ServerPlayer player) {
		if (match.phase() != Phase.LOBBY) return "A match is already on.";
		if (!ready.add(player.getUUID())) return "You're already ready.";
		var online = server.getPlayerList().getPlayers();
		say(Component.literal(player.getScoreboardName() + " is ready (" + ready.size() + "/" + online.stream().filter(p -> !Bots.is(p)).count() + ")").withStyle(ChatFormatting.GREEN));
		return online.stream().allMatch(p -> Bots.is(p) || ready.contains(p.getUUID())) ? start() : null;
	}

	/** Someone pressed a button on the lobby's tree. It counts for them alone, however many press it at once. */
	void pressed(ServerPlayer player, net.minecraft.core.BlockPos at) {
		if (match.phase() != Phase.LOBBY || player.isSpectator() || !arena.isReadyButton(player.level(), at)) return;
		String problem = ready(player);
		if (problem != null) player.sendSystemMessage(Component.literal(problem).withStyle(ChatFormatting.RED));
	}

	/** Starts with whoever is here, those who said they're ready first; past six, the rest watch. Returns why not, or null. */
	public String start() {
		if (CityBuilding.on()) return CityBuilding.progress();
		List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
		players.sort(java.util.Comparator.comparing(p -> !ready.contains(p.getUUID())));
		List<ServerPlayer> playing = players.subList(0, Math.min(players.size(), Match.MAX_PLAYERS));
		String problem = match.start(playing.stream().map(ServerPlayer::getUUID).toList());
		if (problem != null) return problem;

		ready.clear();
		rolls.clear(players);
		pedestals.clear();
		names.clear();
		kills.clear();
		arena.settle();
		arena.matchBorder();
		arena.clearDrops();
		landing.clear();
		flying.clear();
		if (heroesOn) arena.fillChests(random);
		else props.place();
		var spots = new ArrayList<>(arena.layout().pedestals());
		Collections.shuffle(spots, random);
		for (ServerPlayer player : playing) {
			var spot = spots.removeLast();
			Hero hero = give(player);
			names.put(player.getUUID(), player.getScoreboardName());
			pedestals.put(player.getUUID(), spot);
			player.setCamera(null);
			player.setGameMode(GameType.ADVENTURE);
			refresh(player);
			arena.send(player, spot);
			player.sendSystemMessage(Component.literal("You are " + hero.displayName + ".").withStyle(ChatFormatting.AQUA));
			if (flies(spot)) {
				flying.add(player.getUUID());
				player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, Gear.wings());
				player.sendSystemMessage(Component.literal("You'll be thrown into the air: press jump up there to open your wings.").withStyle(ChatFormatting.AQUA));
			}
		}
		for (ServerPlayer player : players.subList(playing.size(), players.size())) watch(player);
		DhgServer.LOG.info("Deadcraft: match starting with {}", names.values());
		return null;
	}

	/** Whether players start by flying: not in the small test arena, nor from deep under something. */
	private boolean flies(TestArena.Spot spot) {
		return !heroesOn && !arena.isTestArena() && !arena.layout().extras().onFoot() && overhead(spot) <= CLEARABLE;
	}

	/** How far up the top of whatever is above a start spot is; 0 under open sky. */
	private int overhead(TestArena.Spot spot) {
		var at = arena.origin().offset(spot.x(), spot.y() + 1, spot.z());
		// Loaded first: right after a start it often isn't, and then nothing can be told.
		arena.level().getChunk(at);
		return Math.max(0, arena.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) - at.getY());
	}

	private void launch() {
		pedestals.forEach((id, spot) -> {
			var player = server.getPlayerList().getPlayer(id);
			if (player == null || !match.isAlive(id) || !flying.contains(id)) return;
			landing.put(id, 0);
			// Under a crane, say: from just above it, with less of a push, so everyone comes about as high.
			int lift = overhead(spot);
			if (lift > 0) player.connection.teleport(player.getX(), player.getY() + lift + 1, player.getZ(), player.getYRot(), player.getXRot());
			HeroMoves.hold(player, false);
			if (HeroMoves.launch(player, LAUNCH_HEIGHT - lift)) return;
			player.setDeltaMovement(0, LAUNCH * Math.sqrt(1 - lift / LAUNCH_HEIGHT), 0);
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
		});
	}

	/** Empty hands, full health: for the start of a match and the return to the lobby. */
	private static void refresh(ServerPlayer player) {
		player.closeContainer();
		player.getInventory().clearContent();
		player.removeAllEffects();
		player.clearFire();
		Combat.fresh(player);
		player.getFoodData().setFoodLevel(20);
	}

	private void toLobby(ServerPlayer player) {
		player.setCamera(null);
		player.setGameMode(GameType.ADVENTURE);
		arena.send(player, arena.layout().lobbySpot());
	}

	private void watch(ServerPlayer player) {
		player.setGameMode(GameType.SPECTATOR);
		// The fallen watch from where they fell; anyone who wasn't in the arena is brought to it.
		if (!arena.inBorder(player)) arena.send(player, arena.layout().watchSpot());
	}

	void respawned(ServerPlayer player) {
		if (match.phase() == Phase.LOBBY) toLobby(player);
		else watch(player);
	}

	// ---- the match ----

	boolean allowDamage(ServerPlayer player, DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;  // /kill
		if (!match.isAlive(player.getUUID()) || match.phase() != Phase.RUNNING) return false;
		if (source.getEntity() instanceof ServerPlayer by && !fighting(by, player)) return false;
		if (landing.containsKey(player.getUUID()) && (source.is(DamageTypeTags.IS_FALL) || source.is(net.minecraft.world.damagesource.DamageTypes.FLY_INTO_WALL))) return false;
		if (source.getEntity() instanceof ServerPlayer other && other != player) rolls.attacked(player);
		return true;
	}

	/** Whether one could hurt the other now. */
	boolean fighting(ServerPlayer by, ServerPlayer player) {
		return match.phase() == Phase.RUNNING && match.fighting() && match.isAlive(by.getUUID()) && match.isAlive(player.getUUID());
	}

	/** A player in the match falls: they drop what they carried and watch the rest, with no death screen. */
	boolean allowDeath(ServerPlayer player, DamageSource source) {
		UUID id = player.getUUID();
		if (!match.isAlive(id)) return true;
		// Knocked off a cliff counts for whoever did it.
		ServerPlayer by = source.getEntity() instanceof ServerPlayer other ? other : player.getKillCredit() instanceof ServerPlayer other ? other : null;
		if (by == player || by != null && !match.isAlive(by.getUUID())) by = null;
		rolls.drop(player);
		if (!heroesOn) {
			MatchLog.add("out", "player", player.getScoreboardName(), "by", by == null ? "" : by.getScoreboardName(), "how", source.getMsgId(),
				"with", by == null ? "" : by.getMainHandItem().getItem().toString(), "seconds", (server.getTickCount() - started) / Match.SECOND, "ping", player.connection.latency());
			if (by != null) rolls.offer(by, "Taken from " + player.getScoreboardName(), "player", Gear.of(player, random));
			// Over nothing there's nowhere to drop it.
			else if (!arena.fallenOff(player)) player.getInventory().dropAll();
		} else player.getInventory().dropAll();
		match.eliminate(id, by == null ? null : by.getUUID());
		boolean fell = arena.fallenOff(player);
		refresh(player);
		watch(player);
		if (fell) arena.send(player, arena.layout().watchSpot());
		return false;
	}

	/** Falling off the islands: out at once, and it counts for whoever hit them last. */
	private void fallen(ServerPlayer player) {
		player.hurtServer(player.level(), player.level().damageSources().fellOutOfWorld(), Float.MAX_VALUE);
	}

	void tick() {
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			if (!arena.fallenOff(player) || player.isSpectator() || player.isCreative()) continue;
			if (match.phase() == Phase.RUNNING && match.isAlive(player.getUUID())) fallen(player);
			else if (match.phase() == Phase.LOBBY) toLobby(player);
		}
		for (Event event : match.tick()) on(event);
		if (match.phase() == Phase.COUNTDOWN) {
			pedestals.forEach((id, spot) -> {
				var player = server.getPlayerList().getPlayer(id);
				if (player != null && match.isAlive(id) && arena.strayed(player, spot) > PEDESTAL_LEASH) arena.send(player, spot);
			});
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers())
			HeroMoves.hold(player, match.phase() == Phase.COUNTDOWN && match.isAlive(player.getUUID()) && pedestals.containsKey(player.getUUID()));
		if (server.getTickCount() % Match.SECOND == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				player.getFoodData().setFoodLevel(20);
				// Something to throw at the lobby's statue.
				if (!heroesOn && match.phase() == Phase.LOBBY && !player.isSpectator() && !arena.layout().extras().practice().isEmpty()
						&& player.getInventory().countItem(net.minecraft.world.item.Items.SNOWBALL) < 4)
					player.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SNOWBALL, 4));
			}
		}
		var online = server.getPlayerList().getPlayers();
		int now = server.getTickCount();
		props.tick(online, now, match.phase() == Phase.LOBBY);
		rolls.tick(online, now);
		life.tick(sinceGo());
		landing.entrySet().removeIf(e -> {
			var player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || now - started > LANDING) return true;
			// The first moments are still on the pedestal, and the fall is only counted the tick after touching down.
			e.setValue(now - started > Match.SECOND && player.onGround() ? e.getValue() + 1 : 0);
			return e.getValue() > STOOD;
		});
		if (now % 5 == 0) showBar();
		if (now % 10 == 0 && match.phase() == Phase.RUNNING) {
			var border = arena.level().getWorldBorder();
			for (ServerPlayer player : online) {
				double out = -border.getDistanceToBorder(player);
				if (match.isAlive(player.getUUID()) && out > 0)
					player.sendOverlayMessage(Component.literal("Outside the border! " + Math.max(1, Math.round(out)) + " blocks back").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
			}
		}
	}

	private void on(Event event) {
		switch (event) {
			case Event.Countdown c -> {
				if (c.seconds() <= 5 || c.seconds() == 10) {
					title(Component.literal("" + c.seconds()).withStyle(ChatFormatting.YELLOW));
					sound(SoundEvents.NOTE_BLOCK_PLING.value(), 1);
				}
			}
			case Event.Started s -> {
				title(Component.literal("Go!").withStyle(ChatFormatting.GREEN));
				sound(SoundEvents.NOTE_BLOCK_PLING.value(), 2);
				started = server.getTickCount();
				launch();
				life.start();
				if (!heroesOn) for (UUID id : match.alive()) {
					var player = server.getPlayerList().getPlayer(id);
					if (player != null) player.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SNOWBALL, Gear.SNOWBALLS));
				}
				if (!heroesOn) MatchLog.add("start", "players", names.size(), "map", arena.layout().name());
				int grace = match.rules().grace() / Match.SECOND;
				if (grace > 0) say(Component.literal("Nobody can be hurt by another player for " + grace + " seconds.").withStyle(ChatFormatting.GRAY));
			}
			case Event.GraceOver g -> say(Component.literal("The fight is on.").withStyle(ChatFormatting.RED));
			case Event.Refill r -> {
				if (heroesOn) {
					arena.fillChests(random);
					say(Component.literal("The chests have been refilled.").withStyle(ChatFormatting.GOLD));
				} else {
					int back = props.comeBack();
					if (back > 0) say(Component.literal(back + (back == 1 ? " statue or machine is back." : " statues and machines are back.")).withStyle(ChatFormatting.GOLD));
				}
				sound(SoundEvents.CHEST_OPEN, 0.8f);
			}
			case Event.ShrinkStarted s -> {
				arena.closeBorder(s.ticks());
				say(Component.literal("The border is closing in.").withStyle(ChatFormatting.RED));
			}
			case Event.Eliminated e -> {
				String who = name(e.player());
				String how = e.killer() == null ? who + " is out." : who + " was taken out by " + name(e.killer()) + ".";
				if (e.killer() != null && !e.killer().equals(e.player())) kills.merge(e.killer(), 1, Integer::sum);
				int left = match.alive().size();
				say(Component.literal(how + " " + left + " left.").withStyle(ChatFormatting.RED));
				sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1);
			}
			case Event.Ended e -> {
				life.clear();
				if (e.winner() != null) lastWinner = name(e.winner());
				String result = e.winner() != null ? name(e.winner()) + " wins!" : names.size() > 1 ? "A draw!" : "Match over";
				title(Component.literal(result).withStyle(ChatFormatting.GOLD));
				say(Component.literal(result).withStyle(ChatFormatting.GOLD));
				DhgServer.LOG.info("Deadcraft: {}", result);
				if (!heroesOn) MatchLog.add("end", "result", result, "seconds", (server.getTickCount() - started) / Match.SECOND);
				rolls.clear(server.getPlayerList().getPlayers());
				var border = arena.level().getWorldBorder();
				border.setSize(border.getSize());  // stop it where it is
			}
			case Event.Cancelled c -> say(Component.literal("Not enough players left: match cancelled.").withStyle(ChatFormatting.GRAY));
			case Event.Reset r -> reset();
		}
	}

	int kills(UUID player) {
		return kills.getOrDefault(player, 0);
	}

	/** Null until somebody has won. */
	String lastWinner() {
		return lastWinner;
	}

	boolean isReady(ServerPlayer player) {
		return Bots.is(player) || ready.contains(player.getUUID());
	}

	Hero hero(ServerPlayer player) {
		return heroes.get(player.getUUID());
	}

	private void reset() {
		life.clear();
		pedestals.clear();
		rolls.clear(server.getPlayerList().getPlayers());
		props.clear();
		arena.settle();
		arena.emptyChests();
		arena.clearDrops();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			refresh(player);
			toLobby(player);
			welcome(player);
		}
		var online = new HashSet<UUID>();
		server.getPlayerList().getPlayers().forEach(p -> online.add(p.getUUID()));
		heroes.keySet().retainAll(online);
	}

	private String name(UUID id) {
		return names.getOrDefault(id, "Someone");
	}

	// ---- what players see and hear ----

	void say(Component text) {
		server.getPlayerList().broadcastSystemMessage(text, false);
	}

	private void title(Component text) {
		server.getPlayerList().broadcastAll(new ClientboundSetTitlesAnimationPacket(2, 25, 8));
		server.getPlayerList().broadcastAll(new ClientboundSetTitleTextPacket(text));
	}

	void sound(SoundEvent sound, float pitch) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) p.level().playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.MASTER, 0.6f, pitch);
	}

	private void showBar() {
		boolean on = match.phase() == Phase.RUNNING;
		bar.setVisible(on);
		if (!on) return;
		int left = match.secondsLeft();
		String clock = String.format("%d:%02d", left / 60, left % 60);
		String what = !match.shrinking() ? "Border closes in " + clock : left > 0 ? "Border closing, " + clock + " left" : "Last circle";
		bar.setName(Component.literal(match.alive().size() + " left  |  " + what));
		bar.setColor(match.shrinking() ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.YELLOW);
		var rules = match.rules();
		float span = match.shrinking() ? rules.shrinkEnd() - rules.shrinkStart() : rules.shrinkStart();
		bar.setProgress(Math.clamp(left * Match.SECOND / span, 0f, 1f));
	}

	/** Ticks since "Go!"; -1 with no match running. */
	int sinceGo() {
		return match.phase() == Phase.RUNNING ? server.getTickCount() - started : -1;
	}

	/** What was going on, for a player's feedback. */
	void describe(ServerPlayer player, com.google.gson.JsonObject o) {
		o.addProperty("map", arena.layout().name());
		o.addProperty("night", Night.on());
		o.addProperty("phase", match.phase().name().toLowerCase(java.util.Locale.ROOT));
		if (match.phase() != Phase.RUNNING) return;
		o.addProperty("match_seconds", (server.getTickCount() - started) / Match.SECOND);
		o.addProperty("alive", match.isAlive(player.getUUID()));
		o.addProperty("players_left", match.alive().size());
	}

	String status() {
		return "Phase " + match.phase() + ", " + match.alive().size() + " alive, " + ready.size() + " ready, arena at " + arena.origin().toShortString();
	}
}
