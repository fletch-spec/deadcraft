package dev.deadcraft.fight;

/**
 * One of an ability's numbers, as Deadlock's data files have it: what it is, what each point of spirit adds to it, and what each of the
 * ability's three upgrades adds to both.
 */
public record Num(double base, double spirit, double up1, double up2, double up3, double spirit1, double spirit2, double spirit3) {
	/** Deadlock's metres, in units. */
	public static final double METRE = 39.37;

	public static Num of(double base) {
		return of(base, 0);
	}

	public static Num of(double base, double spirit) {
		return new Num(base, spirit, 0, 0, 0, 0, 0, 0);
	}

	/** The same, with that much more from the upgrade 1, 2 or 3 on. */
	public Num up(int upgrade, double by) {
		return up(upgrade, by, 0);
	}

	public Num up(int upgrade, double by, double bySpirit) {
		return switch (upgrade) {
			case 1 -> new Num(base, spirit, up1 + by, up2, up3, spirit1 + bySpirit, spirit2, spirit3);
			case 2 -> new Num(base, spirit, up1, up2 + by, up3, spirit1, spirit2 + bySpirit, spirit3);
			case 3 -> new Num(base, spirit, up1, up2, up3 + by, spirit1, spirit2, spirit3 + bySpirit);
			default -> throw new IllegalArgumentException("no upgrade " + upgrade);
		};
	}

	/** With that many of the upgrades and that much spirit. */
	public double at(int upgrades, double power) {
		double n = base, s = spirit;
		if (upgrades >= 1) {
			n += up1;
			s += spirit1;
		}
		if (upgrades >= 2) {
			n += up2;
			s += spirit2;
		}
		if (upgrades >= 3) {
			n += up3;
			s += spirit3;
		}
		return n + s * power;
	}
}
