package dev.deadcraft.server.match;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The rules and clock of one Hunger Games match, with no Minecraft in it: the server mod calls
 * {@link #tick()} 20 times a second and acts on the {@link Event}s that come back.
 *
 * <p>Until {@link Rules#comeBack} whoever falls is back after a while, longer each time; from then on it's final. In a match in stages
 * ({@link Rules#staged}) that's when the last stage is over, which whoever knows says with {@link #lastStageOver()}.
 * A match of two or more ends with one player left (or none, if the last ones fall in the same
 * tick). A match started alone, for testing, runs until that player falls for good.
 */
public final class Match {
	public static final int MAX_PLAYERS = 6;
	public static final int SECOND = 20;

	public enum Phase { LOBBY, COUNTDOWN, RUNNING, ENDED }

	/**
	 * All in ticks. {@code grace}, {@code refill}, {@code shrinkStart} and {@code shrinkEnd} count from the
	 * moment players are released; {@code celebrate} from the end of the match to the return to the lobby. A refill comes
	 * every {@code refill} ticks.
	 *
	 * <p>{@code comeBack}: until then a fall isn't the end, 0 for never; the first costs {@code firstWait}, each one after that {@code moreWait} on top.
	 * {@code goneStart} and {@code goneEnd}: when the last circle closes too, so that every match ends; 0 for never.
	 * {@code mostWait}: nobody waits longer than that, 0 for any time.
	 *
	 * <p>{@code staged}: the four times of the border count from the moment the last stage is over, and {@code comeBack} is when it's over
	 * at the latest, whatever happens: so that this match ends too.
	 */
	public record Rules(int countdown, int grace, int refill, int shrinkStart, int shrinkEnd, int celebrate, int comeBack, int firstWait, int moreWait, int goneStart, int goneEnd, int mostWait, boolean staged) {
		public static final Rules DEFAULT = new Rules(10 * SECOND, 15 * SECOND, 180 * SECOND, 120 * SECOND, 360 * SECOND, 10 * SECOND, 0, 0, 0, 480 * SECOND, 600 * SECOND);
		/** For a map with bosses, a stage for each: closing takes 4 minutes, the last circle stays for one and is gone in two more. Four bosses nobody kills are over by minute 26. */
		public static final Rules LONG = new Rules(10 * SECOND, 15 * SECOND, 240 * SECOND, 0, 4 * 60 * SECOND, 10 * SECOND,
			27 * 60 * SECOND, 10 * SECOND, 5 * SECOND, 5 * 60 * SECOND, 7 * 60 * SECOND, 30 * SECOND, true);

		public Rules {
			if (countdown < 1 || grace < 0 || refill < 1 || shrinkStart < (staged ? 0 : 1) || shrinkEnd <= shrinkStart || celebrate < 1 || comeBack < 0 || firstWait < 0 || moreWait < 0 || mostWait < 0 || staged && comeBack < 1
				|| goneStart != 0 && (goneStart < shrinkEnd || goneEnd <= goneStart))
				throw new IllegalArgumentException("bad match rules");
		}

		/** By the clock alone. */
		public Rules(int countdown, int grace, int refill, int shrinkStart, int shrinkEnd, int celebrate, int comeBack, int firstWait, int moreWait, int goneStart, int goneEnd) {
			this(countdown, grace, refill, shrinkStart, shrinkEnd, celebrate, comeBack, firstWait, moreWait, goneStart, goneEnd, 0, false);
		}

		/** One life, and a last circle that stays. */
		public Rules(int countdown, int grace, int refill, int shrinkStart, int shrinkEnd, int celebrate) {
			this(countdown, grace, refill, shrinkStart, shrinkEnd, celebrate, 0, 0, 0, 0, 0);
		}

		/** Ticks until someone is back who has fallen that often before. */
		public int waits(int before) {
			int wait = firstWait + moreWait * before;
			return mostWait > 0 ? Math.min(mostWait, wait) : wait;
		}
	}

	public sealed interface Event {
		/** Whole seconds left before players are released. */
		record Countdown(int seconds) implements Event {}
		record Started() implements Event {}
		/** Players can hurt each other from now on. */
		record GraceOver() implements Event {}
		record Refill() implements Event {}
		record ShrinkStarted(int ticks) implements Event {}
		/** The last circle closes as well, over so many ticks. */
		record GoneStarted(int ticks) implements Event {}
		/** From now on whoever falls is out. */
		record LastLives() implements Event {}
		/** They're back in so many ticks. {@code killer} may be null. */
		record Fell(UUID player, UUID killer, int ticks) implements Event {}
		record Back(UUID player) implements Event {}
		/** {@code place}: 2 for second; players who fall in the same tick share one. {@code killer} may be null. */
		record Eliminated(UUID player, UUID killer, int place) implements Event {}
		/** {@code winner} is null for a draw or a match played alone. */
		record Ended(UUID winner) implements Event {}
		/** Too few players were left before the match began. */
		record Cancelled() implements Event {}
		/** Back to the lobby: put everything back. Follows every match, however it ended. */
		record Reset() implements Event {}
	}

	private final Rules rules;
	private Phase phase = Phase.LOBBY;
	private int time;  // ticks in this phase
	private int staged = -1;  // when the last stage was over, or -1
	private final Set<UUID> entrants = new LinkedHashSet<>(), alive = new LinkedHashSet<>();
	private final Map<UUID, UUID> fallen = new LinkedHashMap<>();  // for good, since the last tick: player, killer
	private final Map<UUID, UUID> down = new LinkedHashMap<>();  // the same, but they'll be back
	private final Map<UUID, Integer> waiting = new LinkedHashMap<>();  // player, when they're back
	private final Map<UUID, Integer> falls = new LinkedHashMap<>();
	private boolean stopRequested;

	public Match(Rules rules) {
		this.rules = rules;
	}

	public Rules rules() {
		return rules;
	}

	public Phase phase() {
		return phase;
	}

	/** Players still in the match, in the order they entered, also those waiting to be back. */
	public Set<UUID> alive() {
		return Collections.unmodifiableSet(alive);
	}

	/** In the match, and not waiting to be back. */
	public boolean isAlive(UUID player) {
		return alive.contains(player) && !fallen.containsKey(player) && !down.containsKey(player) && !waiting.containsKey(player);
	}

	/** Ticks until they're back; 0 if they aren't waiting. */
	public int backIn(UUID player) {
		return waiting.containsKey(player) ? Math.max(1, waiting.get(player) - time) : 0;
	}

	/** Whether a fall isn't the end yet. */
	public boolean comingBack() {
		return phase == Phase.RUNNING && time < rules.comeBack && staged < 0;
	}

	/** The last stage of a match in stages is over: from now on a fall is final, and the border's times count. Only the first time, and only in such a match. */
	public void lastStageOver() {
		if (phase == Phase.RUNNING && rules.staged && staged < 0) staged = time;
	}

	/** Ticks on the clock the border goes by; -1 while nobody knows yet when it will close, or no match is running. */
	public int closing() {
		return phase != Phase.RUNNING ? -1 : !rules.staged ? time : staged < 0 ? -1 : time - staged;
	}

	/** How often they've fallen in this match. */
	public int falls(UUID player) {
		return falls.getOrDefault(player, 0);
	}

	/** Whether players can hurt each other now. */
	public boolean fighting() {
		return phase == Phase.RUNNING && time >= rules.grace;
	}

	/** Starts the countdown. Returns why it can't, or null if it did. */
	public String start(List<UUID> players) {
		if (phase != Phase.LOBBY) return "A match is already on.";
		if (players.isEmpty()) return "Nobody is here to play.";
		if (players.size() > MAX_PLAYERS) return "At most " + MAX_PLAYERS + " can play.";
		entrants.clear();
		entrants.addAll(players);
		if (entrants.size() != players.size()) throw new IllegalArgumentException("a player is listed twice");
		alive.clear();
		alive.addAll(entrants);
		forget();
		enter(Phase.COUNTDOWN);
		return null;
	}

	/** Ends the match now and returns everyone to the lobby on the next tick. False if none is on. */
	public boolean stop() {
		if (phase == Phase.LOBBY) return false;
		stopRequested = true;
		return true;
	}

	private void forget() {
		fallen.clear();
		down.clear();
		waiting.clear();
		falls.clear();
		stopRequested = false;
	}

	/** A player died. Counted on the next tick; ignored for anyone not alive in the match. Whether they'll be back. */
	public boolean fall(UUID player, UUID killer) {
		if (!isAlive(player)) return false;
		if (!comingBack()) {
			eliminate(player, killer);
			return false;
		}
		down.put(player, killer);
		return true;
	}

	/** A player is out for good, or has left. Counted on the next tick; ignored for anyone not in the match. */
	public void eliminate(UUID player, UUID killer) {
		if ((phase == Phase.COUNTDOWN || phase == Phase.RUNNING) && alive.contains(player)) fallen.putIfAbsent(player, killer);
	}

	/** Seconds until the next thing on the clock, rounded up; 0 when nothing is left to wait for, or nobody knows when it comes. */
	public int secondsLeft() {
		int now = phase == Phase.RUNNING ? closing() : time;
		int at = switch (phase) {
			case LOBBY -> time;
			case COUNTDOWN -> rules.countdown;
			case RUNNING -> now < 0 ? now : now < rules.shrinkStart ? rules.shrinkStart : now < rules.shrinkEnd || rules.goneStart == 0 ? rules.shrinkEnd : now < rules.goneStart ? rules.goneStart : rules.goneEnd;
			case ENDED -> rules.celebrate;
		};
		return Math.max(0, (at - now + SECOND - 1) / SECOND);
	}

	/** Ticks since the last circle was gone; -1 before that. */
	public int over() {
		return rules.goneStart != 0 && closing() >= rules.goneEnd ? closing() - rules.goneEnd : -1;
	}

	/** Whether the border has started to close. */
	public boolean shrinking() {
		return closing() >= rules.shrinkStart;
	}

	/** Whether it has closed as far as it does. */
	public boolean closed() {
		return closing() >= rules.shrinkEnd;
	}

	/** Whether the last circle is closing, or has. */
	public boolean going() {
		return rules.goneStart != 0 && closing() >= rules.goneStart;
	}

	private void enter(Phase next) {
		phase = next;
		time = 0;
		staged = -1;
	}

	private void toLobby(List<Event> events) {
		alive.clear();
		entrants.clear();
		forget();
		enter(Phase.LOBBY);
		events.add(new Event.Reset());
	}

	public List<Event> tick() {
		if (phase == Phase.LOBBY) return List.of();
		List<Event> events = new ArrayList<>();
		if (stopRequested) {
			toLobby(events);
			return events;
		}
		if (!fallen.isEmpty()) {
			alive.removeAll(fallen.keySet());
			down.keySet().removeAll(fallen.keySet());
			waiting.keySet().removeAll(fallen.keySet());
			int place = alive.size() + 1;
			fallen.forEach((player, killer) -> events.add(new Event.Eliminated(player, killer, place)));
			fallen.clear();
			if (alive.isEmpty() || alive.size() == 1 && entrants.size() > 1) {
				if (phase == Phase.COUNTDOWN) {
					events.add(new Event.Cancelled());
					toLobby(events);
				} else {
					events.add(new Event.Ended(alive.isEmpty() ? null : alive.iterator().next()));
					enter(Phase.ENDED);
				}
				return events;
			}
		}
		down.forEach((player, killer) -> {
			int wait = Math.max(1, rules.waits(falls.merge(player, 1, Integer::sum) - 1));
			waiting.put(player, time + wait);
			events.add(new Event.Fell(player, killer, wait));
		});
		down.clear();
		waiting.entrySet().removeIf(e -> {
			if (e.getValue() > time) return false;
			events.add(new Event.Back(e.getKey()));
			return true;
		});
		switch (phase) {
			case COUNTDOWN -> {
				int left = rules.countdown - time;
				if (left <= 0) {
					enter(Phase.RUNNING);
					events.add(new Event.Started());
					atRunningTime(events);
				} else if (left % SECOND == 0) {
					events.add(new Event.Countdown(left / SECOND));
				}
			}
			case RUNNING -> atRunningTime(events);
			case ENDED -> {
				if (time >= rules.celebrate) {
					toLobby(events);
					return events;
				}
			}
			case LOBBY -> { }
		}
		time++;
		return events;
	}

	private void atRunningTime(List<Event> events) {
		if (time == rules.grace) events.add(new Event.GraceOver());
		if (time >= rules.comeBack) lastStageOver();
		if (rules.comeBack > 0 && (rules.staged ? time == staged : time == rules.comeBack)) events.add(new Event.LastLives());
		if (closing() == rules.shrinkStart) events.add(new Event.ShrinkStarted(rules.shrinkEnd - rules.shrinkStart));
		if (rules.goneStart > 0 && closing() == rules.goneStart) events.add(new Event.GoneStarted(rules.goneEnd - rules.goneStart));
		if (time > 0 && time % rules.refill == 0) events.add(new Event.Refill());
	}
}
