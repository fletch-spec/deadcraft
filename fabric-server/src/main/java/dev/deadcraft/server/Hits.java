package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.fight.Shots.Point;
import dev.deadcraft.move.BlockSolids;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.Referee;
import dev.deadcraft.net.Payloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Whom shots and melee hit. Bullets fly here again, step by step as in the shooter's game, past the others as the shooter saw them: each
 * where they were on that screen when the shot was fired, and from there on as they went on moving.
 */
final class Hits {
	private static final double B = 64;
	/** A bullet waits this long, seconds, for someone's steps to come in; then it takes them where they last were. */
	private static final double WAITS = 0.4;

	private static final class Flight {
		final ServerPlayer from;
		final Arms arms;
		final ServerLevel level;
		final double boost;
		/** More for each bullet, before that. */
		double power;
		/** What items add to it near and far, and to the head. */
		double close, far, head;
		final int by;
		final Vec3 origin;
		final Map<Integer, Payloads.Saw> saw;
		final double fired = HeroMoves.now();
		Shots.Bullet bullet;
		/** Steps since the shot. */
		int age;
		boolean bounced;
		int not = -1;
		double share = 1;
		/** An ability's; null for the gun's. */
		Spells.Missile what;
		java.util.Set<Integer> through = java.util.Set.of();

		Flight(ServerPlayer from, Arms arms, double boost, int by, Vec3 origin, Map<Integer, Payloads.Saw> saw, Shots.Bullet bullet) {
			this.from = from;
			this.arms = arms;
			this.level = from.level();
			this.boost = boost;
			this.by = by;
			this.origin = origin;
			this.saw = saw;
			this.bullet = bullet;
		}
	}

	private static final List<Flight> flying = new ArrayList<>();
	private Hits() {}

	static void clear() {
		flying.clear();
	}

	static Vec3 blocks(Point p) {
		return new Vec3(p.x() / B, p.y() / B, p.z() / B);
	}

	private static Point units(Vec3 v) {
		return new Point(v.x * B, v.y * B, v.z * B);
	}

	/** Which step of everyone else's was on their screen in the step just made. */
	@SuppressWarnings("unchecked")
	static Map<Integer, Payloads.Saw> saw(Referee r) {
		var saw = new HashMap<Integer, Payloads.Saw>();
		if (r.with() instanceof List<?> l) for (var s : (List<Payloads.Saw>) l) saw.put(s.entity(), new Payloads.Saw(s.entity(), s.session(), (float) (s.step() - r.before())));
		return saw;
	}

	private static List<ServerPlayer> others(ServerPlayer from) {
		var others = new ArrayList<ServerPlayer>();
		for (ServerPlayer p : from.level().players()) if (p != from && p.isAlive() && !p.isSpectator()) others.add(p);
		return others;
	}

	private static Arms arms(ServerPlayer p) {
		var hero = HeroMoves.hero(p);
		return Arms.of(hero == null ? "" : hero.fileName());
	}

	private static Shots.Body body(ServerPlayer p, Payloads.Saw saw, double later) {
		return saw == null ? HeroMoves.body(p, -1, 0) : HeroMoves.body(p, saw.session(), saw.step() + later);
	}

	/** Whether someone lunging has reached anyone. */
	static boolean touches(ServerPlayer from, Referee r, HeroMove h, double x, double z) {
		var saw = saw(r);
		for (var p : others(from)) if (Shots.touches(h, x, z, body(p, saw.get(p.getId()), 0))) return true;
		return false;
	}

	/** Whatever the step just made did to others. */
	static void made(ServerPlayer from, Referee r) {
		var f = r.fighter;
		if (f == null) return;
		Urn.step(from, r.press());
		if (f.happened == 0) {
			Combat.cast(from, f);
			return;
		}
		if ((f.happened & Fighter.FIRED) != 0) shoot(from, r);
		if ((f.happened & (Fighter.HITS_LIGHT | Fighter.HITS_HEAVY)) != 0) melee(from, r, (f.happened & Fighter.HITS_HEAVY) != 0);
		Combat.cast(from, f);
	}

	static void launch(Spells.Caster by, Shots.Bullet bullet, Spells.Missile what) {
		var flight = new Flight(by.player(), by.fighter().arms, 1, 1, blocks(bullet.at), by.saw(), bullet);
		flight.what = what;
		if (!fly(flight)) flying.add(flight);
	}

	private static void shoot(ServerPlayer from, Referee r) {
		var f = r.fighter;
		var gun = f.arms.gun();
		var press = r.press();
		var start = Shots.from(r.hero, press.yaw(), new BlockSolids(from.level()));
		var saw = saw(r);
		int level = Combat.level(from);
		for (var way : Shots.ways(gun, press.aimYaw(), press.aimPitch(), f.shotSpread, f.seed(), f.shots)) {
			var flight = new Flight(from, f.arms, 1 + f.boost(Boost.BULLET_DAMAGE), level, blocks(start), saw,
				new Shots.Bullet(gun, start, new Point(way.x() * gun.speed(), way.y() * gun.speed(), way.z() * gun.speed())));
			flight.power = f.sum(dev.deadcraft.fight.Effect.POWER);
			flight.close = f.boost(Boost.CLOSE_DAMAGE);
			flight.far = f.boost(Boost.FAR_DAMAGE);
			flight.head = f.boost(Boost.HEAD_DAMAGE);
			if (!fly(flight)) flying.add(flight);
		}
	}

	static void tick(MinecraftServer server) {
		// Whoever dies of one may not be touched while going through them.
		var now = new ArrayList<>(flying);
		flying.clear();
		for (Iterator<Flight> i = now.iterator(); i.hasNext();) {
			var f = i.next();
			if (f.from.hasDisconnected() || fly(f)) i.remove();
		}
		flying.addAll(now);
	}

	/** On as far as is known. Whether it's over. */
	private static boolean fly(Flight f) {
		var solids = new BlockSolids(f.level);
		while (!f.bullet.spent()) {
			double due = f.fired + f.age * HeroMove.STEP;
			var others = f.from.level() == f.level ? others(f.from) : List.<ServerPlayer>of();
			for (var p : others) {
				var saw = f.saw.get(p.getId());
				if (saw != null && !HeroMoves.known(p, saw.session(), saw.step() + f.age + 1) && HeroMoves.now() < due + WAITS) return false;
			}
			// What nobody else's steps hold up still takes its time.
			if (f.saw.isEmpty() && HeroMoves.now() < due) return false;
			if (f.what != null && !f.what.flies(f.bullet)) return true;
			var a = f.bullet.at;
			var b = f.bullet.next();
			f.age++;
			double wall = Shots.ray(solids, a, b), stop = wall;
			Entity whom = null;
			boolean head = false;
			for (var p : others) {
				if (p.getId() == f.not || f.through.contains(p.getId())) continue;
				var hit = Shots.hit(body(p, f.saw.get(p.getId()), f.age), arms(p), a, b, f.bullet.gun.radius());
				if (hit == null || hit.t() >= stop) continue;
				stop = hit.t();
				whom = p;
				head = hit.head();
			}
			Vec3 from = blocks(a), to = blocks(b);
			double wide = f.bullet.gun.radius() / B;
			for (var e : f.level.getEntities(f.from, new AABB(from, to).inflate(wide + 0.5), e -> meets(e) && whole(e).getId() != f.not && !f.through.contains(whole(e).getId()) && (f.what == null || !Crates.is(e)))) {
				var box = e.getBoundingBox().inflate(wide);
				double t = box.contains(from) ? 0 : box.clip(from, to).map(at -> at.distanceTo(from) / Math.max(1e-9, to.distanceTo(from))).orElse(2.0);
				if (t >= stop) continue;
				stop = t;
				whom = whole(e);
				head = false;
			}
			if (stop > 1) {
				f.bullet.move(b);
				continue;
			}
			var at = a.plus(b.minus(a), stop);
			var way = b.minus(a).one();
			f.bullet.move(at);
			if (f.what != null) {
				if (whom == null) {
					var side = Shots.side(solids, at, way);
					f.what.ends(blocks(at), new Vec3(side.x(), side.y(), side.z()));
					return true;
				}
				if (!f.what.hits(whom, blocks(at))) return true;
				f.through = new java.util.HashSet<>(f.through);
				f.through.add(whom.getId());
				continue;
			}
			if (whom != null) hit(f, whom, head, at);
			if (!bounce(f, whom, whom == null ? Shots.side(solids, at, way) : null, at, way, others, solids)) return true;
		}
		if (f.what != null) f.what.ends(blocks(f.bullet.at), null);
		return true;
	}

	/** Whether a bullet or a fist can meet it. A dragon is met by its parts: most of the box round it is air. */
	private static boolean meets(Entity e) {
		return Props.isProp(e) || Crates.is(e) || e instanceof EnderDragonPart p && p.parentMob.isAlive() || e instanceof LivingEntity && !(e instanceof ServerPlayer) && !(e instanceof EnderDragon) && e.isAlive();
	}

	/** The dragon a part is of. */
	private static Entity whole(Entity e) {
		return e instanceof EnderDragonPart p ? p.parentMob : e;
	}

	private static void hit(Flight f, Entity whom, boolean head, Point at) {
		if (Crates.is(whom)) {
			Crates.hit(f.from, whom);
			return;
		}
		if (Props.isProp(whom)) {
			var runner = DhgServer.runner();
			if (runner != null) runner.shot(f.from, whom);
			return;
		}
		double far = blocks(at).distanceTo(f.origin) * B, amount = (f.arms.gun().damage(far, f.by) + f.power) * (f.boost + (far <= Arms.CLOSE ? f.close : f.far)) * f.share;
		if (head && whom instanceof ServerPlayer p) amount *= Arms.headShot(f.arms, arms(p)) + f.head;
		Combat.damage((LivingEntity) whom, new Combat.Blow(f.from, amount, Combat.Kind.BULLET, head, blocks(at), f.origin));
	}

	private static boolean bounce(Flight f, Entity whom, Point side, Point at, Point way, List<ServerPlayer> others, BlockSolids solids) {
		var how = f.arms.gun().bounce();
		if (how == null || f.bounced) return false;
		var places = new ArrayList<Point>();
		for (var p : others) if (p != whom && p.isAlive() && !p.isSpectator()) places.add(body(p, f.saw.get(p.getId()), f.age).middle(arms(p)));
		var start = side == null ? at : at.plus(side, 2);
		var on = Shots.bounce(how, start, way, side, places, solids);
		if (on == null) return false;
		double speed = f.arms.gun().speed() * Math.max(how.keep(), on.dot(way));
		f.bullet = new Shots.Bullet(f.arms.gun(), start, new Point(on.x() * speed, on.y() * speed, on.z() * speed));
		f.bounced = true;
		f.not = whom == null ? -1 : whom.getId();
		f.share = how.damage();
		return true;
	}

	private static void melee(ServerPlayer from, Referee r, boolean heavy) {
		var h = r.hero;
		var f = r.fighter;
		var solids = new BlockSolids(from.level());
		var saw = saw(r);
		float yaw = r.press().yaw();
		var origin = new Vec3(h.x / B, h.y / B + 1, h.z / B);
		double amount = f.arms.melee(heavy, Combat.level(from)) * (1 + f.boost(Boost.MELEE_DAMAGE) - Gears.sheathed(from) + Gears.falls(from, -h.vy / B));
		boolean any = false;
		for (var p : others(from)) {
			var body = body(p, saw.get(p.getId()), 0);
			if (!Shots.reaches(h, yaw, body, solids)) continue;
			var at = blocks(body.middle(arms(p)));
			var theirs = HeroMoves.fighter(p);
			if (theirs != null && theirs.parrying() && from.canHarmPlayer(p) && (DhgServer.runner() == null || DhgServer.runner().fighting(from, p))) {
				Combat.parried(from, p, at, origin);
				return;
			}
			if (!(Combat.damage(p, new Combat.Blow(from, amount, Combat.Kind.MELEE, false, at, origin)) > 0)) continue;
			any = true;
			Gears.struck(from, p);
		}
		double a = Math.toRadians(yaw);
		var ahead = new Vec3(-Math.sin(a), 0, Math.cos(a));
		double reach = Arms.REACH / B;
		var met = new java.util.HashSet<Entity>();
		for (var e : from.level().getEntities(from, new AABB(origin, origin).inflate(reach), Hits::meets)) {
			var box = e.getBoundingBox();
			var at = new Vec3(Math.clamp(origin.x, box.minX, box.maxX), Math.clamp(origin.y, box.minY, box.maxY), Math.clamp(origin.z, box.minZ, box.maxZ));
			var to = box.getCenter().subtract(origin);
			double along = Math.hypot(to.x, to.z);
			// Something wide is hit by its edge: close up, the camera over the shoulder looks well past the middle.
			double wide = Math.asin(Math.min(1, e.getBbWidth() / 2 / Math.max(0.01, along)));
			if (at.distanceTo(origin) > reach || along > 0.5 && (to.x * ahead.x + to.z * ahead.z) / along < Math.cos(Math.min(Math.PI, Math.toRadians(Arms.HALF_ANGLE) + wide))) continue;
			// A machine or a statue stands where its block is: that isn't in the way.
			if (!Props.isProp(e) && Shots.ray(solids, units(origin), units(at)) <= 1) continue;
			if (Props.isProp(e)) {
				if (DhgServer.runner() != null) DhgServer.runner().punched(from, e);
			} else if (Crates.is(e)) Crates.hit(from, e);
			else if (met.add(whole(e))) any |= Combat.damage((LivingEntity) whole(e), new Combat.Blow(from, amount, Combat.Kind.MELEE, false, at, origin)) > 0;
		}
		if (any && heavy) {
			f.hit();
			HeroMoves.changed(from);
		}
	}
}
