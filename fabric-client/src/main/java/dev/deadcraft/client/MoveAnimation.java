package dev.deadcraft.client;

import dev.deadcraft.client.hero.HeroAnimator;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.move.HeroMove;

/** What a hero plays when a jump, a dash or a climb begins; the same for one's own and everyone else's. */
public final class MoveAnimation {
	private MoveAnimation() {}

	public interface Ability {
		/** {@code way}: null to go by how the hero moves now. {@code ledge}: how high it climbs, blocks. */
		void play(String name, HeroAnimator.Input way, double ledge);
	}

	/** {@code happened}: {@link HeroMove}'s bits; the hero goes ({@code vx}, {@code vz}), dashes that way, and looks along ({@code fx}, {@code fz}). */
	public static void start(int happened, double vx, double vz, double dashX, double dashZ, double climb, double fx, double fz, Ability to) {
		if ((happened & HeroMove.WALL_JUMPED) != 0) to.play("wall_jump", way(vx, vz, fx, fz, false), Double.NaN);
		else if ((happened & HeroMove.AIR_JUMPED) != 0) to.play("air_jump", null, Double.NaN);
		else if ((happened & HeroMove.JUMPED) != 0) to.play("citadel_ability_jump", null, Double.NaN);
		if ((happened & (HeroMove.DASHED | HeroMove.AIR_DASHED)) != 0) to.play("citadel_ability_dash", way(dashX, dashZ, fx, fz, (happened & HeroMove.DASHED) != 0), Double.NaN);
		if ((happened & HeroMove.CLIMBED) != 0) to.play("citadel_ability_mantle", null, climb);
	}

	/** For the animator: going that way, as seen by someone looking along (fx, fz). */
	private static HeroAnimator.Input way(double x, double z, double fx, double fz, boolean grounded) {
		return new HeroAnimator.Input(x * fx + z * fz, z * fx - x * fz, 0, grounded, 86, 112, HeroAnimator.Wall.NONE);
	}

	/** Moving at that speed, blocks a second, looking that way, Minecraft's degrees. */
	public static HeroAnimator.Input input(double vx, double vy, double vz, float yaw, float pitch, boolean grounded, boolean crouched, boolean sliding, HeroAnimator.Wall wall) {
		double a = Math.toRadians(yaw), fx = -Math.sin(a), fz = Math.cos(a);
		return new HeroAnimator.Input(vx * fx + vz * fz, vz * fx - vx * fz, vy, grounded, eye(crouched, sliding), crouched ? 64 : 112, wall, pitch, 0, false);
	}

	/** The same, with what they do with their hands: {@link Fighter#doing} and how far through reloading. */
	public static HeroAnimator.Input input(HeroAnimator.Input moving, int doing, double reload) {
		long buttons = ((doing & Fighter.SHOOTING) != 0 ? HeroAnimator.ATTACK : 0) | ((doing & Fighter.WINDING_UP) != 0 ? HeroAnimator.MELEE : 0);
		return new HeroAnimator.Input(moving.forward(), moving.right(), moving.up(), moving.grounded(), moving.eyeHeight(), moving.hullHeight(), moving.wall(), moving.pitch(), buttons, false, 0xF, (float) reload, doing / Fighter.CASTING & 0xF);
	}

	static float eye(boolean crouched, boolean sliding) {
		return crouched && !sliding ? 55 : 86;
	}
}
