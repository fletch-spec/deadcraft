package dev.deadcraft.client.hero;

import dev.deadcraft.client.hero.HeroAnimator.Input;
import dev.deadcraft.client.hero.HeroAnimator.Wall;

/**
 * Reads what a hero is doing from how a Minecraft player moves, for players no Deadlock hero is steering: the
 * {@link Input} Deadlock would have given, and when they jumped and punched. No Minecraft in here.
 */
final class PlayerMotion {
	/** What {@link HeroAnimator} takes for a standing and a crouched hero, Deadlock units. */
	private static final float EYE = 86, EYE_CROUCHED = 55, HULL = 112, HULL_CROUCHED = 64;
	/** Minecraft moves players in ticks; their speed is eased over this long. */
	private static final double EASE_S = 0.08;
	/** Faster than this, blocks/s, is a teleport. */
	private static final double TELEPORT = 60;
	/** Going up this fast (blocks/s) within JUMP_WINDOW_S of leaving the ground is a jump, not a step off an edge. */
	private static final double JUMP_SPEED = 3;
	private static final float JUMP_WINDOW_S = 0.25f;
	/** Punches closer together than this run on in one swing: Minecraft lets you click faster than an arm can move. */
	private static final float PUNCH_GAP_S = 0.4f;

	private double vx, vy, vz;
	private float airTime, sincePunch = 99, swingBefore;
	private boolean jumpSeen;
	boolean jumped, punched;

	/**
	 * One frame. {@code dx, dy, dz}: blocks per second over the last tick; {@code yaw}, {@code pitch}: where they look,
	 * Minecraft degrees; {@code swing}: how far through an arm swing, 0 when there is none.
	 */
	Input step(double dx, double dy, double dz, boolean grounded, boolean crouched, float yaw, float pitch, float swing, float dt) {
		if (dx * dx + dy * dy + dz * dz > TELEPORT * TELEPORT) dx = dy = dz = 0;
		double ease = 1 - Math.exp(-dt / EASE_S);
		vx += (dx - vx) * ease;
		vy += (dy - vy) * ease;
		vz += (dz - vz) * ease;

		airTime = grounded ? 0 : airTime + dt;
		if (grounded) jumpSeen = false;
		jumped = !grounded && !jumpSeen && airTime < JUMP_WINDOW_S && dy > JUMP_SPEED;
		jumpSeen |= jumped;

		sincePunch += dt;
		punched = swing > 0 && (swingBefore <= 0 || swing < swingBefore) && sincePunch >= PUNCH_GAP_S;
		if (punched) sincePunch = 0;
		swingBefore = swing;

		double a = Math.toRadians(yaw), fx = -Math.sin(a), fz = Math.cos(a);
		return new Input(vx * fx + vz * fz, vz * fx - vx * fz, vy, grounded, crouched ? EYE_CROUCHED : EYE, crouched ? HULL_CROUCHED : HULL, Wall.NONE,
			pitch, 0, false);
	}
}
