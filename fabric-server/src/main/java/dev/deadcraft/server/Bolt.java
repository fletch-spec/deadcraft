package dev.deadcraft.server;

import dev.deadcraft.fight.Shots;
import dev.deadcraft.move.BlockSolids;
import java.util.List;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** An arrow, a skull or a fireball to look at, that flies straight and does what it's told to when it meets a hero or anything solid. Never saved, and it sticks in nothing. */
final class Bolt extends Entity {
	interface Meets {
		/** {@code hero}: null at something solid, or when its time is up. */
		void at(ServerPlayer hero, Vec3 at);
	}

	private final List<ServerPlayer> heroes;
	private final Vec3 speed;
	private final int life;
	private final double wide;
	private final Meets meets;

	/** {@code speed}: blocks a tick. {@code heroes}: whom it can meet, kept up to date by whoever has the list. */
	Bolt(EntityType<?> looks, ServerLevel level, Vec3 from, Vec3 speed, int life, double wide, List<ServerPlayer> heroes, Meets meets) {
		super(looks, level);
		this.speed = speed;
		this.life = life;
		this.wide = wide;
		this.heroes = heroes;
		this.meets = meets;
		noPhysics = true;
		setNoGravity(true);
		setPos(from);
		setDeltaMovement(speed);
		setYRot((float) Math.toDegrees(Math.atan2(speed.x, speed.z)));
		setXRot((float) Math.toDegrees(Math.atan2(speed.y, speed.horizontalDistance())));
	}

	@Override
	public void tick() {
		Vec3 a = position(), b = a.add(speed);
		double stop = Shots.ray(new BlockSolids(level()), Spells.units(a), Spells.units(b));
		ServerPlayer whom = null;
		for (var p : heroes) {
			if (!p.isAlive() || p.level() != level()) continue;
			var box = p.getBoundingBox().inflate(wide);
			double t = box.contains(a) ? 0 : box.clip(a, b).map(at -> at.distanceTo(a) / speed.length()).orElse(2.0);
			if (t > 1 || t >= stop) continue;
			stop = t;
			whom = p;
		}
		if (stop <= 1 || tickCount > life) {
			discard();
			meets.at(whom, a.add(speed.scale(Math.min(1, stop))));
			return;
		}
		setPos(b);
		// Told every tick: a client has its own idea of how these speed up.
		needsSync = true;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}
}
