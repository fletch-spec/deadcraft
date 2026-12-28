package dev.deadcraft.server;

import com.mojang.authlib.GameProfile;
import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Match;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.phys.Vec3;

/**
 * Players nobody plays. For the match they're players like any other; each presses keys as a person's game would send them, so they move
 * by {@link HeroMove}, shoot by {@link Fighter}, and hit by {@link Hits}. They see the others a moment late and aim a few degrees off. What
 * they're after is {@link BotGoals}', and when they use which ability {@link BotCasts}'.
 */
public final class Bots {
	private static final double B = 64;

	/**
	 * How good they are. {@code error}: degrees off, which are Deadlock's own bots'; {@code notices}: steps they take to notice a change;
	 * {@code turns}: degrees a second; {@code casts}: how likely, each tick, they think of an ability that would do some good; {@code parries}:
	 * of the melees they see coming; {@code times}: of machines, the enhanced ones; {@code leads}: how well they guess where someone will be;
	 * {@code rests}: ticks between bursts, at most, and to choose an item, at least.
	 */
	public enum Strength {
		EASY(4, 22, 300, 0.012, 0.06, 0.1, 0.3, 22), NORMAL(3, 12, 420, 0.05, 0.2, 0.35, 0.7, 10), HARD(2.5, 7, 600, 0.2, 0.4, 0.7, 1, 5);

		final double error, turns, casts, parries, times, leads;
		final int notices, rests;

		Strength(double error, int notices, double turns, double casts, double parries, double times, double leads, int rests) {
			this.error = error;
			this.notices = notices;
			this.turns = turns;
			this.casts = casts;
			this.parries = parries;
			this.times = times;
			this.leads = leads;
			this.rests = rests;
		}

		static Strength of(String name) {
			for (var s : values()) if (s.name().equalsIgnoreCase(name)) return s;
			return null;
		}
	}

	private static Strength strength = Strength.NORMAL;
	/** What they see is this many steps old. */
	private static final int SEES = 8;
	/** How long being off takes to wander, seconds. */
	private static final double WANDERS = 0.7;
	/** Blocks: who's this far is seen, and who's this near is fought, whatever else there was to do. */
	private static final double SEES_FAR = 48, FIGHTS = 24;
	/** Of melees, how many are heavy ones. */
	private static final double HEAVY = 0.25;
	/** Below that share of their health, and with chances below that, they'd rather be somewhere else; the last few don't run. */
	private static final double FLEES = 0.38, HOPELESS = 0.4;
	/** How likely each step is a dash out of someone's aim. */
	private static final double DODGES = 0.006;
	/** Ticks between thoughts about what to do. */
	private static final int CHOOSES = 20;
	/** Ticks without getting any nearer before something else is tried. */
	private static final int PATIENCE = 9 * Match.SECOND, HOPS = 12 * Match.SECOND;
	/** Places looked at in a tick, for all bots together. */
	private static final int LOOKS = 6000;
	/** And no longer than that, nanoseconds: in the city a look can take long. */
	private static final long LOOKS_NS = 8_000_000;
	/** And for getting to know a new map. */
	private static final long LEARNS_NS = 6_000_000;
	/** From how hurt they eat or drink something. */
	private static final double HEALS_AT = 0.6;
	private static final int MOST_STEPS = 12, MOVES = HeroMove.AHEAD | HeroMove.BACK | HeroMove.LEFT | HeroMove.RIGHT;

	/** What it's sent goes nowhere. */
	private static final class Nowhere extends Connection {
		Nowhere() {
			super(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(this);
		}

		@Override
		public void send(Packet<?> packet) {}

		@Override
		public void send(Packet<?> packet, ChannelFutureListener listener) {}

		@Override
		public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {}
	}

	static final class Bot {
		final ServerPlayer player;
		final Random random;
		double rest;
		// Where to.
		BotWalk walk;
		int planned = -999;
		// Whom.
		ServerPlayer target;
		/** Whether they see them, and whether the gun has a clear line too: it's held to the side, and lower. */
		boolean sees, clear;
		int seenAt = -999;
		Vec3 last;
		float yaw, pitch;
		double offYaw, offPitch;
		int strafe = 1, strafeFor, fireFor, meleeFor, parryIn = -1, cornered;
		boolean firing, watched;
		// What for.
		BotGoals.Goal goal;
		final Map<String, Integer> barred = new java.util.HashMap<>();
		int chosen = -999, decided = -999, picks = -1, struck;
		/** The goal they're on their way to, how near they've come to it, and when that was. */
		BotGoals.Goal gettingTo;
		double nearest;
		int nearedAt;
		/** Where they last stood still, since when; and on the way off it. */
		double stoodX, stoodZ;
		int stoodAt, hopUntil;
		float hopYaw;
		boolean hops;
		/** A creature, a statue or a machine, while there's nobody to fight. */
		BotGoals.Mark mark;
		/** Whoever they're running from. */
		ServerPlayer threat;
		double health;
		int hurtAt = -999;
		// An ability.
		BotCasts.Cast cast;
		/** Where it's aimed, if not as the gun is. */
		float castYaw = Float.NaN, castPitch = Float.NaN;
		/** How many degrees their aim still is from where they want it; and steps since they've seen anybody. */
		double off;
		int lost;

		Bot(ServerPlayer player) {
			this.player = player;
			random = new Random(player.getUUID().hashCode());
		}

		void still() {
			walk = new BotWalk(paths);
			target = null;
			last = null;
			mark = null;
			threat = null;
			goal = null;
			cast = null;
			barred.clear();
			meleeFor = 0;
			planned = chosen = hurtAt = -999;
			picks = parryIn = -1;
		}
	}

	private static final Map<UUID, Bot> bots = new LinkedHashMap<>();
	/** For tests, which press their keys themselves. */
	static boolean paused;
	private static BotPaths paths;
	private static MatchRunner pathsOf;
	/** Where machines and statues stood when the map was last looked at. */
	private static java.util.Set<BlockPos> stood = java.util.Set.of();
	private static Match.Phase phase;
	private static double at = Double.NaN;

	private Bots() {}

	static BotPaths paths() {
		return paths;
	}

	/** Whether falling off the map is the end. */
	static boolean abyss() {
		return pathsOf.arena().layout().extras().fallBelow() != null;
	}

	/** For tests: whether they've seen all of the map. */
	static boolean learnt() {
		return paths != null && !paths.learn(0);
	}

	static Strength strength() {
		return strength;
	}

	static void strength(Strength to) {
		strength = to;
	}

	/** What one of them is doing, for the log and tests; "" for whoever isn't one. */
	static String doing(ServerPlayer player) {
		var b = bots.get(player.getUUID());
		return b == null ? "" : b.goal == null ? "nothing" : b.goal.kind().name().toLowerCase(java.util.Locale.ROOT);
	}

	static boolean is(ServerPlayer player) {
		return bots.containsKey(player.getUUID());
	}

	static int count() {
		return bots.size();
	}

	static void clear() {
		bots.clear();
		paths = null;
		pathsOf = null;
	}

	/** That many from now on. Returns why not, or null. */
	static String set(MinecraftServer server, int n) {
		var runner = DhgServer.runner();
		if (runner == null) return "Bots play matches: this world has no arena.";
		if (runner.match().phase() != Match.Phase.LOBBY) return "Stop the match first.";
		while (bots.size() > n) {
			var last = new ArrayList<>(bots.values()).getLast();
			server.getPlayerList().remove(last.player);
			bots.remove(last.player.getUUID());
		}
		for (int i = 1; bots.size() < n; i++) {
			String name = "Bot" + i;
			if (server.getPlayerList().getPlayerByName(name) == null) join(server, name);
		}
		return null;
	}

	private static void join(MinecraftServer server, String name) {
		var cookie = CommonListenerCookie.createInitial(new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name), false);
		var player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
		bots.put(player.getUUID(), new Bot(player));
		server.getPlayerList().placeNewPlayer(new Nowhere(), player, cookie);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
	}

	/** Statues and machines break, and come back: under someone's feet, too, who'd never find a way from a floor that isn't there. */
	private static void stands(MatchRunner runner) {
		var now = new java.util.HashSet<BlockPos>();
		for (var s : runner.props().all()) now.add(BlockPos.containing(s.at()));
		if (now.equals(stood)) return;
		var other = new java.util.HashSet<>(now);
		other.removeAll(stood);
		for (var at : stood) if (!now.contains(at)) other.add(at);
		paths.changed(other.stream().map(at -> new int[] {at.getX(), at.getY(), at.getZ()}).toList());
		stood = now;
	}

	static void left(ServerPlayer player) {
		bots.remove(player.getUUID());
	}

	static void tick(MinecraftServer server) {
		double now = HeroMoves.now(), time = Double.isNaN(at) ? 0 : Math.min(now - at, MOST_STEPS * HeroMove.STEP);
		at = now;
		var runner = DhgServer.runner();
		if (bots.isEmpty() || runner == null) return;
		// What isn't there yet would be remembered as air; and there's no match before it is.
		if (CityBuilding.on()) pathsOf = null;
		else if (pathsOf != runner) {
			var arena = runner.arena();
			paths = new BotPaths((x, y, z) -> boxes(arena.level(), x, y, z), arena.origin().getY() + arena.layout().from().y(), arena.origin().getY() + arena.layout().to().y());
			pathsOf = runner;
			phase = null;
			stood = java.util.Set.of();
			for (var s : arena.layout().pedestals()) paths.learn(paths.spot(arena.origin().getX() + s.x() + 0.5, arena.origin().getY() + s.y(), arena.origin().getZ() + s.z() + 0.5));
		}
		if (!paused && pathsOf != null) paths.learn(runner.match().phase() == Match.Phase.RUNNING ? LEARNS_NS / 3 : LEARNS_NS);
		if (phase != runner.match().phase()) {
			phase = runner.match().phase();
			bots.values().forEach(Bot::still);
		}
		if (pathsOf != null) stands(runner);
		for (var bot : List.copyOf(bots.values())) {
			var p = bot.player;
			// Their own part of a tick comes with a connection, for everyone else.
			p.doTick();
			if (paused || !HeroMoves.moves(p)) continue;
			boolean plays = phase == Match.Phase.RUNNING && runner.match().isAlive(p.getUUID());
			if (plays) think(bot, runner, server.getTickCount());
			else if (bot.goal != null || bot.target != null) bot.still();
			bot.rest += time;
			int n = (int) (bot.rest / HeroMove.STEP);
			bot.rest -= n * HeroMove.STEP;
			if (n > 0) HeroMoves.drive(p, n, saw(p), r -> plays ? press(bot, r.hero, r.fighter) : new Press(bot.yaw, 0));
		}
	}

	private static double[] boxes(ServerLevel level, int x, int y, int z) {
		var at = new BlockPos(x, y, z);
		var state = level.getBlockState(at);
		var boxes = state.getCollisionShape(level, at).toAabbs();
		// Water with something solid in it can be walked on: the city's is a barrier.
		if (boxes.isEmpty() && !state.getFluidState().isEmpty()) return null;
		double[] all = new double[boxes.size() * 6];
		int i = 0;
		for (var b : boxes) for (double d : new double[] {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}) all[i++] = d;
		return all;
	}

	private static List<Payloads.Saw> saw(ServerPlayer p) {
		var saw = new ArrayList<Payloads.Saw>();
		for (var other : p.level().players()) if (other != p) {
			var s = HeroMoves.latest(other);
			if (s != null) saw.add(new Payloads.Saw(other.getId(), s.session(), s.step() - SEES));
		}
		return saw;
	}

	/** For the log, when one hangs about: what it's at, and what it's waiting for. */
	static String why(ServerPlayer player) {
		var b = bots.get(player.getUUID());
		if (b == null || b.goal == null) return "nothing to do";
		var h = HeroMoves.move(player);
		var f = HeroMoves.fighter(player);
		return String.format(java.util.Locale.ROOT, "%s %.0f blocks off, sees %s, clear %s, near %s, off %.0f degrees, %s, %s, ammo %d, on the ground %s, mark %s", b.goal.kind(), b.goal.at().distanceTo(player.position()), b.sees, b.clear, near(b), b.off,
			b.walk.doing(), b.target == null ? "nobody" : "after " + b.target.getScoreboardName() + " at " + (int) b.target.distanceTo(player), f == null ? -1 : f.ammo(), h != null && h.grounded, b.mark == null ? "none" : b.mark.at().distanceTo(player.getEyePosition()));
	}

	private static Shots.Body seen(ServerPlayer p, int steps) {
		var s = HeroMoves.latest(p);
		return s == null ? HeroMoves.body(p, -1, 0) : HeroMoves.body(p, s.session(), s.step() - steps);
	}

	private static Arms arms(ServerPlayer p) {
		var hero = HeroMoves.hero(p);
		return Arms.of(hero == null ? "" : hero.fileName());
	}

	private static boolean chance(Bot b, double c) {
		return b.random.nextDouble() < c;
	}

	// ---- once a tick -------------------------------------------------------------------------

	private static void think(Bot b, MatchRunner runner, int tick) {
		var p = b.player;
		var hero = HeroMoves.move(p);
		var f = HeroMoves.fighter(p);
		if (hero == null || f == null) return;
		pick(b, runner, tick);
		double health = Combat.health(p);
		uses(b, f, health / Combat.most(p));
		if (health < b.health - 1) b.hurtAt = tick;
		b.health = health;
		boolean carries = f.has(dev.deadcraft.fight.Effect.LADEN);
		var eyes = new Shots.Point(p.getX() * B, p.getY() * B + 90, p.getZ() * B);
		ServerPlayer best = null;
		double least = 1e9;
		for (UUID id : runner.match().alive()) {
			var other = p.level().getServer().getPlayerList().getPlayer(id);
			if (other == null || other == p || !runner.match().isAlive(id) || runner.safe(id) || !runner.match().fighting()) continue;
			double far = other.distanceTo(p);
			if (far >= SEES_FAR || Stealth.hides(other, p) || Shots.ray(paths, eyes, seen(other, SEES).middle(arms(other))) <= 1) continue;
			// Someone they see but can't get at: only when they can be hit from here.
			if (BotGoals.unreachable(b, id) && Shots.ray(paths, Shots.from(hero, b.yaw, paths), seen(other, SEES).middle(arms(other))) <= 1) continue;
			if (BotGoals.together(b, runner, other)) continue;
			// Rather the same as before.
			double how = far - (other == b.target ? 6 : 0);
			if (how >= least) continue;
			least = how;
			best = other;
		}
		boolean sees = best != null;
		boolean hurt = tick - b.hurtAt < 40;
		double careful = BotGoals.careful(runner);
		// Who's far off and leaves them alone is no reason to stop what they're at.
		if (best != null && best != b.target && !hurt && (best.distanceTo(p) > FIGHTS || b.random.nextDouble() < careful && BotGoals.odds(p, best) < 0.7) && (b.goal == null || !best.getUUID().equals(b.goal.whom()))) {
			best = null;
			sees = false;
		}
		var hunted = b.goal == null || b.goal.whom() == null ? null : p.level().getServer().getPlayerList().getPlayer(b.goal.whom());
		if (best != null) {
			b.threat = best;
			boolean last = runner.match().closed() || runner.match().alive().size() <= 2 && !runner.match().comingBack();
			if (carries || b.goal != null && b.goal.kind().first() && b.goal.kind() != BotGoals.Kind.INSIDE) best = null;
			else if (!last && health < (FLEES + 0.2 * careful) * Combat.most(p) && BotGoals.odds(p, best) < HOPELESS + 0.1 * careful && (b.goal == null || !b.goal.kind().first())) {
				var away = BotGoals.flee(b, runner, best, tick);
				if (away != null) {
					b.goal = away;
					best = null;
				}
			} else if (b.goal == null || !b.goal.kind().first() && !best.getUUID().equals(b.goal.whom()))
				b.goal = new BotGoals.Goal(BotGoals.Kind.HUNT, 0, best.getUUID(), best.position(), 0, tick + 20 * Match.SECOND);
		} else if (b.threat != null && !runner.match().isAlive(b.threat.getUUID())) b.threat = null;
		if (best == null && b.goal != null && b.goal.kind() == BotGoals.Kind.HUNT) best = hunted;
		if (best == null || !sees) sees = false;
		if (best != b.target) b.parryIn = -1;
		b.target = best;

		if (BotGoals.over(b, runner)) {
			b.goal = null;
			b.walk.stop();
		}
		if ((b.goal == null || tick - b.chosen >= CHOOSES) && (b.target == null || !sees)) {
			b.chosen = tick;
			var before = b.goal;
			BotGoals.choose(b, runner, tick);
			if (b.goal != null && !b.goal.same(before)) b.planned = -999;
		} else if (tick - b.chosen >= CHOOSES && runner.inside(p.getX(), p.getZ(), 6) < 3) {
			// Even in a fight.
			b.chosen = tick;
			BotGoals.choose(b, runner, tick);
			b.planned = -999;
		}

		BotGoals.Shots look = (at, wide) -> Shots.ray(paths, eyes, Spells.units(at)) > 1 - wide * B / Math.max(1, Spells.units(at).minus(eyes).length());
		b.mark = b.target != null && sees || carries ? null : BotGoals.mark(b, runner, look);
		b.clear = false;
		if (b.target != null && sees) {
			var from = Shots.from(hero, b.yaw, paths);
			var to = seen(best, SEES).middle(arms(best));
			b.clear = Shots.ray(paths, from, to) > 1 && !stopped(p, from, to);
		}
		else if (b.mark != null) {
			sees = b.mark.at().distanceTo(p.getEyePosition()) < SEES_FAR && look.see(b.mark.at(), b.mark.wide());
			var from = Shots.from(hero, b.yaw, paths);
			b.clear = sees && Shots.ray(paths, from, Spells.units(b.mark.at())) > 1 - b.mark.wide() * B / Math.max(1, Spells.units(b.mark.at()).minus(from).length())
				&& (b.mark.thing() == null || !stopped(p, from, Spells.units(b.mark.at())));
		}
		b.sees = sees;
		if (b.target != null) {
			if (sees) {
				b.seenAt = tick;
				b.last = b.target.position();
			} else if (b.last == null || tick - b.seenAt > 60) b.last = b.target.position();  // They hear roughly where.
		}
		if (b.fireFor-- <= 0) {
			b.firing = !b.firing;
			b.fireFor = b.firing ? 12 + b.random.nextInt(25) : 3 + b.random.nextInt(strength.rests);
		}
		if (b.strafeFor-- <= 0) {
			b.strafe = b.random.nextInt(5) == 0 ? 0 : b.random.nextBoolean() ? 1 : -1;
			b.strafeFor = 8 + b.random.nextInt(22);
		}
		// Not round the corner: from there they'd see nobody, come back, and go again.
		if (sees && b.strafe != 0 && blind(b, eyes, b.strafe)) b.strafe = blind(b, eyes, -b.strafe) ? 0 : -b.strafe;
		machine(b, tick);
		// No nearer for a long while, and nothing to shoot at either.
		if (b.goal != null && !b.goal.same(b.gettingTo)) {
			b.gettingTo = b.goal;
			b.nearest = 1e9;
		}
		double left = b.goal == null ? 0 : (b.goal.kind() == BotGoals.Kind.HUNT && b.last != null ? b.last : b.goal.at()).distanceTo(p.position());
		if (left < b.nearest - 1 || near(b) || b.clear) {
			b.nearest = Math.min(b.nearest, left);
			b.nearedAt = tick;
		} else if (b.goal != null && b.goal.kind() != BotGoals.Kind.BRING && tick - b.nearedAt > PATIENCE) {
			BotGoals.bar(b, tick);
			b.walk.stop();
		}
		BotCasts.think(b, hero, f);
		plan(b, runner, tick);
		// Stood there for long, whatever they were after: off in any direction, and a jump. Not where there's nothing below.
		if (b.target != null || near(b) || Math.hypot(p.getX() - b.stoodX, p.getZ() - b.stoodZ) > 2) {
			b.stoodX = p.getX();
			b.stoodZ = p.getZ();
			b.stoodAt = tick;
		} else if (tick - b.stoodAt > HOPS && !abyss()) {
			b.stoodAt = tick - HOPS / 2;
			b.hopUntil = tick + 24;
			b.hopYaw = b.random.nextInt(360) - 180;
		}
		b.hops = tick < b.hopUntil;
	}

	/** One of three, once they've had a look at them. */
	private static void pick(Bot b, MatchRunner runner, int tick) {
		var choices = runner.rolls().choices(b.player);
		if (choices.isEmpty()) {
			b.picks = -1;
			return;
		}
		if (b.picks < 0) b.picks = tick + 10 + strength.rests * 2 + b.random.nextInt(30);
		if (tick < b.picks) return;
		int best = b.random.nextInt(choices.size());
		// The better one, if they can tell.
		if (chance(b, strength.leads)) for (int i = 0; i < choices.size(); i++) if (choices.get(i).worth(b.player) > choices.get(best).worth(b.player)) best = i;
		runner.take(b.player, 0, best);
		b.picks = -1;
	}

	/** What they carry to use up, when they're hurt; and what's in their off hand, at someone they have in their sights. */
	private static void uses(Bot b, Fighter f, double health) {
		var p = b.player;
		if (health < HEALS_AT && b.random.nextInt(10) == 0) for (var what : new net.minecraft.world.item.Item[] {health < HEALS_AT - 0.2 ? net.minecraft.world.item.Items.POTION : net.minecraft.world.item.Items.APPLE, net.minecraft.world.item.Items.APPLE, net.minecraft.world.item.Items.POTION}) if (use(p, what)) return;
		boolean body = b.target != null || b.mark != null && b.mark.thing() != null;
		if (!body || !b.sees || !b.clear || !b.firing || b.off > 5 || f.has(dev.deadcraft.fight.Effect.INVISIBLE) || !chance(b, 0.15)) return;
		if (Gears.shoot(p) || b.target == null) return;
		if (b.target.distanceTo(p) < 14) use(p, net.minecraft.world.item.Items.SNOWBALL);
	}

	private static boolean use(ServerPlayer p, net.minecraft.world.item.Item what) {
		var bag = p.getInventory();
		for (int i = 0; i < bag.getContainerSize(); i++) if (bag.getItem(i).is(what)) return Supplies.use(p, bag.getItem(i));
		return false;
	}

	/** A machine takes four blows; the last one at the right moment, if they're any good. */
	private static void machine(Bot b, int tick) {
		if (b.mark == null || b.mark.machine() == null || b.meleeFor > 0 || !near(b) || b.off > 25 || tick - b.struck < 13) return;
		var m = b.mark.machine();
		if (m.sweeping()) {
			// A blow lands two ticks after it's begun.
			int at = Math.floorMod(tick + 2 - m.sweepStart(), Math.max(1, m.sweep()));
			boolean well = at > m.windowStart() && at < m.windowStart() + m.window() - 1;
			if (chance(b, strength.times) ? !well : !chance(b, 0.08)) return;
		}
		b.struck = tick;
		b.meleeFor = 4;
	}

	/** Whether a statue or a machine would take the shot: bullets meet more of them than there are blocks, and a machine never breaks of it. */
	private static boolean stopped(ServerPlayer p, Shots.Point from, Shots.Point to) {
		var a = new Vec3(from.x() / B, from.y() / B, from.z() / B);
		var c = new Vec3(to.x() / B, to.y() / B, to.z() / B);
		double wide = arms(p).gun().radius() / B;
		return !p.level().getEntities(p, new net.minecraft.world.phys.AABB(a, c).inflate(1), e -> Props.isProp(e) && e.getBoundingBox().inflate(wide).clip(a, c).isPresent()).isEmpty();
	}

	/** Whether a block and a half to that side the one they're after would be out of sight, or there's a wall. */
	private static boolean blind(Bot b, Shots.Point eyes, int side) {
		double a = Math.toRadians(b.yaw), x = Math.cos(a) * side * 1.5 * B, z = Math.sin(a) * side * 1.5 * B;
		var there = new Shots.Point(eyes.x() + x, eyes.y(), eyes.z() + z);
		return Shots.ray(paths, eyes, there) <= 1 || Shots.ray(paths, there, b.target != null ? seen(b.target, SEES).middle(arms(b.target)) : Spells.units(b.mark.at())) <= (b.target != null || b.mark.wide() == 0 ? 1 : 0.8);
	}

	/** Where to go: to whatever they're after, until it can be shot at or touched from where they are. */
	private static void plan(Bot b, MatchRunner runner, int tick) {
		var p = b.player;
		if (b.walk.search(LOOKS / Math.max(1, bots.size()), LOOKS_NS / Math.max(1, bots.size()))) return;
		var hero = HeroMoves.move(p);
		if (hero == null || !hero.grounded) return;
		if (b.walk.nowhere() && b.goal != null && b.goal.kind() != BotGoals.Kind.BRING && !near(b)) BotGoals.bar(b, tick);
		Vec3 to = b.goal == null ? null : switch (b.goal.kind()) {
			case HUNT -> b.target == null ? b.goal.at() : b.last;
			// Those in a camp move about, and animals run; and only once they're near.
			case CAMP, BOSS, FOLLOWER, ANIMAL -> b.mark != null && b.goal.at().distanceTo(p.position()) < 24 ? within(b, runner) : b.goal.at();
			default -> b.goal.at();
		};
		if (to == null || near(b)) {
			b.walk.stop();
			return;
		}
		boolean moves = b.goal.kind() == BotGoals.Kind.HUNT || b.mark != null && b.mark.thing() != null;
		if (tick - b.planned < (b.walk.to() == null ? 10 : moves ? 30 : 200)) return;
		var from = paths.spot(p.getX(), p.getY(), p.getZ());
		var goal = paths.spot(to.x, to.y, to.z);
		for (int down = 4; goal == null && down <= 24; down += 4) goal = paths.spot(to.x, to.y - down, to.z);
		if (goal == null && from != null) BotGoals.bar(b, tick);
		if (from == null || goal == null) return;
		b.planned = tick;
		b.walk.go(from, goal);
	}

	/** Where the creature is they're after, or as near to it as its boss's square goes: outside of that it feels nothing. */
	private static Vec3 within(Bot b, MatchRunner runner) {
		var at = b.mark.at();
		if (b.goal.kind() != BotGoals.Kind.BOSS) return at;
		var boss = runner.life().bosses().all().get(b.goal.which());
		return new Vec3(Math.clamp(at.x, boss.middle.x - boss.half, boss.middle.x + boss.half), boss.middle.y, Math.clamp(at.z, boss.middle.z - boss.half, boss.middle.z + boss.half));
	}

	/** Whether it's as near as it wants to be, and can hit them from there. */
	private static boolean near(Bot b) {
		double good = arms(b.player).gun().near() * 0.9 / B;
		if (b.target != null) return b.clear && b.target.distanceTo(b.player) < good;
		if (b.mark == null || !b.clear || b.goal == null) return false;
		double far = b.mark.at().distanceTo(b.player.getEyePosition());
		return switch (b.goal.kind()) {
			case MACHINE -> Math.hypot(b.mark.at().x - b.player.getX(), b.mark.at().z - b.player.getZ()) < 1.9;
			case STATUE -> far < 16;
			case CAMP, FOLLOWER, ANIMAL -> far < Math.min(good, 9);
			case BOSS -> far < good * 1.3 && b.goal.at().subtract(b.player.position()).horizontalDistance() < pathsOf.life().bosses().all().get(b.goal.which()).half;
			default -> false;
		};
	}

	// ---- once a step -------------------------------------------------------------------------

	private static Press press(Bot b, HeroMove h, Fighter f) {
		if (b.hops) return new Press(b.hopYaw, HeroMove.AHEAD | HeroMove.JUMP | (h.grounded ? HeroMove.JUMP_PRESSED : 0));
		int cast = BotCasts.keys(b, h, f);
		var press = keys(b, h, f);
		if (!Float.isNaN(b.castYaw)) {
			// Aimed elsewhere: running, they'd go there too.
			boolean runs = f.casting(1) || b.cast != null && b.cast.way == BotCasts.Way.AWAY;
			press = new Press(runs ? b.castYaw : press.yaw(), press.pressed(), b.castYaw, b.castPitch);
		}
		if (cast != 0) press = new Press(press.yaw(), press.pressed() & ~(cast >= Press.ABILITY ? Press.FIRE | Press.MELEE | Press.PARRY : 0) | cast, press.aimYaw(), press.aimPitch());
		int hold = b.walk.hold(h, press.yaw());
		return hold == 0 ? press : new Press(press.yaw(), press.pressed() & ~MOVES | hold, press.aimYaw(), press.aimPitch());
	}

	private static Press keys(Bot b, HeroMove h, Fighter f) {
		int keys = aim(b, h, f);
		boolean busy = b.sees && (b.target != null || b.mark != null);
		int way = b.walk.keys(h);
		if (way >= 0) {
			var to = b.walk.to();
			float yaw = BotPaths.yaw(h, to.ux(), to.uz());
			// On a jump they look where they're going; and always, with nobody to look at, or they'd round corners into nothing.
			if (!busy || b.walk.jumps() || !h.grounded) {
				if (busy && Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - b.yaw)) > 70) keys &= ~(Press.FIRE | Press.MELEE);
				if (!busy) {
					// With nobody to fight they look round as anyone would, not at once at every corner: the feet go their own way.
					turn(b, yaw, 5, 200, 0.08);
					// Where there is nothing below, one in 25 of these ends there.
					if (!abyss() && b.walk.straight(h) && (h.stamina >= h.mostStamina() || b.goal != null && b.goal.kind().first() && h.stamina >= 1.5) && b.random.nextInt(24) == 0) way |= HeroMove.DASH_PRESSED;
				}
				return new Press(yaw, keys | way, b.yaw, b.pitch);
			}
			return new Press(b.yaw, keys | way & ~HeroMove.AHEAD | ((way & HeroMove.AHEAD) == 0 ? 0 : BotWalk.along(yaw - b.yaw)), b.yaw, b.pitch);
		}
		if (busy && b.strafe != 0 && h.grounded && (b.target != null || b.mark.thing() != null)) {
			// Sideways, as long as there's something to stand on.
			double a = Math.toRadians(b.yaw), x = h.x / B + Math.cos(a) * b.strafe * 1.6, z = h.z / B + Math.sin(a) * b.strafe * 1.6;
			if (paths.floor(x, h.y / B, z, 1.2)) {
				b.cornered = 0;
				keys |= b.strafe > 0 ? HeroMove.LEFT : HeroMove.RIGHT;
				// Out of the way of whoever has just hit them.
				if (b.target != null && h.stamina >= 1 && b.hurtAt >= b.player.level().getServer().getTickCount() - 10 && b.random.nextDouble() < DODGES
						&& paths.floor(h.x / B + Math.cos(a) * b.strafe * 5, h.y / B, h.z / B + Math.sin(a) * b.strafe * 5, 3)) keys |= HeroMove.DASH_PRESSED;
			} else {
				b.strafe = -b.strafe;
				// Neither way: out of the corner.
				if (++b.cornered > 2) keys |= HeroMove.AHEAD;
			}
		}
		return new Press(b.yaw, keys, b.yaw, b.pitch);
	}

	private static void turn(Bot b, double yaw, double pitch) {
		turn(b, yaw, pitch, 999, 0.25);
	}

	/** {@code fast}: degrees a second, at most; {@code ease}: how much of the way in a step. */
	private static void turn(Bot b, double yaw, double pitch, double fast, double ease) {
		double most = Math.min(fast, strength.turns) * HeroMove.STEP;
		b.off = Math.hypot(net.minecraft.util.Mth.wrapDegrees(yaw - b.yaw), pitch - b.pitch);
		b.yaw = net.minecraft.util.Mth.wrapDegrees(b.yaw + (float) Math.clamp(net.minecraft.util.Mth.wrapDegrees(yaw - b.yaw) * ease, -most, most));
		b.pitch = (float) Math.clamp(b.pitch + Math.clamp((pitch - b.pitch) * ease, -most, most), -89, 89);
	}

	/** Looks at whom, or what, it's after, and uses the gun and the fists. The keys for those. */
	private static int aim(Bot b, HeroMove h, Fighter f) {
		if (!b.sees || b.target == null && b.mark == null) return f.ammo() < f.magazine() * 0.6 && f.reload() < 0 ? Press.RELOAD : 0;
		var gun = f.arms.gun();
		Shots.Point mid;
		double vx = 0, vz = 0, late = 0, error = strength.error;
		if (b.target != null) {
			// Where they'd be if they'd gone on as they were a moment ago, and then as far ahead as the bullet takes.
			var body = seen(b.target, SEES + strength.notices);
			mid = body.middle(arms(b.target));
			vx = body.vx();
			vz = body.vz();
			late = strength.notices * HeroMove.STEP;
		} else {
			mid = Spells.units(b.mark.at());
			if (b.mark.thing() == null) error *= 0.4;
		}
		double across = Math.hypot(mid.x() - h.x, mid.z() - h.z), later = late + across / gun.speed();
		double x = mid.x() + vx * later - h.x, z = mid.z() + vz * later - h.z;
		across = Math.max(1, Math.hypot(x, z));
		// Off by a few degrees, and never for long the same.
		double keep = Math.exp(-HeroMove.STEP / WANDERS), add = error * Math.sqrt(1 - keep * keep) * 0.7;
		b.offYaw = b.offYaw * keep + b.random.nextGaussian() * add;
		b.offPitch = b.offPitch * keep + b.random.nextGaussian() * add * 0.6;
		double up = Shots.drop(gun, across, mid.y() - (h.y + (h.crouched ? 52 : 87)));
		// The gun is held to the right.
		boolean strikes = b.target == null && b.mark.machine() != null;
		double side = strikes ? 0 : Math.toDegrees(Math.atan2(35, across));
		// A person they turn to at once; a creature or a statue in their own time.
		boolean person = b.target != null;
		turn(b, Math.toDegrees(Math.atan2(-x, z)) - side * 0.9 + b.offYaw, -up + b.offPitch, person ? 999 : 300, person ? 0.25 : 0.15);

		int keys = 0;
		if (b.target != null) {
			var theirs = HeroMoves.fighter(b.target);
			boolean winding = theirs != null && (theirs.doing() & Fighter.WINDING_UP) != 0;
			if (winding && !b.watched && across < 5 * B) b.parryIn = chance(b, strength.parries) ? 22 + b.random.nextInt(14) : -1;
			b.watched = winding;
			if (b.parryIn >= 0 && b.parryIn-- == 0) return Press.PARRY;
		}
		if (b.meleeFor > 0) {
			b.meleeFor--;
			return Press.MELEE;
		}
		if (strikes) return f.ammo() < f.magazine() && f.reload() < 0 ? Press.RELOAD : 0;
		boolean body = b.target != null || b.mark.thing() != null;
		if (body && across < 2.4 * B && Math.abs(mid.y() - h.y - 50) < 70 && chance(b, f.reload() >= 0 ? 0.06 : 0.02)) {
			b.meleeFor = chance(b, HEAVY) ? 40 : 4;
			Gears.blade(b.player);
		}
		if (BotCasts.hushed(b, f, across)) return 0;
		if (b.firing && b.clear && f.reload() < 0 && across < gun.far() * 1.2) keys |= Press.FIRE;
		// One that's loaded shell by shell shoots again as soon as there are a few.
		if (gun.single() && f.reload() >= 0 && b.firing && f.ammo() >= 4) keys |= Press.FIRE;
		return keys;
	}
}
