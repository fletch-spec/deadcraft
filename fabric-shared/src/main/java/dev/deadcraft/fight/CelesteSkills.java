package dev.deadcraft.fight;

import static dev.deadcraft.fight.Num.METRE;

import dev.deadcraft.move.HeroMove;

/** Celeste's four, by Deadlock's numbers (abilities.vdata, build 6965). */
public final class CelesteSkills {
	private CelesteSkills() {}

	/** A flare in front of her. Whoever it hits is hurt more by her bullets, and what her abilities do to them heals her. */
	public static final class RadiantBlast extends Skill {
		public static final Num COOLDOWN = Num.of(20).up(2, -10), RANGE = Num.of(10 * METRE).up(2, 3 * METRE), FLARE = Num.of(40, 0.47), LASTS = Num.of(8, 0.05), BULLET = Num.of(15, 0.34).up(3, 22, 0.2), HEALS = Num.of(0.18).up(1, 0.15);
		/** Half of the whole angle: 70, and 30 more for what it hits. */
		public static final double DELAY = 0.3, DEGREES = 50;
		/** It reaches further the faster she is, up to that. */
		private static final double FURTHER = 0.25, FASTEST = 650, DRAG = 3, FALLS = 1;

		RadiantBlast() {
			super(0, "ability_unicorn_radiantblast", "Radiant Blast");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public double delay(Fighter f) {
			return DELAY;
		}

		/** Its memory: how much further it reaches, by how fast she was when it began. */
		@Override
		public boolean keeps() {
			return true;
		}

		public double range(Fighter f) {
			return n(f, RANGE) * (1 + f.memory(slot)[0]);
		}

		/** She hangs in the air. */
		@Override
		public void before(Fighter f, HeroMove h, Press press, double since) {
			if (since <= 0) f.memory(slot)[0] = FURTHER * Math.min(1, h.speed() / FASTEST);
			if (h.grounded || h.vy > 0) return;
			h.fall = 0;
			h.airSlow = DRAG;
			h.vy = Math.max(h.vy, -FALLS);
		}
	}

	/** A barrier that bursts when it's broken or over, and silences everyone near. */
	public static final class PrismaticGuard extends Skill {
		public static final Num COOLDOWN = Num.of(38).up(3, -20), BARRIER = Num.of(100, 0.8).up(2, 70, 0.76), SILENCE = Num.of(1.75).up(3, 0.75), SPEED = Num.of(0).up(1, 3.5 * METRE);
		public static final double LASTS = 4, RADIUS = 14 * METRE, SHARE = 0.5;

		PrismaticGuard() {
			super(1, "ability_unicorn_prismaticguard", "Prismatic Guard");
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
		public void step(Fighter f, HeroMove h, Press press, double since) {
			h.pace += n(f, SPEED) / h.top();
		}
	}

	/** Light falls out of the sky, and each hero it hits makes her stronger. */
	public static final class LuminousStrike extends Skill {
		public static final Num COOLDOWN = Num.of(33).up(2, -22), CHARGES = Num.of(1).up(1, 2), RANGE = Num.of(25 * METRE).up(2, 5 * METRE), DAMAGE = Num.of(55, 0.63).up(2, 70), SPIRIT = Num.of(6).up(3, 5), RATE = Num.of(0).up(3, 0.09);
		public static final double DELAY = 0.2, GAP = 2, FALLS = 1.4, RADIUS = 8 * METRE, LASTS = 30, COMES = 0.75;
		public static final int MOST = 6;

		LuminousStrike() {
			super(2, "ability_unicorn_luminousstrike", "Luminous Strike");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public int charges(Fighter f) {
			return (int) n(CHARGES, f);
		}

		@Override
		public double gap(Fighter f) {
			return GAP;
		}

		@Override
		public double delay(Fighter f) {
			return DELAY;
		}

		@Override
		public boolean aims() {
			return true;
		}

		/** Its memory: how many she has hit, and until when that counts. The server's to change. */
		@Override
		public boolean keeps() {
			return true;
		}

		public int stacks(Fighter f) {
			var m = f.memory(slot);
			return f.time() < m[1] ? (int) m[0] : 0;
		}

		/** The server's: that many more. */
		public void stack(Fighter f, int more) {
			var m = f.memory(slot);
			m[0] = Math.min(MOST, stacks(f) + more);
			m[1] = f.time() + LASTS;
		}

		@Override
		public double boost(Fighter f, Boost which) {
			return which == Boost.SPIRIT ? stacks(f) * n(SPIRIT, f) : which == Boost.FIRE_RATE ? stacks(f) * n(RATE, f) : 0;
		}

		/** Those that spirit adds nothing to: it's asked for while spirit is being worked out. */
		private double n(Num num, Fighter f) {
			return num.at(f.tier(slot), 0);
		}
	}

	/** She holds up an orb for as long as she likes, and throws it: it jumps from one to the next. */
	public static final class DazzlingOrb extends Skill {
		public static final Num COOLDOWN = Num.of(170).up(3, -30), DAMAGE = Num.of(125, 0.6).up(2, 90, 0.45), SLOW = Num.of(0.28).up(1, 0.14), SHORT_DASH = Num.of(0.22).up(1, 0.14), BOUNCES = Num.of(8).up(3, 6);
		public static final double DELAY = 0.75, SLOW_S = 1.5, NEAR = 15 * METRE, NEARER = 13.5 * METRE, WAITS = 3.25, RADIUS = 40, TURNS = 0.9;
		private static final double[] SPEEDS = {0, 230, 0.25, 580, 0.7, 825, 0.9, 875, 1, 930, 1.3, 1100};
		/** How fast she may fall, by how long she has held it. */
		private static final double[] FALLS = {0, 35, 3.1, 35, 3.62, 190, 4.75, 264, 5.52, 322, 6, 371};
		private static final double FOREVER = 9999, DRAG = 0.35;

		DazzlingOrb() {
			super(3, "ability_unicorn_dazzlingorb", "Dazzling Orb");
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
			return FOREVER;
		}

		@Override
		public boolean hands() {
			return true;
		}

		/** How fast it flies that long after it was thrown, or last hit someone. */
		public static double speed(double since) {
			return along(SPEEDS, since);
		}

		/** Its memory: whether she has thrown it, and whether the attack button was down. */
		public boolean thrown(Fighter f) {
			return f.memory(slot)[0] > 0;
		}

		@Override
		public void before(Fighter f, HeroMove h, Press press, double since) {
			floats(h, 0);
		}

		@Override
		public void cast(Fighter f, HeroMove h, Press press) {
			f.memory(slot)[1] = 1;
		}

		/** The key again throws it, and the attack button does too, if it wasn't down from before. */
		@Override
		public void again(Fighter f, HeroMove h, Press press) {
			f.memory(slot)[0] = 1;
			f.end(slot, h);
		}

		@Override
		public void step(Fighter f, HeroMove h, Press press, double since) {
			var m = f.memory(slot);
			boolean fire = (press.pressed() & Press.FIRE) != 0;
			if (fire && m[1] == 0) again(f, h, press);
			m[1] = fire ? 1 : 0;
			floats(h, since);
		}

		private static void floats(HeroMove h, double since) {
			if (h.grounded) return;
			h.airSlow = DRAG;
			h.vy = Math.max(h.vy, -along(FALLS, since));
		}

		/** Between the two nearest of a list of times and values. */
		private static double along(double[] curve, double t) {
			int i = 2;
			while (i < curve.length - 2 && curve[i] < t) i += 2;
			return curve[i - 1] + (curve[i + 1] - curve[i - 1]) * Math.clamp((t - curve[i - 2]) / (curve[i] - curve[i - 2]), 0, 1);
		}
	}

	static final Skill[] ALL = {new RadiantBlast(), new PrismaticGuard(), new LuminousStrike(), new DazzlingOrb()};
}
