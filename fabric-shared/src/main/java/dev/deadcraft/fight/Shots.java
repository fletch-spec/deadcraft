package dev.deadcraft.fight;

import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.Solids;

/**
 * Where bullets start, which way they stray and how they fly, and what of a hero they meet. Deadlock's units, Minecraft's axes and degrees.
 * The same on both sides, so the shot a player sees is the one that counts.
 */
public final class Shots {
	/** Where the gun is held: ahead of the feet, to the right and up; crouched, lower. Replays. */
	private static final double AHEAD = 31, RIGHT = 35, UP = 87, UP_CROUCHED = 52, UP_SLIDING = 42;
	/** Kept from a wall the gun would be in. */
	private static final double CLEAR = 6;
	/** Abrams' pellets: a fixed pattern, this many degrees to its unit, and each but the first strays a little by itself. */
	private static final double[][] PATTERN = {{0, 0}, {0.6, 0}, {-0.6, 0}, {0, 0.6}, {0, -0.6}, {0.45, 0.75}, {-0.45, -0.75}, {-0.45, 0.75}, {0.45, -0.75}};
	private static final double PATTERN_SIZE = 2.1, PELLET_STRAY = 0.3;
	/** Bodies: a little narrower than what they bump into things with. */
	private static final double BODY = 17;
	/** How far running ahead leans the head forward, units, and the speed for all of it. */
	private static final double LEAN = 17, LEAN_AT = 300;

	/** How far off a bouncing bullet finds someone: a guess, as the data doesn't say. */
	private static final double BOUNCES = 960;

	private Shots() {}

	public record Point(double x, double y, double z) {
		public Point plus(Point d, double by) {
			return new Point(x + d.x * by, y + d.y * by, z + d.z * by);
		}

		public Point minus(Point o) {
			return new Point(x - o.x, y - o.y, z - o.z);
		}

		public double dot(Point o) {
			return x * o.x + y * o.y + z * o.z;
		}

		public double length() {
			return Math.sqrt(dot(this));
		}

		public Point one() {
			double l = length();
			return l < 1e-9 ? new Point(0, 0, 1) : new Point(x / l, y / l, z / l);
		}
	}

	// ---- shooting ----------------------------------------------------------------------------

	/** Where a hero's bullets start: at the gun, or as near it as a wall lets them. */
	public static Point from(HeroMove h, float yaw, Solids solids) {
		return from(h.x, h.y, h.z, h.crouched, h.mode == HeroMove.Mode.SLIDE, yaw, solids);
	}

	public static Point from(double x, double y, double z, boolean crouched, boolean sliding, float yaw, Solids solids) {
		double a = StrictMath.toRadians(yaw), fx = -StrictMath.sin(a), fz = StrictMath.cos(a);
		var middle = new Point(x, y + (sliding ? UP_SLIDING : crouched ? UP_CROUCHED : UP), z);
		var gun = new Point(x + fx * AHEAD - fz * RIGHT, middle.y, z + fz * AHEAD + fx * RIGHT);
		var way = gun.minus(middle);
		double far = way.length(), free = ray(solids, middle, gun.plus(way.one(), CLEAR));
		return free >= 1 ? gun : middle.plus(way.one(), Math.max(0, free * (far + CLEAR) - CLEAR));
	}

	public static Point way(float yaw, float pitch) {
		double a = StrictMath.toRadians(yaw), p = StrictMath.toRadians(pitch), c = StrictMath.cos(p);
		return new Point(-StrictMath.sin(a) * c, -StrictMath.sin(p), StrictMath.cos(a) * c);
	}

	/** Which way each bullet of that shot goes: {@code spread} is how far it may stray, degrees. */
	public static Point[] ways(Arms.Gun gun, float yaw, float pitch, double spread, int seed, int shot) {
		var ahead = way(yaw, pitch);
		double a = StrictMath.toRadians(yaw), p = StrictMath.toRadians(pitch);
		var right = new Point(-StrictMath.cos(a), 0, -StrictMath.sin(a));
		var up = new Point(-StrictMath.sin(a) * StrictMath.sin(p), StrictMath.cos(p), StrictMath.cos(a) * StrictMath.sin(p));
		var ways = new Point[gun.pellets()];
		for (int i = 0; i < ways.length; i++) {
			// Nearer the middle than evenly over the circle, as measured.
			double far = spread * StrictMath.pow(random(seed, shot, i * 2), 0.75), round = random(seed, shot, i * 2 + 1) * 2 * Math.PI, dx = 0, dy = 0;
			if (ways.length > 1) {
				var at = PATTERN[i % PATTERN.length];
				dx = at[0] * PATTERN_SIZE;
				dy = at[1] * PATTERN_SIZE;
				far = i == 0 ? 0 : far * PELLET_STRAY;
			}
			dx += far * StrictMath.cos(round);
			dy += far * StrictMath.sin(round);
			ways[i] = ahead.plus(right, StrictMath.tan(StrictMath.toRadians(dx))).plus(up, StrictMath.tan(StrictMath.toRadians(dy))).one();
		}
		return ways;
	}

	/** 0 to 1, always the same for the same three numbers. */
	private static double random(int seed, int shot, int which) {
		long h = seed * 0x9E3779B97F4A7C15L ^ shot * 0xC2B2AE3D27D4EB4FL ^ which * 0x165667B19E3779F9L;
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	/** A bullet on its way. */
	public static final class Bullet {
		public final Arms.Gun gun;
		public Point at, speed;
		/** Seconds since the shot, and units flown. */
		public double age, flown;

		public Bullet(Arms.Gun gun, Point at, Point speed) {
			this.gun = gun;
			this.at = at;
			this.speed = speed;
		}

		public boolean spent() {
			return age >= gun.life() || flown >= Arms.RANGE;
		}

		/** Where it would be a step from now with nothing in the way. */
		public Point next() {
			return at.plus(speed, HeroMove.STEP).plus(new Point(0, -1, 0), gun.gravity() * HeroMove.STEP * HeroMove.STEP / 2);
		}

		/** On to {@link #next}, or only that far along to it. */
		public void move(Point to) {
			flown += to.minus(at).length();
			at = to;
			speed = speed.plus(new Point(0, -1, 0), gun.gravity() * HeroMove.STEP);
			age += HeroMove.STEP;
		}
	}

	/** Where to aim to hit something that far across and up, with what the bullet drops on its way; degrees up. */
	public static double drop(Arms.Gun gun, double across, double up) {
		double t = Math.hypot(across, up) / gun.speed();
		return Math.toDegrees(Math.atan2(up + gun.gravity() * t * t / 2, across));
	}

	// ---- hitting -----------------------------------------------------------------------------

	/** How far along the line, 0 to 1, the first solid box is; 1 or more for none. */
	public static double ray(Solids solids, Point a, Point b) {
		var d = b.minus(a);
		double length = d.length();
		int parts = Math.max(1, (int) Math.ceil(length / 128));
		double[] first = {2};
		// In short parts: looking at everything around a long line takes too long.
		for (int i = 0; i < parts && first[0] > 1; i++) {
			double from = i / (double) parts, to = (i + 1) / (double) parts;
			Point p = a.plus(d, from), q = a.plus(d, to);
			solids.near(Math.min(p.x, q.x), Math.min(p.y, q.y), Math.min(p.z, q.z), Math.max(p.x, q.x), Math.max(p.y, q.y), Math.max(p.z, q.z), (x0, y0, z0, x1, y1, z1) -> {
				double in = 0, out = 1;
				for (int k = 0; k < 3; k++) {
					double s = k == 0 ? a.x : k == 1 ? a.y : a.z, v = k == 0 ? d.x : k == 1 ? d.y : d.z, lo = k == 0 ? x0 : k == 1 ? y0 : z0, hi = k == 0 ? x1 : k == 1 ? y1 : z1;
					if (Math.abs(v) < 1e-9) {
						if (s < lo || s > hi) return;
						continue;
					}
					double t0 = (lo - s) / v, t1 = (hi - s) / v;
					in = Math.max(in, Math.min(t0, t1));
					out = Math.min(out, Math.max(t0, t1));
				}
				if (in <= out) first[0] = Math.min(first[0], in);
			});
		}
		return first[0];
	}

	/** Which side of the solid box hit at {@code at} it was, pointing out of it. */
	public static Point side(Solids solids, Point at, Point way) {
		Point[] side = {new Point(-way.x, -way.y, -way.z).one()};
		double[] best = {0.5};
		solids.near(at.x - 1, at.y - 1, at.z - 1, at.x + 1, at.y + 1, at.z + 1, (x0, y0, z0, x1, y1, z1) -> {
			double[] off = {at.x - x0, x1 - at.x, at.y - y0, y1 - at.y, at.z - z0, z1 - at.z};
			for (double o : off) if (o < -0.5) return;
			double[] to = {way.x, -way.x, way.y, -way.y, way.z, -way.z};
			for (int i = 0; i < 6; i++) if (Math.abs(off[i]) < best[0] && to[i] > 0) {
				best[0] = Math.abs(off[i]);
				double s = i % 2 == 0 ? -1 : 1;
				side[0] = new Point(i / 2 == 0 ? s : 0, i / 2 == 1 ? s : 0, i / 2 == 2 ? s : 0);
			}
		});
		return side[0];
	}

	/** Where a hero is, for hitting them. */
	public record Body(double x, double y, double z, double vx, double vz, float yaw, boolean crouched, boolean sliding) {
		/** Gone on as they were for that long, seconds; {@code vy}: how fast they rise. */
		public Body later(double t, double vy) {
			return new Body(x + vx * t, y + vy * t, z + vz * t, vx, vz, yaw, crouched, sliding);
		}

		public Point head(Arms arms) {
			double a = StrictMath.toRadians(yaw), fx = -StrictMath.sin(a), fz = StrictMath.cos(a);
			var h = arms.head();
			double ahead = sliding ? h.slidingAhead() : crouched ? h.crouchedAhead() : 3 + LEAN * Math.clamp((vx * fx + vz * fz) / LEAN_AT, -0.5, 1);
			return new Point(x + fx * ahead, y + (sliding ? h.sliding() : crouched ? h.crouched() : h.standing()), z + fz * ahead);
		}

		/** The lower end of what isn't head: the feet, which go first in a slide. */
		private Point feet() {
			double a = StrictMath.toRadians(yaw), out = sliding ? 40 : 0;
			return new Point(x - StrictMath.sin(a) * out, y + BODY, z + StrictMath.cos(a) * out);
		}

		public Point middle(Arms arms) {
			var h = head(arms);
			var f = feet();
			return new Point((h.x + f.x) / 2, (h.y + f.y) / 2, (h.z + f.z) / 2);
		}

		/** Halfway to another place of theirs, or any other share of the way. */
		public Body to(Body o, double t) {
			float turn = ((o.yaw - yaw) % 360 + 540) % 360 - 180;
			var how = t < 0.5 ? this : o;
			return new Body(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t, vx + (o.vx - vx) * t, vz + (o.vz - vz) * t, yaw + turn * (float) t, how.crouched, how.sliding);
		}
	}

	/** How far along the bullet's way it met them, 0 to 1, and whether in the head. */
	public record Hit(double t, boolean head) {}

	/** Null if it doesn't. The head counts if the bullet meets it at all: it may brush a shoulder first. */
	public static Hit hit(Body body, Arms arms, Point a, Point b, double radius) {
		var head = body.head(arms);
		double inHead = ball(a, b, head, Arms.Head.RADIUS + radius);
		// Up to under the head.
		var feet = body.feet();
		var neck = head.plus(feet.minus(head).one(), Arms.Head.RADIUS + BODY * 0.6);
		double inBody = capsule(a, b, feet, neck, BODY + radius);
		if (inHead <= 1 && (inBody > 1 || inHead - inBody < 40 / Math.max(1, b.minus(a).length()))) return new Hit(inHead, true);
		return inBody <= 1 ? new Hit(inBody, false) : null;
	}

	/** When a point going from a to b first comes that near c; 2 if it doesn't, 0 if it is already. */
	private static double ball(Point a, Point b, Point c, double radius) {
		Point d = b.minus(a), m = a.minus(c);
		double cc = m.dot(m) - radius * radius;
		if (cc <= 0) return 0;
		double aa = d.dot(d), bb = m.dot(d), under = bb * bb - aa * cc;
		if (aa < 1e-12 || under < 0 || bb >= 0) return 2;
		double t = (-bb - Math.sqrt(under)) / aa;
		return t <= 1 ? t : 2;
	}

	private static double capsule(Point a, Point b, Point p, Point q, double radius) {
		double best = Math.min(ball(a, b, p, radius), ball(a, b, q, radius));
		Point axis = q.minus(p), d = b.minus(a), m = a.minus(p);
		double length = axis.length();
		if (length < 1e-6) return best;
		var u = axis.one();
		// The same as a ball, in the plane across the axis.
		Point d2 = d.plus(u, -d.dot(u)), m2 = m.plus(u, -m.dot(u));
		double cc = m2.dot(m2) - radius * radius, aa = d2.dot(d2), bb = m2.dot(d2), t;
		if (cc <= 0) t = 0;
		else {
			double under = bb * bb - aa * cc;
			if (aa < 1e-12 || under < 0 || bb >= 0) return best;
			t = (-bb - Math.sqrt(under)) / aa;
		}
		double along = m.plus(d, t).dot(u);
		return t <= 1 && along >= 0 && along <= length ? Math.min(best, t) : best;
	}

	/**
	 * Which way a bouncing bullet goes on: to whichever of these places is nearest the way it would glance off {@code side} (null: straight on,
	 * through whoever it hit), if any is within its cone, near enough and in sight. Null if none is.
	 */
	public static Point bounce(Arms.Bounce bounce, Point at, Point way, Point side, Iterable<Point> others, Solids solids) {
		var in = way.one();
		var out = side == null ? in : in.plus(side, -2 * in.dot(side)).one();
		Point best = null;
		double most = StrictMath.cos(StrictMath.toRadians(bounce.cone()));
		for (var o : others) {
			var to = o.minus(at);
			double far = to.length();
			if (far < 20 || far > BOUNCES || to.one().dot(out) < most || ray(solids, at, o) <= 1) continue;
			most = to.one().dot(out);
			best = o;
		}
		return best == null ? null : best.minus(at).one();
	}

	/** Whether a melee reaches them: near enough, ahead, and with nothing solid between. */
	public static boolean reaches(HeroMove from, float yaw, Body to, Solids solids) {
		double dx = to.x - from.x, dz = to.z - from.z, across = StrictMath.hypot(dx, dz), a = StrictMath.toRadians(yaw);
		if (across > Arms.REACH + BODY || Math.abs(to.y - from.y) > 110) return false;
		// Someone right against them is ahead whichever way.
		if (across > 30 && (dx * -StrictMath.sin(a) + dz * StrictMath.cos(a)) / across < StrictMath.cos(StrictMath.toRadians(Arms.HALF_ANGLE) + StrictMath.atan2(BODY, across))) return false;
		return ray(solids, new Point(from.x, from.y + 50, from.z), new Point(to.x, to.y + 50, to.z)) > 1;
	}

	/** Whether someone lunging that way has reached them. */
	public static boolean touches(HeroMove from, double wayX, double wayZ, Body to) {
		double dx = to.x - from.x, dz = to.z - from.z, across = StrictMath.hypot(dx, dz);
		return across < Fighter.TOUCHING + BODY && Math.abs(to.y - from.y) < 90 && (across < 1 || (dx * wayX + dz * wayZ) / across > 0.5);
	}
}
