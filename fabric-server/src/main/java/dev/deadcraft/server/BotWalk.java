package dev.deadcraft.server;

import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.BotPaths.Leg;
import dev.deadcraft.server.BotPaths.Spot;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One bot on its way somewhere: the movement keys, step by step, along what {@link BotPaths} found. No Minecraft in here. */
final class BotWalk {
	private static final double B = 64;
	/** Steps with no way made before it's given up. */
	private static final int PATIENCE = 90;
	/** And with a jump put off: stamina comes back in 4.5 s each. */
	private static final int RESTS = 64 * 10;

	private final BotPaths paths;
	private List<Leg> path = List.of();
	private int leg, stuck, since, waited;
	private BotPaths.Search search;
	private Spot begins, joined;
	/** Waits until they stand: a jump under way is finished first. */
	private List<Leg> found;
	/** Places it didn't get to, and how often: each time a longer way round is worth it. */
	private final Map<Long, Integer> barred = new HashMap<>();
	private double nearest = 1e9;
	private int[] trick;
	/** On the run up to a jump that will do. */
	private boolean go;
	/** As it was the step before: the same when there's no more to come. */
	private double stamina;

	BotWalk(BotPaths paths) {
		this.paths = paths;
	}

	/** From here on to there, once the way has been found. */
	void go(Spot from, Spot goal) {
		begins = from;
		search = paths.new Search(from, goal, Map.copyOf(barred));
	}

	/** Looks for it a little longer. Whether that's still going on. */
	boolean search(int most, long nanoseconds) {
		if (search == null) return false;
		search.go(most, System.nanoTime() + nanoseconds);
		if (search.path == null) return true;
		found = search.path;
		search = null;
		return false;
	}

	/** Onto the new way, from wherever along it they've got to by now; or not at all, if they've gone elsewhere. */
	private void join(HeroMove h) {
		int at = near(h, begins) ? 0 : -1;
		for (int i = 0; i < found.size(); i++) if (near(h, found.get(i).to())) at = i + 1;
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

	void stop() {
		path = List.of();
		search = null;
		found = null;
		leg = 0;
		next();
	}

	private void next() {
		nearest = 1e9;
		stuck = waited = 0;
		go = false;
		trick = null;
	}

	/** The next place; null when there's none. */
	Spot to() {
		return leg < path.size() ? path.get(leg).to() : null;
	}

	/** Whether it takes a jump to get there. */
	boolean jumps() {
		return leg < path.size() && path.get(leg).jump();
	}

	/** The keys for the next step, looking straight at {@link #to}; -1 when there's nowhere to go. */
	int keys(HeroMove h) {
		if (found != null && h.grounded) join(h);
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
			barred.merge(to.key(), 1, Integer::sum);
			stop();
			return -1;
		}
		int keys = BotPaths.towards(h, to);
		if (h.grounded && jumps() && cameOff(h, to)) {
			// Down between the two, short of it or before the jump: not that one again, or they'd go round in circles.
			barred.merge(to.key(), 1, Integer::sum);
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
				barred.merge(to.key(), 1, Integer::sum);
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
		if (!h.grounded || go || speed < 60 || paths.floor((h.x + h.vx * 0.2) / B, h.y / B, (h.z + h.vz * 0.2) / B, BotPaths.DROP)) return 0;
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
