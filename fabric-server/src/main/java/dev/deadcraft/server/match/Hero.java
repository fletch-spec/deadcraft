package dev.deadcraft.server.match;

import java.util.Locale;

/** The heroes in v1. {@code deadlockName} is what Deadlock's scripts/heroes.vdata calls them. */
public enum Hero {
	CELESTE("Celeste", "hero_unicorn"),
	HAZE("Haze", "hero_haze"),
	INFERNUS("Infernus", "hero_inferno"),
	ABRAMS("Abrams", "hero_atlas"),
	SEVEN("Seven", "hero_gigawatt"),
	WRAITH("Wraith", "hero_wraith");

	public final String displayName, deadlockName;

	Hero(String displayName, String deadlockName) {
		this.displayName = displayName;
		this.deadlockName = deadlockName;
	}

	/** The name the hero's exported files have ("unicorn"). */
	public String fileName() {
		return deadlockName.substring("hero_".length());
	}

	/** The name typed in commands. */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}
}
