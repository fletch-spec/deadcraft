package dev.deadcraft.server;

import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.fight.Shots.Point;
import dev.deadcraft.move.BlockSolids;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.net.Payloads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The doors abilities use on the server: who's near and may be hurt, hurting them and putting things on them, something thrown
 * ({@link #launch}), something that goes on for a while ({@link #every}), and showing it all ({@link #show}). Blocks and seconds here;
 * {@link Point}s are Deadlock's units, as everywhere.
 */
final class Spells {
	private static final double B = 64;
	/** Whoever is farther from it isn't shown it, blocks. */
	private static final double SHOWN = 160;

	private Spells() {}

	/** Whoever casts: their hands and how they move, their keys and aim in the step just made, and what of the others was on their screen then. */
	record Caster(ServerPlayer player, Fighter fighter, HeroMove hero, Press press, Map<Integer, Payloads.Saw> saw) {
		/** Null while no hero moves them. */
		static Caster of(ServerPlayer player) {
			var r = HeroMoves.referee(player);
			return r == null ? null : new Caster(player, r.fighter, r.hero, r.press(), Hits.saw(r));
		}

		ServerLevel level() {
			return player.level();
		}

		/** Their feet. */
		Vec3 at() {
			return new Vec3(hero.x / B, hero.y / B, hero.z / B);
		}

		/** Their middle: what spreads around them starts there. */
		Vec3 middle() {
			return at().add(0, hero.height() / B / 2, 0);
		}

		/** Where their gun is, units: thrown things start there too, and {@link #way} leads from there to what's under their crosshair. */
		Point gun() {
			return Shots.from(hero, press.yaw(), new BlockSolids(level()));
		}

		Point way() {
			return Shots.way(press.aimYaw(), press.aimPitch());
		}
	}

	static Point units(Vec3 v) {
		return new Point(v.x * B, v.y * B, v.z * B);
	}

	// ---- who ---------------------------------------------------------------------------------

	/** Whether one could be hurt by the other now: an enemy hero while there's fighting, or a creature. */
	static boolean may(ServerPlayer by, LivingEntity to) {
		if (to == by || !to.isAlive() || to instanceof ArmorStand || Props.isProp(to)) return false;
		if (!(to instanceof ServerPlayer p)) return true;
		var runner = DhgServer.runner();
		return !p.isSpectator() && !p.isCreative() && !p.isInvulnerable() && by.canHarmPlayer(p) && (runner == null || runner.fighting(by, p));
	}

	/** Everyone they may hurt with any part of them that near, blocks, the nearest first. {@code sight}: only with nothing solid between. */
	static List<LivingEntity> around(ServerPlayer by, Vec3 at, double blocks, boolean sight) {
		var found = new ArrayList<LivingEntity>();
		for (var e : by.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(blocks), e -> may(by, e) && far(e, at) <= blocks))
			if (!sight || sees(by.level(), at, e)) found.add(e);
		found.sort(Comparator.comparingDouble(e -> far(e, at)));
		return found;
	}

	/** Those of them within that many degrees of a direction, as seen from there. */
	static List<LivingEntity> cone(ServerPlayer by, Vec3 at, Vec3 way, double blocks, double degrees, boolean sight) {
		double least = Math.cos(Math.toRadians(degrees));
		var found = around(by, at, blocks, sight);
		found.removeIf(e -> {
			var to = middle(e).subtract(at);
			// Something wide, or very near, is hit by its edge.
			double wide = Math.asin(Math.min(1, e.getBbWidth() / 2 / Math.max(0.01, to.length())));
			return to.length() > 0.8 && to.normalize().dot(way) < Math.cos(Math.min(Math.PI, Math.acos(least) + wide));
		});
		return found;
	}

	/** Whoever is nearest to their crosshair, at most that far and that many degrees off it, and can be seen by them; null for nobody. */
	static LivingEntity aimed(Caster by, double blocks, double degrees) {
		var from = Hits.blocks(by.gun());
		var way = new Vec3(by.way().x(), by.way().y(), by.way().z());
		return cone(by.player, from, way, blocks, degrees, true).stream().filter(e -> !(e instanceof ServerPlayer p && Stealth.hides(p, by.player))).max(Comparator.comparingDouble(e -> middle(e).subtract(from).normalize().dot(way))).orElse(null);
	}

	static Vec3 middle(LivingEntity e) {
		return e.getBoundingBox().getCenter();
	}

	/** From there to the nearest part of them, blocks. */
	static double far(LivingEntity e, Vec3 at) {
		var b = e.getBoundingBox();
		return at.distanceTo(new Vec3(Math.clamp(at.x, b.minX, b.maxX), Math.clamp(at.y, b.minY, b.maxY), Math.clamp(at.z, b.minZ, b.maxZ)));
	}

	/** Whether nothing solid is between there and their middle or their eyes. */
	static boolean sees(ServerLevel level, Vec3 at, LivingEntity e) {
		var solids = new BlockSolids(level);
		return Shots.ray(solids, units(at), units(middle(e))) > 1 || Shots.ray(solids, units(at), units(e.getEyePosition())) > 1;
	}

	/** Where a line that long first meets something solid, or its end. */
	static Vec3 reach(ServerLevel level, Vec3 from, Vec3 way, double blocks) {
		var to = from.add(way.scale(blocks));
		double t = Math.min(1, Shots.ray(new BlockSolids(level), units(from), units(to)));
		return from.add(way.scale(blocks * Math.max(0, t - 0.05 / blocks)));
	}

	// ---- what's done to them -----------------------------------------------------------------

	/** What an ability's damage comes to with all that makes theirs more or less. */
	static double damage(Fighter by, double amount) {
		return amount * Math.max(0, 1 + by.boost(Boost.ABILITY_DAMAGE) + by.sum(Effect.SPIRITED)) * (1 - by.amount(Effect.FEEBLE));
	}

	/** Hurts them with an ability. How much it was in the end. */
	static double hurt(Caster by, LivingEntity to, double amount, Vec3 origin) {
		return may(by.player, to) ? Combat.damage(to, new Combat.Blow(by.player, damage(by.fighter, amount), Combat.Kind.ABILITY, false, middle(to), origin)) : 0;
	}

	/** Puts something on an enemy, if they may be hurt. */
	static void put(Caster by, LivingEntity to, Effect effect, double amount, double seconds) {
		if (seconds > 0 && amount > 0 && may(by.player, to)) Combat.effect(to, effect, amount, seconds);
	}

	/** Throws them: this much faster, blocks a second. */
	static void push(LivingEntity e, Vec3 by) {
		if (e instanceof ServerPlayer p) {
			var f = HeroMoves.fighter(p);
			if (f != null && f.has(Effect.UNSTOPPABLE)) return;
			if (HeroMoves.change(p, h -> h.push(by.x * B, by.y * B, by.z * B))) return;
		}
		e.push(by.x / 20, by.y / 20, by.z / 20);
		e.needsSync = true;
	}

	/** The same, for something done to them again and again: it goes on instead of adding up. */
	static void keep(Caster by, LivingEntity to, Effect effect, double amount, double seconds) {
		var f = to instanceof ServerPlayer p ? HeroMoves.fighter(p) : null;
		if (f != null) for (var on : f.effects()) if (on.effect() == effect && Math.abs(on.amount() - amount) < 1e-6) {
			if (on.until() - f.time() > seconds / 2) return;
			f.take(on);
			break;
		}
		put(by, to, effect, amount, seconds);
	}

	/** Takes something off someone again. */
	static void take(LivingEntity e, Effect effect) {
		var f = e instanceof ServerPlayer p ? HeroMoves.fighter(p) : null;
		if (f == null || !f.has(effect)) return;
		f.take(effect);
		HeroMoves.changed((ServerPlayer) e);
	}

	/** Moves someone who's lifted, or a creature, towards a place for their feet: as fast as this, blocks a second, and faster the farther off they are. Solid things stop them. */
	static void carry(LivingEntity e, Vec3 to, Vec3 speed) {
		var by = to.subtract(e.position()).scale(12);
		var v = speed.add(by.length() > 25 ? by.normalize().scale(25) : by);
		if (e instanceof ServerPlayer p) {
			if (!has(e, Effect.LIFTED)) return;
			HeroMoves.change(p, h -> {
				h.mode = HeroMove.Mode.MOVE;
				h.grounded = false;
				h.vx = v.x * B;
				h.vy = v.y * B;
				h.vz = v.z * B;
			});
		} else if (!Combat.steady.test(e)) {
			e.setDeltaMovement(v.scale(1 / 20.0));
			e.needsSync = true;
		}
	}

	/** Stops someone who's lifted where they are. */
	static void halt(LivingEntity e) {
		if (e instanceof ServerPlayer p) {
			if (has(e, Effect.LIFTED)) HeroMoves.change(p, h -> h.vx = h.vy = h.vz = 0);
		} else if (!Combat.steady.test(e)) e.setDeltaMovement(Vec3.ZERO);
	}

	// ---- thrown ------------------------------------------------------------------------------

	/** Something of an ability's in the air. It meets others as bullets do: where the caster saw them. */
	interface Missile {
		/** Every step, before it goes on from there; it may turn it or change its speed. False ends it, without a word. */
		default boolean flies(Shots.Bullet at) {
			return true;
		}

		/** It has met a creature, an enemy or not, or a machine or statue. True if it goes on, and won't meet the same again. */
		boolean hits(Entity who, Vec3 at);

		/** It's over by itself: at something solid ({@code side} points out of it), or its time is up (null). */
		default void ends(Vec3 at, Vec3 side) {}
	}

	/** {@code like}: how it flies ({@link dev.deadcraft.fight.Arms#thrown}). {@code speed}: units a second. */
	static void launch(Caster by, dev.deadcraft.fight.Arms.Gun like, Point from, Point speed, Missile what) {
		Hits.launch(by, new Shots.Bullet(like, from, speed), what);
	}

	/** From their gun to what's under their crosshair. */
	static void launch(Caster by, dev.deadcraft.fight.Arms.Gun like, Missile what) {
		var way = by.way();
		launch(by, like, by.gun(), new Point(way.x() * like.speed(), way.y() * like.speed(), way.z() * like.speed()), what);
	}

	// ---- for a while -------------------------------------------------------------------------

	/** Something to be done later, or again and again. It ends with whoever's doing it is: when they leave, die, or the match does. */
	static final class Task {
		private final ServerPlayer by;
		private final double interval, until;
		private final Runnable what;
		private double next;
		private boolean over;

		private Task(ServerPlayer by, double first, double interval, double until, Runnable what) {
			this.by = by;
			this.next = first;
			this.interval = interval;
			this.until = until;
			this.what = what;
		}

		void stop() {
			over = true;
		}

		boolean over() {
			return over;
		}
	}

	private static final List<Task> tasks = new ArrayList<>();

	static Task after(ServerPlayer by, double seconds, Runnable what) {
		double at = HeroMoves.now() + seconds;
		var task = new Task(by, at, Double.POSITIVE_INFINITY, at, what);
		tasks.add(task);
		return task;
	}

	/** The first time one interval from now, the last {@code seconds} from now. */
	static Task every(ServerPlayer by, double interval, double seconds, Runnable what) {
		double now = HeroMoves.now();
		var task = new Task(by, now + interval, interval, now + seconds + 1e-6, what);
		tasks.add(task);
		return task;
	}

	static void tick() {
		double now = HeroMoves.now();
		for (var t : List.copyOf(tasks)) {
			while (!t.over && t.next <= now) {
				if (t.by.hasDisconnected() || !t.by.isAlive() || t.next > t.until) {
					t.over = true;
					break;
				}
				t.next += t.interval;
				t.what.run();
				if (t.next > t.until) t.over = true;
			}
		}
		tasks.removeIf(t -> t.over);
		if (++ticks % LOOKS_AGAIN == 0) for (var s : List.copyOf(running)) s.look();
	}

	/** Theirs are over; or everyone's, for null. */
	static void forget(ServerPlayer player) {
		tasks.removeIf(t -> {
			if (player != null && !t.by.getUUID().equals(player.getUUID())) return false;
			t.over = true;
			return true;
		});
		// What's in the air already flies on.
		for (var s : List.copyOf(running)) if (player == null || s.by.getUUID().equals(player.getUUID()) && !s.flies()) s.gone(0, s.at());
		if (player == null) running.clear();
	}

	// ---- shown -------------------------------------------------------------------------------

	/** How often it's looked at who sees it, ticks; and what's too short for anyone to come upon later, seconds. */
	private static final int LOOKS_AGAIN = 4;
	private static final double SHORT = 0.5;

	private static int shown, ticks;
	private static final List<Shown> running = new ArrayList<>();

	/**
	 * Something being shown, to whoever can see it: nobody's game is told of what's on someone hidden from them, or of what someone hidden does far away.
	 * It's sent to those who come to see it later too, as far on as it is then.
	 */
	static final class Shown {
		private final ServerPlayer by;
		private final Entity on;
		private final ServerLevel level;
		private final Set<UUID> told = new HashSet<>();
		private Payloads.Show news;
		private double began = HeroMoves.now();

		private Shown(Payloads.Show news, ServerPlayer by, Entity on) {
			this.news = news;
			this.by = by;
			this.on = on;
			level = by.level();
		}

		/** Seconds since it was last sent anywhere. */
		private double age() {
			return HeroMoves.now() - began;
		}

		private boolean flies() {
			return on == null && news.seconds() > 0.11 && news.vx() * news.vx() + news.vy() * news.vy() + news.vz() * news.vz() > 1e-6;
		}

		/** Where it is by now. */
		private Vec3 at() {
			if (on != null) return on.position();
			double t = flies() ? age() : 0;
			return new Vec3(news.x() + news.vx() * t, news.y() + news.vy() * t - (flies() ? news.fall() * t * t / 2 : 0), news.z() + news.vz() * t);
		}

		private boolean seen(ServerPlayer p, Vec3 at) {
			if (p.position().distanceTo(at) >= SHOWN || on instanceof ServerPlayer o && Stealth.hides(o, p)) return false;
			return on != null || by == p || !Night.hides(at, p);
		}

		/** Who else sees it now, and who doesn't any more. */
		private void look() {
			double left = news.seconds() - age();
			if (left < SHORT || on != null && on.isRemoved()) {
				if (left < 0 || on != null && on.isRemoved()) running.remove(this);
				return;
			}
			var at = at();
			for (var p : level.players()) {
				boolean sees = seen(p, at);
				if (sees && told.add(p.getUUID())) {
					double fell = flies() ? news.fall() * age() : 0;
					HeroNews.send(p, new Payloads.Show(news.id(), news.what(), news.by(), news.on(), (float) at.x, (float) at.y, (float) at.z, news.vx(), (float) (news.vy() - fell), news.vz(), news.fall(), news.size(), (float) left));
				} else if (!sees && on != null && told.remove(p.getUUID())) HeroNews.send(p, new Payloads.Gone(news.id(), Payloads.Gone.UNSEEN, 0, 0, 0));
			}
		}

		/** For tests. */
		boolean told(ServerPlayer p) {
			return told.contains(p.getUUID());
		}

		/** It goes on from there, that way now, blocks a second. */
		void goes(Vec3 at, Vec3 way) {
			news = new Payloads.Show(news.id(), news.what(), news.by(), news.on(), (float) at.x, (float) at.y, (float) at.z, (float) way.x, (float) way.y, (float) way.z, news.fall(), news.size(), news.seconds());
			began = HeroMoves.now();
			for (var p : level.players()) if (told(p)) HeroNews.send(p, news);
		}

		/** It's over, there. {@code how}: see {@link Payloads.Gone}. */
		void gone(int how, Vec3 at) {
			running.remove(this);
			for (var p : level.players()) {
				if (!told.remove(p.getUUID())) continue;
				boolean hidden = on instanceof ServerPlayer o && Stealth.hides(o, p);
				HeroNews.send(p, hidden ? new Payloads.Gone(news.id(), Payloads.Gone.UNSEEN, 0, 0, 0) : new Payloads.Gone(news.id(), how, (float) at.x, (float) at.y, (float) at.z));
			}
		}
	}

	/** Somewhere, staying there. */
	static Shown show(String what, ServerPlayer by, Vec3 at, double size, double seconds) {
		return show(what, by, null, at, Vec3.ZERO, 0, size, seconds);
	}

	/** On someone, going with them. */
	static Shown show(String what, ServerPlayer by, Entity on, double size, double seconds) {
		return show(what, by, on, on.position(), Vec3.ZERO, 0, size, seconds);
	}

	/** On someone, as long as that's so, and no longer than that. */
	static Shown showWhile(String what, ServerPlayer by, LivingEntity on, double size, double seconds, java.util.function.BooleanSupplier so) {
		var shown = show(what, by, on, size, seconds);
		var task = new Task[1];
		task[0] = every(by, 0.05, seconds, () -> {
			if (on.isAlive() && so.getAsBoolean()) return;
			shown.gone(0, on.position());
			task[0].stop();
		});
		return shown;
	}

	/** Whether that's on them; for creatures, which have no such thing, it's taken to be. */
	static boolean has(LivingEntity e, Effect effect) {
		var f = e instanceof ServerPlayer p ? HeroMoves.fighter(p) : null;
		return !(e instanceof ServerPlayer) || f != null && f.has(effect);
	}

	/** See {@link Payloads.Show}. */
	static Shown show(String what, ServerPlayer by, Entity on, Vec3 at, Vec3 way, double fall, double size, double seconds) {
		var level = by.level();
		var news = new Payloads.Show(++shown, what, by.getId(), on == null ? -1 : on.getId(), (float) at.x, (float) at.y, (float) at.z, (float) way.x, (float) way.y, (float) way.z, (float) fall, (float) size, (float) seconds);
		var one = new Shown(news, by, on);
		for (var p : level.players()) if (one.seen(p, at) && one.told.add(p.getUUID())) HeroNews.send(p, news);
		if (seconds > SHORT) running.add(one);
		return one;
	}

	/** Something thrown. */
	static Shown show(String what, Caster by, Point from, Point speed, double fall, double size, double seconds) {
		return show(what, by.player, null, Hits.blocks(from), Hits.blocks(speed), fall / B, size, seconds);
	}
}
