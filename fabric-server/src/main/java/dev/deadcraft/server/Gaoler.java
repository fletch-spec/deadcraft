package dev.deadcraft.server;

import dev.deadcraft.server.Combat.Kind;
import dev.deadcraft.server.match.Layout.Place;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/** The Warden: comes out of the ground, strikes hard close by, and its shriek goes through walls, but only the way it had made up its mind to. */
final class Gaoler extends Bosses.Walker {
	private static final double SMASH = 125, SHRIEK = 105, FAR = 24;
	private static final int EMERGES = 134, CHARGES = 34, DECIDES = 24;

	private int nextSmash, nextShriek;

	Gaoler(MapLife life, Place p) {
		super(life, p, "The Warden", 6, 3400, 600, BossEvent.BossBarColor.BLUE);
	}

	@Override
	SoundEvent cry() {
		return SoundEvents.WARDEN_ROAR;
	}

	@Override
	void make() {
		boolean first = left >= 1;
		body = new Beast(EntityTypes.WARDEN, life.level, this, new Beast.Voice(SoundEvents.WARDEN_AMBIENT, SoundEvents.WARDEN_HURT, SoundEvents.WARDEN_DEATH), square(1), true, WHOLE);
		body.setHealth((float) (left * WHOLE));
		body.speed(0.4);
		body.snapTo(middle, 0, 0);
		life.add(body);
		if (!first) return;
		body.setPose(Pose.EMERGING);
		life.sound(middle, SoundEvents.WARDEN_EMERGE, 3, 1);
		busy = life.now + EMERGES;
		after(EMERGES, () -> body.setPose(Pose.STANDING));
		nextShriek = busy + 60;
	}

	@Override
	void fight() {
		look(target.getEyePosition());
		double gap = gap(target);
		if (gap < 2 && Math.abs(target.getY() - body.getY()) < 3.5 && life.now >= nextSmash) {
			nextSmash = life.now + 34;
			busy = life.now + 16;
			body.getNavigation().stop();
			face(target.position());
			life.level.broadcastEntityEvent(body, (byte) 4);
			after(9, () -> {
				life.sound(body.position(), SoundEvents.WARDEN_ATTACK_IMPACT, 2, 1);
				var before = body.position().add(MapLife.away(Vec3.ZERO, body.getForward(), 1.6, 1.3));
				for (var p : around(before, 2.2)) hurt(p, SMASH, Kind.MELEE, body.position(), 9, 5);
			});
			return;
		}
		if (life.now >= nextShriek) {
			shriek();
			return;
		}
		go(target.position(), 1);
	}

	private void shriek() {
		nextShriek = life.now + 150;
		busy = life.now + CHARGES + 14;
		body.getNavigation().stop();
		life.level.broadcastEntityEvent(body, (byte) 62);
		life.sound(body.position(), SoundEvents.WARDEN_SONIC_CHARGE, 3, 1);
		var whom = target;
		for (int i = 0; i <= DECIDES; i += 2) after(i, () -> face(whom.position()));
		var way = new Vec3[1];
		// From here on it can be stepped out of.
		after(DECIDES, () -> way[0] = Spells.middle(whom).subtract(chest()).normalize());
		after(CHARGES, () -> {
			life.sound(body.position(), SoundEvents.WARDEN_SONIC_BOOM, 3, 1);
			var from = chest();
			for (int i = 1; i < FAR; i++) {
				var at = from.add(way[0].scale(i));
				life.level.sendParticles(ParticleTypes.SONIC_BOOM, true, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
			}
			for (var p : life.heroes) {
				if (!p.isAlive()) continue;
				var to = Spells.middle(p).subtract(from);
				double along = Math.clamp(to.dot(way[0]), 0, FAR);
				if (from.add(way[0].scale(along)).distanceTo(Spells.middle(p)) < 1.5) hurt(p, SHRIEK, Kind.ABILITY, from, 8, 4);
			}
		});
	}

	private Vec3 chest() {
		return body.position().add(0, 1.6, 0);
	}
}
