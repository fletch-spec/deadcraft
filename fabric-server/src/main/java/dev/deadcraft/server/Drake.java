package dev.deadcraft.server;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Ender Dragon outside the End, with its body in parts and none of its own fight: no portal, no crystals, no blocks broken. It flies at the
 * speed it's given, never out of {@link #air}. Like {@link Beast} it's never saved.
 */
final class Drake extends EnderDragon {
	interface Mind {
		float takes(ServerPlayer by, float amount);

		void died(ServerPlayer by);

		void tick();
	}

	/** Ticks from its last breath until it's gone; Minecraft's own takes ten seconds. */
	private static final int DYING = 100;
	/** What an ability's reach is measured to: its body, not the 16 blocks Minecraft gives it. */
	private static final double WIDE = 2.5, HIGH = 3;

	/** Where its middle may be. */
	final AABB air;
	private final Mind mind;
	/** Blocks a tick. */
	Vec3 speed = Vec3.ZERO;
	/** Which way it looks, Minecraft's degrees; its model's are the other way round. */
	float facing;

	Drake(ServerLevel level, Mind mind, AABB air, double health) {
		super(EntityTypes.ENDER_DRAGON, level);
		this.mind = mind;
		this.air = air;
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		setHealth((float) health);
		setGlowingTag(true);
	}

	@Override
	protected AABB makeBoundingBox(Vec3 at) {
		return new AABB(at.x - WIDE, at.y, at.z - WIDE, at.x + WIDE, at.y + HIGH, at.z + WIDE);
	}

	@Override
	public void aiStep() {
		if (isDeadOrDying()) return;
		mind.tick();
		var at = position().add(speed);
		setPos(Math.clamp(at.x, air.minX, air.maxX), Math.clamp(at.y, air.minY, air.maxY), Math.clamp(at.z, air.minZ, air.maxZ));
		setDeltaMovement(speed);
		setYRot(net.minecraft.util.Mth.wrapDegrees(facing + 180));
		flightHistory.record(getY(), getYRot());
		parts();
	}

	/** Its parts, where Minecraft draws them. */
	private void parts() {
		var p = getSubEntities();
		double tilt = Math.toRadians((flightHistory.get(5).y() - flightHistory.get(10).y()) * 10), flat = Math.cos(tilt), steep = Math.sin(tilt);
		double yaw = Math.toRadians(getYRot()), s = Math.sin(yaw), c = Math.cos(yaw), up = flightHistory.get(5).y() - flightHistory.get(0).y();
		put(p[0], s * 6.5 * flat, up + steep * 6.5, -c * 6.5 * flat);
		put(p[1], s * 5.5 * flat, up + steep * 5.5, -c * 5.5 * flat);
		put(p[2], s * 0.5, 0, -c * 0.5);
		var then = flightHistory.get(5);
		for (int i = 0; i < 3; i++) {
			var before = flightHistory.get(12 + i * 2);
			double turned = yaw + Math.toRadians(net.minecraft.util.Mth.wrapDegrees(before.yRot() - then.yRot())), far = (i + 1) * 2;
			put(p[3 + i], -(s * 1.5 + Math.sin(turned) * far) * flat, before.y() - then.y() - (far + 1.5) * steep + 1.5, (c * 1.5 + Math.cos(turned) * far) * flat);
		}
		put(p[6], c * 4.5, 2, s * 4.5);
		put(p[7], -c * 4.5, 2, -s * 4.5);
	}

	private void put(EnderDragonPart part, double x, double y, double z) {
		part.setPos(getX() + x, getY() + y, getZ() + z);
	}

	/** Its mouth. */
	Vec3 mouth() {
		return head.getBoundingBox().getCenter();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean anyway = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
		if (!anyway && !(source.getEntity() instanceof ServerPlayer)) return false;
		float takes = anyway ? amount : mind.takes((ServerPlayer) source.getEntity(), amount);
		if (!(takes > 0)) return false;
		reallyHurt(level, source, takes);
		return true;
	}

	/** Minecraft's punches come by its parts. */
	@Override
	public boolean hurt(ServerLevel level, EnderDragonPart part, DamageSource source, float amount) {
		return hurtServer(level, source, amount);
	}

	@Override
	protected void handleKillingBlow() {
		dead = true;
	}

	@Override
	public void die(DamageSource source) {
		boolean first = !isRemoved() && !dead;
		super.die(level().damageSources().generic());
		if (first) mind.died(source.getEntity() instanceof ServerPlayer by ? by : null);
	}

	@Override
	public void kill(ServerLevel level) {
		hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
	}

	@Override
	protected void tickDeath() {
		if (++dragonDeathTime >= DYING) remove(RemovalReason.KILLED);
	}

	/** Or Minecraft would show an advancement for it. */
	@Override
	public LivingEntity getKillCredit() {
		return null;
	}

	@Override
	protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {}

	@Override
	public boolean shouldDropExperience() {
		return false;
	}

	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return false;
	}

	@Override
	public void push(double x, double y, double z) {}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}
}
