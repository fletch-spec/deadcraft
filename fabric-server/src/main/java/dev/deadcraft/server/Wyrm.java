package dev.deadcraft.server;

import dev.deadcraft.server.Combat.Kind;
import dev.deadcraft.server.match.Layout.Place;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.PowerParticleOption;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Ender Dragon: circles low over its square and spits fire that stays on the ground, swoops down through whoever it's after, and after
 * every second swoop settles in the middle for a while and breathes at them. That's when the short guns have it.
 */
final class Wyrm extends Bosses.Boss implements Drake.Mind {
	private static final double SWOOP = 135, FIRE = 40, POOL = 14, BREATH = 13, POOL_WIDE = 2.6, BREATH_FAR = 11;
	private static final double CIRCLES = 0.62, SWOOPS = 1.05;
	private static final int CIRCLING = 130, SETTLED = 130, POOL_TICKS = 100;
	private static final PowerParticleOption MIST = PowerParticleOption.create(ParticleTypes.DRAGON_BREATH, 1);

	private enum Doing { CIRCLE, SWOOP, SETTLE }

	private Drake body;
	private Doing doing = Doing.CIRCLE;
	private int since, swoops, nextFire, nextBreath;
	private Vec3 to;
	private final Map<UUID, Integer> met = new HashMap<>();

	Wyrm(MapLife life, Place p) {
		super(life, p, "The Ender Dragon", 11, 4600, 900, BossEvent.BossBarColor.PINK);
	}

	@Override
	SoundEvent cry() {
		return SoundEvents.ENDER_DRAGON_GROWL;
	}

	/** All of it stays over the square but for the tips of a wing or its tail. */
	private AABB air() {
		return square(Math.min(10, half)).setMinY(middle.y + 0.5).setMaxY(middle.y + Math.max(4, high - 4));
	}

	@Override
	void make() {
		body = new Drake(life.level, this, air(), WHOLE);
		body.setHealth((float) (left * WHOLE));
		body.setPos(middle.x, Math.min(body.air.maxY, middle.y + up() + 3), middle.z);
		life.add(body);
		begin(Doing.CIRCLE);
	}

	@Override
	LivingEntity body() {
		return body != null && !body.isRemoved() ? body : null;
	}

	@Override
	void unmake() {
		body.discard();
		body = null;
	}

	@Override
	public void tick() {
		if (life.level.getGameTime() % 30 == 0) life.sound(body.position(), SoundEvents.ENDER_DRAGON_FLAP, 3, 0.9);
		act();
	}

	/** How high it circles. */
	private double up() {
		return Math.min(9, high - 5);
	}

	private void begin(Doing what) {
		doing = what;
		since = life.now;
		if (what != Doing.CIRCLE) life.sound(body.position(), SoundEvents.ENDER_DRAGON_GROWL, 3, what == Doing.SWOOP ? 1.1 : 0.9);
	}

	@Override
	void fight() {
		int t = life.now - since;
		switch (doing) {
			case CIRCLE -> {
				circle();
				if (life.now >= nextFire && t > 20) {
					nextFire = life.now + 55;
					spit(target);
				}
				if (t > CIRCLING) {
					if (swoops > 0 && swoops % 2 == 0) {
						swoops++;
						begin(Doing.SETTLE);
					} else {
						swoops++;
						to = null;
						begin(Doing.SWOOP);
					}
				}
			}
			case SWOOP -> {
				// Until it's close it follows them; then it's too late to turn.
				if (to == null || body.position().distanceTo(target.position()) > 10 && t < 40) to = target.position();
				double y = to.y - 0.3;
				fly(new Vec3(to.x, Math.max(middle.y + 0.5, y), to.z), SWOOPS, 9);
				touch();
				if (body.position().distanceTo(to) < 3.5 || t > 70) begin(Doing.CIRCLE);
			}
			case SETTLE -> settle(t);
		}
	}

	private void circle() {
		double r = Math.max(3, (half - 5) * 0.75), a = Math.atan2(body.getZ() - middle.z, body.getX() - middle.x) + 0.6;
		fly(middle.add(Math.cos(a) * r, up(), Math.sin(a) * r), CIRCLES, 6);
		touch();
	}

	/** Turns no sharper than that, degrees a tick. */
	private void fly(Vec3 at, double speed, double turn) {
		var way = at.subtract(body.position());
		float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
		body.facing += (float) Math.clamp(Mth.wrapDegrees(yaw - body.facing), -turn, turn);
		double flat = Math.hypot(way.x, way.z), off = Math.abs(Mth.wrapDegrees(yaw - body.facing)), a = Math.toRadians(body.facing);
		// Slower while it's looking elsewhere, or it would never get round.
		double along = speed * (off > 60 ? 0.6 : 1), rise = Math.clamp(way.y / Math.max(1, flat) * along, -0.6, 0.45);
		body.speed = body.speed.scale(0.7).add(new Vec3(-Math.sin(a) * along, rise, Math.cos(a) * along).scale(0.3));
	}

	/** Head, body and wings; each of them once a second at most. */
	private void touch() {
		if (doing != Doing.SWOOP && life.now - since > 15) return;
		for (var p : life.heroes) {
			if (!p.isAlive() || life.now - met.getOrDefault(p.getUUID(), -99) < 30) continue;
			boolean meets = false;
			for (var part : body.getSubEntities()) meets |= !part.name.equals("tail") && part.getBoundingBox().inflate(0.2).intersects(p.getBoundingBox());
			if (!meets) continue;
			met.put(p.getUUID(), life.now);
			hurt(p, SWOOP, Kind.MELEE, body.position(), 10, 7);
		}
	}

	private void settle(int t) {
		var place = middle.add(0, 0.6, 0);
		var way = place.subtract(body.position());
		if (way.length() > 3 && t < 60) {
			fly(place, Math.min(CIRCLES, 0.15 + way.length() * 0.06), 9);
			return;
		}
		body.speed = way.scale(0.12);
		var at = target.position();
		float yaw = (float) Math.toDegrees(Math.atan2(body.getX() - at.x, at.z - body.getZ()));
		body.facing += (float) Math.clamp(Mth.wrapDegrees(yaw - body.facing), -2.5, 2.5);
		if (life.now >= nextBreath) {
			nextBreath = life.now + 5;
			breathe();
		}
		if (t > SETTLED) begin(Doing.CIRCLE);
	}

	/** In front of it and no wider than its mouth lets it: beside it is safe. */
	private void breathe() {
		var from = body.mouth();
		double a = Math.toRadians(body.facing);
		var way = new Vec3(-Math.sin(a), 0, Math.cos(a));
		for (int i = 1; i < BREATH_FAR; i += 2) {
			var at = from.add(way.scale(i));
			life.level.sendParticles(MIST, true, false, at.x, middle.y + 0.8, at.z, 6, 0.1 + i * 0.12, 0.3, 0.1 + i * 0.12, 0.01);
		}
		if (life.now % 20 < 5) life.sound(from, SoundEvents.ENDER_DRAGON_SHOOT, 1.5, 0.6);
		for (var p : life.heroes) {
			var to = Spells.middle(p).subtract(from).multiply(1, 0, 1);
			if (p.isAlive() && to.length() < BREATH_FAR && Math.abs(p.getY() - middle.y) < 5 && (to.length() < 1.5 || to.normalize().dot(way) > 0.86)) hurt(p, BREATH, Kind.ABILITY, from, 0, 0);
		}
	}

	private void spit(ServerPlayer whom) {
		var from = body.mouth();
		var to = ahead(whom, 10).multiply(1, 0, 1).add(0, whom.getY(), 0);
		var way = to.subtract(from).normalize();
		life.sound(from, SoundEvents.ENDER_DRAGON_SHOOT, 3, 1);
		life.add(new Bolt(EntityTypes.DRAGON_FIREBALL, life.level, from.add(way), way.scale(0.9), 60, 0.3, life.heroes, (hero, at) -> {
			if (hero != null) hurt(hero, FIRE, Kind.ABILITY, at, 3, 2);
			pool(at);
		}));
	}

	/** What it spat burns on where it fell, without burning anything. */
	private void pool(Vec3 at) {
		life.sound(at, SoundEvents.GENERIC_EXPLODE.value(), 0.8, 1.4);
		for (int i = 0; i < POOL_TICKS; i += 10) after(i, () -> {
			life.level.sendParticles(MIST, true, false, at.x, at.y + 0.2, at.z, 24, POOL_WIDE * 0.45, 0.1, POOL_WIDE * 0.45, 0.01);
			for (var p : around(at, POOL_WIDE)) hurt(p, POOL, Kind.ABILITY, at, 0, 0);
		});
	}

	@Override
	void rest() {
		if (doing != Doing.CIRCLE) begin(Doing.CIRCLE);
		circle();
	}
}
