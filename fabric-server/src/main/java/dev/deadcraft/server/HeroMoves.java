package dev.deadcraft.server;

import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.move.Course;
import dev.deadcraft.move.CourseWorld;
import dev.deadcraft.move.Feel;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.LevelSolids;
import dev.deadcraft.move.Referee;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.net.Payloads.Sight;
import dev.deadcraft.server.match.Hero;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Players moving as Deadlock heroes. Their own game moves them at once and sends the keys; a {@link Referee} here moves them again
 * by those keys, and that is where they are: for Minecraft's server, for everyone who sees them, and, if it isn't the same, for
 * themselves. Minecraft's own movement counts only while a hero can't move: gliding, swimming, riding, watching.
 */
public final class HeroMoves {
	private static final double B = 64;
	/** How often others get to see where a hero is, in steps; whatever happens in between is always sent. */
	private static final int SEEN_EVERY = 2;
	/** A hero begins where Minecraft has the player, or this near it: a tick at gliding speed, blocks. */
	private static final double NEAR = 3;
	/** Faster than this nothing here moves by itself; blocks a second. */
	private static final double FASTEST = 60;
	/** Ticks a player's game may take to begin; and how far Minecraft may move them, blocks a move, in water, and with no reason to. */
	private static final int BEGINS = 40;
	private static final double SWIMMING = 1, WITHOUT_REASON = 0.1;
	/** What a blow does to a hero, for what it does to a Minecraft player: they fall slower and slide further. A guess. */
	private static final double BLOW_ALONG = 0.5, BLOW_UP = 0.62;
	/** Steps remembered, and how far back someone may say they saw another: half a second. */
	private static final int PAST = 64, BACK = 32;
	private static final double PER_TICK = 20 * B;

	/** One player's. */
	private static final class Mover {
		final LevelSolids solids = new LevelSolids();
		Payloads.Steer told;
		int session = -1;
		Referee referee;
		/** Minecraft has them, though the referee is still there; and whether that was the server's doing, not their game's. */
		boolean off = true, taken;
		double stopped;
		boolean held;
		float aimYaw, aimPitch;
		/** Ticks since Minecraft last had a reason to move them. */
		int idle;
		/** Steps since others last saw them. */
		int seen;
		boolean placed;
		/** Where they were after each of their last steps, by its number: for whoever saw them there. */
		final Shots.Body[] past = new Shots.Body[PAST];
		final int[] pastStep = new int[PAST];
		final List<Sight> sights = new ArrayList<>();
		/** Of the referees before this one. */
		int made, wrong, dropped, hung;
		int warned, complained = -100;
		long began;

		/** The number others know the last step by. */
		int latest() {
			return referee.step() + referee.hung();
		}

		Shots.Body past(int step) {
			int i = Math.floorMod(step, PAST);
			return pastStep[i] == step ? past[i] : null;
		}

		void count() {
			made += referee.step() - referee.dropped();
			wrong += referee.wrong();
			dropped += referee.dropped();
			hung += referee.hung();
		}
	}

	private static final Map<UUID, Mover> movers = new HashMap<>();
	/** In worlds that aren't for matches: whether anyone moves as a hero, who as which, and where the course is. */
	private static boolean on;
	private static final Map<UUID, Hero> heroes = new HashMap<>();
	private static BlockPos course;

	private HeroMoves() {}

	static void register() {
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Moving.TYPE, (m, context) -> moving(context.player(), m));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Steps.TYPE, (s, context) -> steps(context.player(), s));
	}

	static void clear(MinecraftServer server) {
		server.getPlayerList().getPlayers().forEach(HeroMoves::left);
		movers.clear();
		Hits.clear();
		Spells.forget(null);
		Stealth.clear();
		Combat.clear();
		heroes.clear();
		on = false;
		course = null;
	}

	static void left(ServerPlayer player) {
		Combat.left(player);
		var mover = movers.remove(player.getUUID());
		if (mover == null || mover.referee == null) return;
		mover.count();
		DhgServer.LOG.info("Deadcraft: {} made {} steps; {} times somewhere else than their game said, {} steps too many, {} without keys", player.getScoreboardName(), mover.made, mover.wrong, mover.dropped, mover.hung);
	}

	/** Everyone here moves as a hero, or in a match world always does. */
	static boolean on() {
		return on || DhgServer.runner() != null;
	}

	/** Outside a match world. */
	static void turn(boolean to) {
		on = to;
	}

	static Hero hero(ServerPlayer player) {
		var runner = DhgServer.runner();
		if (runner != null) return runner.hero(player.getUUID());
		return on ? heroes.computeIfAbsent(player.getUUID(), id -> Hero.ABRAMS) : null;
	}

	static void pick(ServerPlayer player, Hero hero) {
		heroes.put(player.getUUID(), hero);
	}

	/** Seconds; tests have their own. */
	static java.util.function.DoubleSupplier clock = () -> System.nanoTime() / 1e9;

	static double now() {
		return clock.getAsDouble();
	}

	// ---- what the player's game says ---------------------------------------------------------

	private static void moving(ServerPlayer player, Payloads.Moving m) {
		var mover = movers.get(player.getUUID());
		if (mover == null || mover.told == null || !mover.told.on()) return;
		if (!m.on()) {
			if (m.session() == mover.session) {
				stop(player, mover);
				mover.taken = false;
			}
			return;
		}
		begin(player, mover, m.session(), new Vec3(m.x(), m.y(), m.z()), new Vec3(m.vx(), m.vy(), m.vz()));
	}

	/**
	 * From Minecraft's movement to the hero's. Where and how fast their game says counts only if Minecraft had a reason to move them just
	 * now, and once each time; or beginning again would be a way to get about.
	 */
	private static void begin(ServerPlayer player, Mover mover, int session, Vec3 from, Vec3 speed) {
		boolean reason = mover.idle < BEGINS;
		var here = player.position().scale(B);
		boolean there = reason && here.distanceTo(from) <= NEAR * B, slow = reason && speed.length() <= FASTEST * B;
		if (!there) from = here;
		var hero = new HeroMove(Feel.of(mover.told.hero()));
		hero.place(from.x, from.y, from.z);
		var before = mover.referee;
		if (slow) {
			hero.vx = speed.x;
			hero.vy = speed.y;
			hero.vz = speed.z;
		}
		hero.held = mover.held;
		if (before != null) {
			hero.moreStamina = before.hero.moreStamina;
			hero.staminaPace = before.hero.staminaPace;
			hero.stamina = Math.min(hero.mostStamina(), before.hero.stamina + (now() - mover.stopped) * hero.feel.get("staminaRegen") * hero.staminaPace);
		}
		if (before != null) mover.count();
		mover.referee = before == null ? new Referee(hero) : new Referee(hero, before);
		if (!there || !slow || mover.held || hero.stamina < hero.mostStamina() || hero.moreStamina != 0) mover.referee.changed();
		// Their game may not have had the floor yet that's under them here.
		if (hero.standUp(mover.solids.look(player))) mover.referee.changed();
		// What's in the magazine and what's been cast stays so, however often they begin.
		var r = mover.referee;
		if (before == null) r.fighter = new Fighter(mover.told.hero(), session);
		else {
			r.fighter = session == mover.session ? before.fighter : new Fighter(before.fighter.arms.hero(), session);
			if (r.fighter != before.fighter) r.fighter.state(before.fighter.state());
			r.changed();
		}
		r.near = (h, x, z) -> Hits.touches(player, r, h, x, z);
		java.util.Arrays.fill(mover.past, null);
		mover.session = session;
		mover.off = mover.taken = false;
		mover.idle = Math.max(mover.idle, BEGINS);
		mover.seen = 0;
		mover.warned = 0;
		mover.placed = true;
		mover.sights.clear();
		// Minecraft's server notices a landing a tick after the player's game.
		if (player.isFallFlying()) player.stopFallFlying();
		land(player);
		apply(player, mover);
	}

	private static void steps(ServerPlayer player, Payloads.Steps s) {
		var mover = movers.get(player.getUUID());
		if (mover == null || mover.referee == null || s.session() != mover.session) return;
		// The server stopped them for something their game didn't know of, and that's over.
		if (mover.off && mover.taken && mover.told != null && mover.told.on() && !otherwise(player, mover)) {
			begin(player, mover, s.session(), Vec3.ZERO, Vec3.ZERO);
			mover.referee.from(s.first());
			mover.referee.changed();
		}
		if (!moves(player, mover)) return;
		if (Float.isFinite(s.aimYaw()) && Float.isFinite(s.aimPitch())) {
			mover.aimYaw = net.minecraft.util.Mth.wrapDegrees(s.aimYaw());
			mover.aimPitch = Math.clamp(s.aimPitch(), -90, 90);
		}
		mover.referee.take(s.first(), s.presses(), s.ages(), s.x(), s.y(), s.z(), s.heard(), s.saw());
		run(player, mover);
	}

	// ---- moving them -------------------------------------------------------------------------

	private static void run(ServerPlayer player, Mover mover) {
		step(player, mover);
		apply(player, mover);
	}

	private static void step(ServerPlayer player, Mover mover) {
		mover.referee.run(now(), mover.solids.look(player), hero -> {
			saw(mover, hero);
			Hits.made(player, mover.referee);
		});
	}

	private static void saw(Mover mover, HeroMove h) {
		int step = mover.latest(), i = Math.floorMod(step, PAST);
		var f = mover.referee.fighter;
		mover.past[i] = new Shots.Body(h.x, h.y, h.z, h.vx, h.vz, mover.referee.yaw(), h.crouched, h.mode == HeroMove.Mode.SLIDE);
		mover.pastStep[i] = step;
		if (h.happened == 0 && f.happened == 0 && !mover.placed && ++mover.seen < SEEN_EVERY) return;
		mover.seen = 0;
		mover.sights.add(new Sight(step, (float) h.x, (float) h.y, (float) h.z, (float) h.vx, (float) h.vy, (float) h.vz, net.minecraft.util.Mth.wrapDegrees(mover.referee.yaw()), mover.aimPitch, h.mode.ordinal(), h.grounded, h.crouched,
			mover.placed, h.happened, (float) Math.atan2(h.dashZ(), h.dashX()), (float) h.climbing(), act(f, mover.referee.press())));
		mover.placed = false;
	}

	private static Payloads.Act act(Fighter f, dev.deadcraft.fight.Press press) {
		if (f.happened == 0 && f.doing() == 0) return Payloads.Act.NONE;
		return new Payloads.Act(f.happened, f.doing(), (float) f.reload(), press.aimYaw(), press.aimPitch(), (float) f.shotSpread, f.shots);
	}

	/** Their hands; null while no hero moves them. */
	static Fighter fighter(ServerPlayer player) {
		var mover = movers.get(player.getUUID());
		return mover == null || mover.referee == null ? null : mover.referee.fighter;
	}

	/** Null while no hero moves them. */
	static Referee referee(ServerPlayer player) {
		var mover = movers.get(player.getUUID());
		return mover == null ? null : mover.referee;
	}

	/** Their game must hear of what's just been done to {@link #fighter}. */
	static void changed(ServerPlayer player) {
		var mover = movers.get(player.getUUID());
		if (mover != null && mover.referee != null) mover.referee.changed();
	}

	/** The last step of theirs, as others know it; null while no hero moves them. */
	static Payloads.Saw latest(ServerPlayer player) {
		var mover = movers.get(player.getUUID());
		return mover == null || mover.referee == null || mover.off ? null : new Payloads.Saw(player.getId(), mover.session, mover.latest());
	}

	/** How they move; null while no hero moves them. */
	static HeroMove move(ServerPlayer player) {
		var mover = movers.get(player.getUUID());
		return mover == null || mover.referee == null || mover.off ? null : mover.referee.hero;
	}

	/** A bot's next steps: {@code keys} is asked before each. */
	static void drive(ServerPlayer player, int steps, List<Payloads.Saw> saw, java.util.function.Function<Referee, dev.deadcraft.fight.Press> keys) {
		var mover = movers.get(player.getUUID());
		if (mover == null || !moves(player, mover)) return;
		var r = mover.referee;
		for (int i = 0; i < steps && mover.referee == r && moves(player, mover); i++) {
			var press = keys.apply(r);
			mover.aimYaw = net.minecraft.util.Mth.wrapDegrees(press.aimYaw());
			mover.aimPitch = press.aimPitch();
			// It has no game that could be somewhere else.
			r.take(r.step() + 1, List.of(press), new double[1], 0, 0, 0, -1, saw);
			step(player, mover);
		}
		if (moves(player, mover)) apply(player, mover);
	}

	/** Whether they've got as far as that step yet, or never will by that count. */
	static boolean known(ServerPlayer player, int session, double step) {
		var mover = movers.get(player.getUUID());
		return mover == null || mover.referee == null || mover.off || mover.session != session || !(step > mover.latest());
	}

	/** Where they were at that step of theirs, as far as that can be claimed; or where they are, if it isn't known. */
	static Shots.Body body(ServerPlayer player, int session, double step) {
		var mover = movers.get(player.getUUID());
		if (mover == null || mover.referee == null || mover.off) {
			var v = player.getDeltaMovement();
			return new Shots.Body(player.getX() * B, player.getY() * B, player.getZ() * B, v.x * PER_TICK, v.z * PER_TICK, player.getYRot(), player.isCrouching(), false);
		}
		int latest = mover.latest();
		if (session != mover.session || !Double.isFinite(step)) step = latest;
		step = Math.clamp(step, latest - BACK, latest);
		int i = (int) Math.floor(step);
		var a = mover.past(i);
		var b = mover.past(i + 1);
		if (a != null) return b == null ? a : a.to(b, step - i);
		var h = mover.referee.hero;
		return new Shots.Body(h.x, h.y, h.z, h.vx, h.vz, mover.referee.yaw(), h.crouched, h.mode == HeroMove.Mode.SLIDE);
	}

	/** Puts Minecraft's player where the hero is, and tells whoever needs to know. */
	private static void apply(ServerPlayer player, Mover mover) {
		var h = mover.referee.hero;
		player.absSnapTo(h.x / B, h.y / B, h.z / B, mover.aimYaw, mover.aimPitch);
		player.setYHeadRot(mover.aimYaw);
		player.setOnGround(h.grounded);
		player.resetFallDistance();
		player.connection.resetPosition();
		player.level().getChunkSource().move(player);
		if (!mover.sights.isEmpty()) {
			var seen = new Payloads.Seen(player.getId(), mover.session, List.copyOf(mover.sights));
			mover.sights.clear();
			toOthers(player, seen);
		}
		if (mover.referee.tell()) HeroNews.send(player, new Payloads.Put(mover.session, mover.referee.order(), mover.referee.step(), h.state(), mover.referee.fighter.state()));
	}

	private static void toOthers(ServerPlayer player, Payloads.Seen seen) {
		for (ServerPlayer other : PlayerLookup.tracking(player)) if (other != player) HeroNews.send(other, seen);
	}

	/** Minecraft moves them from here on. Their stamina is remembered. */
	private static void stop(ServerPlayer player, Mover mover) {
		if (mover.referee == null || mover.off) return;
		mover.off = mover.taken = true;
		mover.stopped = now();
		toOthers(player, new Payloads.Seen(player.getId(), 0, List.of()));
	}

	/** Whether the referee has them, and nothing of Minecraft's does. */
	private static boolean moves(ServerPlayer player, Mover mover) {
		return mover.referee != null && !mover.off && mover.told != null && mover.told.on() && !otherwise(player, mover);
	}

	/** Something of Minecraft's that a hero's movement doesn't have; flying too, if they aren't moving as one already. */
	private static boolean otherwise(ServerPlayer player, Mover mover) {
		return mover.off && player.getAbilities().flying || !player.isAlive() || player.isSpectator() || player.isFallFlying() || player.isPassenger() || player.isSleeping() || player.isChangingDimension();
	}

	static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean bot = Bots.is(player);
			if (!bot && !HeroNews.listening(player)) continue;
			var mover = movers.computeIfAbsent(player.getUUID(), id -> new Mover());
			var hero = hero(player);
			var tell = new Payloads.Steer(on() && hero != null && !(player.isCreative() && DhgServer.runner() != null), hero == null ? "" : hero.fileName());
			if (!tell.equals(mover.told)) {
				boolean change = mover.told != null && mover.told.on() && tell.on();
				mover.told = tell;
				HeroNews.send(player, tell);
				if (!tell.on()) stop(player, mover);
				else if (change && mover.referee != null) {
					var was = mover.referee;
					// Another hero from here on; the steps go on counting. Their game does the same when it hears of it.
					Combat.drop(player);
					was.hero.feel.like(Feel.of(tell.hero()));
					was.hero.stamina = was.hero.feel.get("stamina");
					was.fighter = was.fighter.as(tell.hero());
					was.changed();
				}
			}
			mover.idle = otherwise(player, mover) || player.isInWater() || player.isInLava() || !player.connection.hasClientLoaded() ? 0 : mover.idle + 1;
			// Their game says it has stopped, for no reason of Minecraft's: they don't stay where they are for that.
			if (mover.referee != null && mover.off && mover.told.on() && mover.idle >= BEGINS) begin(player, mover, mover.session, Vec3.ZERO, Vec3.ZERO);
			// Nobody's game begins for them.
			if (bot && mover.told.on() && (mover.referee == null || mover.off) && !otherwise(player, mover)) begin(player, mover, Math.max(1, mover.session + 1), Vec3.ZERO, Vec3.ZERO);
			if (mover.referee == null || mover.off) continue;
			if (otherwise(player, mover)) stop(player, mover);
			else run(player, mover);
			warn(player, mover);
			course(player, mover);
		}
		Hits.tick(server);
		Spells.tick();
		Combat.tick(server);
		Stealth.tick(server);
	}

	private static void warn(ServerPlayer player, Mover mover) {
		int bad = mover.referee.wrong() + mover.referee.dropped() / 64 + mover.referee.hung() / 64;
		// The first, then every time there are half as many more.
		if (bad > mover.warned * 1.5) {
			mover.warned = bad;
			DhgServer.LOG.warn("Deadcraft: put {} back: {} times elsewhere (last by {} blocks), {} steps too many, {} steps without keys", player.getScoreboardName(), mover.referee.wrong(), String.format("%.2f", mover.referee.off() / B), mover.referee.dropped(), mover.referee.hung());
		}
	}

	// ---- what Minecraft's server does --------------------------------------------------------

	/** A position by Minecraft's movement has come in. Whether to leave it at that: the hero is somewhere else, or it isn't theirs to say. */
	public static boolean ignores(ServerPlayer player, double x, double y, double z) {
		var mover = movers.get(player.getUUID());
		if (mover == null || mover.told == null || !mover.told.on()) return false;
		if (moves(player, mover)) {
			// Minecraft may just have put them where it last sent them to.
			apply(player, mover);
			return true;
		}
		if (otherwise(player, mover)) return false;
		double far = player.position().distanceTo(new Vec3(x, y, z));
		if (far <= (mover.idle == 0 ? SWIMMING : mover.idle < BEGINS ? NEAR : WITHOUT_REASON)) return false;
		if (player.tickCount - mover.complained > 100) {
			mover.complained = player.tickCount;
			DhgServer.LOG.warn("Deadcraft: {} moved {} blocks by Minecraft's movement: put back", player.getScoreboardName(), String.format("%.1f", far));
		}
		player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
		return true;
	}

	/** Something in the game has just put the player somewhere. */
	public static void teleported(ServerPlayer player) {
		var mover = movers.get(player.getUUID());
		if (mover == null || mover.referee == null || mover.off) return;
		var h = mover.referee.hero;
		h.place(player.getX() * B, player.getY() * B, player.getZ() * B);
		mover.aimYaw = player.getYRot();
		mover.aimPitch = player.getXRot();
		mover.placed = true;
		mover.referee.changed();
	}

	/** The one door for anything else that changes how a hero moves. False if they aren't moving as one now. */
	static boolean change(ServerPlayer player, Consumer<HeroMove> how) {
		var mover = movers.get(player.getUUID());
		if (mover == null || !moves(player, mover)) return false;
		how.accept(mover.referee.hero);
		mover.referee.changed();
		return true;
	}

	/** Can look but not move, until told otherwise. */
	static void hold(ServerPlayer player, boolean held) {
		var mover = movers.get(player.getUUID());
		if (mover == null || mover.held == held) return;
		mover.held = held;
		change(player, h -> h.held = held);
	}

	/** Whether a hero, not Minecraft, moves this player at the moment. */
	public static boolean moves(ServerPlayer player) {
		var mover = movers.get(player.getUUID());
		return mover != null && moves(player, mover);
	}

	/** A blow is about to be worked out by Minecraft from the player's speed: a hero's, as Minecraft would have it. */
	public static void beforeBlow(ServerPlayer player) {
		var mover = movers.get(player.getUUID());
		if (mover == null || !moves(player, mover)) return;
		var h = mover.referee.hero;
		player.setDeltaMovement(h.vx / PER_TICK, h.vy / PER_TICK, h.vz / PER_TICK);
	}

	/** And that's what came of it. */
	public static void afterBlow(ServerPlayer player) {
		var v = player.getDeltaMovement();
		change(player, h -> {
			double x = v.x * PER_TICK - h.vx, y = v.y * PER_TICK - h.vy, z = v.z * PER_TICK - h.vz;
			h.push(x * BLOW_ALONG, y * BLOW_UP, z * BLOW_ALONG);
		});
	}

	/** Thrown straight up, this many blocks. */
	static boolean launch(ServerPlayer player, double blocks) {
		return change(player, h -> h.push(0, Math.sqrt(2 * h.feel.get("gravity") * blocks * B), 0));
	}

	// ---- the course --------------------------------------------------------------------------

	/** In creative. */
	private static void land(ServerPlayer player) {
		if (!player.getAbilities().flying || player.isSpectator()) return;
		player.getAbilities().flying = false;
		player.onUpdateAbilities();
	}

	/** Whether it's been opened here since the server started. */
	static boolean course() {
		return course != null;
	}

	/** Takes a player to the movement course, built the first time; everyone here moves as a hero from then on. */
	static String course(ServerPlayer player) throws IOException {
		var at = CourseWorld.at(player.level(), player.blockPosition());
		if (at == null) return "There's no empty place for the course above you. Try somewhere with more open sky.";
		course = at;
		on = true;
		land(player);
		CourseWorld.toStart(player, at);
		return null;
	}

	/** Its clock, and back to the start after a fall. */
	private static void course(ServerPlayer player, Mover mover) {
		if (course == null) return;
		double x = player.getX() - course.getX(), y = player.getY() - course.getY();
		if (x < -10 || x > Course.LENGTH + 10 || Math.abs(player.getZ() - course.getZ()) > 60) return;
		if (y < Course.FALLEN) {
			mover.began = 0;
			CourseWorld.toStart(player, course);
		} else if (x < 2.5) mover.began = 0;
		else if (mover.began == 0 && x < 8) mover.began = System.nanoTime();
		else if (mover.began > 0 && Course.finished(x, y)) {
			player.sendSystemMessage(Component.literal(String.format("The course in %.2f s.", (System.nanoTime() - mover.began) / 1e9)));
			mover.began = 0;
		}
	}
}
