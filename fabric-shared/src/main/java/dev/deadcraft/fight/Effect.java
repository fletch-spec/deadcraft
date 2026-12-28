package dev.deadcraft.fight;

/** What can be put on a hero for a while, most with an amount: a share, 0 to 1, unless it says otherwise. */
public enum Effect {
	/** Runs slower by the share; several at once each take theirs from what's left. */
	SLOW(false),
	/** Can do nothing but look. */
	STUN(false),
	/** Can't cast. */
	SILENCE(false),
	/** Others don't see them. */
	INVISIBLE(true),
	/** Off the ground and not falling; can't move by themselves. */
	LIFTED(false),
	/** Hurt more by the share. */
	WEAK(false),
	/** As stunned, until something hurts them. */
	SLEEP(false),
	/** Dashes go less far by the share. */
	SHORT_DASH(false),
	/** Bullets, or abilities, do more to them by the share. */
	BULLET_WEAK(false), ABILITY_WEAK(false),
	/** Heals less by the share, whatever the healing. */
	UNHEALING(false),
	/** Does less with abilities by the share. */
	FEEBLE(false),
	/** Bullets, or abilities, do less to them by the share. */
	BULLET_GUARD(true), ABILITY_GUARD(true),
	/** That share of the bullets that would hit them doesn't. */
	EVASION(true),
	/** Runs this much faster, units a second. */
	HASTE(true),
	/** Shoots faster by the share; several add up. */
	FRENZY(true),
	/** Each bullet does this much more damage; several add up. */
	POWER(true),
	/** Heals by the share of what their bullets do. */
	LIFESTEAL(true),
	/** Shooting takes nothing from the magazine. */
	ENDLESS(true),
	/** Nothing slows, stuns, silences or lifts them. */
	UNSTOPPABLE(true),
	/** Does more with abilities by the share; several add up. */
	SPIRITED(true),
	/** Heals this much, health a second; several add up. */
	MENDING(true),
	/** Cooldowns are that share shorter to begin with, as {@link Boost#COOLDOWN}. */
	READY(true),
	/** Carries something with both hands: can run and jump and parry, and nothing else. Not bad, or it could be shaken off. */
	LADEN(true);

	/** Whether it's good to have. The others come from enemies. */
	public final boolean good;

	Effect(boolean good) {
		this.good = good;
	}

	/** An amount that isn't a share. */
	boolean plain() {
		return this == HASTE || this == POWER || this == FRENZY || this == SPIRITED || this == MENDING;
	}
}
