package dev.deadcraft.client;

import dev.deadcraft.client.fx.Effects;
import dev.deadcraft.client.fx.Way;
import dev.deadcraft.client.hero.HeroRenderer;
import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.fight.Skill;
import dev.deadcraft.fight.Shots.Point;
import dev.deadcraft.move.BlockSolids;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.net.Payloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * What fighting looks and sounds like here: everyone's shots, what the server says they hit, and everyone's health. Shots are drawn at
 * once and only as far as they'd get here; whether they hurt anyone is for the server to say ({@link Payloads.Struck}).
 */
public final class Fights {
	/** A number over whoever was hit: hits soon after one another add up in it. */
	static final class Number {
		final int entity;
		Vec3 at;
		double damage, since, last;
		int how;

		Number(int entity) {
			this.entity = entity;
		}
	}

	record Harm(double at, float damage, Vec3 from) {}

	static final double ADDS_UP_S = 0.5, NUMBER_S = 1.1, HARM_S = 1.5;
	private static final Map<Integer, Payloads.Vitals> vitals = new HashMap<>();
	static final List<Number> numbers = new ArrayList<>();
	static final List<Harm> harms = new ArrayList<>();
	/** When the last hit was, and what kind: for the cross on the crosshair. */
	static double hitAt = -99, killedAt = -99;
	static int hitHow;
	/** For the scripted runs. */
	static int shotsDrawn, struck, harmed;
	static double dealt;
	/** What this player's own shots should do by what they were seen to hit, and what the server says they did. */
	static double seemed, shot;
	private static double lastShot = -99;

	private Fights() {}

	static double now() {
		return System.nanoTime() / 1e9;
	}

	static void clear() {
		vitals.clear();
		numbers.clear();
		harms.clear();
		flying.clear();
		bounced.clear();
		Shows.clear();
		Marks.clear();
	}

	static void vitals(Payloads.Vitals v) {
		vitals.put(v.entity(), v);
	}

	static Payloads.Vitals vitals(int entity) {
		return vitals.get(entity);
	}

	static void struck(Payloads.Struck s) {
		double now = now();
		struck++;
		dealt += s.damage();
		if ((s.how() & (Payloads.Struck.MELEE | Payloads.Struck.ABILITY)) == 0) shot += s.damage();
		Number to = null;
		for (var n : numbers) if (n.entity == s.entity() && now - n.last < ADDS_UP_S) to = n;
		if (to == null) {
			numbers.add(to = new Number(s.entity()));
			to.since = now;
		}
		to.last = now;
		to.damage += s.damage();
		to.how |= s.how();
		to.at = new Vec3(s.x(), s.y(), s.z());
		hitAt = now;
		hitHow = s.how();
		if ((s.how() & Payloads.Struck.PARRIED) != 0) return;
		boolean heavy = s.damage() > 60;
		if ((s.how() & Payloads.Struck.MELEE) != 0) MoveSounds.MINE.shared(heavy ? "melee_hit_heavy" : "melee_hit");
		else MoveSounds.MINE.shared((s.how() & Payloads.Struck.HEAD) != 0 ? "bullet_hit_large" : "bullet_hit");
		if ((s.how() & Payloads.Struck.KILLED) != 0) {
			killedAt = now;
			MoveSounds.MINE.shared("last_hit");
		}
	}

	static void harmed(Payloads.Harmed h) {
		harmed++;
		harms.add(new Harm(now(), h.damage(), new Vec3(h.x(), h.y(), h.z())));
		if ((h.how() & Payloads.Struck.PARRIED) != 0) MoveSounds.MINE.shared("parry_won");
		else if ((h.how() & Payloads.Struck.MELEE) != 0) MoveSounds.MINE.shared("melee_hit");
	}

	/** Every frame, once everyone is where it shows them. */
	public static void frame() {
		fly();
		double now = now();
		numbers.removeIf(n -> now - n.last > NUMBER_S);
		harms.removeIf(h -> now - h.at > HARM_S);
	}

	/** One of the player's own steps has just been made, for the first time. */
	static void mine(HeroMove hero, Fighter fighter, Press press) {
		int h = fighter.happened;
		if (h == 0) return;
		var mc = Minecraft.getInstance();
		animate(fighter.arms.hero(), h, (name) -> HeroRenderer.ability(name, Double.NaN), HeroRenderer::shot);
		double now = now();
		MoveSounds.MINE.fight(h, now - lastShot > 0.5, hero.grounded);
		if ((h & Fighter.FIRED) == 0) return;
		lastShot = now;
		var solids = new BlockSolids(mc.level);
		var from = Shots.from(hero, press.yaw(), solids);
		draw(fighter.arms, from, press.aimYaw(), press.aimPitch(), fighter.shotSpread, fighter.seed(), fighter.shots, Effects.attachmentWorld(HeroRenderer.data().muzzle()), mc.player.getId(), true);
	}

	/** Someone else did that, there and then. */
	static void theirs(int entity, String hero, Payloads.Sight s, int session, MoveSounds sounds, boolean first) {
		var a = s.act();
		if (a.happened() == 0) return;
		sounds.fight(a.happened(), first, s.grounded());
		if ((a.happened() & Fighter.FIRED) == 0) return;
		var solids = new BlockSolids(Minecraft.getInstance().level);
		var from = Shots.from(s.x(), s.y(), s.z(), s.crouched(), s.mode() == HeroMove.Mode.SLIDE.ordinal(), s.yaw(), solids);
		draw(Arms.of(hero), from, a.aimYaw(), a.aimPitch(), a.spread(), session, a.shot(), null, entity, false);
	}

	interface Animation {
		void play(String name);
	}

	/** What the hero's body does for it. */
	static void animate(String hero, int happened, Animation to, Runnable shot) {
		var skills = Skill.of(hero);
		for (int i = 0; i < 4; i++) if ((happened & Fighter.BEGAN << i) != 0 && skills[i] != null) to.play(skills[i].id);
		if ((happened & Fighter.FIRED) != 0) shot.run();
		if ((happened & Fighter.SWUNG) != 0) to.play("melee_light");
		if ((happened & Fighter.HITS_HEAVY) != 0) to.play("melee_heavy");
		if ((happened & Fighter.PARRIES) != 0) to.play("parry");
	}

	/** Every bullet of a shot, as far as it gets here. */
	private static void draw(Arms arms, Point from, float yaw, float pitch, double spread, int seed, int shot, Vec3 muzzle, int shooter, boolean mine) {
		shotsDrawn++;
		boolean first = true;
		for (var way : Shots.ways(arms.gun(), yaw, pitch, spread, seed, shot)) {
			fly(arms, new Shots.Bullet(arms.gun(), from, new Point(way.x() * arms.gun().speed(), way.y() * arms.gun().speed(), way.z() * arms.gun().speed())), first ? muzzle : null, first, shooter, -1, mine);
			first = false;
		}
	}

	private static void fly(Arms arms, Shots.Bullet b, Vec3 muzzle, boolean flash, int shooter, int not, boolean mine) {
		var f = new Flying(arms, b, shooter, not, mine, new Way(GunAim.blocks(b.at), HeroMove.STEP), now(), new HashMap<>());
		for (var o : Others.bodies()) f.saw.put(o.entity(), o.step());
		boolean over = f.on();
		Effects.bullet(arms.hero(), mine, f.way, muzzle, flash);
		if (!over) flying.add(f);
	}

	private static final List<Flying> flying = new ArrayList<>();
	/** Bounces of the bullets just gone through. */
	private static final List<Runnable> bounced = new ArrayList<>();

	private static void fly() {
		flying.removeIf(Flying::on);
		var now = List.copyOf(bounced);
		bounced.clear();
		now.forEach(Runnable::run);
	}

	/**
	 * A bullet in the air. It meets the others where they're shown when it gets there, as the server has it: Celeste's take a third of a
	 * second for ten blocks, and whoever she shoots at doesn't wait for them.
	 */
	private record Flying(Arms arms, Shots.Bullet b, int shooter, int not, boolean mine, Way way, double fired, Map<Integer, Double> saw) {
		/** As far as it has got by now, and a step further, to draw it on its way there. Whether that's the end of it. */
		boolean on() {
			var level = Minecraft.getInstance().level;
			if (level == null) return true;
			var solids = new BlockSolids(level);
			while (!b.spent()) {
				if (b.age > now() - fired + HeroMove.STEP / 2) return false;
				if (step(solids)) return true;
			}
			way.end(null);
			return true;
		}

		/** Whether it met something. */
		private boolean step(BlockSolids solids) {
			var next = b.next();
			double stop = Shots.ray(solids, b.at, next), does = 0;
			int met = -1;
			var bodies = Others.bodies();
			// From where they were shown when it was fired, as many of their steps on as it has flown: the server counts it like that.
			double flown = b.age / HeroMove.STEP + 1;
			for (var o : bodies) {
				if (o.entity() == shooter || o.entity() == not) continue;
				var hit = Shots.hit(o.at(saw.getOrDefault(o.entity(), Double.NaN) + flown), o.arms(), b.at, next, b.gun.radius());
				if (hit == null || hit.t() >= stop) continue;
				stop = hit.t();
				met = o.entity();
				does = b.gun.damage(b.flown + next.minus(b.at).length() * stop, 1) * (hit.head() ? Arms.headShot(arms, o.arms()) : 1) * (not == -1 || b.gun.bounce() == null ? 1 : b.gun.bounce().damage());
			}
			var to = stop <= 1 ? b.at.plus(next.minus(b.at), stop) : next;
			var along = next.minus(b.at).one();
			b.move(to);
			way.add(GunAim.blocks(to));
			if (stop > 1) return false;
			if (mine) seemed += does;
			Point side = met < 0 ? Shots.side(solids, to, along) : null, out = side != null ? side : new Point(-along.x(), -along.y(), -along.z());
			way.end(new Vec3(out.x(), out.y(), out.z()));
			if (b.gun.bounce() == null || not != -1) return true;
			var others = new ArrayList<Point>();
			for (var o : bodies) if (o.entity() != shooter && o.entity() != met) others.add(o.body().middle(o.arms()));
			var start = side == null ? to : to.plus(side, 2);
			var on = Shots.bounce(b.gun.bounce(), start, along, side, others, solids);
			if (on != null) {
				double speed = b.gun.speed() * Math.max(b.gun.bounce().keep(), on.dot(along));
				var then = new Shots.Bullet(b.gun, start, new Point(on.x() * speed, on.y() * speed, on.z() * speed));
				int struck = met < 0 ? -2 : met;
				bounced.add(() -> fly(arms, then, null, false, shooter, struck, mine));
			}
			return true;
		}
	}
}
