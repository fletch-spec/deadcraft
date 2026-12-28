package dev.deadcraft.fight;

import static dev.deadcraft.fight.Num.METRE;

import dev.deadcraft.move.HeroMove;

/** Seven's four, by Deadlock's numbers (abilities.vdata, build 6965). */
public final class SevenSkills {
	private SevenSkills() {}

	/** What his ball and his chains do to creatures: they reach a whole camp at once, and no other hero came by souls half as fast. */
	public static final double OFF_CREATURES = 0.5;

	/** A ball that crawls along among enemies, and shocks everyone near it. */
	public static final class LightningBall extends Skill {
		public static final Num COOLDOWN = Num.of(26), CHARGES = Num.of(1).up(1, 1), DPS = Num.of(75, 0.5).up(3, 58.5), RADIUS = Num.of(4.25 * METRE).up(3, 1.75 * METRE), LIFE = Num.of(5).up(2, 1), SLOW = Num.of(0).up(2, 0.28);
		/** SLOWLY: how fast it goes with an enemy near, SLOWLY_OFF with only creatures. LEAST: whoever is shocked is for at least that long. */
		public static final double DELAY = 0.2, GAP = 6, SPEED = 1700, SLOWLY = 78.74, SLOWLY_OFF = 137.8, TICK = 0.1, LEAST = 0.5;

		LightningBall() {
			super(0, "citadel_ability_lightning_ball", "Lightning Ball");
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

	/** Goes off after a while, on whoever has it and those near them. */
	public static final class StaticCharge extends Skill {
		public static final Num COOLDOWN = Num.of(42).up(1, -20), RANGE = Num.of(15 * METRE).up(2, 5 * METRE), RADIUS = Num.of(5 * METRE).up(2, 7 * METRE), DAMAGE = Num.of(35, 0.792).up(3, 160), STUN = Num.of(0.9).up(3, 1.1);
		public static final double DELAY = 0.2, AFTER = 3.5, DEGREES = 20;

		StaticCharge() {
			super(1, "citadel_ability_static_charge", "Static Charge");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public double delay(Fighter f) {
			return DELAY;
		}

		@Override
		public boolean aims() {
			return true;
		}
	}

	/** His bullets shock, and that jumps on to others. */
	public static final class PowerSurge extends Skill {
		public static final Num COOLDOWN = Num.of(50).up(1, -18), LASTS = Num.of(10).up(3, 10), SPEED = Num.of(0).up(2, 3 * METRE), BONUS = Num.of(10, 0.32).up(2, 8, 0.23), CHAIN = Num.of(10, 0.14).up(2, 8, 0.23), WEAK = Num.of(0).up(3, 0.15);
		public static final double DELAY = 0.2, RADIUS = 10 * METRE, EVERY = 0.2, WEAK_S = 10;
		public static final int OTHERS = 4;

		PowerSurge() {
			super(2, "ability_power_surge", "Power Surge");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public double delay(Fighter f) {
			return DELAY;
		}

		@Override
		public double lasts(Fighter f) {
			return n(f, LASTS);
		}

		@Override
		public void cast(Fighter f, HeroMove h, Press press) {
			if (up(f, 2)) f.put(Effect.HASTE, n(f, SPEED), lasts(f));
		}
	}

	/** Up in the air, in a storm that gets wider and strikes everyone he can see in it. */
	public static final class StormCloud extends Skill {
		public static final Num COOLDOWN = Num.of(205), LASTS = Num.of(7).up(2, 7), RADIUS = Num.of(30 * METRE).up(2, 10 * METRE), RADIUS_FIRST = Num.of(10 * METRE).up(2, 5 * METRE), DPS = Num.of(95, 0.6).up(3, 65), FLIES = Num.of(1.5 * METRE).up(3, 4 * METRE), ARMOUR = Num.of(0).up(1, 0.55);
		public static final double TICK = 0.3, WIDENS = 3.5, HEIGHT = 120;
		/** The one bolt he may throw with the attack button. */
		public static final Num STRIKE = Num.of(75, 0.5);
		public static final double STRIKE_RADIUS = 7 * METRE, STRIKE_DELAY = 0.25, STRIKE_PUSH = 500;
		public static final int STRIKES = 1;
		/** RISES: the most, a guess. SWAYS: up and down, units a second, once a second. */
		private static final double RISES = 300, SWAYS = 20, DRAG = 10;

		StormCloud() {
			super(3, "citadel_ability_storm_cloud", "Storm Cloud");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public double lasts(Fighter f) {
			return n(f, LASTS);
		}

		@Override
		public boolean hands() {
			return true;
		}

		@Override
		public double boost(Fighter f, Boost which) {
			return which == Boost.BULLET_ARMOUR && f.casting(slot) ? n(f, ARMOUR) : 0;
		}

		/** How far it reaches by now, units. */
		public double radius(Fighter f) {
			double least = n(f, RADIUS_FIRST);
			return least + (n(f, RADIUS) - least) * Math.min(1, (lasts(f) - f.left(slot)) / WIDENS);
		}

		/** Bolts he has thrown. */
		public int strikes(Fighter f) {
			return (int) f.memory(slot)[1];
		}

		@Override
		public void cast(Fighter f, HeroMove h, Press press) {
			f.memory(slot)[0] = h.y;
			// Held from before, it isn't meant for this.
			f.memory(slot)[2] = press.pressed() & Press.FIRE;
		}

		/** The key again ends it. */
		@Override
		public void again(Fighter f, HeroMove h, Press press) {
			f.end(slot, h);
		}

		@Override
		public void step(Fighter f, HeroMove h, Press press, double since) {
			var m = f.memory(slot);
			boolean fire = (press.pressed() & Press.FIRE) != 0;
			if (fire && m[2] == 0 && m[1] < STRIKES) m[1]++;
			m[2] = fire ? 1 : 0;
			var keys = HeroMove.keys(press.yaw(), press.pressed());
			double speed = n(f, FLIES), share = DRAG * HeroMove.STEP;
			h.mode = HeroMove.Mode.LUNGE;
			h.vx += (keys.x() * speed - h.vx) * share;
			h.vz += (keys.z() * speed - h.vz) * share;
			h.vy = Math.clamp((m[0] + HEIGHT - h.y) * 4, -RISES, RISES) + StrictMath.sin(since * 2 * Math.PI) * SWAYS;
		}

		@Override
		public void over(Fighter f, HeroMove h) {
			if (h.mode == HeroMove.Mode.LUNGE) h.mode = HeroMove.Mode.MOVE;
		}
	}

	static final Skill[] ALL = {new LightningBall(), new StaticCharge(), new PowerSurge(), new StormCloud()};
}
