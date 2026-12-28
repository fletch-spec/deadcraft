package dev.deadcraft.move;

import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import java.util.ArrayDeque;

/**
 * The player's side of what a {@link Referee} checks: moves the hero at once, remembers the keys, and when told where the hero
 * really was after some step, goes on from there with the keys pressed since.
 */
public final class Predictor {
	/** Ten seconds: anyone further behind than that starts from where they're told. */
	private static final int KEPT = 640;

	private record Kept(int step, Press press) {}

	public HeroMove hero;
	/** Null for one who only moves. */
	public Fighter fighter;
	public Fighter.Near near = Fighter.Near.NOBODY;
	private final ArrayDeque<Kept> since = new ArrayDeque<>();
	private int step, heard;
	/** After every step, and again for those made again; for tests. */
	public Made made = (step, hero) -> {};

	public interface Made {
		void step(int step, HeroMove hero);
	}

	public Predictor(HeroMove hero) {
		this.hero = hero;
	}

	public int step() {
		return step;
	}

	public int heard() {
		return heard;
	}

	public void press(Press press, Solids solids) {
		step++;
		since.add(new Kept(step, press));
		if (since.size() > KEPT) since.remove();
		Fighter.step(fighter, hero, press, solids, near);
		made.step(step, hero);
	}

	/** This is how the hero really was after that step, by these numbers, and what they were doing ({@code fighter}: null for no fighting). */
	public void told(int order, int after, double[] state, Feel feel, Fighter fighter, Solids solids) {
		heard = order;
		hero = new HeroMove(feel);
		hero.state(state);
		this.fighter = fighter;
		step = Math.max(step, after);
		while (!since.isEmpty() && since.peek().step <= after) since.remove();
		made.step(after, hero);
		for (var p : since) {
			Fighter.step(fighter, hero, p.press, solids, near);
			made.step(p.step, hero);
		}
	}
}
