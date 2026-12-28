package dev.deadcraft.fight;

import dev.deadcraft.move.HeroMove;

/**
 * An ability, as far as the player's own game works it out too: when it can be cast, how long it goes on, and what it does to whoever
 * casts it (moves them, speeds up their gun). What it does to others is the server's ({@code server.Spell}). It has nothing of its own that
 * changes: that's all in the {@link Fighter}, so both sides can say it to one another ({@link Fighter#memory}).
 *
 * <p>A cast goes: the key goes down; if it {@link #aims}, until it's let go; it begins ({@link Fighter#BEGAN}); after its {@link #delay} it
 * takes effect ({@link Fighter#CAST}, {@link #cast}); while it {@link #lasts}, {@link #step} and {@link #moved}; then it's over
 * ({@link Fighter#ENDED}, {@link #over}).
 */
public abstract class Skill {
	/** 0 to 3; Deadlock's own name for it, which animations and effects go by; and what players know it as. */
	public final int slot;
	public final String id, name;

	protected Skill(int slot, String id, String name) {
		this.slot = slot;
		this.id = id;
		this.name = name;
	}

	/** One of its numbers as this hero has it now. */
	public final double n(Fighter f, Num num) {
		return num.at(f.tier(slot), f.spirit());
	}

	/** Whether they have at least that many of its upgrades. */
	public final boolean up(Fighter f, int upgrade) {
		return f.tier(slot) >= upgrade;
	}

	/** Seconds until it, or one charge of it, is back. */
	public double cooldown(Fighter f) {
		return 0;
	}

	/** Never cast: it's always there. */
	public boolean passive() {
		return false;
	}

	public int charges(Fighter f) {
		return 1;
	}

	/** Seconds at least from one charge to the next. */
	public double gap(Fighter f) {
		return 0;
	}

	/** Seconds from its beginning until it takes effect. Being stunned meanwhile stops it, and costs nothing. */
	public double delay(Fighter f) {
		return 0;
	}

	/** The share of their speed they keep in that time. */
	public double pace(Fighter f) {
		return 1;
	}

	/** Seconds it goes on once it has taken effect; 0 for at once. */
	public double lasts(Fighter f) {
		return 0;
	}

	/** Whether the key is held to aim, and it begins when that's let go. */
	public boolean aims() {
		return false;
	}

	/** Whether it's a way of getting on faster, which nobody carrying the urn has. */
	public boolean rushes() {
		return false;
	}

	/** Whether nothing else can be done with the hands while it goes on. Being stunned ends such a one. */
	public boolean hands() {
		return false;
	}

	/** Whether it can begin now, for reasons of its own. */
	public boolean can(Fighter f, HeroMove h) {
		return true;
	}

	/** Whether they can punch while it goes on, if it leaves their {@link #hands} free. */
	public boolean punches() {
		return true;
	}

	/** Whether it goes by where they aim all the while, not only when it begins. Its key can't be pressed {@link #again} then. */
	public boolean follows() {
		return false;
	}

	/** Whether what it remembers outlasts a cast: {@link Fighter#memory} isn't emptied then. A new life still empties it. */
	public boolean keeps() {
		return false;
	}

	/** What the screen says in place of the seconds until it's back, if it doesn't come back by time; null if it does. */
	public String waits(Fighter f) {
		return null;
	}

	/** Every step from its beginning until it takes effect, before the hero moves; {@code since}: seconds since then, 0 the first time. */
	public void before(Fighter f, HeroMove h, Press press, double since) {}

	/** It takes effect. */
	public void cast(Fighter f, HeroMove h, Press press) {}

	/** Every step while it goes on, before the hero moves and after everything else that changes how; {@code since}: seconds since the cast, 0 the first time. */
	public void step(Fighter f, HeroMove h, Press press, double since) {}

	/** Every step while it goes on, once the hero has moved. {@link Fighter#end} ends it. */
	public void moved(Fighter f, HeroMove h, Press press, double since) {}

	/** Its key again, while it goes on. */
	public void again(Fighter f, HeroMove h, Press press) {}

	/** It's over: its time was up, or something ended it. */
	public void over(Fighter f, HeroMove h) {}

	/**
	 * What it adds to the hero as long as they have it, cast or not. Asked all the time and by {@link Fighter#spirit} too, so look at
	 * {@code which} before anything else.
	 */
	public double boost(Fighter f, Boost which) {
		return 0;
	}

	private static final Skill[] NONE = new Skill[4];

	/** The hero's four; none that are null can be cast. */
	public static Skill[] of(String hero) {
		return switch (hero) {
			case "haze" -> HazeSkills.ALL;
			case "atlas" -> AbramsSkills.ALL;
			case "inferno" -> InfernusSkills.ALL;
			case "gigawatt" -> SevenSkills.ALL;
			case "wraith" -> WraithSkills.ALL;
			case "unicorn" -> CelesteSkills.ALL;
			default -> NONE;
		};
	}

	// ---- levels ------------------------------------------------------------------------------

	/**
	 * What each level brings, by slot: the first time an ability's there, and each time after that one more of its upgrades. The abilities come
	 * at Deadlock's souls (levels 1, 3, 5 and 8). Upgrades there cost 1, 2 and 5 points and here one each, or most would never come in a match.
	 */
	public static int[] order(String hero) {
		return switch (hero) {
			case "haze" -> new int[] {0, 0, 1, 1, 2, 2, 2, 3, 3, 0, 2, 3, 1, 0, 3, 1};
			case "atlas" -> new int[] {0, 0, 1, 1, 2, 0, 2, 3, 1, 0, 3, 2, 3, 1, 2, 3};
			case "unicorn" -> new int[] {0, 0, 1, 0, 2, 2, 2, 3, 1, 0, 3, 2, 1, 3, 1, 3};
			case "wraith" -> new int[] {0, 0, 1, 0, 2, 2, 0, 3, 2, 1, 3, 2, 3, 1, 3, 1};
			case "gigawatt" -> new int[] {0, 0, 1, 1, 2, 0, 1, 3, 2, 0, 3, 2, 1, 3, 2, 3};
			case "inferno" -> new int[] {0, 0, 1, 0, 2, 2, 2, 3, 1, 0, 3, 1, 2, 3, 1, 3};
			default -> new int[] {0, 0, 1, 1, 2, 2, 0, 3, 3, 1, 2, 3, 0, 1, 2, 3};
		};
	}
}
