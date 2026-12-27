package dev.deadcraft.fight;

import static dev.deadcraft.fight.Num.METRE;

import dev.deadcraft.move.Feel;
import dev.deadcraft.move.HeroMove;

/** Wraith's four, by Deadlock's numbers (abilities.vdata, build 6965). */
public final class WraithSkills {
	private WraithSkills() {}

	/** Throws a card that finds its target. New ones come from hitting others, not from waiting. */
	public static final class CardTrick extends Skill {
		public static final Num CHARGES = Num.of(2).up(1, 2), DAMAGE = Num.of(45, 0.55).up(2, 40, 0.4), SPADE = Num.of(0.6).up(3, 0.4), DIAMOND = Num.of(0.07).up(3, 0.04), HEART = Num.of(45, 0.5).up(3, 75, 0.5), CLUB = Num.of(0.24).up(3, 0.12),
			JOKERS = Num.of(1).up(3, 1), GAINS = Num.of(0.68).up(3, 0.08);
		public static final double GAP = 0.6, RADIUS = 4 * METRE, SPEED = 1080, DEGREES = 4, HEIGHT = 50, CLUB_S = 3, DIAMOND_S = 5, HEART_OFF_CREATURES = 0.5, ANOTHER = 20 * METRE;
		/** What each hit brings, of the {@link #CARD} a card takes, before {@link #GAINS}. */
		public static final double CARD = 100, BULLET = 4, HEAD = 6, LIGHT = 10, HEAVY = 25, OFF_CREATURES = 0.35;
		private static final double NEVER = 1e9;

		CardTrick() {
			super(0, "citadel_ability_card_toss", "Card Trick");
		}

		@Override
		public int charges(Fighter f) {
			return (int) n(f, CHARGES);
		}

		@Override
		public double cooldown(Fighter f) {
			return NEVER;
		}

		@Override
		public double gap(Fighter f) {
			return GAP;
		}

		/** Its memory: how far the next card is, of {@link #CARD}. The server's to change. */
		@Override
		public boolean keeps() {
			return true;
		}

		@Override
		public String waits(Fighter f) {
			return f.chargesLeft(slot) > 0 ? null : (int) f.memory(slot)[0] + "%";
		}
	}

	/** Is somewhere else, a second later: where she aimed when it began. */
	public static final class ProjectMind extends Skill {
		public static final Num COOLDOWN = Num.of(50).up(3, -32), RANGE = Num.of(25 * METRE).up(1, 15 * METRE), BARRIER = Num.of(0).up(2, 300, 1.7);
		public static final double DELAY = 1, BARRIER_S = 5;
		private static final double PACE = 5.1 * METRE, BACK = 8;

		ProjectMind() {
			super(1, "citadel_ability_projectmind", "Project Mind");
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

		/** Its memory: where to, found when it begins. */
		@Override
		public boolean keeps() {
			return true;
		}

		@Override
		public void before(Fighter f, HeroMove h, Press press, double since) {
			h.pace = Math.min(h.pace, PACE / h.top());
			if (since > 0) return;
			var m = f.memory(slot);
			var from = Shots.from(h, press.yaw(), f.solids);
			var way = Shots.way(press.aimYaw(), press.aimPitch());
			double range = n(f, RANGE), far = range * Math.min(1, Shots.ray(f.solids, from, from.plus(way, range)));
			m[0] = h.x;
			m[1] = h.y;
			m[2] = h.z;
			// Back from what it met until there's room for her: standing there, or with it at her middle or above her head.
			for (; far > 0; far -= BACK) {
				var at = from.plus(way, far);
				for (double down : new double[] {-1, Feel.STANDING / 2, Feel.STANDING + 1}) if (HeroMove.fits(f.solids, at.x(), at.y() - down, at.z())) {
					m[0] = at.x();
					m[1] = at.y() - down;
					m[2] = at.z();
					return;
				}
			}
		}

		@Override
		public void cast(Fighter f, HeroMove h, Press press) {
			var m = f.memory(slot);
			// Something may be there by now.
			if (HeroMove.fits(f.solids, m[0], m[1], m[2])) h.place(m[0], m[1], m[2]);
		}
	}

	/** Shoots faster, and every bullet does more. */
	public static final class FullAuto extends Skill {
		public static final Num COOLDOWN = Num.of(45).up(1, -20), LASTS = Num.of(5).up(2, 3), RATE = Num.of(0.2).up(2, 0.1), DAMAGE = Num.of(2, 0.045).up(3, 0, 0.03);

		FullAuto() {
			super(2, "citadel_ability_wraith_rapidfire", "Full Auto");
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
		public void cast(Fighter f, HeroMove h, Press press) {
			f.put(Effect.FRENZY, n(f, RATE), lasts(f));
			if (up(f, 3)) f.put(Effect.ENDLESS, 1, lasts(f));
		}
	}

	/** Lifts everyone in front of her, and throws them where she looks. */
	public static final class Telekinesis extends Skill {
		public static final Num COOLDOWN = Num.of(150).up(2, -45), DAMAGE = Num.of(100, 1).up(1, 100), RANGE = Num.of(10 * METRE).up(3, 6 * METRE), TOSS = Num.of(13 * METRE).up(3, 6 * METRE), SLOW_S = Num.of(2.25).up(3, 1.5);
		public static final double DELAY = 0.45, LIFTS = 1.25, HEIGHT = 80, SLAM = 0.5, SLAM_RADIUS = 100, SLOW = 0.32;
		/** Half of the 60 there are, taken as the whole angle: a guess. */
		public static final double DEGREES = 30;

		Telekinesis() {
			super(3, "citadel_ability_psychic_lift", "Telekinesis");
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
			return LIFTS;
		}

		@Override
		public boolean aims() {
			return true;
		}

		@Override
		public boolean hands() {
			return true;
		}

		/** They go where she looks in the end. */
		@Override
		public boolean follows() {
			return true;
		}
	}

	static final Skill[] ALL = {new CardTrick(), new ProjectMind(), new FullAuto(), new Telekinesis()};
}
