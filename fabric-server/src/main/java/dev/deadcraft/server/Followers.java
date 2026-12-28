package dev.deadcraft.server;

import dev.deadcraft.server.Combat.Kind;
import dev.deadcraft.server.match.Match;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * While the boss of a stage lives, a few of its followers turn up near whoever is far from its square, go for them, and give souls. They're
 * gone with the boss, with whomever they came for, and when nobody has been near them for a while.
 */
final class Followers {
	/** Blocks outside the boss's square from which on they come. */
	static final double FAR = 60;
	/** At most so many at once for one hero, and on the whole map. */
	static final int EACH = 3, ALL = 12;
	/** Ticks between two visits, least and most; and until it's tried again when there was no place for them. */
	private static final int LEAST = 40 * Match.SECOND, MOST = 60 * Match.SECOND, AGAIN = 2 * Match.SECOND;
	/** How far off they turn up, blocks, how much higher or lower, and how many places are looked at for one of them. */
	private static final int NEAREST = 15, FURTHEST = 25, UP = 6, TRIES = 12;
	/** With nobody that near for so long they're gone. */
	private static final double NEAR = 32;
	private static final int ALONE = 60 * Match.SECOND;
	/** Those that shoot do it from there, blocks. */
	private static final double SHOOTS = 11;
	/** From the swing to the blow: time to step back. */
	private static final int WINDS_UP = 7;
	/** More souls each minute, as in the {@link Camps}. */
	private static final double MORE_A_MINUTE = 0.015;

	/** {@code head}: what it wears there, or null. {@code every}: ticks between blows. */
	private record Sort(EntityType<?> looks, Item holds, Item head, boolean shoots, double speed, int every, Beast.Voice voice) {}

	/** Of one boss: who comes, and what each of them has and does. */
	private record Band(double health, double damage, Sort... sorts) {}

	private static final Sort PILLAGER = new Sort(EntityTypes.PILLAGER, Items.CROSSBOW, null, true, 0.27, 50, new Beast.Voice(SoundEvents.PILLAGER_AMBIENT, SoundEvents.PILLAGER_HURT, SoundEvents.PILLAGER_DEATH)),
		VINDICATOR = new Sort(EntityTypes.VINDICATOR, Items.IRON_AXE, null, false, 0.32, 28, new Beast.Voice(SoundEvents.VINDICATOR_AMBIENT, SoundEvents.VINDICATOR_HURT, SoundEvents.VINDICATOR_DEATH)),
		// Sculk has grown over its eyes.
		BLIND = new Sort(EntityTypes.HUSK, null, Items.SCULK, false, 0.3, 26, new Beast.Voice(SoundEvents.HUSK_AMBIENT, SoundEvents.HUSK_HURT, SoundEvents.HUSK_DEATH)),
		SKELETON = new Sort(EntityTypes.WITHER_SKELETON, Items.STONE_SWORD, null, false, 0.32, 28, new Beast.Voice(SoundEvents.WITHER_SKELETON_AMBIENT, SoundEvents.WITHER_SKELETON_HURT, SoundEvents.WITHER_SKELETON_DEATH)),
		ENDERMAN = new Sort(EntityTypes.ENDERMAN, null, null, false, 0.36, 30, new Beast.Voice(SoundEvents.ENDERMAN_AMBIENT, SoundEvents.ENDERMAN_HURT, SoundEvents.ENDERMAN_DEATH)),
		ENDERMITE = new Sort(EntityTypes.ENDERMITE, null, null, false, 0.34, 22, new Beast.Voice(SoundEvents.ENDERMITE_AMBIENT, SoundEvents.ENDERMITE_HURT, SoundEvents.ENDERMITE_DEATH));
	/** A weak camp's have 142 health and hit for 20. One is dead in a few seconds, also for whoever has just got to the level that boss is for. */
	private static final Map<String, Band> BANDS = Map.of("captain", new Band(90, 14, PILLAGER, PILLAGER, VINDICATOR), "warden", new Band(130, 18, BLIND),
		"wither", new Band(180, 22, SKELETON), "dragon", new Band(230, 24, ENDERMAN, ENDERMAN, ENDERMITE));
	/** Of each, as from a weak camp's; the same for all. */
	private static final int SOULS = 43;

	private final MapLife life;
	private final List<One> all = new ArrayList<>();
	/** When the next ones come for whom. */
	private final Map<UUID, Integer> next = new HashMap<>();
	private Bosses.Boss of;
	private int came;

	Followers(MapLife life) {
		this.life = life;
	}

	void tick() {
		all.removeIf(o -> o.body.isRemoved() || !o.body.isAlive());
		var boss = life.stages().boss();
		if (boss != of) {
			of = boss;
			all.forEach(One::gone);
			next.clear();
		}
		if (boss == null || !BANDS.containsKey(boss.key)) return;
		for (var o : List.copyOf(all)) if (!life.heroes.contains(o.whom) || life.now - o.near > ALONE) o.gone();
		if (life.now % 10 != 0) return;
		for (var p : life.heroes) {
			int at = next.computeIfAbsent(p.getUUID(), id -> life.now + LEAST / 4 + life.random.nextInt(LEAST / 4));
			if (life.now < at || !far(p, boss)) continue;
			int room = Math.min(EACH - (int) all.stream().filter(o -> o.whom == p && o.body.isAlive()).count(), ALL - (int) all.stream().filter(o -> o.body.isAlive()).count());
			int n = Math.min(room, 1 + life.random.nextInt(EACH)), before = came;
			for (int i = 0; i < n; i++) come(p, BANDS.get(boss.key));
			next.put(p.getUUID(), life.now + (n > 0 && came == before ? AGAIN : LEAST + life.random.nextInt(MOST - LEAST + 1)));
		}
	}

	private static boolean far(ServerPlayer p, Bosses.Boss boss) {
		return Math.hypot(Math.max(0, Math.abs(p.getX() - boss.middle.x) - boss.half), Math.max(0, Math.abs(p.getZ() - boss.middle.z) - boss.half)) > FAR;
	}

	/** One more, if there's a place for it. */
	private void come(ServerPlayer p, Band band) {
		var sort = band.sorts[life.random.nextInt(band.sorts.length)];
		var map = life.arena.layout();
		var from = Vec3.atLowerCornerOf(life.arena.at(map.from()));
		var one = new One(p, sort, band);
		one.body = new Beast(sort.looks, life.level, one, sort.voice, new AABB(from, Vec3.atLowerCornerOf(life.arena.at(map.to()))), false, band.health / 10);
		one.body.speed(sort.speed);
		// As far as it looks for a way.
		one.body.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(FURTHEST + 15);
		if (sort.holds != null) one.body.holds(new ItemStack(sort.holds));
		if (sort.head != null) one.body.setItemSlot(EquipmentSlot.HEAD, new ItemStack(sort.head));
		for (int i = 0; i < TRIES; i++) {
			double a = life.random.nextDouble() * 2 * Math.PI, far = NEAREST + life.random.nextDouble() * (FURTHEST - NEAREST);
			var at = ground(p.getX() + Math.cos(a) * far, p.getY(), p.getZ() + Math.sin(a) * far);
			if (at == null || !allowed(at) || !life.level.isPositionEntityTicking(BlockPos.containing(at)) || seen(at.add(0, one.body.getBbHeight() * 0.7, 0))) continue;
			float yaw = (float) Math.toDegrees(Math.atan2(at.x - p.getX(), p.getZ() - at.z));
			one.body.snapTo(at, yaw, 0);
			one.body.setYHeadRot(yaw);
			if (!life.level.noCollision(one.body)) continue;
			// It isn't in the world yet, and has to stand somewhere to look for a way.
			one.body.setOnGround(true);
			var way = one.body.getNavigation().createPath(p.blockPosition(), 1);
			if (way == null || !way.canReach()) continue;
			all.add(one);
			came++;
			life.add(one.body);
			return;
		}
	}

	/** Something to stand on there, about that high, with room above it; the nearest in height, or null. */
	private Vec3 ground(double x, double y, double z) {
		var at = BlockPos.containing(x, y, z);
		for (int k = 0; k <= 2 * UP; k++) {
			var here = at.above(k % 2 == 0 ? -k / 2 : (k + 1) / 2);
			var under = life.level.getBlockState(here.below());
			if (under.isFaceSturdy(life.level, here.below(), net.minecraft.core.Direction.UP) && under.getFluidState().isEmpty() && life.level.getBlockState(here).isAir() && life.level.getBlockState(here.above()).isAir())
				return Vec3.atBottomCenterOf(here);
		}
		return null;
	}

	/** Neither in a camp or a boss's square, nor at the border or beyond it. */
	private boolean allowed(Vec3 at) {
		return !life.runner.dangerous(at) && life.runner.inside(at.x, at.z, 0) > 2;
	}

	private boolean seen(Vec3 at) {
		for (var p : life.heroes) if (p.distanceToSqr(at) < 64 * 64 && Spells.sees(life.level, at, p)) return true;
		return false;
	}

	private final class One implements Beast.Mind {
		/** Whom it came for: it goes with them. */
		final ServerPlayer whom;
		final Sort sort;
		final Band band;
		Beast body;
		int near = life.now, next, strikes = -1, path;

		One(ServerPlayer whom, Sort sort, Band band) {
			this.whom = whom;
			this.sort = sort;
			this.band = band;
		}

		void gone() {
			if (body.isRemoved()) return;
			life.level.sendParticles(ParticleTypes.POOF, body.getX(), body.getY() + body.getBbHeight() / 2, body.getZ(), 12, 0.3, body.getBbHeight() / 4, 0.3, 0.02);
			body.discard();
		}

		@Override
		public float takes(Beast beast, ServerPlayer by, float amount) {
			near = life.now;
			return amount;
		}

		@Override
		public void died(Beast beast, ServerPlayer by) {
			if (by != null) Combat.souls(by, (int) Math.round(souls(life.now)));
		}

		/** Whoever is nearest; nobody it doesn't see for all that they're invisible, nor in a place that isn't its own. */
		private ServerPlayer target(Beast b) {
			ServerPlayer best = null;
			for (var p : life.heroes) {
				double far = p.distanceTo(b);
				if (far < NEAR) near = life.now;
				if (far < (p == whom ? FURTHEST + 15 : NEAR / 2) && Stealth.seen(p, b.position()) && (best == null || far < best.distanceTo(b)) && !life.runner.dangerous(p.position())) best = p;
			}
			return best;
		}

		@Override
		public void tick(Beast b) {
			var target = target(b);
			// Off the edge, or where the border has been.
			if (b.getY() < b.ground.minY || life.runner.inside(b.getX(), b.getZ(), 0) < 0) {
				gone();
				return;
			}
			if (b.stunned() || target == null || !target.isAlive()) {
				strikes = -1;
				b.setAggressive(false);
				b.getNavigation().stop();
				return;
			}
			b.setAggressive(true);
			b.getLookControl().setLookAt(target, 30, 30);
			if (sort.shoots) shoots(b, target, b.distanceTo(target));
			else fights(b, target, b.distanceTo(target));
		}

		private void fights(Beast b, ServerPlayer target, double far) {
			double reach = 1.5 + b.getBbWidth() / 2, up = Math.abs(target.getY() - b.getY());
			if (strikes >= 0 && --strikes < 0 && far < reach + 0.7 && up < 2.5) {
				var f = HeroMoves.fighter(target);
				boolean parried = f != null && f.parrying();
				MapLife.hurt(target, band.damage, Kind.MELEE, b.getEyePosition(), null);
				if (parried) Combat.effect(b, dev.deadcraft.fight.Effect.STUN, 1, dev.deadcraft.fight.Arms.PARRY_STUN);
			}
			boolean beside = far < reach && up < 2.2;
			if (beside && life.now >= next && strikes < 0) {
				b.swing();
				strikes = WINDS_UP;
				next = life.now + sort.every;
			}
			if (beside) b.getNavigation().stop();
			else go(b, target.position());
		}

		private void shoots(Beast b, ServerPlayer target, double far) {
			boolean sees = Spells.sees(life.level, b.getEyePosition(), target);
			if (far > SHOOTS || !sees) go(b, target.position());
			else b.getNavigation().stop();
			if (life.now < next || far > SHOOTS + 6 || !sees) return;
			// Not at once when they come round a corner.
			if (next < life.now - sort.every) {
				next = life.now + 10;
				return;
			}
			next = life.now + sort.every;
			var from = b.getEyePosition();
			var way = Spells.middle(target).subtract(from).normalize().add(life.random.nextGaussian() * 0.03, life.random.nextGaussian() * 0.02, life.random.nextGaussian() * 0.03).normalize();
			life.sound(from, SoundEvents.CROSSBOW_SHOOT, 0.8, 1);
			life.add(new Bolt(EntityTypes.ARROW, life.level, from.add(way.scale(0.6)), way.scale(1.5), 25, 0.15, life.heroes, (hero, at) -> {
				if (hero != null) MapLife.hurt(hero, band.damage, Kind.BULLET, from, null);
			}));
		}

		/** Their way is looked for again only now and then: it's the dear part. */
		private void go(Beast b, Vec3 to) {
			if (life.now < path && !b.getNavigation().isDone()) return;
			path = life.now + 10 + life.random.nextInt(6);
			b.getNavigation().moveTo(to.x, to.y, to.z, 1);
		}
	}

	// ---- for bots and tests ------------------------------------------------------------------

	/** Those there are now. */
	List<Beast> bodies() {
		return all.stream().map(o -> o.body).filter(b -> b.isAlive() && !b.isRemoved()).toList();
	}

	/** How many there have been in this match. */
	int came() {
		return came;
	}

	/** The nearest to them that's within so many blocks; null for none. */
	Beast nearest(ServerPlayer p, double blocks) {
		Beast best = null;
		for (var b : bodies()) if (b.distanceTo(p) < (best == null ? blocks : best.distanceTo(p))) best = b;
		return best;
	}

	/** What one gives, so many ticks into the match. */
	static double souls(int now) {
		return Camps.MORE_SOULS * SOULS * (1 + MORE_A_MINUTE * now / (60.0 * Match.SECOND));
	}

	/** The next ones come for everyone now. */
	void hurry() {
		life.heroes.forEach(p -> next.put(p.getUUID(), life.now));
	}
}
