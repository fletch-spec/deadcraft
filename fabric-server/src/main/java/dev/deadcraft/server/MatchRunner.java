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
 * <p>Until the Deadlock side is connected, fists and Minecraft's health stand in for the heroes' fighting.
 */
public final class MatchRunner {
	private static final double PEDESTAL_LEASH = 0.6;
	/** Unhurt for this long, a player gets a health point back at each interval. */
	private static final int HEAL_AFTER = 10 * Match.SECOND, HEAL_EVERY = 3 * Match.SECOND;

	private final MinecraftServer server;
	private final ArenaWorld arena;
	private final Match match;
	private final Random random = new Random();
	private final Map<UUID, Hero> heroes = new HashMap<>();
	private final Set<UUID> ready = new LinkedHashSet<>();
	private final Map<UUID, TestArena.Spot> pedestals = new HashMap<>();
	/** The server tick each player was last hurt on. */
	private final Map<UUID, Integer> hurt = new HashMap<>();
	/** Names as the match began, for messages about players who have left. */
	private final Map<UUID, String> names = new HashMap<>();
	private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS);

	MatchRunner(MinecraftServer server, ArenaWorld arena, Match.Rules rules) {
		this.server = server;
		this.arena = arena;
		this.match = new Match(rules);
		bar.setVisible(false);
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
		bar.removeAllPlayers();
	}

	// ---- the lobby ----

	void joined(ServerPlayer player) {
		bar.addPlayer(player);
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
		MutableComponent line = Component.literal("You're " + give(player).displayName + ". Change: ");
		for (Hero hero : Hero.values())
			line.append(button(hero.displayName, "/dhg hero " + hero.id(), "Play as " + hero.displayName, ChatFormatting.AQUA)).append(" ");
		player.sendSystemMessage(line);
		player.sendSystemMessage(Component.literal("Then: ").append(button("I'm ready", "/dhg ready", "The match starts when everyone is ready", ChatFormatting.GREEN)));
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
		say(Component.literal(player.getScoreboardName() + " is ready (" + ready.size() + "/" + online.size() + ")").withStyle(ChatFormatting.GREEN));
		return online.stream().allMatch(p -> ready.contains(p.getUUID())) ? start() : null;
	}

	/** Starts with whoever is here, those who said they're ready first; past six, the rest watch. Returns why not, or null. */
	public String start() {
		List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
		players.sort(java.util.Comparator.comparing(p -> !ready.contains(p.getUUID())));
		List<ServerPlayer> playing = players.subList(0, Math.min(players.size(), Match.MAX_PLAYERS));
		String problem = match.start(playing.stream().map(ServerPlayer::getUUID).toList());
		if (problem != null) return problem;

		ready.clear();
		pedestals.clear();
		hurt.clear();
		names.clear();
		arena.settle();
		arena.matchBorder();
		arena.clearDrops();
		arena.fillChests(random);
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
		}
		for (ServerPlayer player : players.subList(playing.size(), players.size())) watch(player);
		DhgServer.LOG.info("Deadcraft: match starting with {}", names.values());
		return null;
	}

	/** Empty hands, full health: for the start of a match and the return to the lobby. */
	private static void refresh(ServerPlayer player) {
		player.closeContainer();
		player.getInventory().clearContent();
		player.removeAllEffects();
		player.clearFire();
		player.setHealth(player.getMaxHealth());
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
		if (!match.fighting() && source.getEntity() instanceof ServerPlayer) return false;
		hurt.put(player.getUUID(), server.getTickCount());
		return true;
	}

	/** A player in the match falls: they drop what they carried and watch the rest, with no death screen. */
	boolean allowDeath(ServerPlayer player, DamageSource source) {
		UUID id = player.getUUID();
		if (!match.isAlive(id)) return true;
		UUID killer = source.getEntity() instanceof ServerPlayer other && other != player ? other.getUUID() : null;
		player.getInventory().dropAll();
		match.eliminate(id, killer);
		refresh(player);
		watch(player);
		return false;
	}

	void tick() {
		for (Event event : match.tick()) on(event);
		if (match.phase() == Phase.COUNTDOWN) {
			pedestals.forEach((id, spot) -> {
				var player = server.getPlayerList().getPlayer(id);
				if (player != null && match.isAlive(id) && arena.strayed(player, spot) > PEDESTAL_LEASH) arena.send(player, spot);
			});
		}
		if (server.getTickCount() % Match.SECOND == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) player.getFoodData().setFoodLevel(20);
		}
		if (server.getTickCount() % HEAL_EVERY == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers())
				if (match.isAlive(player.getUUID()) && server.getTickCount() - hurt.getOrDefault(player.getUUID(), -HEAL_AFTER) >= HEAL_AFTER) player.heal(1);
		}
		if (server.getTickCount() % 5 == 0) showBar();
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
				int grace = match.rules().grace() / Match.SECOND;
				if (grace > 0) say(Component.literal("Nobody can be hurt by another player for " + grace + " seconds.").withStyle(ChatFormatting.GRAY));
			}
			case Event.GraceOver g -> say(Component.literal("The fight is on.").withStyle(ChatFormatting.RED));
			case Event.Refill r -> {
				arena.fillChests(random);
				say(Component.literal("The chests have been refilled.").withStyle(ChatFormatting.GOLD));
				sound(SoundEvents.CHEST_OPEN, 0.8f);
			}
			case Event.ShrinkStarted s -> {
				arena.closeBorder(s.ticks());
				say(Component.literal("The border is closing in.").withStyle(ChatFormatting.RED));
			}
			case Event.Eliminated e -> {
				String who = name(e.player());
				String how = e.killer() == null ? who + " is out." : who + " was taken out by " + name(e.killer()) + ".";
				int left = match.alive().size();
				say(Component.literal(how + " " + left + " left.").withStyle(ChatFormatting.RED));
				sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1);
			}
			case Event.Ended e -> {
				String result = e.winner() != null ? name(e.winner()) + " wins!" : names.size() > 1 ? "A draw!" : "Match over";
				title(Component.literal(result).withStyle(ChatFormatting.GOLD));
				say(Component.literal(result).withStyle(ChatFormatting.GOLD));
				DhgServer.LOG.info("Deadcraft: {}", result);
				var border = arena.level().getWorldBorder();
				border.setSize(border.getSize());  // stop it where it is
			}
			case Event.Cancelled c -> say(Component.literal("Not enough players left: match cancelled.").withStyle(ChatFormatting.GRAY));
			case Event.Reset r -> reset();
		}
	}

	private void reset() {
		pedestals.clear();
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

	private void say(Component text) {
		server.getPlayerList().broadcastSystemMessage(text, false);
	}

	private void title(Component text) {
		server.getPlayerList().broadcastAll(new ClientboundSetTitlesAnimationPacket(2, 25, 8));
		server.getPlayerList().broadcastAll(new ClientboundSetTitleTextPacket(text));
	}

	private void sound(SoundEvent sound, float pitch) {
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

	String status() {
		return "Phase " + match.phase() + ", " + match.alive().size() + " alive, " + ready.size() + " ready, arena at " + arena.origin().toShortString();
	}
}
