package dev.deadcraft.fight;

import static dev.deadcraft.fight.Num.METRE;

import dev.deadcraft.move.HeroMove;

/** Infernus' four, by Deadlock's numbers (abilities.vdata, build 6965). */
public final class InfernusSkills {
	private InfernusSkills() {}

	/** A wave of napalm: slower, and all he does to them is more for a while. */
	public static final class Catalyst extends Skill {
		public static final Num COOLDOWN = Num.of(25), CHARGES = Num.of(1).up(1, 1), DAMAGE = Num.of(40, 0.6), MORE = Num.of(0.16).up(3, 0.17), LIFESTEAL = Num.of(0).up(2, 0.2), UNHEALING = Num.of(0).up(3, 0.33);
		public static final double DELAY = 0.1, GAP = 6, RANGE = 20 * METRE, SPEED = 3500, WIDE = 1.5 * METRE, WIDER = 0.475, SLOW = 0.28, SLOW_S = 4, LASTS = 8;

		Catalyst() {
			super(0, "ability_incendiary_projectile", "Catalyst");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public int charges(Fighter f) {
			return (int) n(f, CHARGES);
		}

		@Override
		public double gap(Fighter f) {
			return GAP;
		}

		@Override
		public double delay(Fighter f) {
			return DELAY;
		}
	}

	/** Runs on by himself where he looks, faster with the key forward, and leaves fire behind him. */
	public static final class FlameDash extends Skill {
		public static final Num COOLDOWN = Num.of(38).up(1, -12), DPS = Num.of(30, 0.7).up(2, 20), FLAMES = Num.of(4).up(2, 1), CHARGES = Num.of(1).up(3, 2);
		public static final double DELAY = 0.2, LASTS = 3, GAP = 14, SPEED = 12 * METRE, AIR_SPEED = 8 * METRE, FAST = 20 * METRE, RADIUS = 4.5 * METRE, HEIGHT = 80, SPACING = METRE, TICK = 0.5, LINGERS = 1;
		/** SIDE: how much of it the keys to the side do. JUMP: half as high again. GETS_THERE, a guess: how soon he has the speed he should, units a second in a second. */
		private static final double SIDE = 0.35, JUMP = 1.2247, SLOWED = 0.5, GETS_THERE = 4000;

		FlameDash() {
			super(1, "ability_flame_dash", "Flame Dash");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public int charges(Fighter f) {
			return (int) n(f, CHARGES);
		}

		@Override
		public double gap(Fighter f) {
			return charges(f) > 1 ? GAP : 0;
		}

		@Override
		public double delay(Fighter f) {
			return DELAY;
		}

		@Override
		public double lasts(Fighter f) {
			return LASTS;
		}

		@Override
		public boolean punches() {
			return false;
		}

		@Override
		public boolean rushes() {
			return true;
		}

		/** The key again ends it. */
		@Override
		public void again(Fighter f, HeroMove h, Press press) {
			f.end(slot, h);
		}

		@Override
		public void step(Fighter f, HeroMove h, Press press, double since) {
			if (f.helpless() || h.mode == HeroMove.Mode.CLIMB || h.mode == HeroMove.Mode.LUNGE) return;
			boolean ahead = (press.pressed() & HeroMove.AHEAD) != 0;
			int side = ((press.pressed() & HeroMove.LEFT) != 0 ? 1 : 0) - ((press.pressed() & HeroMove.RIGHT) != 0 ? 1 : 0);
			double speed = (ahead ? FAST : h.grounded ? SPEED : AIR_SPEED) * (1 - f.amount(Effect.SLOW) * SLOWED), a = StrictMath.toRadians(press.yaw());
			double x = (-StrictMath.sin(a) + StrictMath.cos(a) * side * SIDE) * speed - h.vx, z = (StrictMath.cos(a) + StrictMath.sin(a) * side * SIDE) * speed - h.vz;
			double share = Math.min(1, GETS_THERE * HeroMove.STEP / Math.max(1e-6, StrictMath.hypot(x, z)));
			h.mode = HeroMove.Mode.MOVE;
			h.carried = true;
			h.vx += x * share;
			h.vz += z * share;
		}

		@Override
		public void moved(Fighter f, HeroMove h, Press press, double since) {
			if ((h.happened & (HeroMove.JUMPED | HeroMove.AIR_JUMPED)) != 0) h.vy *= JUMP;
		}
	}

	/** His bullets, and fists, heat them up until they burn. */
	public static final class Afterburn extends Skill {
		public static final Num DPS = Num.of(14, 0.66).up(1, 16), LASTS = Num.of(3).up(3, 3), FEEBLE = Num.of(0).up(2, 0.35);
		/** What each adds, of all it takes; and, once they burn, how much longer it makes that, seconds. */
		public static final double BULLET = 0.081, HEAD = 0.154, LIGHT = 0.2, HEAVY = 0.35, BULLET_S = 0.5, HEAD_S = 1, LIGHT_S = 1.5, HEAVY_S = 3;
		/** COOLS: seconds from full to nothing without another. */
		public static final double COOLS = 17, TICK = 0.5;

		Afterburn() {
			super(2, "ability_afterburn", "Afterburn");
		}

		@Override
		public boolean passive() {
			return true;
		}
	}

	/** A bomb he carries himself. */
	public static final class ConcussiveCombustion extends Skill {
		public static final Num COOLDOWN = Num.of(190).up(2, -65), DAMAGE = Num.of(125, 0.975).up(1, 100).up(3, 0, 0.4), STUN = Num.of(1.25).up(3, 0.9), RADIUS = Num.of(12 * METRE).up(3, 10 * METRE), LIFESTEAL = Num.of(0).up(2, 1);
		public static final double LASTS = 3.25;

		ConcussiveCombustion() {
			super(3, "ability_fire_bomb", "Concussive Combustion");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public double lasts(Fighter f) {
			return LASTS;
		}
	}

	static final Skill[] ALL = {new Catalyst(), new FlameDash(), new Afterburn(), new ConcussiveCombustion()};
}
