package dev.deadcraft.fight;

/** What can be put on a hero for a while, some with an amount: a share, 0 to 1. */
public enum Effect {
	/** Runs slower by the share; several at once each take theirs from what's left. */
	SLOW,
	/** Can do nothing but look. */
	STUN,
	/** Can't cast. */
	SILENCE,
	/** Others don't see them. */
	INVISIBLE,
	/** Off the ground and not falling; can't move by themselves. */
	LIFTED,
	/** Hurt more by the share. */
	WEAK
}
