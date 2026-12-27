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
 * <p>A match of two or more ends with one player left (or none, if the last ones fall in the same
 * tick). A match started alone, for testing, runs until that player falls.
 */
public final class Match {
	public static final int MAX_PLAYERS = 6;
	public static final int SECOND = 20;

	public enum Phase { LOBBY, COUNTDOWN, RUNNING, ENDED }

	/**
	 * All in ticks. {@code grace}, {@code refill}, {@code shrinkStart} and {@code shrinkEnd} count from the
	 * moment players are released; {@code celebrate} from the end of the match to the return to the lobby.
	 */
	public record Rules(int countdown, int grace, int refill, int shrinkStart, int shrinkEnd, int celebrate) {
		public static final Rules DEFAULT = new Rules(10 * SECOND, 15 * SECOND, 180 * SECOND, 120 * SECOND, 360 * SECOND, 10 * SECOND);
		/** For a map with bosses and urns: the last boss comes at minute 11, the last urn at 12. */
		public static final Rules LONG = new Rules(10 * SECOND, 15 * SECOND, 360 * SECOND, 13 * 60 * SECOND, 19 * 60 * SECOND, 10 * SECOND);

		public Rules {
			if (countdown < 1 || grace < 0 || refill < 1 || shrinkStart < 1 || shrinkEnd <= shrinkStart || celebrate < 1)
				throw new IllegalArgumentException("bad match rules");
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
	private final Set<UUID> entrants = new LinkedHashSet<>(), alive = new LinkedHashSet<>();
	private final Map<UUID, UUID> fallen = new LinkedHashMap<>();  // since the last tick: player, killer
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

	/** Players still in the match, in the order they entered. */
	public Set<UUID> alive() {
		return Collections.unmodifiableSet(alive);
	}

	public boolean isAlive(UUID player) {
		return alive.contains(player) && !fallen.containsKey(player);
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
		fallen.clear();
		stopRequested = false;
		enter(Phase.COUNTDOWN);
		return null;
	}

	/** Ends the match now and returns everyone to the lobby on the next tick. False if none is on. */
	public boolean stop() {
		if (phase == Phase.LOBBY) return false;
		stopRequested = true;
		return true;
	}

	/** A player died or left. Counted on the next tick; ignored for anyone not alive in the match. */
	public void eliminate(UUID player, UUID killer) {
		if ((phase == Phase.COUNTDOWN || phase == Phase.RUNNING) && alive.contains(player)) fallen.putIfAbsent(player, killer);
	}

	/** Seconds until the next thing on the clock, rounded up; 0 when nothing is left to wait for. */
	public int secondsLeft() {
		int at = switch (phase) {
			case LOBBY -> time;
			case COUNTDOWN -> rules.countdown;
			case RUNNING -> time < rules.shrinkStart ? rules.shrinkStart : rules.shrinkEnd;
			case ENDED -> rules.celebrate;
		};
		return Math.max(0, (at - time + SECOND - 1) / SECOND);
	}

	/** Whether the border has started to close. */
	public boolean shrinking() {
		return phase == Phase.RUNNING && time >= rules.shrinkStart;
	}

	/** Whether it has closed as far as it does. */
	public boolean closed() {
		return phase == Phase.RUNNING && time >= rules.shrinkEnd;
	}

	private void enter(Phase next) {
		phase = next;
		time = 0;
	}

	private void toLobby(List<Event> events) {
		alive.clear();
		entrants.clear();
		fallen.clear();
		stopRequested = false;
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
		if (time == rules.shrinkStart) events.add(new Event.ShrinkStarted(rules.shrinkEnd - rules.shrinkStart));
		if (time == rules.refill) events.add(new Event.Refill());
	}
}
