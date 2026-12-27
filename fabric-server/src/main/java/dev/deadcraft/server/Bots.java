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
 * by {@link HeroMove}, shoot by {@link Fighter}, and hit by {@link Hits}. They see the others a moment late and aim a few degrees off.
 */
public final class Bots {
	private static final double B = 64;
	/** What they see is this many steps old, and they take this many more to notice a change. */
	private static final int SEES = 8, NOTICES = 12;
	/** Degrees off (Deadlock's own bots: 4, 3, 2.5), how long that takes to wander, seconds, and how fast they turn, degrees a second. */
	private static final double ERROR = 3, WANDERS = 0.7, TURNS = 420;
	private static final double SEES_FAR = 48;
	/** Of melees, how many are heavy ones; and of those they see coming, how many they parry. */
	private static final double HEAVY = 0.25, PARRIES = 0.2;
	/** Places looked at in a tick, for all bots together. */
	private static final int LOOKS = 600;
	/** And no longer than that, nanoseconds: in the city a look can take long. */
	private static final long LOOKS_NS = 10_000_000;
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

	private static final class Bot {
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

		Bot(ServerPlayer player) {
			this.player = player;
			random = new Random(player.getUUID().hashCode());
		}

		void still() {
			walk = new BotWalk(paths);
			target = null;
			last = null;
			meleeFor = 0;
			planned = -999;
			parryIn = -1;
		}
	}

	private static final Map<UUID, Bot> bots = new LinkedHashMap<>();
	/** For tests, which press their keys themselves. */
	static boolean paused;
	private static BotPaths paths;
	private static MatchRunner pathsOf;
	private static Match.Phase phase;
	private static double at = Double.NaN;

	private Bots() {}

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

	static void left(ServerPlayer player) {
		bots.remove(player.getUUID());
	}

	static void tick(MinecraftServer server) {
		double now = HeroMoves.now(), time = Double.isNaN(at) ? 0 : Math.min(now - at, MOST_STEPS * HeroMove.STEP);
		at = now;
		var runner = DhgServer.runner();
		if (bots.isEmpty() || runner == null) return;
		if (pathsOf != runner) {
			var arena = runner.arena();
			paths = new BotPaths((x, y, z) -> boxes(arena.level(), x, y, z), arena.origin().getY() + arena.layout().from().y(), arena.origin().getY() + arena.layout().to().y());
			pathsOf = runner;
		}
		if (phase != runner.match().phase()) {
			phase = runner.match().phase();
			paths.forget();
			bots.values().forEach(Bot::still);
		}
		for (var bot : List.copyOf(bots.values())) {
			var p = bot.player;
			// Their own part of a tick comes with a connection, for everyone else.
			p.doTick();
			if (paused || !HeroMoves.moves(p)) continue;
			boolean plays = phase == Match.Phase.RUNNING && runner.match().isAlive(p.getUUID());
			if (plays) think(bot, runner, server.getTickCount());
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
		var eyes = new Shots.Point(p.getX() * B, p.getY() * B + 90, p.getZ() * B);
		ServerPlayer best = null;
		double least = 1e9;
		boolean sees = false;
		for (UUID id : runner.match().alive()) {
			var other = p.level().getServer().getPlayerList().getPlayer(id);
			if (other == null || other == p || !runner.match().isAlive(id)) continue;
			double far = other.distanceTo(p);
			boolean seen = far < SEES_FAR && !Stealth.hides(other, p) && Shots.ray(paths, eyes, seen(other, SEES).middle(arms(other))) > 1;
			// Someone in sight before anyone nearer who isn't; and rather the same as before.
			double how = far + (seen ? 0 : 1000) - (other == b.target ? 6 : 0);
			if (how >= least) continue;
			least = how;
			best = other;
			sees = seen;
		}
		if (best != b.target) b.parryIn = -1;
		b.target = best;
		b.sees = sees;
		var hero = HeroMoves.move(p);
		b.clear = sees && hero != null && Shots.ray(paths, Shots.from(hero, b.yaw, paths), seen(best, SEES).middle(arms(best))) > 1;
		if (sees) {
			b.seenAt = tick;
			b.last = best.position();
		} else if (best != null && tick - b.seenAt > 60) b.last = best.position();  // They hear roughly where.
		if (b.fireFor-- <= 0) {
			b.firing = !b.firing;
			b.fireFor = b.firing ? 12 + b.random.nextInt(25) : 3 + b.random.nextInt(7);
		}
		if (b.strafeFor-- <= 0) {
			b.strafe = b.random.nextInt(5) == 0 ? 0 : b.random.nextBoolean() ? 1 : -1;
			b.strafeFor = 8 + b.random.nextInt(22);
		}
		// Not round the corner: from there they'd see nobody, come back, and go again.
		if (sees && b.strafe != 0 && blind(b, eyes, b.strafe)) b.strafe = blind(b, eyes, -b.strafe) ? 0 : -b.strafe;
		plan(b, runner, tick);
	}

	/** Whether a block and a half to that side the one they're after would be out of sight, or there's a wall. */
	private static boolean blind(Bot b, Shots.Point eyes, int side) {
		double a = Math.toRadians(b.yaw), x = Math.cos(a) * side * 1.5 * B, z = Math.sin(a) * side * 1.5 * B;
		var there = new Shots.Point(eyes.x() + x, eyes.y(), eyes.z() + z);
		return Shots.ray(paths, eyes, there) <= 1 || Shots.ray(paths, there, seen(b.target, SEES).middle(arms(b.target))) <= 1;
	}

	/** Where to go: into the border, or towards whoever it's after until the gun is good from there. */
	private static void plan(Bot b, MatchRunner runner, int tick) {
		var p = b.player;
		if (b.walk.search(LOOKS / Math.max(1, bots.size()), LOOKS_NS / Math.max(1, bots.size()))) return;
		var hero = HeroMoves.move(p);
		if (hero == null || !hero.grounded) return;
		var border = p.level().getWorldBorder();
		boolean outside = border.getDistanceToBorder(p) < 4;
		Vec3 to = outside ? new Vec3(border.getCenterX(), p.getY(), border.getCenterZ()) : b.last;
		if (to == null || !outside && near(b)) {
			b.walk.stop();
			return;
		}
		if (tick - b.planned < (b.walk.to() == null ? 10 : 30)) return;
		var from = paths.spot(p.getX(), p.getY(), p.getZ());
		var goal = paths.spot(to.x, to.y, to.z);
		for (int down = 4; goal == null && down <= 24; down += 4) goal = paths.spot(to.x, to.y - down, to.z);
		if (from == null || goal == null) return;
		b.planned = tick;
		b.walk.go(from, goal);
	}

	/** Whether it's as near as it wants to be, and can hit them from there. */
	private static boolean near(Bot b) {
		return b.clear && b.target != null && b.target.distanceTo(b.player) * B < arms(b.player).gun().near() * 0.9;
	}

	// ---- once a step -------------------------------------------------------------------------

	private static Press press(Bot b, HeroMove h, Fighter f) {
		var press = keys(b, h, f);
		int hold = b.walk.hold(h, press.yaw());
		return hold == 0 ? press : new Press(press.yaw(), press.pressed() & ~MOVES | hold, press.aimYaw(), press.aimPitch());
	}

	private static Press keys(Bot b, HeroMove h, Fighter f) {
		int keys = aim(b, h, f);
		boolean busy = b.sees && b.target != null;
		int way = b.walk.keys(h);
		if (way >= 0) {
			var to = b.walk.to();
			float yaw = BotPaths.yaw(h, to.ux(), to.uz());
			// On a jump they look where they're going; and always, with nobody to look at, or they'd round corners into nothing.
			if (!busy || b.walk.jumps() || !h.grounded) {
				if (busy && Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - b.yaw)) > 70) keys &= ~(Press.FIRE | Press.MELEE);
				if (!busy) turn(b, yaw, 5);
				return new Press(yaw, keys | way, b.yaw, b.pitch);
			}
			return new Press(b.yaw, keys | way & ~HeroMove.AHEAD | ((way & HeroMove.AHEAD) == 0 ? 0 : BotWalk.along(yaw - b.yaw)), b.yaw, b.pitch);
		}
		if (busy && b.strafe != 0 && h.grounded) {
			// Sideways, as long as there's something to stand on.
			double a = Math.toRadians(b.yaw), x = h.x / B + Math.cos(a) * b.strafe * 1.6, z = h.z / B + Math.sin(a) * b.strafe * 1.6;
			if (paths.floor(x, h.y / B, z, 1.2)) {
				b.cornered = 0;
				keys |= b.strafe > 0 ? HeroMove.LEFT : HeroMove.RIGHT;
			} else {
				b.strafe = -b.strafe;
				// Neither way: out of the corner.
				if (++b.cornered > 2) keys |= HeroMove.AHEAD;
			}
		}
		return new Press(b.yaw, keys, b.yaw, b.pitch);
	}

	private static void turn(Bot b, double yaw, double pitch) {
		double most = TURNS * HeroMove.STEP;
		b.yaw = net.minecraft.util.Mth.wrapDegrees(b.yaw + (float) Math.clamp(net.minecraft.util.Mth.wrapDegrees(yaw - b.yaw) * 0.25, -most, most));
		b.pitch = (float) Math.clamp(b.pitch + Math.clamp((pitch - b.pitch) * 0.25, -most, most), -89, 89);
	}

	/** Looks at whom it's after, and uses the gun and the fists. The keys for those. */
	private static int aim(Bot b, HeroMove h, Fighter f) {
		if (b.target == null || !b.sees) return b.target != null && f.ammo() < f.magazine() * 0.6 && f.reload() < 0 ? Press.RELOAD : 0;
		var gun = f.arms.gun();
		var arms = arms(b.target);
		// Where they'd be if they'd gone on as they were a moment ago, and then as far ahead as the bullet takes.
		var body = seen(b.target, SEES + NOTICES);
		var mid = body.middle(arms);
		double across = Math.hypot(mid.x() - h.x, mid.z() - h.z), later = NOTICES * HeroMove.STEP + across / gun.speed();
		double x = mid.x() + body.vx() * later - h.x, z = mid.z() + body.vz() * later - h.z;
		across = Math.max(1, Math.hypot(x, z));
		// Off by a few degrees, and never for long the same.
		double keep = Math.exp(-HeroMove.STEP / WANDERS), add = ERROR * Math.sqrt(1 - keep * keep) * 0.7;
		b.offYaw = b.offYaw * keep + b.random.nextGaussian() * add;
		b.offPitch = b.offPitch * keep + b.random.nextGaussian() * add * 0.6;
		double up = Shots.drop(gun, across, mid.y() - (h.y + (h.crouched ? 52 : 87)));
		// The gun is held to the right.
		double side = Math.toDegrees(Math.atan2(35, across));
		turn(b, Math.toDegrees(Math.atan2(-x, z)) - side * 0.9 + b.offYaw, -up + b.offPitch);

		int keys = 0;
		var theirs = HeroMoves.fighter(b.target);
		boolean winding = theirs != null && (theirs.doing() & Fighter.WINDING_UP) != 0;
		if (winding && !b.watched && across < 5 * B) b.parryIn = chance(b, PARRIES) ? 22 + b.random.nextInt(14) : -1;
		b.watched = winding;
		if (b.parryIn >= 0 && b.parryIn-- == 0) return Press.PARRY;
		if (b.meleeFor > 0) {
			b.meleeFor--;
			return Press.MELEE;
		}
		if (across < 2.4 * B && Math.abs(mid.y() - h.y - 50) < 70 && chance(b, f.reload() >= 0 ? 0.06 : 0.02)) b.meleeFor = chance(b, HEAVY) ? 40 : 4;
		if (b.firing && b.clear && f.reload() < 0 && across < gun.far() * 1.2) keys |= Press.FIRE;
		// One that's loaded shell by shell shoots again as soon as there are a few.
		if (gun.single() && f.reload() >= 0 && b.firing && f.ammo() >= 4) keys |= Press.FIRE;
		return keys;
	}
}
