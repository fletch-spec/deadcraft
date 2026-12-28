package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.server.Combat.Kind;
import dev.deadcraft.server.match.Layout.Place;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** An illager captain on a Ravager. It bites, he shoots, and now and then they charge: Deadlock's Mid Boss does it just as fast and stuns as long, but hurts more. */
final class Captain extends Bosses.Walker {
	private static final double BITE = 28, BOLT = 9, CHARGE = 58, CHARGE_SPEED = 1000.0 / 64 / 20;
	private static final int PREPARES = 16, CHARGES = 20;

	private Beast rider;
	private int nextBite, nextBolts, nextCharge = -1;

	Captain(MapLife life, Place p) {
		super(life, p, "The Illager Captain", 2600, 450, BossEvent.BossBarColor.YELLOW);
	}

	@Override
	SoundEvent cry() {
		return SoundEvents.RAID_HORN.value();
	}

	@Override
	void make() {
		body = new Beast(EntityTypes.RAVAGER, life.level, this, new Beast.Voice(SoundEvents.RAVAGER_AMBIENT, SoundEvents.RAVAGER_HURT, SoundEvents.RAVAGER_DEATH), square(2), true, WHOLE);
		body.setHealth((float) (left * WHOLE));
		body.speed(0.31);
		body.snapTo(middle, 0, 0);
		life.add(body);
		rider = new Beast(EntityTypes.PILLAGER, life.level, this, new Beast.Voice(SoundEvents.PILLAGER_AMBIENT, SoundEvents.PILLAGER_HURT, SoundEvents.PILLAGER_DEATH), square(1), true, WHOLE);
		rider.holds(new ItemStack(Items.CROSSBOW));
		rider.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.raid.Raid.getOminousBannerInstance(life.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BANNER_PATTERN)));
		rider.snapTo(middle, 0, 0);
		life.add(rider);
		rider.startRiding(body, true, false);
		nextCharge = life.now + 100;
	}

	@Override
	void unmake() {
		super.unmake();
		rider.discard();
	}

	@Override
	void shows(float health) {
		super.shows(health);
		rider.setHealth(health);
	}

	/** Whichever of the two is hit, both are hurt. */
	@Override
	public float takes(Beast beast, ServerPlayer by, float amount) {
		float takes = super.takes(beast, by, amount);
		var other = beast == body ? rider : body;
		if (takes > 0 && beast.getHealth() > takes) other.setHealth(Math.max(1, beast.getHealth() - takes));
		return takes;
	}

	@Override
	public void died(Beast beast, ServerPlayer by) {
		var other = beast == body ? rider : body;
		super.died(beast, by);
		if (other.isAlive()) other.kill(life.level);
	}

	@Override
	void fight() {
		body.setAggressive(true);
		look(target.getEyePosition());
		rider.getLookControl().setLookAt(target, 60, 60);
		double gap = gap(target);
		if (gap < 1.6 && Math.abs(target.getY() - body.getY()) < 3 && life.now >= nextBite) {
			nextBite = life.now + 32;
			busy = life.now + 10;
			face(target.position());
			life.level.broadcastEntityEvent(body, (byte) 4);
			life.sound(body.position(), SoundEvents.RAVAGER_ATTACK, 1.5, 1);
			after(7, () -> {
				var mouth = body.position().add(body.getForward().multiply(1, 0, 1).normalize().scale(1.8)).add(0, 1, 0);
				for (var p : around(mouth, 2)) hurt(p, BITE, Kind.MELEE, body.position(), 6, 3);
			});
			return;
		}
		if (life.now >= nextCharge && gap > 3 && Math.abs(target.getY() - body.getY()) < 3) {
			charge();
			return;
		}
		if (life.now >= nextBolts && Spells.sees(life.level, rider.getEyePosition(), target)) {
			nextBolts = life.now + 64;
			var whom = target;
			for (int i = 0; i < 3; i++) after(i * 5, () -> shoot(whom));
		}
		go(target.position(), 1);
	}

	private void shoot(ServerPlayer whom) {
		if (!whom.isAlive() || !rider.isAlive()) return;
		var from = rider.getEyePosition();
		double far = from.distanceTo(whom.position());
		var way = ahead(whom, far / 1.6 * 0.6).subtract(from).normalize().add(life.random.nextGaussian() * 0.025, life.random.nextGaussian() * 0.02, life.random.nextGaussian() * 0.025).normalize();
		life.sound(from, SoundEvents.CROSSBOW_SHOOT, 1.2, 1);
		life.add(new Bolt(EntityTypes.ARROW, life.level, from.add(way.scale(0.8)), way.scale(1.6), 28, 0.2, life.heroes, (hero, at) -> {
			if (hero != null) hurt(hero, BOLT, Kind.BULLET, from, 0, 0);
		}));
	}

	/** Roars, and then runs straight at where they were. */
	private void charge() {
		nextCharge = life.now + 170;
		busy = life.now + PREPARES + CHARGES + 6;
		body.getNavigation().stop();
		face(target.position());
		var at = target.position();
		// The roar is a Ravager's of being stunned, and that's what its head does.
		life.level.broadcastEntityEvent(body, (byte) 39);
		life.sound(body.position(), SoundEvents.RAVAGER_ROAR, 2, 1);
		var way = MapLife.away(body.position(), at, CHARGE_SPEED, 0);
		Set<UUID> met = new HashSet<>();
		for (int i = 0; i < CHARGES; i++) after(PREPARES + i, () -> {
			face(body.position().add(way.scale(10)));
			body.move(MoverType.SELF, way.add(0, -0.1, 0));
			for (var p : life.heroes) if (p.isAlive() && !met.contains(p.getUUID()) && body.getBoundingBox().inflate(0.5, 0.2, 0.5).intersects(p.getBoundingBox())) {
				met.add(p.getUUID());
				// Those it runs into are thrown on, not back.
				if (MapLife.hurt(p, CHARGE, Kind.MELEE, body.position(), new Vec3(way.x * 12, 6, way.z * 12))) Combat.effect(p, Effect.STUN, 1, 0.5);
			}
		});
	}
}
