package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.server.Bots.Bot;
import dev.deadcraft.server.match.Match;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * What a bot is after: whatever brings the most souls a second from where it stands, an item counting as so many souls. Being inside the
 * border comes before all of that, and so does getting away from a fight that's being lost.
 */
final class BotGoals {
	private static final double B = 64;
	/** Blocks a second along the ground with all the corners, and seconds that anything takes besides. */
	private static final double PACE = 3.8, BESIDES = 3;
	/** What an item is worth in souls: with room for it, and in place of another. */
	private static final double ITEM = 220, BETTER = 90;
	/** Souls count for little once every level is reached. */
	private static final double PLENTY = 0.2;
	/** Another goal has to be this much better to change one's mind. */
	private static final double KEEP = 1.5;
	/** And this much better within that many ticks of having made it up, or they'd turn this way and that. */
	private static final double KEEP_NEW = 3;
	private static final int NEW = 6 * Match.SECOND;
	/** Ticks a goal isn't thought of again once it has taken too long. */
	private static final int LATER = 60 * Match.SECOND;
	/** From how far off a statue is shot at, blocks. */
	private static final double SHOOTS = 16;
	/** What something to use up is worth, as souls; and how far they look for what lies on the ground. */
	private static final double SUPPLY = 45, LOOKS = 26;
	/** What killing a boss is worth besides its souls and its item: what makes one stronger for good, and that the match goes on. */
	private static final double FOR_GOOD = 500;
	/** From that level on they go for one at once, and below it later; it's worth twice as much, and then three times, every so many ticks it's been there. */
	private static final int BOSS_LEVEL = 3, BOSS_WAITS = 100 * Match.SECOND;
	/** However long it takes, no more seconds of that count: nothing else brings the match on. */
	private static final double BOSS_COUNTS = 35;
	/** How many of the others they count on to come as well, and what each of them does of what they'd do themselves. */
	private static final double COME_TOO = 0.6, HELPS = 0.8;
	/** At a boss they put up with one another until that share of their health is left: what hits the boss hits whoever is beside it. */
	private static final double PUTS_UP = 0.6;
	/** A follower that's this near is dealt with, blocks; and what being rid of it is worth, in souls, besides those it gives. */
	private static final double BOTHERS = 20, RID = 60;
	/** What an animal's worth in souls, a frog and one of the others; and how far they go for one, seconds. */
	private static final double FROG = 170, ANIMAL = 280, NOT_FAR = 20;

	enum Kind {
		HUNT, FLEE, INSIDE, STATUE, MACHINE, CAMP, BOSS, URN, BRING, PICKUP, FOLLOWER, THING, ANIMAL;

		/** Whether it goes on while someone is there to fight. */
		boolean first() {
			return this == FLEE || this == INSIDE || this == BRING;
		}
	}

	/** {@code which}: of all of the kind; {@code at}: where; {@code until}: the tick by which it should be done. */
	record Goal(Kind kind, int which, UUID whom, Vec3 at, double worth, int until) {
		boolean same(Goal o) {
			return o != null && kind == o.kind && which == o.which && java.util.Objects.equals(whom, o.whom);
		}

		private String key() {
			return kind + " " + which + " " + whom;
		}
	}

	private BotGoals() {}

	/** What a weapon or a piece of armour is worth to them, as souls: by how much better it is than theirs. */
	private static double gain(ServerPlayer p, dev.deadcraft.server.match.Gear g) {
		if (g == null || !Gears.useful(p, g)) return 0;
		return Math.max(0, new Gears.Offered(g).worth(p)) * 30;
	}

	/** Seconds from where they are to there. */
	private static double travel(ServerPlayer p, Vec3 to) {
		return (Math.hypot(to.x - p.getX(), to.z - p.getZ()) * 1.2 + Math.abs(to.y - p.getY()) * 1.5) / PACE;
	}

	/** Damage a second to something that stands there: about half of what they shoot hits. */
	static double dps(ServerPlayer p, Fighter f) {
		var gun = f.arms.gun();
		double one = gun.damage(gun.near() * 0.8, Combat.level(p)) * gun.pellets() * gun.burst() * (1 + f.boost(dev.deadcraft.fight.Boost.BULLET_DAMAGE));
		double shots = (double) f.magazine() / gun.burst(), reload = gun.single() ? gun.reload() * f.magazine() : gun.reload();
		return 0.55 * one * shots / (shots * gun.cycle() / (1 + f.boost(dev.deadcraft.fight.Boost.FIRE_RATE)) + reload);
	}

	/** How strong someone is in a fight as they are now. */
	private static double power(ServerPlayer p) {
		return (Combat.health(p) + Combat.barrier(p)) * (1 + 0.07 * Combat.level(p)) * (1 + 0.05 * Carried.of(p).size());
	}

	/** Their chances against someone, 0 to 1. */
	static double odds(ServerPlayer p, ServerPlayer other) {
		double mine = power(p), theirs = power(other);
		return mine * mine / (mine * mine + theirs * theirs);
	}

	/** How much their life is worth to them, 0 to 1: once a death is the end they fight only when they must, until there's no room left to avoid one another. */
	static double careful(MatchRunner runner) {
		var match = runner.match();
		if (match.comingBack() || match.closed()) return 0;
		return Math.clamp(1.35 - (match.closing() - match.rules().shrinkStart()) / (double) Math.max(1, match.rules().shrinkEnd() - match.rules().shrinkStart()), 0, 1);
	}

	/** Once in a while, and whenever the last one is over. */
	static void choose(Bot b, MatchRunner runner, int tick) {
		var p = b.player;
		var f = HeroMoves.fighter(p);
		if (f == null) return;
		b.barred.values().removeIf(until -> until < tick);
		var now = b.goal;
		if (now != null && tick > now.until) {
			b.barred.put(now.key(), tick + LATER);
			now = null;
		}
		var life = runner.life();
		double health = Combat.health(p) / Combat.most(p), minutes = runner.sinceGo() / (60.0 * Match.SECOND);
		// The border first: from outside, or from where it will have been before long.
		double inside = runner.inside(p.getX(), p.getZ(), 0), soon = runner.inside(p.getX(), p.getZ(), 25);
		if (inside < 3 || soon < 4 || now != null && now.kind == Kind.INSIDE && Math.min(inside, soon) < 12) {
			if (now == null || now.kind != Kind.INSIDE || runner.inside(now.at.x, now.at.z, 25) < 4) b.goal = inside(b, runner, tick);
			return;
		}
		if (f.has(dev.deadcraft.fight.Effect.LADEN)) {
			var to = life.urn() == null ? null : life.urn().dropoff();
			if (to != null) {
				b.goal = new Goal(Kind.BRING, 0, null, to, 1e6, tick + 120 * Match.SECOND);
				return;
			}
		}
		if (now != null && now.kind == Kind.FLEE && tick < now.until && p.position().distanceTo(now.at) > 3) return;

		var all = new ArrayList<Goal>();
		double souls = Combat.souls(p) >= Arms.souls(Arms.LEVEL_MOST) ? PLENTY : 1, item = Carried.of(p).size() < Carried.MOST ? ITEM : BETTER, dps = dps(p, f);
		int level = Combat.level(p);
		for (var s : runner.props().all()) {
			double worth = s.machine() ? item * 1.35 + MatchRunner.MACHINE_SOULS * souls : SUPPLY + MatchRunner.STATUE_SOULS * souls;
			add(all, b, runner, tick, s.machine() ? Kind.MACHINE : Kind.STATUE, s.id(), null, s.front(), worth, s.machine() ? 4 : 1, s.machine() ? 0 : SHOOTS);
		}
		var camps = life.camps();
		if (camps != null) for (int i = 0; i < camps.count(); i++) {
			double far = travel(p, camps.middle(i)), all1 = camps.health(i, (int) (far * Match.SECOND));
			// Not one that's too much for them as they are.
			if (all1 <= 0 || health < 0.45 || all1 > 600 && health < 0.6 || all1 > 1500 && level < 4) continue;
			add(all, b, runner, tick, Kind.CAMP, i, null, camps.middle(i), camps.souls(i, (int) (far * Match.SECOND)) * souls + gain(p, camps.piece(i)), all1 / dps, camps.radius(i));
		}
		if (life.pickups() != null) for (var one : life.pickups().all())
			add(all, b, runner, tick, Kind.PICKUP, one.at().hashCode(), null, one.at(), one.kind() == Pickups.Kind.HEALTH ? 40 + 500 * (1 - health) : 70, 0, 0);
		for (var thing : p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(LOOKS, 8, LOOKS))) {
			var gear = Gears.of(thing.getItem());
			double worth = gear != null ? gain(p, gear) : DeadlockItems.of(thing.getItem()) != null ? 0 : SUPPLY;
			if (worth > 0) add(all, b, runner, tick, Kind.THING, thing.getId(), null, thing.position(), worth, 0, 0);
		}
		if (life.animals() != null) for (var one : life.animals().all()) {
			boolean frog = one.kind() == Animals.Kind.FROG;
			if (travel(p, one.at()) > NOT_FAR || (frog ? Animals.frogs(p) >= Animals.MOST : Lasting.has(p, one.kind().key()))) continue;
			add(all, b, runner, tick, Kind.ANIMAL, one.which(), null, one.at(), frog ? FROG : ANIMAL, one.kind().health / dps, 9);
		}
		var bosses = life.bosses();
		if (bosses != null) for (int i = 0; i < bosses.all().size(); i++) {
			var boss = bosses.all().get(i);
			if (!boss.here() || level + (life.now - boss.came) / (60 * Match.SECOND) < BOSS_LEVEL || health < 0.45) continue;
			// Whoever is at it already does a part of it; and nothing goes on until it's dead, so others will come.
			long there = life.heroes.stream().filter(o -> o != p && boss.within(o)).count();
			double with = Math.max(there, COME_TOO * (life.heroes.size() - 1)), worth = boss.souls() * souls + 2.2 * item + FOR_GOOD + 150 * there;
			double takes = Math.max(0, travel(p, boss.middle) - boss.half / PACE), does = boss.toGo() / (dps * (1 + HELPS * with));
			add(all, b, runner, tick, Kind.BOSS, i, null, boss.middle, worth * (1 + minutes / 15) * (1 + (life.now - boss.came) / (double) BOSS_WAITS) * (takes + does + BESIDES) / (takes + Math.min(does, BOSS_COUNTS) + BESIDES), does, boss.half);
		}
		var bother = life.followers() == null ? null : life.followers().nearest(p, BOTHERS);
		if (bother != null) add(all, b, runner, tick, Kind.FOLLOWER, bother.getId(), null, bother.position(), Followers.souls(life.now) * souls + RID, bother.getHealth() * 10 / dps, 9);
		var urn = life.urn();
		if (urn != null && urn.lies() != null && urn.dropoff() != null) add(all, b, runner, tick, Kind.URN, 0, null, urn.lies(), 700 * souls + 1.3 * item, travel(urn.dropoff(), urn.lies()), 0);
		if (runner.match().fighting()) for (UUID id : runner.match().alive()) {
			var other = p.level().getServer().getPlayerList().getPlayer(id);
			if (other == null || other == p || !runner.match().isAlive(id) || runner.safe(id)) continue;
			boolean carries = urn != null && urn.carrier() == other;
			double odds = odds(p, other), worth = (MatchRunner.KILL_SOULS + MatchRunner.FALL_COSTS * Combat.souls(other)) * souls + item + (carries ? 700 : 0);
			// Later there's less else to do, and in the end nothing.
			worth *= odds * (0.45 + 0.05 * minutes) * (1 - 0.9 * careful(runner)) * (health < 0.4 && odds < 0.5 ? 0.2 : 1);
			add(all, b, runner, tick, Kind.HUNT, 0, id, other.position(), worth, carries ? 5 : 14, 12);
		}
		Goal best = null;
		double keep = tick - b.decided < NEW ? KEEP_NEW : KEEP;
		for (var g : all) if (best == null || g.worth * (g.same(now) ? keep : 1) > best.worth * (best.same(now) ? keep : 1)) best = g;
		if (best != null && !best.same(b.goal)) b.decided = tick;
		if (best != null && best.same(now)) best = new Goal(best.kind, best.which, best.whom, best.at, best.worth, now.until);
		if (best == null) b.barred.clear();
		b.goal = best != null ? best : elsewhere(b, runner, tick);
	}

	/** With nothing to be had: to some other part of the map, or they'd stand about until something comes back. */
	private static Goal elsewhere(Bot b, MatchRunner runner, int tick) {
		var places = new ArrayList<Vec3>();
		for (var kind : List.of("crate", "pickup")) for (var at : runner.arena().layout().places(kind)) places.add(runner.life().at(at));
		places.removeIf(at -> at.distanceTo(b.player.position()) < 25 || runner.inside(at.x, at.z, travel(b.player, at) + 20) < 8);
		return places.isEmpty() ? inside(b, runner, tick) : new Goal(Kind.INSIDE, 1, null, places.get(b.random.nextInt(places.size())), 0, tick + 20 * Match.SECOND);
	}

	/** Whether they've found that there's no way to that one. */
	static boolean unreachable(Bot b, UUID whom) {
		return b.barred.containsKey(new Goal(Kind.HUNT, 0, whom, Vec3.ZERO, 0, 0).key());
	}

	private static double travel(Vec3 from, Vec3 to) {
		return Math.hypot(to.x - from.x, to.z - from.z) * 1.2 / PACE;
	}

	/** {@code worth}: souls; {@code does}: seconds it takes there; {@code near}: blocks from which it can be begun. */
	private static void add(List<Goal> all, Bot b, MatchRunner runner, int tick, Kind kind, int which, UUID whom, Vec3 at, double worth, double does, double near) {
		double takes = Math.max(0, travel(b.player, at) - near / PACE);
		// Not where the border will be by then, or before they're away again.
		if (runner.inside(at.x, at.z, takes + does + 12) < 5) return;
		var g = new Goal(kind, which, whom, at, worth / (takes + does + BESIDES), tick + (int) ((takes * 2.5 + does * 2 + 20) * Match.SECOND));
		if (!b.barred.containsKey(g.key())) all.add(g);
	}

	/** Somewhere that stays inside for a good while: towards where it closes. */
	private static Goal inside(Bot b, MatchRunner runner, int tick) {
		var p = b.player;
		var last = runner.lastCircle();
		var border = p.level().getWorldBorder();
		double x = last == null ? border.getCenterX() : last.x(), z = last == null ? border.getCenterZ() : last.z();
		double dx = x - p.getX(), dz = z - p.getZ(), far = Math.hypot(dx, dz), y = p.getY();
		// Only as far as it takes, and a little to one side, or all of them would meet in one spot.
		for (double share = 0.15; share < 1; share += 0.05) {
			double tx = p.getX() + dx * share, tz = p.getZ() + dz * share;
			if (runner.inside(tx, tz, 25 + far * share / PACE) < 14) continue;
			x = tx;
			z = tz;
			break;
		}
		x += (b.random.nextDouble() - 0.5) * 8;
		z += (b.random.nextDouble() - 0.5) * 8;
		// Somewhere to stand there: as high as they are now, or else in the street, or on the roof.
		var origin = runner.arena().origin();
		for (int i = 0; i < 12; i++) {
			double tx = x + (i == 0 ? 0 : b.random.nextGaussian() * 5), tz = z + (i == 0 ? 0 : b.random.nextGaussian() * 5);
			if (runner.inside(tx, tz, 25) < 5) continue;
			for (double h : new double[] {y, origin.getY(), origin.getY() + 6, origin.getY() + 12, runner.arena().level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(tx), (int) Math.floor(tz))}) {
				var s = Bots.paths().spot(tx, h, tz);
				if (s != null && Math.abs(s.floor() - h) < 1.3) return new Goal(Kind.INSIDE, 0, null, new Vec3(s.x() + 0.5, s.floor(), s.z() + 0.5), 1e6, tick + 30 * Match.SECOND);
			}
		}
		return new Goal(Kind.INSIDE, 0, null, new Vec3(x, y, z), 1e6, tick + 5 * Match.SECOND);
	}

	/** Away from someone: to a place that's much nearer to them than to whoever is after them. */
	static Goal flee(Bot b, MatchRunner runner, ServerPlayer from, int tick) {
		var p = b.player;
		var places = new ArrayList<Vec3>();
		if (runner.life().pickups() != null) for (var one : runner.life().pickups().all()) if (one.kind() == Pickups.Kind.HEALTH) places.add(one.at());
		int healing = places.size();
		for (var s : runner.props().all()) places.add(s.front());
		for (var kind : List.of("crate", "pickup")) for (var at : runner.arena().layout().places(kind)) places.add(runner.life().at(at));
		Vec3 best = null;
		double most = -1e9;
		for (int i = 0; i < places.size(); i++) {
			var at = places.get(i);
			double mine = at.distanceTo(p.position()), theirs = at.distanceTo(from.position());
			if (mine < 12 || mine > 75 || theirs < mine || runner.inside(at.x, at.z, mine / PACE + 20) < 8) continue;
			double how = Math.min(theirs - mine, 25) + Math.min(theirs, 50) * 0.5 + (i < healing ? 35 : 0) + b.random.nextDouble() * 8;
			if (how <= most) continue;
			most = how;
			best = at;
		}
		return best == null ? null : new Goal(Kind.FLEE, 0, null, best, 1e6, tick + 9 * Match.SECOND);
	}

	/** Not that one again for a while: they can't get there. */
	static void bar(Bot b, int tick) {
		if (b.goal != null) b.barred.put(b.goal.key(), tick + LATER);
		b.goal = null;
	}

	/** Whether there's no more to be done there. */
	static boolean over(Bot b, MatchRunner runner) {
		var g = b.goal;
		if (g == null) return true;
		var p = b.player;
		var life = runner.life();
		return switch (g.kind) {
			case STATUE, MACHINE -> runner.props().all().stream().noneMatch(s -> s.id() == g.which);
			case CAMP -> life.camps() == null || life.camps().health(g.which, 0) <= 0;
			case BOSS -> life.bosses() == null || !life.bosses().all().get(g.which).here() || Combat.health(p) < 0.22 * Combat.most(p);
			case FOLLOWER -> follower(b, runner) == null;
			case URN -> life.urn() == null || life.urn().lies() == null || life.urn().lies().distanceTo(g.at) > 2;
			case BRING -> life.urn() == null || life.urn().carrier() != p;
			case THING -> p.level().getEntity(g.which) == null;
			case ANIMAL -> life.animals() == null || life.animals().seen(g.which) == null;
			case PICKUP, FLEE -> Math.hypot(p.getX() - g.at.x, p.getZ() - g.at.z) < 1;
			case INSIDE -> Math.hypot(p.getX() - g.at.x, p.getZ() - g.at.z) < 3;
			case HUNT -> !runner.match().isAlive(g.whom) || runner.safe(g.whom);
		};
	}

	/** The one they're after; null once it's gone. */
	private static Beast follower(Bot b, MatchRunner runner) {
		var followers = runner.life().followers();
		return followers == null ? null : followers.bodies().stream().filter(f -> f.getId() == b.goal.which).findFirst().orElse(null);
	}

	/** Whether they're after a boss, or both are at it, and that other mostly leaves them alone: then there's something better to do than to fight. */
	static boolean together(Bot b, MatchRunner runner, ServerPlayer other) {
		if (runner.life().bosses() == null) return false;
		var p = b.player;
		boolean at = false;
		for (var boss : runner.life().bosses().all()) at |= boss.here() && boss.within(p) && boss.within(other);
		return (at || b.goal != null && b.goal.kind == Kind.BOSS) && (p.getLastHurtByPlayer() != other || Combat.health(p) > PUTS_UP * Combat.most(p));
	}

	/** What to shoot at, or to hit, for what they're after; null when it isn't there yet. */
	static Mark mark(Bot b, MatchRunner runner, Shots eyes) {
		var g = b.goal;
		if (g == null) return null;
		var life = runner.life();
		return switch (g.kind) {
			case STATUE, MACHINE -> runner.props().all().stream().filter(s -> s.id() == g.which).findFirst().map(s -> new Mark(null, s.at().add(0, s.machine() ? 1.2 : 0.95, 0), 0.75, s.machine() ? s.state() : null)).orElse(null);
			case CAMP -> {
				LivingEntity best = null;
				double least = 1e9;
				for (var body : life.camps().bodies(g.which)) {
					// One that's in sight, and rather the same as before.
					double how = body.distanceTo(b.player) + (eyes.see(Spells.middle(body), 0) ? 0 : 40) - (b.mark != null && b.mark.thing == body ? 5 : 0);
					if (how >= least) continue;
					least = how;
					best = body;
				}
				yield best == null ? null : new Mark(best, Spells.middle(best), 0, null);
			}
			case ANIMAL -> {
				var seen = life.animals().seen(g.which);
				yield seen == null || seen.body() == null ? null : new Mark(seen.body(), Spells.middle(seen.body()), 0, null);
			}
			case BOSS -> {
				var body = life.bosses().all().get(g.which).body();
				yield body == null ? null : new Mark(body, Spells.middle(body), body.getBbWidth() / 2, null);
			}
			case FOLLOWER -> {
				var body = follower(b, runner);
				yield body == null ? null : new Mark(body, Spells.middle(body), 0, null);
			}
			default -> null;
		};
	}

	/** Something that isn't a player: {@code wide} blocks of the way to {@code at} may be its own. {@code machine}: it's to be hit, and at the right moment. */
	record Mark(Entity thing, Vec3 at, double wide, dev.deadcraft.server.match.Machine machine) {}

	interface Shots {
		/** Whether that can be seen, but for the last {@code wide} blocks. */
		boolean see(Vec3 at, double wide);
	}
}
