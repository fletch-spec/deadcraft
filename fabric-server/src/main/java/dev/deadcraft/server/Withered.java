package dev.deadcraft.server;

import dev.deadcraft.server.Combat.Kind;
import dev.deadcraft.server.match.Layout.Place;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;

/** The Wither: drifts about above its square and shoots skulls that burst, hurting only heroes; from half its health it comes down and shoots three at once. */
final class Withered extends Bosses.Walker {
	private static final double SKULL = 25, BURST = 16, WIDE = 2.4, SKULL_SPEED = 0.75;
	private static final int APPEARS = 60;

	private int nextSkull;
	private double around;

	Withered(MapLife life, Place p) {
		super(life, p, "The Wither", 9, 3700, 750, BossEvent.BossBarColor.PURPLE);
	}

	@Override
	SoundEvent cry() {
		return SoundEvents.WITHER_SPAWN;
	}

	@Override
	void make() {
		body = new Beast(EntityTypes.WITHER, life.level, this, new Beast.Voice(SoundEvents.WITHER_AMBIENT, SoundEvents.WITHER_HURT, SoundEvents.WITHER_DEATH), square(1), true, WHOLE);
		body.setHealth((float) (left * WHOLE));
		body.flies = true;
		body.setNoGravity(true);
		body.snapTo(middle.add(0, 1, 0), 0, 0);
		life.add(body);
		busy = life.now + APPEARS;
	}

	private boolean low() {
		return left <= 0.5;
	}

	@Override
	void fight() {
		look(target.getEyePosition());
		face(target.position());
		// Round its square, or after them; never right over their heads, where nobody can see it.
		around += low() ? 0.012 : 0.02;
		var to = low() ? target.position().add(MapLife.away(target.position(), body.position(), 6, 0)) : middle.add(Math.cos(around) * half * 0.45, 0, Math.sin(around) * half * 0.45);
		drift(clamped(new Vec3(to.x, Math.max(middle.y, target.getY()) + (low() ? 1.2 : 4.5), to.z), 1), low() ? 0.26 : 0.3);
		if (life.now < nextSkull) return;
		nextSkull = life.now + (low() ? 40 : 24);
		if (!Spells.sees(life.level, body.getEyePosition(), target)) return;
		life.sound(body.position(), SoundEvents.WITHER_SHOOT, 1.5, 1);
		for (int i = low() ? -1 : 0; i <= (low() ? 1 : 0); i++) skull(target, i);
	}

	private void skull(ServerPlayer whom, int side) {
		double a = Math.toRadians(body.getYRot());
		var from = body.position().add(Math.cos(a) * side * 1.3, side == 0 ? 3 : 2.2, Math.sin(a) * side * 1.3);
		var to = ahead(whom, from.distanceTo(whom.position()) / SKULL_SPEED * 0.7).subtract(0, 0.4, 0);
		// Three spread out: standing still isn't the way out, nor is one step.
		var way = to.subtract(from).normalize().yRot((float) Math.toRadians(side * 7));
		life.add(new Bolt(EntityTypes.WITHER_SKULL, life.level, from.add(way.scale(0.8)), way.scale(SKULL_SPEED), 45, 0.25, life.heroes, (hero, at) -> {
			// Minecraft's own explosion would hide everything from whoever it hits.
			life.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 18, 0.3, 0.3, 0.3, 0.08);
			life.level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 14, 0.5, 0.4, 0.5, 0.03);
			life.sound(at, SoundEvents.GENERIC_EXPLODE.value(), 1, 1.2);
			if (hero != null) hurt(hero, SKULL, Kind.ABILITY, at, 0, 0);
			for (var p : around(at, WIDE)) if (p != hero) hurt(p, BURST, Kind.ABILITY, at, 4, 2);
		}));
	}

	private void drift(Vec3 to, double most) {
		var way = to.subtract(body.position());
		var wants = way.length() < 0.3 ? Vec3.ZERO : way.normalize().scale(Math.min(most, way.length() * 0.2));
		var v = body.getDeltaMovement();
		var next = v.add(wants.subtract(v).scale(0.15));
		// Over whatever it has run into.
		if (body.horizontalCollision) next = new Vec3(next.x, 0.2, next.z);
		body.setDeltaMovement(next);
	}

	@Override
	void rest() {
		drift(middle.add(0, 3, 0), 0.25);
	}
}
