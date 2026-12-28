package dev.deadcraft.move;

import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;

/**
 * The server's side of one player's movement: takes the keys they pressed, step by step, and moves their hero itself among the
 * server's own blocks. Where that comes out is where they are; what the player's game claims is only compared, to tell it when it
 * has gone wrong. So nobody can go anywhere that keys couldn't have taken them, nor take more steps than there was time for.
 */
public final class Referee {
	/** Steps that may come at once, after the connection held them up. */
	private static final double BURST = 64;
	/** More than that wait their turn; more than this many waiting are never made. */
	private static final int WAITING = 64;
	/** Clocks differ a little. */
	private static final double FASTER = 1.02;
	/** This many steps behind the time, it goes on by itself, without keys. */
	private static final double HANGING = 96;
	/** Of the time that passes on the ground, how much a player's game may leave out for good: a slow one does, and nobody's abilities last longer for it. */
	private static final double FORGIVEN = 0.05;
	/** A server's tick is 3.2 steps; one much longer than that is the server's own trouble (or a paused game). */
	private static final double SERVER_LATE = 8;
	/** The player's own game may be this far off before it's told, Deadlock's units: more than rounding, less than can be seen. */
	private static final double CLOSE = 2;

	/** {@code with}: whatever came with those keys, for the one who asks what they saw. */
	private record Due(Press press, boolean last, float x, float y, float z, int heard, Object with, double before) {}

	public final HeroMove hero;
	/** Null for one who only moves. */
	public Fighter fighter;
	/** Whether a lunge has met someone; asked during a step. */
	public Fighter.Near near = Fighter.Near.NOBODY;
	/** The last of the player's steps that was made, or never will be. */
	private int step;
	private int order;
	private boolean tell;
	/** Steps there's time for; and how many fewer were made than there was time for, but for what's {@link #FORGIVEN}. */
	private double credit = BURST, at = Double.NaN, behind;
	/** Steps there was time for while the server was held up. */
	private double late;
	private final ArrayDeque<Due> due = new ArrayDeque<>();
	/** Times the player's game was somewhere else, steps there was no time for, and steps it fell without keys. */
	private int wrong, dropped, hung;
	private Press press = new Press(0, 0);
	private Object with;
	private double before;
	private double off;

	public Referee(HeroMove hero) {
		this.hero = hero;
	}

	/** Goes on from another of the same player's: beginning again gives nobody more time. */
	public Referee(HeroMove hero, Referee before) {
		this(hero);
		credit = before.credit;
		late = before.late;
		at = before.at;
		behind = before.behind;
	}

	public int step() {
		return step;
	}

	/** How many times the player has been told where they are. */
	public int order() {
		return order;
	}

	/** The way they looked in the last step. */
	public float yaw() {
		return press.yaw();
	}

	/** The keys of the last step. */
	public Press press() {
		return press;
	}

	/** What came with them, and how much older than that what they saw was, steps. */
	public Object with() {
		return with;
	}

	public double before() {
		return before;
	}

	public int wrong() {
		return wrong;
	}

	public int dropped() {
		return dropped;
	}

	public int hung() {
		return hung;
	}

	/**
	 * Steps from the player's game: the first one's number, each one's keys, where it thinks it is after the last, and the last
	 * {@link #order} it had heard of by then. {@code with}: anything, kept with them; {@code ages}: see {@link #before}.
	 */
	public void take(int first, List<Press> presses, double[] ages, float x, float y, float z, int heard, Object with) {
		if (first != step + due.size() + 1) {
			// Some are missing: nothing can be made of what's between.
			due.clear();
			step = first - 1;
			off = Double.NaN;
			wrong++;
			tell = true;
		}
		int n = presses.size();
		for (int i = 0; i < n; i++) due.add(new Due(presses.get(i), i == n - 1, x, y, z, heard, with, ages[i]));
	}

	/** Makes the steps there has been time for by {@code now}, seconds. {@code each}: after every step. */
	public void run(double now, Solids solids, Consumer<HeroMove> each) {
		double passed = 0;
		if (!Double.isNaN(at)) {
			double more = Math.max(0, now - at) / HeroMove.STEP;
			// Unless it's the server that was: their keys are here already, waiting to be read.
			double usual = Math.min(more, SERVER_LATE);
			behind += usual;
			passed = usual;
			credit = Math.min(credit + usual * FASTER, BURST);
			// A server that was held up itself has as many more to make, now or never.
			late = Math.max(0, late - usual) + (more - usual) * FASTER;
		}
		at = now;
		while (!due.isEmpty() && (late >= 1 || credit >= 1)) {
			if (late >= 1) late--;
			else credit--;
			behind = Math.max(0, behind - 1);
			step++;
			var d = due.remove();
			press = d.press;
			with = d.with;
			before = d.before;
			Fighter.step(fighter, hero, press, solids, near);
			each.accept(hero);
			if (d.last && d.heard >= order && !tell && !(Math.abs(hero.x - d.x) <= CLOSE && Math.abs(hero.y - d.y) <= CLOSE && Math.abs(hero.z - d.z) <= CLOSE)) {
				off = Math.sqrt((hero.x - d.x) * (hero.x - d.x) + (hero.y - d.y) * (hero.y - d.y) + (hero.z - d.z) * (hero.z - d.z));
				wrong++;
				tell = true;
			}
		}
		while (due.size() > WAITING) {
			due.remove();
			step++;
			dropped++;
			tell = true;
		}
		// Standing still, there's nothing to fall; but what's on a fighter goes by their steps, and has to end.
		if (hero.held || hero.grounded && fighter == null) behind = 0;
		else if (hero.grounded) behind = Math.max(0, behind - passed * FORGIVEN);
		for (; behind > HANGING; behind--) {
			press = new Press(press.yaw(), 0);
			Fighter.step(fighter, hero, press, solids, Fighter.Near.NOBODY);
			hung++;
			each.accept(hero);
			tell = true;
			if (hero.grounded && fighter == null) behind = 0;
		}
	}

	/** The player's steps go on from this one, not from the first. */
	public void from(int next) {
		step = next - 1;
	}

	/** How far off their game was when it was last wrong, Deadlock's units; NaN if steps were missing. */
	public double off() {
		return off;
	}

	/** Something in the game has just moved or changed the hero: the player's own must be told. */
	public void changed() {
		tell = true;
	}

	/** Whether the player must be told where they are now, once: with {@link #order}, {@link #step} and the hero's state. */
	public boolean tell() {
		if (!tell) return false;
		tell = false;
		order++;
		return true;
	}
}
