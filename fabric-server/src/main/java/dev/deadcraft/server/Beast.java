package dev.deadcraft.server;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * One of Minecraft's creatures to look at, and ours in what it does: any client sees a zombie or a warden, but here it has none of their own
 * behaviour, so it breaks, burns, turns into and leaves behind nothing. It never leaves {@link #ground} by itself or by being pushed. It is
 * never saved: a server that stops mid-match leaves none in the world.
 */
final class Beast extends Monster {
	/** Whoever decides what it does. */
	interface Mind {
		/** A hero's blow: how much of its Minecraft health it costs, given what Minecraft would take. 0 for nothing at all. */
		float takes(Beast beast, ServerPlayer by, float amount);

		/** {@code by}: whose blow it was, or null. */
		void died(Beast beast, ServerPlayer by);

		/** Every tick it's alive. */
		void tick(Beast beast);
	}

	record Voice(SoundEvent idle, SoundEvent hurt, SoundEvent death) {}

	/** Its hurt sound is heard this often at most, ticks: Haze hits ten times a second. */
	private static final int CRIES = 8;

	/** Where its feet may be. */
	final AABB ground;
	/** Nothing slows, stops or pushes it. */
	final boolean steady;
	private final Mind mind;
	private final Voice voice;
	/** Goes as fast as it's told to, through the air. */
	boolean flies;
	private int cried = -CRIES;

	@SuppressWarnings("unchecked")
	Beast(EntityType<?> looks, ServerLevel level, Mind mind, Voice voice, AABB ground, boolean steady, double health) {
		super((EntityType<? extends Monster>) looks, level);
		this.mind = mind;
		this.voice = voice;
		this.ground = ground;
		this.steady = steady;
		// Heroes' damage counts as it is.
		if (getAttribute(Attributes.ARMOR) != null) getAttribute(Attributes.ARMOR).setBaseValue(0);
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		setHealth((float) health);
		// Bosses stand out in the night.
		setGlowingTag(steady);
		setCanPickUpLoot(false);
	}

	void holds(ItemStack stack) {
		setItemSlot(EquipmentSlot.MAINHAND, stack);
	}

	void speed(double attribute) {
		getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(attribute);
	}

	/** A blow to be seen. */
	void swing() {
		swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}

	/** An ability holds it: {@link Combat#effect} has slowed it to nothing. */
	boolean stunned() {
		var slow = getEffect(MobEffects.SLOWNESS);
		return slow != null && slow.getAmplifier() >= 9;
	}

	@Override
	protected void registerGoals() {}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		mind.tick(this);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, amount);
		// Neither the sun, a fall, a wall nor each other.
		if (!(source.getEntity() instanceof ServerPlayer by)) return false;
		float takes = mind.takes(this, by, amount);
		return takes > 0 && super.hurtServer(level, source, takes);
	}

	@Override
	public void die(DamageSource source) {
		boolean first = !isRemoved() && !dead;
		super.die(level().damageSources().generic());
		if (first) mind.died(this, source.getEntity() instanceof ServerPlayer by ? by : null);
	}

	@Override
	public void move(MoverType type, Vec3 by) {
		super.move(type, inside(ground, position(), by));
	}

	/** As much of a move as stays inside. */
	static Vec3 inside(AABB ground, Vec3 at, Vec3 by) {
		return new Vec3(Math.clamp(at.x + by.x, ground.minX, ground.maxX) - at.x, by.y > 0 ? Math.max(0, Math.min(by.y, ground.maxY - at.y)) : by.y, Math.clamp(at.z + by.z, ground.minZ, ground.maxZ) - at.z);
	}

	@Override
	public void travel(Vec3 input) {
		if (flies) move(MoverType.SELF, getDeltaMovement());
		else super.travel(input);
	}

	/** Bullets come ten a second: they'd carry it off. */
	@Override
	public void knockback(double power, double x, double z, DamageSource source, float damage, boolean flag) {}

	@Override
	public void push(double x, double y, double z) {
		if (!steady) super.push(x, y, z);
	}

	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return !steady && super.canBeAffected(effect);
	}

	@Override
	protected void playHurtSound(DamageSource source) {
		if (tickCount - cried < CRIES) return;
		cried = tickCount;
		super.playHurtSound(source);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return voice == null ? null : voice.idle;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return voice == null ? super.getHurtSound(source) : voice.hurt;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return voice == null ? super.getDeathSound() : voice.death;
	}

	// ---- nothing of it stays in the world, or changes it ---------------------------------------

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public void checkDespawn() {}

	/** Or Minecraft would show an advancement for it. */
	@Override
	public LivingEntity getKillCredit() {
		return null;
	}

	@Override
	protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {}

	/** A sculk catalyst would grow on it. */
	@Override
	public boolean shouldDropExperience() {
		return false;
	}

	/** Pressure plates and tripwires. */
	@Override
	public boolean isIgnoringBlockTriggers() {
		return true;
	}

	@Override
	public void igniteForTicks(int ticks) {}

	@Override
	public boolean canUsePortal(boolean riding) {
		return false;
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	@Override
	public boolean canFreeze() {
		return false;
	}
}
