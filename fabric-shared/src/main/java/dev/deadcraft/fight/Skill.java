package dev.deadcraft.fight;

import dev.deadcraft.move.HeroMove;

/**
 * An ability, as far as the player's own game works it out too: when it can be cast, how long it goes on, and how it moves whoever casts
 * it. What it does to others is the server's ({@code server.Combat}).
 */
public interface Skill {
	/** Seconds until it can be cast again. */
	double cooldown();

	/** Seconds it goes on; 0 for at once. */
	default double lasts() {
		return 0;
	}

	/** Every step while it goes on, before the hero moves; {@code since}: seconds since the cast, 0 the first time. */
	default void step(Fighter fighter, HeroMove hero, Press press, double since) {}

	/** The hero's four; none that are null can be cast. */
	static Skill[] of(String hero) {
		return new Skill[4];
	}
}
