package dev.deadcraft.server.match;

import java.util.random.RandomGenerator;

/**
 * One Sinner's Sacrifice machine being broken: a few full-strength hits, then a needle sweeps round and the last hit
 * breaks it. If that lands while the needle is in the bright window, what it gives is enhanced. Times are Deadlock's own
 * (npc_units.vdata, neutral_sinners_sacrifice: 3 s, a 0.5 s window, and 1.65 times faster 40% of the time). In ticks.
 */
public final class Machine {
	public static final int HITS = 4;
	/** Hits closer together than this count once: a fist is ready again after 5 ticks. */
	public static final int GAP = 10;
	private static final int SWEEP = 60, WINDOW = 10;
	private static final float FAST = 1.65f, FAST_CHANCE = 0.4f;
	/** Where the window may start, as a share of the sweep: never so soon that the hit before runs into it. */
	private static final float EARLIEST = 0.4f, LATEST = 0.75f;

	public enum Result { TOO_SOON, HIT, BROKEN, BROKEN_WELL }

	private int hits, lastHit = -GAP, sweepStart, sweep, windowStart, window;

	public Result hit(int tick, int lateness, RandomGenerator random) {
		if (tick - lastHit < GAP) return Result.TOO_SOON;
		lastHit = tick;
		if (++hits == HITS) return inWindow(tick - lateness) ? Result.BROKEN_WELL : Result.BROKEN;
		if (hits == HITS - 1) {
			boolean fast = random.nextFloat() < FAST_CHANCE;
			sweep = fast ? Math.round(SWEEP / FAST) : SWEEP;
			window = fast ? Math.round(WINDOW / FAST) : WINDOW;
			windowStart = Math.round(sweep * (EARLIEST + (LATEST - EARLIEST) * random.nextFloat()));
			sweepStart = tick;
		}
		return Result.HIT;
	}

	/** {@code tick}: when the player saw what they hit, which is a round trip before the server hears of it. */
	private boolean inWindow(int tick) {
		int at = Math.floorMod(tick - sweepStart, sweep);
		return tick >= sweepStart && at >= windowStart && at <= windowStart + window;
	}

	public int hits() {
		return hits;
	}

	/** The needle is going round. */
	public boolean sweeping() {
		return hits == HITS - 1;
	}

	public int sweepStart() {
		return sweepStart;
	}

	public int sweep() {
		return sweep;
	}

	public int windowStart() {
		return windowStart;
	}

	public int window() {
		return window;
	}
}
