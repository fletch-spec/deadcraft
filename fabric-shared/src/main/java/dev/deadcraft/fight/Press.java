package dev.deadcraft.fight;

/**
 * One step's keys: {@link dev.deadcraft.move.HeroMove}'s bits and these, and where the player looks. {@code aimYaw, aimPitch}: from their
 * gun to what's under the crosshair, Minecraft's degrees; it counts only in steps that do something with it.
 */
public record Press(float yaw, int pressed, float aimYaw, float aimPitch) {
	/** All held, and pressed when they weren't in the step before. */
	public static final int FIRE = 1 << 8, RELOAD = 1 << 9, MELEE = 1 << 10, PARRY = 1 << 11, ABILITY = 1 << 12;
	/** The four abilities' bits are ABILITY and the three above it. */
	public static final int AIMED = FIRE | MELEE | PARRY | ABILITY * 15, ALL = (1 << 16) - 1;

	public Press(float yaw, int pressed) {
		this(yaw, pressed, yaw, 0);
	}

	public Press {
		if (!Float.isFinite(yaw)) yaw = 0;
		if (!Float.isFinite(aimYaw)) aimYaw = yaw;
		aimPitch = Float.isFinite(aimPitch) ? Math.clamp(aimPitch, -90, 90) : 0;
	}

	public boolean aimed() {
		return (pressed & AIMED) != 0;
	}
}
