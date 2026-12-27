package dev.deadcraft.move;

import java.util.ArrayDeque;

/**
 * The player's side of what a {@link Referee} checks: moves the hero at once, remembers the keys, and when told where the hero
 * really was after some step, goes on from there with the keys pressed since.
 */
public final class Predictor {
	/** Ten seconds: anyone further behind than that starts from where they're told. */
	private static final int KEPT = 640;

	private record Press(int step, float yaw, int pressed) {}

	public HeroMove hero;
	private final ArrayDeque<Press> since = new ArrayDeque<>();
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

	public void press(float yaw, int pressed, Solids solids) {
		step++;
		since.add(new Press(step, yaw, pressed));
		if (since.size() > KEPT) since.remove();
		hero.step(HeroMove.STEP, HeroMove.keys(yaw, pressed), solids);
		made.step(step, hero);
	}

	/** This is how the hero really was after that step, by these numbers. */
	public void told(int order, int after, double[] state, Feel feel, Solids solids) {
		heard = order;
		hero = new HeroMove(feel);
		hero.state(state);
		step = Math.max(step, after);
		while (!since.isEmpty() && since.peek().step <= after) since.remove();
		made.step(after, hero);
		for (var p : since) {
			hero.step(HeroMove.STEP, HeroMove.keys(p.yaw, p.pressed), solids);
			made.step(p.step, hero);
		}
	}
}
