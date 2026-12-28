package dev.deadcraft.server.match;

import java.util.Map;

/**
 * What heroes do to one another in a match in stages, against Deadlock's numbers: those are made for twelve players and a shop. By what came of matches bots
 * played by themselves ({@code tools/tune.py}): no hero should win more than a third of them. Creatures, and any other match, know nothing of this.
 */
public final class Balance {
	/** What a hero's abilities do to others. */
	private static final Map<String, Double> ABILITIES = Map.of("gigawatt", 0.75, "inferno", 0.75);
	/** What a hero takes of whatever another does. */
	private static final Map<String, Double> TAKES = Map.of("wraith", 0.93, "atlas", 0.9, "unicorn", 0.9);

	private Balance() {}

	public static double of(String from, boolean ability, String to) {
		return (ability ? ABILITIES.getOrDefault(from, 1.0) : 1) * TAKES.getOrDefault(to, 1.0);
	}
}
