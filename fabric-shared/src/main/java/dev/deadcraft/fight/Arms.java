package dev.deadcraft.fight;

/**
 * What a hero fights with, by Deadlock's numbers (its data files, build 6965; units of 64 to a block, seconds, degrees): health, gun, and
 * where their head is. Here rather than read from a hero's files, because the server decides and may have none; a test holds it against
 * them. What a level adds is for each level after the first.
 */
public record Arms(String hero, double health, double regen, double healthPerLevel, double meleePerLevel, double headMore, double headTaken, Gun gun, Head head) {
	/** Damage left beyond {@link Gun#far}, how far a bullet goes, and how much more a head shot does. */
	public static final double FAR_SHARE = 0.1, RANGE = 7000, HEAD_SHOT = 0.65;

	/** Melee, the same for all six. Its times and speeds are in {@link Fighter}. */
	public static final double LIGHT = 50, HEAVY = 116, REACH = 197, HALF_ANGLE = 30;
	/** What a parry does to whoever it catches: stunned this long, and hurt this much more meanwhile. */
	/** 15 metres, as far as "close" goes for items, units. */
	public static final double CLOSE = 590;
	public static final double PARRY_STUN = 2.75, PARRY_WEAK = 0.25;

	/** Souls for each level, the first at none. */
	private static final int[] LEVELS = {0, 200, 500, 900, 1400, 2000, 2600, 3200, 3900, 4600, 5300, 6000, 6800, 7600, 8400, 9200};
	public static final int LEVEL_MOST = LEVELS.length;

	/**
	 * {@code cycle}: between shots, or from the last of a burst to the next one's first. {@code firstShell}: before the first of a gun loaded
	 * one by one, 0 for a whole magazine at once. {@code spread}: at rest, what each shot adds, the most that comes to, and how fast it goes.
	 */
	public record Gun(double damage, double damagePerLevel, int pellets, double cycle, int burst, double burstGap, int magazine, double reload, double firstShell, double near, double far,
		double speed, double gravity, double life, double radius, double spread, double spreadShot, double spreadMost, double spreadDecay, Bounce bounce) {
		public boolean single() {
			return firstShell > 0;
		}

		/** What one bullet does to a body at that distance, units. */
		public double damage(double distance, int level) {
			double share = 1 - (1 - FAR_SHARE) * Math.clamp((distance - near) / (far - near), 0, 1);
			return (damage + damagePerLevel * (level - 1)) * share;
		}

		Gun spread(double rest, double shot, double most, double decay) {
			return new Gun(damage, damagePerLevel, pellets, cycle, burst, burstGap, magazine, reload, firstShell, near, far, speed, gravity, life, radius, rest, shot, most, decay, bounce);
		}

		Gun bouncing(Bounce b) {
			return new Gun(damage, damagePerLevel, pellets, cycle, burst, burstGap, magazine, reload, firstShell, near, far, speed, gravity, life, radius, spread, spreadShot, spreadMost, spreadDecay, b);
		}
	}

	/** A bullet that goes on, once, to someone this near the way it would glance off, with at least that share of its speed. */
	public record Bounce(double cone, double keep, double damage) {}

	/**
	 * The middle of the head above the feet, standing, crouched and sliding; and how far ahead of them, crouched and sliding. Measured on the
	 * heroes as they're drawn, which is a little larger than they are in Deadlock.
	 */
	public record Head(double standing, double crouched, double sliding, double crouchedAhead, double slidingAhead) {
		public static final double RADIUS = 11;
	}

	/** Points of spirit each level after the first adds. */
	public double spirit() {
		return hero.equals("haze") ? 0.5 : 1.1;
	}

	public static int level(int souls) {
		int level = 1;
		while (level < LEVELS.length && souls >= LEVELS[level]) level++;
		return level;
	}

	/** Souls needed for that level, or -1 past the last. */
	public static int souls(int level) {
		return level > LEVELS.length ? -1 : LEVELS[level - 1];
	}

	/** A bullet that isn't a gun's: an ability's dagger or ball, for {@link Shots.Bullet}. It does no damage by itself. */
	public static Gun thrown(double speed, double fall, double life, double radius) {
		return new Gun(0, 0, 1, 1, 1, 0, 1, 1, 0, 1, 2, speed, fall, life, radius, 0, 0, 0, 0, null);
	}

	public double health(int level) {
		return health + healthPerLevel * (level - 1);
	}

	public double melee(boolean heavy, int level) {
		double light = LIGHT + meleePerLevel * (level - 1);
		return heavy ? light * HEAVY / LIGHT : light;
	}

	/** How much more a head shot from one hero does to another. */
	public static double headShot(Arms from, Arms to) {
		return 1 + HEAD_SHOT * from.headMore * to.headTaken;
	}

	private static Gun gun(double damage, double perLevel, double cycle, int magazine, double reload, double near, double far, double speed, double gravity, double life, double radius) {
		return new Gun(damage, perLevel, 1, cycle, 1, 0, magazine, reload, 0, near, far, speed, gravity * 800, life, radius, 0, 0, 0, 0, null);
	}

	private static final Arms CELESTE = new Arms("unicorn", 655, 1, 35, 1.58, 0.75, 1,
		gun(18.72, 0.861, 0.58, 8, 2, 866.142, 2362.2, 1968.5, 0.2, 5, 18).spread(0, 0.5, 0.5, 2.5).bouncing(new Bounce(30, 0.25, 1)), new Head(97, 75, 49, -2, -3));
	private static final Arms HAZE = new Arms("haze", 695, 2, 35, 1.58, 1, 1,
		gun(5.26, 0.143, 0.105, 25, 2.35, 787, 1811, 30000, 1.5, 3, 3).spread(0, 0.4, 0.5, 4), new Head(95, 67, 46, 20, -17));
	private static final Arms INFERNUS = new Arms("inferno", 785, 2, 41, 1.58, 1, 1,
		gun(5.72, 0.092, 0.105, 27, 2.25, 708.661, 2165.35, 26000, 0.8, 2, 4).spread(0.05, 0.15, 0.75, 2), new Head(112, 65, 45, 30, -3));
	private static final Arms ABRAMS = new Arms("atlas", 760, 1.5, 51, 1.738, 1, 1,
		new Gun(3.78, 0.105, 9, 0.63, 1, 0, 9, 0.3525, 0.705, 669.291, 1574.8, 24000, 640, 2, 3, 2, 0.2, 2, 5, null), new Head(130, 98, 43, 26, -36));
	private static final Arms SEVEN = new Arms("gigawatt", 695, 1, 43, 1.58, 1, 0.45,
		new Gun(11.23, 0.252, 1, 0.2625, 3, 0.084, 29, 2.35, 0, 787, 2264, 25000, 640, 2, 3, 0, 0.2, 1, 3, null), new Head(97, 73, 63, 11, -32));
	private static final Arms WRAITH = new Arms("wraith", 695, 1, 37, 1.58, 1, 1,
		gun(5.64, 0.14, 0.0945, 52, 2.82, 708.661, 2047.24, 22500, 0, 2, 3).spread(0.2, 1, 0.2, 2), new Head(106, 69, 56, 26, -28));

	/** Anyone unknown fights as Celeste, as they move as her. */
	public static Arms of(String hero) {
		return switch (hero) {
			case "haze" -> HAZE;
			case "inferno" -> INFERNUS;
			case "atlas" -> ABRAMS;
			case "gigawatt" -> SEVEN;
			case "wraith" -> WRAITH;
			default -> CELESTE;
		};
	}
}
