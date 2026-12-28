package dev.deadcraft.fight;

import static dev.deadcraft.fight.Num.METRE;

import dev.deadcraft.move.HeroMove;

/** Haze's four, by Deadlock's numbers (abilities.vdata, build 6965). */
public final class HazeSkills {
	private HazeSkills() {}

	/** A dagger that puts whoever it hits to sleep. */
	public static final class SleepDagger extends Skill {
		public static final Num COOLDOWN = Num.of(30).up(3, -17), DAMAGE = Num.of(65, 2.2), SLEEP = Num.of(2.75).up(2, 1), BULLET_WEAK = Num.of(0).up(1, 0.1), STACKS = Num.of(0).up(2, 15),
			SLOW = Num.of(0).up(3, 0.4), DASH_SLOW = Num.of(0).up(3, 0.45);
		public static final double DELAY = 0.2, WEAK_S = 6, SLOW_S = 3, SPEED = 3500, FALL = 0.2 * 800, RADIUS = 24.5, WALL_RADIUS = 1.5, LIFE = 2;

		SleepDagger() {
			super(0, "ability_sleep_dagger", "Sleep Dagger");
		}

		@Override
		public double cooldown(Fighter f) {
			return n(f, COOLDOWN);
		}

		@Override
		public double delay(Fighter f) {
			return DELAY;
		}
	}

	/** Gone from sight until she shoots or strikes. */
	public static final class SmokeBomb extends Skill {
		public static final Num COOLDOWN = Num.of(33), LASTS = Num.of(8, 0.1), FASTER = Num.of(0).up(1, 7 * METRE), CHARGES = Num.of(1).up(2, 2), LIFESTEAL = Num.of(0).up(3, 0.5);
		/** Fades this long; whoever is this near sees her all the same, and everyone does for this long after she's been hurt. */
		public static final double GAP = 7, FADE = 1.5, SPOTTED = 18 * METRE, SPOTTED_S = 0.5, HURT_S = 1.5, LIFESTEAL_S = 5;

		SmokeBomb() {
			super(1, "ability_smoke_bomb", "Smoke Bomb");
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
		public double lasts(Fighter f) {
			return n(f, LASTS);
		}

		@Override
		public void cast(Fighter f, HeroMove h, Press press) {
			if (up(f, 3)) f.cleanse();
			f.take(Effect.INVISIBLE);
			f.put(Effect.INVISIBLE, 1, lasts(f));
			if (up(f, 1)) f.put(Effect.HASTE, n(f, FASTER), lasts(f));
		}

		@Override
		public void step(Fighter f, HeroMove h, Press press, double since) {
			if ((f.happened & (Fighter.FIRED | Fighter.SWUNG | Fighter.LUNGED)) != 0 || f.casting(3)) f.end(slot, h);
		}

		@Override
		public void over(Fighter f, HeroMove h) {
			f.take(Effect.INVISIBLE);
			f.take(Effect.HASTE, n(f, FASTER));
			if (up(f, 3)) f.put(Effect.LIFESTEAL, n(f, LIFESTEAL), LIFESTEAL_S);
		}
	}

	/** The more of her bullets have hit someone lately, the more each does. */
	public static final class Fixation extends Skill {
		public static final Num LASTS = Num.of(6).up(2, 5), MOST = Num.of(40).up(2, 40), EACH = Num.of(0.2).up(3, 0.11, 0.00035), BURST = Num.of(0).up(1, 40, 0.8), SLOW = Num.of(0).up(1, 0.12);
		public static final int HEAD = 3, BURST_EVERY = 20;
		public static final double SLOW_S = 2;

		Fixation() {
			super(2, "ability_stacking_damage", "Fixation");
		}

		@Override
		public boolean passive() {
			return true;
		}
	}

	/** Shoots whoever is around her by itself, and is hard to hit. */
	public static final class BulletDance extends Skill {
		public static final Num COOLDOWN = Num.of(165).up(3, -65), LASTS = Num.of(3.5, 0.03), FASTER = Num.of(0.25).up(2, 0.1), MORE = Num.of(7).up(1, 7), SPEED = Num.of(4 * METRE).up(2, 3 * METRE), EVASION = Num.of(0.3).up(3, 0.4);
		public static final double DELAY = 0.4, RADIUS = 16 * METRE, LEAST = 5;

		BulletDance() {
			super(3, "ability_bullet_flurry", "Bullet Dance");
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
		public boolean hands() {
			return true;
		}

		@Override
		public void cast(Fighter f, HeroMove h, Press press) {
			f.put(Effect.EVASION, n(f, EVASION), lasts(f));
		}

		/** Seconds from one of its shots to the next. */
		public double every(Fighter f) {
			return Math.min(1 / LEAST, f.arms.gun().cycle() / (1 + f.boost(Boost.FIRE_RATE) + f.sum(Effect.FRENZY) + n(f, FASTER)));
		}

		@Override
		public void step(Fighter f, HeroMove h, Press press, double since) {
			// Its shots, for both sides: when the next is due, how many there are in this step, and how many there have been.
			var m = f.memory(slot);
			m[1] = 0;
			while (since >= m[0]) {
				m[0] += every(f);
				m[1]++;
				m[2]++;
			}
			h.sprints = false;
			h.pace *= n(f, SPEED) / h.top();
		}

		@Override
		public void over(Fighter f, HeroMove h) {
			f.take(Effect.EVASION);
		}
	}

	static final Skill[] ALL = {new SleepDagger(), new SmokeBomb(), new Fixation(), new BulletDance()};
}
