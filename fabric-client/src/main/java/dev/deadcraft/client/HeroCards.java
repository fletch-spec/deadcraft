package dev.deadcraft.client;

import dev.deadcraft.fight.Skill;
import java.util.List;

/** The six heroes as the screen on F8 tells them: the server's id for each, their name, their files' name, and a line for each ability. */
final class HeroCards {
	/** {@code lines}: what each of the four does, in a few words. */
	record Card(String id, String name, String file, List<String> lines) {
		Skill skill(int slot) {
			return Skill.of(file)[slot];
		}

		/** The level that brings an ability. */
		int level(int slot) {
			var order = Skill.order(file);
			for (int i = 0; i < order.length; i++) if (order[i] == slot) return i + 1;
			throw new IllegalStateException(file + " never gets " + slot);
		}
	}

	/** In the order the server lists them. */
	static final List<Card> ALL = List.of(
		new Card("celeste", "Celeste", "unicorn", List.of(
			"A flare ahead. Whoever it hits takes more, and heals you.",
			"A barrier. When it bursts, everyone near is silenced.",
			"Light from the sky. Each hero it hits makes you stronger.",
			"Hold up an orb and throw it: it jumps between enemies.")),
		new Card("haze", "Haze", "haze", List.of(
			"A dagger that puts whoever it hits to sleep.",
			"Nobody sees you until you shoot or strike.",
			"The more of your bullets hit, the more each does.",
			"Shoots everyone around you, and you're hard to hit.")),
		new Card("infernus", "Infernus", "inferno", List.of(
			"A wave of napalm: it slows, and you hurt them more.",
			"Run on fast, and leave fire behind you.",
			"Your bullets and fists heat them up until they burn.",
			"A bomb you carry yourself. It stuns everyone near.")),
		new Card("abrams", "Abrams", "atlas", List.of(
			"Drains everyone near you, and heals you by it.",
			"Run into enemies and take them along. A wall stuns them.",
			"Heals back a part of whatever hurts you.",
			"Leap up, then crash down where you aim, and stun.")),
		new Card("seven", "Seven", "gigawatt", List.of(
			"A slow ball that shocks everyone near it.",
			"Put it on an enemy: soon it stuns them and those near.",
			"Your bullets shock, and that jumps on to others.",
			"Rise up in a storm that strikes everyone you can see.")),
		new Card("wraith", "Wraith", "wraith", List.of(
			"A card that finds its target. Hits bring new ones.",
			"A moment later you're where you aimed.",
			"Shoot faster, and every bullet does more.",
			"Lifts everyone ahead of you, and throws them.")));

	private HeroCards() {}

	/** The one with those files; null for none of ours. */
	static Card of(String file) {
		for (var c : ALL) if (c.file.equals(file)) return c;
		return null;
	}
}
