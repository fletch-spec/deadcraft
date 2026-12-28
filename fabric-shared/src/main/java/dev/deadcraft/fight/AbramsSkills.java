package dev.deadcraft.fight;

import static dev.deadcraft.fight.Num.METRE;

import dev.deadcraft.move.HeroMove;

/** Abrams' four, by Deadlock's numbers (abilities.vdata, build 6965). */
public final class AbramsSkills {
	private AbramsSkills() {}

	/** Hurts everyone near him, and heals him by most of it. */
	public static final class SiphonLife extends Skill {
		public static final Num COOLDOWN = Num.of(42).up(1, -20), LASTS = Num.of(4).up(2, 2), RADIUS = Num.of(8 * METRE).up(3, 2 * METRE), DPS = Num.of(22, 0.6).up(3, 22, 0.12);
		public static final double TICK = 0.25, HEALS = 0.7, HEALS_OFF_CREATURES = 0.35;

		SiphonLife() {
			super(0, "citadel_ability_bull_heal", "Siphon Life");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public double lasts(Fighter f) {
			return n(f, LASTS);
		}
	}

	/** Runs straight on, taking along whoever he runs into; a wall stuns them. He turns slowly, and can jump. */
	public static final class ShoulderCharge extends Skill {
		public static final Num COOLDOWN = Num.of(33).up(3, -18), DAMAGE = Num.of(30, 1.4), STUN = Num.of(0.3).up(2, 0.8), SLOW = Num.of(0).up(1, 0.32), POWER = Num.of(0).up(3, 1.5);
		/** TOSS: how fast those he hasn't brought to a wall fly up when it's over. A guess, as is that he gets faster evenly. */
		public static final double LASTS = 1.4, SPEED = 18.75 * METRE, SPEED_MOST = 30 * METRE, TURN = 140, RADIUS = 2.2 * METRE, SLOW_S = 3, POWER_S = 6, AHEAD = 120, UP = 30, TOSS = 300;

		ShoulderCharge() {
			super(1, "citadel_ability_bull_charge", "Shoulder Charge");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public double lasts(Fighter f) {
			return LASTS;
		}

		@Override
		public boolean hands() {
			return true;
		}

		/** The way he runs, radians, as Minecraft's yaw. */
		public double way(Fighter f) {
			return f.memory(slot)[0];
		}

		/** Whether a wall ended it. */
		public boolean wall(Fighter f) {
			return f.memory(slot)[1] != 0;
		}

		private static double speed(Fighter f, double since) {
			return (SPEED + (SPEED_MOST - SPEED) * Math.min(1, since / LASTS)) * (1 - f.amount(Effect.SLOW));
		}

		@Override
		public void step(Fighter f, HeroMove h, Press press, double since) {
			var m = f.memory(slot);
			double to = StrictMath.toRadians(press.yaw()), most = StrictMath.toRadians(TURN) * HeroMove.STEP;
			m[0] = since == 0 ? to : m[0] + Math.clamp(StrictMath.IEEEremainder(to - m[0], 2 * Math.PI), -most, most);
			double speed = speed(f, since);
			h.mode = HeroMove.Mode.MOVE;
			h.carried = true;
			h.vx = -StrictMath.sin(m[0]) * speed;
			h.vz = StrictMath.cos(m[0]) * speed;
		}

		@Override
		public void moved(Fighter f, HeroMove h, Press press, double since) {
			var m = f.memory(slot);
			// Along a wall he goes on; into one, not.
			if (h.vx * -StrictMath.sin(m[0]) + h.vz * StrictMath.cos(m[0]) > speed(f, since) / 2) return;
			m[1] = 1;
			f.end(slot, h);
		}
	}

	/** Heals by a part of whatever hurts him. */
	public static final class InfernalResilience extends Skill {
		public static final Num SHARE = Num.of(0.13).up(3, 0.09), REGEN = Num.of(1), HEALTH = Num.of(0).up(1, 200), MELEE = Num.of(0).up(2, 0.18), STEADY = Num.of(0).up(3, 0.2);
		public static final double OVER = 20, OFF_CREATURES = 0.4;

		InfernalResilience() {
			super(2, "citadel_ability_passive_beefy", "Infernal Resilience");
		}

		@Override
		public boolean passive() {
			return true;
		}

		@Override
		public double boost(Fighter f, Boost which) {
			return switch (which) {
				case MORE_REGEN -> n(f, REGEN);
				case MORE_HEALTH -> n(f, HEALTH);
				case STEADY -> n(f, STEADY);
				default -> 0;
			};
		}
	}

	/** Up into the air, on for a while, and down where he aims, on everyone there. */
	public static final class SeismicImpact extends Skill {
		public static final Num COOLDOWN = Num.of(215).up(1, -30), DAMAGE = Num.of(100, 2.325), RADIUS = Num.of(9 * METRE).up(3, 6 * METRE), STUN = Num.of(1.6).up(2, 0.8), UNSTOPPABLE = Num.of(0).up(3, 5);
		public static final double DELAY = 0.2, HEIGHT = 6 * METRE, TOSS = 450;
		private static final double RISES = 1.5, HOVERS = 3, FORWARD = 625, UP = 850, FULL = 0.1, TURN = 300, KEEPS = 0.9, STEERS = 20, CRASH = 6000, STEEP = 30, CRASHES = 4;
		/** How much of its speed the way down has, by the seconds since it began. */
		private static final double[] CURVE = {0.275, 0, 0.504, 0.15, 1.064, 1};
		/** What he's at: in {@link Fighter#memory}'s first, with when that began in the second. */
		private static final int RISING = 0, HOVERING = 1, CRASHING = 2, LANDED = 3;

		SeismicImpact() {
			super(3, "citadel_ability_bull_leap", "Seismic Impact");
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
			return RISES + HOVERS + 0.1;
		}

		@Override
		public boolean hands() {
			return true;
		}

		@Override
		public boolean follows() {
			return true;
		}

		public boolean crashing(Fighter f) {
			return f.memory(slot)[0] == CRASHING;
		}

		public boolean landed(Fighter f) {
			return f.memory(slot)[0] == LANDED;
		}

		@Override
		public void cast(Fighter f, HeroMove h, Press press) {
			f.memory(slot)[2] = StrictMath.toRadians(press.yaw());
			f.put(Effect.UNSTOPPABLE, 1, n(f, UNSTOPPABLE));
		}

		@Override
		public void step(Fighter f, HeroMove h, Press press, double since) {
			var m = f.memory(slot);
			h.mode = HeroMove.Mode.LUNGE;
			// Pressed on the way up already, it counts when he's there.
			if (m[0] == RISING && since >= RISES) {
				m[0] = HOVERING;
				m[1] = since;
			}
			if (m[0] == HOVERING && ((press.pressed() & Press.FIRE) != 0 || since - m[1] >= HOVERS)) {
				m[0] = CRASHING;
				m[1] = since;
				m[2] = StrictMath.toRadians(press.aimYaw());
				m[3] = StrictMath.toRadians(Math.max(STEEP, press.aimPitch()));
				f.until(slot, CRASHES);
			}
			if (m[0] == RISING) {
				double most = StrictMath.toRadians(TURN) * HeroMove.STEP, share = Math.min(1, (since + HeroMove.STEP) / FULL);
				m[2] += Math.clamp(StrictMath.IEEEremainder(StrictMath.toRadians(press.yaw()) - m[2], 2 * Math.PI), -most, most);
				h.vx = -StrictMath.sin(m[2]) * FORWARD * share;
				h.vy = UP * share;
				h.vz = StrictMath.cos(m[2]) * FORWARD * share;
			} else if (m[0] == HOVERING) {
				var keys = HeroMove.keys(press.yaw(), press.pressed());
				h.vx = h.vx * KEEPS + keys.x() * STEERS;
				h.vy *= KEEPS;
				h.vz = h.vz * KEEPS + keys.z() * STEERS;
			} else {
				double speed = speed(since - m[1]), flat = StrictMath.cos(m[3]) * speed;
				h.vx = -StrictMath.sin(m[2]) * flat;
				h.vy = -StrictMath.sin(m[3]) * speed;
				h.vz = StrictMath.cos(m[2]) * flat;
			}
		}

		private static double speed(double since) {
			for (int i = 0; i < CURVE.length - 2; i += 2)
				if (since < CURVE[i + 2]) return CRASH * (CURVE[i + 1] + (CURVE[i + 3] - CURVE[i + 1]) * Math.max(0, since - CURVE[i]) / (CURVE[i + 2] - CURVE[i]));
			return CRASH;
		}

		@Override
		public void moved(Fighter f, HeroMove h, Press press, double since) {
			var m = f.memory(slot);
			// Something under him has taken his speed: the ground.
			if (m[0] != CRASHING || speed(since - m[1]) == 0 || h.vy < 0) return;
			m[0] = LANDED;
			f.end(slot, h);
			h.vx = h.vz = 0;
		}

		@Override
		public void over(Fighter f, HeroMove h) {
			if (h.mode == HeroMove.Mode.LUNGE) h.mode = HeroMove.Mode.MOVE;
		}
	}

	static final Skill[] ALL = {new SiphonLife(), new ShoulderCharge(), new InfernalResilience(), new SeismicImpact()};
}
