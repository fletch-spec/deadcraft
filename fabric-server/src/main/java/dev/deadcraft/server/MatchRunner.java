package dev.deadcraft.server;

import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Loot;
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
	/** What a fall costs of one's souls, and what whoever did it gets besides those. */
	static final double FALL_COSTS = 0.15;
	static final int KILL_SOULS = 250;
	/** Besides what they may choose. */
	static final int STATUE_SOULS = 40, MACHINE_SOULS = 80;
	/** Just back, they can't be hurt, nor hurt anyone, for this long. */
	private static final int SAFE = 3 * Match.SECOND;
	/** Back about this far from the nearest other, blocks; and never nearer than this to a camp or a boss. */
	private static final double BACK_FAR = 42, BACK_CLEAR = 6;
	/** Everyone hears where the border will close this long before it does. */
	private static final int TOLD_BEFORE = 60 * Match.SECOND;
	/** How much wider the last circle is than a boss's square. */
	private static final double ROUND_IT = 6;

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
	/** Who is just back, until then. */
	private final Map<UUID, Integer> safe = new HashMap<>();
	/** Where the border closes in this match; {@code name}: null for the middle of the map. */
	record Last(String name, double x, double z, double size) {}

	private Last last;
	private final Props props;
	private final Rolls rolls;
	private final MapLife life;
	/** Chests of Deadlock's items; or machines and statues, which let them choose one of three. Everyone is a hero in both. */
	private boolean heroesOn;
	private int started;
	/** Names as the match began, for messages about players who have left. */
	private final Map<UUID, String> names = new HashMap<>();
	/** In the match that's on, or was last. */
	private final Map<UUID, Integer> kills = new HashMap<>();
	private String lastWinner;
	private Payloads.Table table = new Payloads.Table(List.of());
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
		HeroNews.send(player, table);
		Todo.tell(player);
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
		var broken = props.hit(player, box, server.getTickCount());
		if (broken != null) reward(player, broken, Props.isPractice(box));
	}

	private void reward(ServerPlayer player, Props.Broken broken, boolean practice) {
		if (!broken.machine()) {
			if (!practice) {
				Combat.souls(player, STATUE_SOULS);
				Todo.did(player, Payloads.Todo.STATUE);
			}
			var left = Supplies.leave(player, broken.at(), random);
			if (!practice) MatchLog.add("statue", "player", player.getScoreboardName(), "left", left.getItem().getHoverName().getString());
			return;
		}
		var from = broken.well() ? Loot.From.TIMED : Loot.From.MACHINE;
		if (practice) {
			rolls.practice(player, broken.well() ? "Practice, perfect timing" : "Practice", Prize.roll(player, from, true, 0, random));
			return;
		}
		Combat.souls(player, MACHINE_SOULS);
		Todo.did(player, Payloads.Todo.MACHINE);
		rolls.offer(player, broken.well() ? "Perfect timing: a better one" : "Sinner's Sacrifice", "machine", () -> Prize.roll(player, from, true, minutes(), random));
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
		if (match.alive().contains(player.getUUID())) {
			rolls.drop(player);
			if (heroesOn) player.getInventory().dropAll();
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
		Todo.clear(server);
		pedestals.clear();
		names.clear();
		kills.clear();
		arena.settle();
		arena.matchBorder();
		arena.clearDrops();
		landing.clear();
		flying.clear();
		safe.clear();
		last = last();
		if (heroesOn) arena.fillChests(random);
		else props.place(playing.size());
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
				player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, wings());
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

	private static net.minecraft.world.item.ItemStack wings() {
		var stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA);
		stack.set(net.minecraft.core.component.DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE);
		return stack;
	}

	/** The square of the boss that comes last, or the middle of a map that has none. */
	private Last last() {
		var layout = arena.layout();
		var bosses = layout.places("boss");
		if (bosses.isEmpty()) return new Last(null, arena.origin().getX() + layout.borderX(), arena.origin().getZ() + layout.borderZ(), layout.lastCircle());
		var one = bosses.stream().max(java.util.Comparator.comparingInt(Bosses::turn)).get();
		var at = arena.at(one.at());
		return new Last(Bosses.called(one), at.getX() + 0.5, at.getZ() + 0.5, 2 * one.number("half", 12) + ROUND_IT);
	}

	/** Where the border closes; null before it's told. */
	Last lastCircle() {
		return last != null && match.closing() >= match.rules().shrinkStart() - TOLD_BEFORE && !(match.rules().staged() && match.comingBack()) ? last : null;
	}

	/** How far inside the border that will be, blocks, so many seconds from now; negative for outside. Until it's known when it closes, as it is now. */
	double inside(double x, double z, double seconds) {
		var rules = match.rules();
		var layout = arena.layout();
		double t = match.closing() < 0 ? -1 : match.closing() + seconds * Match.SECOND, size = layout.borderSize(), mx = arena.origin().getX() + layout.borderX(), mz = arena.origin().getZ() + layout.borderZ();
		double shut = Math.clamp((t - rules.shrinkStart()) / Math.max(1, rules.shrinkEnd() - rules.shrinkStart()), 0, 1), gone = rules.goneStart() <= 0 ? 0 : Math.clamp((t - rules.goneStart()) / Math.max(1, rules.goneEnd() - rules.goneStart()), 0, 1);
		if (last != null) {
			double room = Math.max(0, (size - last.size()) / 2);
			mx += Math.clamp(last.x() - mx, -room, room) * shut;
			mz += Math.clamp(last.z() - mz, -room, room) * shut;
			size += (last.size() - size) * shut;
			size -= size * gone;
		}
		return size / 2 - Math.max(Math.abs(x - mx), Math.abs(z - mz));
	}

	/** Whether they're just back, and can't be hurt yet. */
	boolean safe(UUID player) {
		return safe.containsKey(player);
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
		if (safe.containsKey(player.getUUID())) return false;
		if (source.getEntity() instanceof ServerPlayer by && !fighting(by, player)) return false;
		if (landing.containsKey(player.getUUID()) && (source.is(DamageTypeTags.IS_FALL) || source.is(net.minecraft.world.damagesource.DamageTypes.FLY_INTO_WALL))) return false;
		if (source.getEntity() instanceof ServerPlayer other && other != player) rolls.attacked(player);
		return true;
	}

	/** Whether one could hurt the other now. */
	boolean fighting(ServerPlayer by, ServerPlayer player) {
		return match.phase() == Phase.RUNNING && match.fighting() && match.isAlive(by.getUUID()) && match.isAlive(player.getUUID())
			&& !safe.containsKey(by.getUUID()) && !safe.containsKey(player.getUUID());
	}

	/** A player in the match falls, for a while or for good, and watches meanwhile, with no death screen. Their items stay theirs; some of their souls don't. */
	boolean allowDeath(ServerPlayer player, DamageSource source) {
		UUID id = player.getUUID();
		if (!match.isAlive(id)) return true;
		// Knocked off a cliff counts for whoever did it.
		ServerPlayer by = source.getEntity() instanceof ServerPlayer other ? other : player.getKillCredit() instanceof ServerPlayer other ? other : null;
		if (by == player || by != null && !match.isAlive(by.getUUID())) by = null;
		rolls.drop(player);
		int lost = (int) Math.round(Combat.souls(player) * FALL_COSTS);
		boolean back = match.fall(id, by == null ? null : by.getUUID()), fell = arena.fallenOff(player);
		MatchLog.add("out", "player", player.getScoreboardName(), "by", by == null ? "" : by.getScoreboardName(), "how", source.getMsgId(), "back", back, "souls", Combat.souls(player), "seconds", sinceGo() / Match.SECOND, "ping", player.connection.latency());
		if (by != null) {
			Combat.souls(by, KILL_SOULS + lost);
			var killer = by;
			// As it was when they fell: whoever doesn't come back has nothing any more by the time it's looked at.
			var had = Prize.all(player);
			if (!heroesOn) rolls.offer(by, "Taken from " + player.getScoreboardName(), "player", () -> Prize.taken(player, had, killer, minutes(), random));
		}
		if (back) {
			player.closeContainer();
			player.removeAllEffects();
			player.clearFire();
			Combat.souls(player, -lost);
			Lasting.fell(player);
			Combat.again(player);
		} else {
			if (heroesOn) player.getInventory().dropAll();
			refresh(player);
		}
		watch(player);
		if (fell) arena.send(player, arena.layout().watchSpot());
		return false;
	}

	/** Back into the match: near the others, but out of their sight if there's such a place. */
	private void back(ServerPlayer player) {
		player.setCamera(null);
		player.setGameMode(GameType.ADVENTURE);
		arena.send(player, backAt(player));
		Combat.again(player);
		player.setLastHurtByPlayer((net.minecraft.world.entity.player.Player) null, 0);
		safe.put(player.getUUID(), server.getTickCount() + SAFE);
		player.sendOverlayMessage(Component.literal("You're back. Nobody can hurt you for " + SAFE / Match.SECOND + " seconds.").withStyle(ChatFormatting.GREEN));
	}

	private TestArena.Spot backAt(ServerPlayer player) {
		var layout = arena.layout();
		var spots = new ArrayList<>(layout.pedestals());
		for (var kind : List.of("crate", "pickup")) for (var p : layout.places(kind)) spots.add(new TestArena.Spot(p.at().x(), p.at().y(), p.at().z(), p.yaw()));
		var others = server.getPlayerList().getPlayers().stream().filter(p -> p != player && match.isAlive(p.getUUID())).toList();
		var border = arena.level().getWorldBorder();
		TestArena.Spot best = spots.getFirst();
		double least = 1e9;
		for (var spot : spots) {
			var at = net.minecraft.world.phys.Vec3.atBottomCenterOf(arena.at(new TestArena.Pos(spot.x(), spot.y(), spot.z())));
			double how = random.nextDouble() * 12, near = others.stream().mapToDouble(p -> p.position().distanceTo(at)).min().orElse(BACK_FAR);
			how += Math.abs(near - BACK_FAR) * (near < BACK_FAR ? 2 : 1);
			if (border.getDistanceToBorder(at.x, at.z) < 12) how += 500;
			if (dangerous(at)) how += 200;
			if (how >= least) continue;
			for (var p : others) if (p.position().distanceTo(at) < 70 && Spells.sees(arena.level(), at.add(0, 1.4, 0), p)) how += 60;
			if (how >= least) continue;
			least = how;
			best = spot;
		}
		// Towards the nearest of them.
		var from = arena.at(new TestArena.Pos(best.x(), best.y(), best.z()));
		var to = others.stream().min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(from.getX(), from.getY(), from.getZ()))).orElse(null);
		return to == null ? best : new TestArena.Spot(best.x(), best.y(), best.z(), (float) Math.toDegrees(Math.atan2(from.getX() + 0.5 - to.getX(), to.getZ() - from.getZ() - 0.5)));
	}

	/** In a camp's ground, or a boss's square. */
	boolean dangerous(net.minecraft.world.phys.Vec3 at) {
		for (var kind : List.of("camp", "boss")) for (var p : arena.layout().places(kind)) {
			var there = net.minecraft.world.phys.Vec3.atBottomCenterOf(arena.at(p.at()));
			double r = p.number(kind.equals("camp") ? "radius" : "half", 10) + BACK_CLEAR;
			if (Math.abs(there.x - at.x) < r && Math.abs(there.z - at.z) < r && Math.abs(there.y - at.y) < 10) return true;
		}
		return false;
	}

	private double minutes() {
		return Math.max(0, sinceGo()) / (60.0 * Match.SECOND);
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
		arena.moveBorder();
		// The border has no height, and a last block of width: after it nowhere is safe, and more so with every second, so that it does end.
		int over = match.over();
		if (over >= 0 && over % 10 == 0) for (var player : List.copyOf(server.getPlayerList().getPlayers()))
			if (match.phase() == Phase.RUNNING && match.isAlive(player.getUUID())) player.hurtServer(arena.level(), arena.level().damageSources().outOfBorder(), 1 + over / 100f);
		safe.values().removeIf(until -> server.getTickCount() >= until);
		if (match.rules().comeBack() > 0 && !match.rules().staged() && sinceGo() == match.rules().shrinkStart() - TOLD_BEFORE)
			say(Component.literal("In a minute deaths are final, and the border begins to close on " + where() + ".").withStyle(ChatFormatting.RED));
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
				int back = (match.backIn(player.getUUID()) + Match.SECOND - 1) / Match.SECOND;
				if (back > 0) player.sendOverlayMessage(Component.literal("You're back in " + back).withStyle(ChatFormatting.YELLOW));
				// Something to throw at the lobby's statue, for those without a hero's gun.
				if (!heroesOn && !HeroNews.listening(player) && match.phase() == Phase.LOBBY && !player.isSpectator() && !arena.layout().extras().practice().isEmpty()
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
		if (now % Match.SECOND == 0) tellTable(online);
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
				MatchLog.add("start", "players", names.size(), "map", arena.layout().name());
				if (match.rules().staged()) say(Component.literal("Bosses come one after another. Until the last of them has fallen, whoever falls comes back, later each time and with fewer souls. Then a death is final, and the border closes.").withStyle(ChatFormatting.GRAY));
				else if (match.rules().comeBack() > 0) say(Component.literal("Until minute " + match.rules().comeBack() / (60 * Match.SECOND) + " whoever falls comes back, later each time and with fewer souls. Then a death is final.").withStyle(ChatFormatting.GRAY));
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
				arena.closeBorder(last.x(), last.z(), last.size(), s.ticks());
				say(Component.literal("The border is closing on " + where() + ".").withStyle(ChatFormatting.RED));
			}
			case Event.GoneStarted g -> {
				arena.closeBorder(last.x(), last.z(), 0, g.ticks());
				say(Component.literal("The last circle is closing too.").withStyle(ChatFormatting.RED));
				sound(SoundEvents.BELL_BLOCK, 0.6f);
			}
			case Event.LastLives l -> {
				title(Component.literal("Last life").withStyle(ChatFormatting.RED));
				sound(SoundEvents.WITHER_SPAWN, 1.4f);
			}
			case Event.Fell f -> {
				if (f.killer() != null && !f.killer().equals(f.player())) kills.merge(f.killer(), 1, Integer::sum);
				int seconds = f.ticks() / Match.SECOND;
				say(Component.literal((f.killer() == null ? name(f.player()) + " has fallen" : name(f.player()) + " was taken down by " + name(f.killer())) + ", back in " + seconds + " seconds.").withStyle(ChatFormatting.GOLD));
			}
			case Event.Back b -> {
				var player = server.getPlayerList().getPlayer(b.player());
				if (player != null) back(player);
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
				Todo.won(server, e.winner());
				String result = e.winner() != null ? name(e.winner()) + " wins!" : names.size() > 1 ? "A draw!" : "Match over";
				title(Component.literal(result).withStyle(ChatFormatting.GOLD));
				say(Component.literal(result).withStyle(ChatFormatting.GOLD));
				DhgServer.LOG.info("Deadcraft: {}", result);
				MatchLog.add("end", "result", result, "seconds", (server.getTickCount() - started) / Match.SECOND);
				rolls.clear(server.getPlayerList().getPlayers());
				arena.stopBorder();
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

	private String where() {
		return last.name() == null ? "the middle" : last.name() + "'s square";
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
		var stages = life.stages();
		if (match.rules().staged() && match.comingBack() && stages != null) {
			bar.setName(Component.literal(match.alive().size() + " left  |  " + stages.says()));
			bar.setColor(BossEvent.BossBarColor.YELLOW);
			bar.setProgress((float) stages.left());
			return;
		}
		int left = match.secondsLeft();
		String clock = String.format("%d:%02d", left / 60, left % 60);
		String what = !match.shrinking() ? (match.comingBack() ? "Last life in " : "Border closes in ") + clock : match.going() ? left > 0 ? "Last circle closing, " + clock + " left" : "No circle left"
			: !match.closed() ? "Border closing, " + clock + " left" : left > 0 ? "Last circle, " + clock + " left" : "Last circle";
		bar.setName(Component.literal(match.alive().size() + " left  |  " + what));
		bar.setColor(match.shrinking() ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.YELLOW);
		var rules = match.rules();
		float span = !match.shrinking() ? rules.shrinkStart() : !match.closed() ? rules.shrinkEnd() - rules.shrinkStart() : match.going() ? rules.goneEnd() - rules.goneStart() : Math.max(1, rules.goneStart() - rules.shrinkEnd());
		bar.setProgress(Math.clamp(left * Match.SECOND / span, 0f, 1f));
	}

	/** Who's how far, for the screen on Tab: those still in it first, by souls. */
	private void tellTable(List<ServerPlayer> online) {
		var rows = new ArrayList<Payloads.Row>();
		boolean lobby = match.phase() == Phase.LOBBY;
		for (var p : online) {
			var id = p.getUUID();
			if (!lobby && !names.containsKey(id)) continue;
			int back = lobby ? isReady(p) ? Payloads.Row.READY : Payloads.Row.WAITS : !match.alive().contains(id) ? Payloads.Row.OUT : (match.backIn(id) + Match.SECOND - 1) / Match.SECOND;
			boolean out = back == Payloads.Row.OUT;
			rows.add(new Payloads.Row(p.getScoreboardName(), give(p).displayName, out ? 0 : Combat.level(p), out ? 0 : Combat.souls(p), kills(id), lobby ? 0 : match.falls(id) + (out ? 1 : 0), back));
		}
		rows.sort(java.util.Comparator.comparing((Payloads.Row r) -> r.back() == Payloads.Row.OUT).thenComparing(r -> -r.souls()));
		var now = new Payloads.Table(List.copyOf(rows));
		if (now.equals(table)) return;
		table = now;
		for (var p : online) HeroNews.send(p, now);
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
