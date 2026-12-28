package dev.deadcraft.server;

import dev.deadcraft.server.Combat.Kind;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Match;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Camps of ordinary Minecraft mobs, in three strengths. They wait at their place, go for whoever comes near, turn back and heal when that one
 * is out of their radius, and are there again some minutes after the last of them fell. Health and souls are those of Deadlock's own three
 * strengths (142, 354 and 1246; 43, 85 and 189, and 1.5% more each minute).
 */
final class Camps {
	/** After the last one fell. */
	static final int BACK = MapLife.minutes(4);
	private static final double RADIUS = 10, MORE_A_MINUTE = 0.015;
	/** They're only in the world while a hero is this near, and until they're this far: more than the night lets anyone see. */
	private static final double THERE = 72, GONE = 88;
	/** Let go of someone this far out of the radius; and how far up or down they notice anyone. */
	private static final double LOSES = 3, UP = 7;
	/** On their way back: health a second, as a share; and after so many ticks they're simply there. */
	private static final double HEALS = 0.25;
	private static final int LOST = 8 * Match.SECOND;
	/** From the swing to the blow: time to step back. */
	private static final int WINDS_UP = 7;

	/** Deadlock's souls for each, times that: a match has nobody else to farm, and is half as long. */
	static final double MORE_SOULS = 2;

	/** {@code reach}: blocks, from body to body. {@code from}: shoots from there; 0 for one that doesn't. {@code every}: ticks between blows. */
	private record Sort(EntityType<?> looks, net.minecraft.world.item.Item holds, double health, int souls, double damage, int every, double speed, double from, double scale, Beast.Voice voice) {}

	private static final Beast.Voice ZOMBIE = new Beast.Voice(SoundEvents.ZOMBIE_AMBIENT, SoundEvents.ZOMBIE_HURT, SoundEvents.ZOMBIE_DEATH), STRAY = new Beast.Voice(SoundEvents.STRAY_AMBIENT, SoundEvents.STRAY_HURT, SoundEvents.STRAY_DEATH),
		SPIDER = new Beast.Voice(SoundEvents.SPIDER_AMBIENT, SoundEvents.SPIDER_HURT, SoundEvents.SPIDER_DEATH), WITHERED = new Beast.Voice(SoundEvents.WITHER_SKELETON_AMBIENT, SoundEvents.WITHER_SKELETON_HURT, SoundEvents.WITHER_SKELETON_DEATH);
	private static final Sort WEAK = new Sort(EntityTypes.ZOMBIE, null, 142, 43, 20, 26, 0.27, 0, 1, ZOMBIE), ARCHER = new Sort(EntityTypes.STRAY, Items.BOW, 354, 85, 18, 40, 0.25, 9, 1, STRAY),
		CRAWLER = new Sort(EntityTypes.SPIDER, null, 354, 85, 20, 24, 0.36, 0, 1, SPIDER), GIANT = new Sort(EntityTypes.WITHER_SKELETON, Items.STONE_SWORD, 1246, 189, 45, 36, 0.29, 0, 1.25, WITHERED),
		HUNTER = new Sort(EntityTypes.WITHER_SKELETON, Items.BOW, 1246, 189, 30, 44, 0.25, 11, 1.15, WITHERED);
	private static final List<List<Sort>> STRENGTHS = List.of(List.of(WEAK, WEAK, WEAK), List.of(ARCHER, CRAWLER, ARCHER), List.of(GIANT, HUNTER));

	private final MapLife life;
	private final List<Camp> camps = new ArrayList<>();

	Camps(MapLife life, List<Place> places) {
		this.life = life;
		places.forEach(this::add);
	}

	void add(Place p) {
		camps.add(new Camp(p, camps.size()));
	}

	void tick() {
		for (var c : camps) c.tick();
	}

	private final class Camp {
		final Vec3 middle;
		final double radius;
		final AABB ground;
		final List<One> all = new ArrayList<>();
		/** So they don't all look around in the same tick. */
		final int turn;
		ServerPlayer target;
		int fell = -1;

		Camp(Place p, int n) {
			middle = life.at(p);
			radius = p.number("radius", RADIUS);
			ground = new AABB(middle, middle).inflate(radius, 0, radius).setMaxY(middle.y + UP);
			turn = n % 10;
			var sorts = STRENGTHS.get(Math.clamp((int) p.number("strength", 1), 1, 3) - 1);
			for (int i = 0; i < sorts.size(); i++) {
				double a = Math.toRadians(p.yaw() + 360.0 * i / sorts.size()), far = Math.min(2, radius / 2);
				all.add(new One(this, sorts.get(i), middle.add(-Math.sin(a) * far, 0, Math.cos(a) * far)));
			}
		}

		void tick() {
			if (life.now % 10 != turn) return;
			// Together again, also if only some of them fell and nobody came for the rest.
			if (fell >= 0 && life.now - fell >= BACK && target == null) {
				fell = -1;
				for (var one : all) if (one.fallen) {
					one.fallen = false;
					one.health = 1;
				}
			}
			boolean near = life.near(middle, all.stream().anyMatch(o -> o.body != null) ? GONE : THERE);
			for (var one : all) one.there(near && !one.fallen);
			// Nobody is after anyone who waits there for them to come back.
			target = near && all.stream().anyMatch(o -> !o.fallen) ? whom() : null;
		}

		/** Whoever they're after already, or the nearest they see. */
		private ServerPlayer whom() {
			if (target != null && life.heroes.contains(target) && far(target) <= radius + LOSES && Stealth.seen(target, middle)) return target;
			ServerPlayer best = null;
			for (var p : life.heroes) if (far(p) <= radius && Stealth.seen(p, middle) && (best == null || far(p) < far(best)) && sees(p)) best = p;
			return best;
		}

		/** Along the ground; out of reach if they're well above or below. */
		private double far(ServerPlayer p) {
			return Math.abs(p.getY() - middle.y) > UP ? 999 : Math.hypot(p.getX() - middle.x, p.getZ() - middle.z);
		}

		private boolean sees(ServerPlayer p) {
			for (var one : all) if (one.body != null && Spells.sees(life.level, one.body.getEyePosition(), p)) return true;
			return false;
		}
	}

	private final class One implements Beast.Mind {
		final Camp camp;
		final Sort sort;
		final Vec3 home;
		Beast body;
		boolean fallen;
		/** As a share, for when it's back in the world. */
		double health = 1;
		int next, strikes = -1, back, path;

		One(Camp camp, Sort sort, Vec3 home) {
			this.camp = camp;
			this.sort = sort;
			this.home = home;
		}

		/** Hurt ones that nobody is near any more are whole when someone comes back. */
		void there(boolean there) {
			if (body != null && body.isRemoved()) body = null;
			if (there == (body != null)) return;
			if (!there) {
				if (!body.isAlive()) return;
				body.discard();
				body = null;
				health = 1;
				return;
			}
			body = new Beast(sort.looks, life.level, this, sort.voice, camp.ground, false, sort.health / 10);
			body.setHealth((float) (body.getMaxHealth() * health));
			body.speed(sort.speed);
			if (sort.scale != 1) body.getAttribute(Attributes.SCALE).setBaseValue(sort.scale);
			if (sort.holds != null) body.holds(new ItemStack(sort.holds));
			var at = life.level.noCollision(body, body.getDimensions(body.getPose()).makeBoundingBox(home)) ? home : camp.middle;
			float yaw = (float) Math.toDegrees(Math.atan2(camp.middle.x - at.x, at.z - camp.middle.z)) + 180;
			body.snapTo(at, yaw, 0);
			body.setYHeadRot(yaw);
			strikes = -1;
			life.add(body);
		}

		@Override
		public float takes(Beast beast, ServerPlayer by, float amount) {
			// Whoever shoots them from where they can see them is found.
			if (camp.target == null && life.heroes.contains(by) && camp.far(by) <= camp.radius + LOSES) camp.target = by;
			return amount;
		}

		@Override
		public void died(Beast beast, ServerPlayer by) {
			fallen = true;
			camp.fell = life.now;
			if (by != null) Combat.souls(by, (int) Math.round(MORE_SOULS * sort.souls * (1 + MORE_A_MINUTE * life.now / (60.0 * Match.SECOND))));
		}

		@Override
		public void tick(Beast b) {
			if (b.stunned()) {
				strikes = -1;
				b.getNavigation().stop();
				return;
			}
			var target = camp.target;
			if (target == null || !target.isAlive()) {
				home(b);
				return;
			}
			back = 0;
			b.setAggressive(true);
			b.getLookControl().setLookAt(target, 30, 30);
			double far = b.distanceTo(target);
			if (sort.from > 0) shoots(b, target, far);
			else fights(b, target, far);
		}

		private void fights(Beast b, ServerPlayer target, double far) {
			double reach = 1.5 + b.getBbWidth() / 2;
			boolean beside = far < reach && Math.abs(target.getY() - b.getY()) < 2.2;
			if (strikes >= 0 && --strikes < 0 && far < reach + 0.7 && Math.abs(target.getY() - b.getY()) < 2.5) {
				var f = HeroMoves.fighter(target);
				boolean parried = f != null && f.parrying();
				MapLife.hurt(target, sort.damage, Kind.MELEE, b.getEyePosition(), null);
				if (parried) Combat.effect(b, dev.deadcraft.fight.Effect.STUN, 1, dev.deadcraft.fight.Arms.PARRY_STUN);
			}
			if (beside && life.now >= next && strikes < 0) {
				b.swing();
				strikes = WINDS_UP;
				next = life.now + sort.every;
			}
			if (beside) b.getNavigation().stop();
			else go(b, target.position(), 1);
		}

		private void shoots(Beast b, ServerPlayer target, double far) {
			boolean sees = (life.now + b.getId()) % 5 != 0 || Spells.sees(life.level, b.getEyePosition(), target);
			if (!sees) next = Math.max(next, life.now + 8);
			if (far > sort.from || !sees) go(b, target.position(), 1);
			else if (far < sort.from / 2) go(b, b.position().add(MapLife.away(target.position(), b.position(), 4, 0)), 1);
			else b.getNavigation().stop();
			if (life.now < next || far > sort.from + 6 || !Spells.sees(life.level, b.getEyePosition(), target)) return;
			next = life.now + sort.every;
			var from = b.getEyePosition();
			// Not quite at them: whoever keeps moving is hit now and then.
			var way = Spells.middle(target).subtract(from).normalize().add(life.random.nextGaussian() * 0.03, life.random.nextGaussian() * 0.02, life.random.nextGaussian() * 0.03).normalize();
			life.sound(from, SoundEvents.SKELETON_SHOOT, 1, 0.9);
			life.add(new Bolt(EntityTypes.ARROW, life.level, from.add(way.scale(0.6)), way.scale(1.5), 25, 0.15, life.heroes, (hero, at) -> {
				if (hero != null) MapLife.hurt(hero, sort.damage, Kind.BULLET, from, null);
			}));
		}

		/** Their way is looked for again only now and then: it's the dear part. */
		private void go(Beast b, Vec3 to, double speed) {
			if (life.now < path && !b.getNavigation().isDone()) return;
			path = life.now + 8 + life.random.nextInt(5);
			var g = camp.ground;
			b.getNavigation().moveTo(Math.clamp(to.x, g.minX, g.maxX), to.y, Math.clamp(to.z, g.minZ, g.maxZ), speed);
		}

		private void home(Beast b) {
			strikes = -1;
			b.setAggressive(false);
			if (b.getHealth() < b.getMaxHealth()) b.setHealth((float) Math.min(b.getMaxHealth(), b.getHealth() + b.getMaxHealth() * HEALS / Match.SECOND));
			if (b.position().distanceTo(home) < 1.3 || b.position().distanceTo(camp.middle) < 1.3) {
				b.getNavigation().stop();
				back = 0;
				return;
			}
			go(b, home, 1.3);
			// Fallen off its roof, or behind something it can't get round.
			if (++back < LOST && b.getY() > camp.middle.y - UP) return;
			b.snapTo(camp.middle, b.getYRot(), 0);
			b.setDeltaMovement(Vec3.ZERO);
			back = 0;
		}
	}

	// ---- for bots and tests ------------------------------------------------------------------

	/** What's left of it, or will be there by then: ticks from now. */
	private List<One> left(int camp, int by) {
		var c = camps.get(camp);
		return c.fell >= 0 && life.now + by - c.fell >= BACK ? c.all : c.all.stream().filter(o -> !o.fallen).toList();
	}

	/** Souls for it, and heroes' damage it takes. */
	double souls(int camp, int by) {
		return MORE_SOULS * left(camp, by).stream().mapToDouble(o -> o.sort.souls).sum() * (1 + MORE_A_MINUTE * life.now / (60.0 * Match.SECOND));
	}

	double health(int camp, int by) {
		return left(camp, by).stream().mapToDouble(o -> o.sort.health).sum();
	}


	/** Those standing in that camp now. */
	List<Beast> bodies(int camp) {
		return camps.get(camp).all.stream().filter(o -> !o.fallen && o.body != null && o.body.isAlive()).map(o -> o.body).toList();
	}

	Vec3 middle(int camp) {
		return camps.get(camp).middle;
	}

	double radius(int camp) {
		return camps.get(camp).radius;
	}

	int count() {
		return camps.size();
	}
}
