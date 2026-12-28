package dev.deadcraft.server;

import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.BotPaths.Leg;
import dev.deadcraft.server.BotPaths.Spot;
import java.util.List;

/** One bot on its way somewhere: the movement keys, step by step, along what {@link BotPaths} found. No Minecraft in here. */
final class BotWalk {
	private static final double B = 64;
	/** Steps with no way made before it's given up. */
	private static final int PATIENCE = 90;
	/** And with a jump put off: stamina comes back in 4.5 s each. */
	private static final int RESTS = 64 * 5;
	/** Places in a line that make a dash worth it. */
	private static final int DASHES = 7;

	private final BotPaths paths;
	private List<Leg> path = List.of();
	private int leg, stuck, since, waited;
	private BotPaths.Search search;
	private Spot begins, joined;
	/** Waits until they stand: a jump under way is finished first. */
	private List<Leg> found;
	/** How many places it didn't get to. */
	private int gaveUp;
	private double nearest = 1e9;
	private int[] trick;
	/** On the run up to a jump that will do. */
	private boolean go;
	private int nowhere;
	/** Whether they were in the air when last asked. */
	private boolean aloft;
	/** As it was the step before: the same when there's no more to come. */
	private double stamina;

	BotWalk(BotPaths paths) {
		this.paths = paths;
	}

	/** From here on to there, once the way has been found. */
	void go(Spot from, Spot goal) {
		begins = from;
		search = paths.new Search(from, goal, paths.barred);
	}

	/** Whether there turned out to be no way there from where they are, time and again. */
	boolean nowhere() {
		if (nowhere < 3) return false;
		nowhere = 0;
		return true;
	}

	/** Looks for it a little longer. Whether that's still going on. */
	boolean search(int most, long nanoseconds) {
		if (search == null) return false;
		search.go(most, System.nanoTime() + nanoseconds);
		if (search.path == null) return true;
		found = search.path;
		search = null;
		nowhere = found.isEmpty() ? nowhere + 1 : 0;
		return false;
	}

	/** Onto the new way, from wherever along it they've got to by now; or not at all, if they've gone elsewhere. */
	private void join(HeroMove h) {
		// On a window sill the way begins on the ground before it. On the edge of the block they stand on they're further from its middle; but while they still move it may be behind them already.
		boolean still = Math.hypot(h.vx, h.vz) < 30 && Math.hypot(begins.ux() - h.x, begins.uz() - h.z) < 1.4 * B && begins.uy() - h.y < 40 && h.y - begins.uy() < 1.3 * B;
		int at = still || near(h, begins) ? 0 : -1;
		for (int i = 0; i < found.size(); i++) if (near(h, found.get(i).to())) {
			// Not quite there: first there, or they'd cut a corner that may go round a hole.
			var to = found.get(i).to();
			at = found.get(i).jump() || Math.hypot(to.ux() - h.x, to.uz() - h.z) < 26 ? i + 1 : i;
		}
		if (at >= 0) {
			path = found;
			joined = begins;
			leg = at;
			next();
		}
		found = null;
	}

	private static boolean near(HeroMove h, Spot s) {
		return Math.hypot(s.ux() - h.x, s.uz() - h.z) < 1.1 * B && Math.abs(s.uy() - h.y) < 40;
	}

	/** For the log. */
	String doing() {
		return (search != null ? "looking for a way, " : "") + (leg < path.size() ? "at " + leg + " of " + path.size() + (jumps() ? ", to jump" : "") + ", stuck " + stuck : "nowhere to go") + ", " + gaveUp + " places given up";
	}

	/** Nowhere to go any more; but a jump that's begun is finished, or they'd come down in between. */
	void stop() {
		search = null;
		found = null;
		if ((aloft || go) && jumps()) {
			path = path.subList(0, leg + 1);
			return;
		}
		path = List.of();
		leg = 0;
		next();
	}

	private void next() {
		nearest = 1e9;
		stuck = waited = 0;
		go = false;
		trick = null;
	}

	/** They didn't get there. Nor would anyone else, most likely. */
	private void bar(Spot to) {
		gaveUp++;
		paths.barred.merge(to.key(), 1, (a, b) -> Math.min(BotPaths.MOST_BARRED, a + b));
	}

	/** The next place; null when there's none. */
	Spot to() {
		return leg < path.size() ? path.get(leg).to() : null;
	}

	/** Whether it takes a jump to get there. */
	boolean jumps() {
		return leg < path.size() && path.get(leg).jump();
	}

	/** Whether the next few places are one after another in a line, on floor: enough of a run for a dash. */
	boolean straight(HeroMove h) {
		int far = leg + DASHES;
		if (!h.grounded || far >= path.size()) return false;
		var to = path.get(far).to();
		double x = to.ux() - h.x, z = to.uz() - h.z, d = Math.hypot(x, z);
		if (d < (DASHES - 1) * B * 0.95) return false;
		for (int i = leg; i <= far; i++) {
			var one = path.get(i);
			if (one.jump() || Math.abs((one.to().ux() - h.x) * z - (one.to().uz() - h.z) * x) / d > 0.6 * B || Math.abs(one.to().uy() - h.y) > 1.1 * B) return false;
		}
		return true;
	}

	/** Whether it's all on foot from one of them to another. */
	private boolean walks(int from, int to) {
		for (int i = from; i < to; i++) if (path.get(i).jump()) return false;
		return true;
	}

	/** The keys for the next step, looking straight at {@link #to}; -1 when there's nowhere to go. */
	int keys(HeroMove h) {
		aloft = !h.grounded;
		if (found != null && h.grounded) join(h);
		// A dash passes some of them by.
		if (h.grounded) for (int i = Math.min(path.size() - 1, leg + DASHES + 2); i > leg; i--) {
			var one = path.get(i);
			if (one.jump() || Math.hypot(one.to().ux() - h.x, one.to().uz() - h.z) >= 26 || Math.abs(h.y - one.to().uy()) >= 40 || !walks(leg, i)) continue;
			leg = i;
			next();
			break;
		}
		while (leg < path.size()) {
			var to = path.get(leg).to();
			if (!(h.grounded && Math.hypot(to.ux() - h.x, to.uz() - h.z) < 26 && Math.abs(h.y - to.uy()) < 40)) break;
			leg++;
			next();
		}
		if (leg >= path.size()) return -1;
		var to = to();
		double far = Math.hypot(to.ux() - h.x, to.uz() - h.z), left = far + Math.abs(to.uy() - h.y);
		if (left < nearest - 4) {
			nearest = left;
			stuck = 0;
		} else if (++stuck > PATIENCE && h.grounded) {
			// It doesn't go: another way.
			bar(to);
			stop();
			return -1;
		}
		int keys = BotPaths.towards(h, to);
		if (h.grounded && jumps() && cameOff(h, to)) {
			// Down between the two, short of it or before the jump: not that one again, or they'd go round in circles.
			bar(to);
			stop();
			return -1;
		}
		if (h.grounded) {
			trick = null;
			if (!jumps()) return keys;
			// Within reach of the edge it's settled whether to go at all: they don't stop at once.
			int run = paths.run(h, to);
			if (run < 0) return keys;
			if (go || waited % 16 == 0 && paths.leap(h, to, run)) {
				go = true;
				return keys | (run == 0 ? HeroMove.JUMP | HeroMove.JUMP_PRESSED : 0);
			}
			boolean rested = h.stamina == stamina;
			stamina = h.stamina;
			if (++waited > (rested ? 48 : RESTS)) {
				bar(to);
				stop();
				return -1;
			}
			stuck = 0;
			// Against the way they still go; then they stand, and rest until it will do.
			double speed = Math.hypot(h.vx, h.vz), on = (h.vx * (to.ux() - h.x) + h.vz * (to.uz() - h.z)) / Math.max(1, far);
			return speed > 40 && on > 0 ? HeroMove.BACK : 0;
		}
		go = false;
		if (!jumps()) return keys;
		if (h.mode != HeroMove.Mode.MOVE) return keys | HeroMove.JUMP;
		// In the air: how it can be made to arrive, worked out again now and then.
		if (trick == null || trick[0] < since && trick[1] < since && since >= 12) {
			trick = paths.trick(h, to);
			if (trick == null) trick = new int[] {h.vy < -100 && h.airJumps() == 0 ? 0 : -1, -1};
			since = 0;
		}
		keys |= HeroMove.JUMP | (since == trick[0] ? HeroMove.JUMP_PRESSED : 0) | (since == trick[1] ? HeroMove.DASH_PRESSED : 0);
		since++;
		return keys;
	}

	/** Whether they stand well below where the jump was to begin, and not where it was to end. */
	private boolean cameOff(HeroMove h, Spot to) {
		var from = leg > 0 ? path.get(leg - 1).to() : joined;
		return h.y < from.uy() - 1.2 * B && Math.hypot(from.ux() - h.x, from.uz() - h.z) > 1.5 * B && Math.hypot(to.ux() - h.x, to.uz() - h.z) > 1.5 * B;
	}

	/** The keys that keep them from going over an edge they didn't mean to, looking along {@code yaw}; 0 when they aren't about to. */
	int hold(HeroMove h, float yaw) {
		double speed = Math.hypot(h.vx, h.vz);
		// However slowly: they'd creep over it.
		double ahead = Math.max(0.2, 14 / Math.max(1, speed));
		if (!h.grounded || go || speed < 12 || paths.floor((h.x + h.vx * ahead) / B, h.y / B, (h.z + h.vz * ahead) / B, BotPaths.DROP)) return 0;
		return along(Math.toDegrees(Math.atan2(h.vx, -h.vz)) - yaw);
	}

	/** The movement keys nearest to that far round from where they look, degrees. */
	static int along(double turn) {
		return switch (Math.floorMod(Math.round(turn / 45), 8)) {
			case 0 -> HeroMove.AHEAD;
			case 1 -> HeroMove.AHEAD | HeroMove.RIGHT;
			case 2 -> HeroMove.RIGHT;
			case 3 -> HeroMove.BACK | HeroMove.RIGHT;
			case 4 -> HeroMove.BACK;
			case 5 -> HeroMove.BACK | HeroMove.LEFT;
			case 6 -> HeroMove.LEFT;
			default -> HeroMove.AHEAD | HeroMove.LEFT;
		};
	}
}
