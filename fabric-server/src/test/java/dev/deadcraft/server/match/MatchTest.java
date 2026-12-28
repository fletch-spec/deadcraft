package dev.deadcraft.server.match;

import static org.junit.jupiter.api.Assertions.*;

import dev.deadcraft.server.match.Match.Event;
import dev.deadcraft.server.match.Match.Phase;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MatchTest {
	private static final Match.Rules QUICK = new Match.Rules(40, 10, 50, 30, 70, 20);
	private final Match match = new Match(QUICK);

	private static List<UUID> players(int n) {
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < n; i++) ids.add(new UUID(0, i + 1));
		return ids;
	}

	private List<Event> run(int ticks) {
		List<Event> all = new ArrayList<>();
		for (int i = 0; i < ticks; i++) all.addAll(match.tick());
		return all;
	}

	@Test
	void theClockRunsInOrder() {
		assertNull(match.start(players(2)));
		assertEquals(2, match.secondsLeft());
		assertEquals(List.of(new Event.Countdown(2), new Event.Countdown(1)), run(40));
		assertEquals(Phase.COUNTDOWN, match.phase());
		assertEquals(List.of(new Event.Started()), run(1));
		assertFalse(match.fighting());
		assertEquals(List.of(new Event.GraceOver()), run(10));
		assertTrue(match.fighting());
		assertEquals(List.of(new Event.ShrinkStarted(40), new Event.Refill()), run(60));
		assertTrue(match.shrinking());
		assertEquals(Phase.RUNNING, match.phase());
	}

	@Test
	void lastOneStandingWinsThenTheLobbyReturns() {
		var p = players(3);
		match.start(p);
		run(60);
		match.eliminate(p.get(0), p.get(2));
		assertFalse(match.isAlive(p.get(0)));
		assertEquals(List.of(new Event.Eliminated(p.get(0), p.get(2), 3)), match.tick());
		match.eliminate(p.get(1), null);
		assertEquals(List.of(new Event.Eliminated(p.get(1), null, 2), new Event.Ended(p.get(2))), match.tick());
		assertEquals(Phase.ENDED, match.phase());
		assertFalse(match.fighting());
		assertEquals(List.of(), run(20));
		assertEquals(List.of(new Event.Reset()), run(1));
		assertEquals(Phase.LOBBY, match.phase());
		assertNull(match.start(p), "a second match can start");
	}

	@Test
	void fallingTogetherIsADraw() {
		var p = players(2);
		match.start(p);
		run(60);
		match.eliminate(p.get(0), p.get(1));
		match.eliminate(p.get(1), p.get(0));
		assertEquals(List.of(new Event.Eliminated(p.get(0), p.get(1), 1), new Event.Eliminated(p.get(1), p.get(0), 1), new Event.Ended(null)), match.tick());
	}

	/** Back after 20, then 30 ticks, until 100 after the start; the last circle goes from 200 to 220. */
	private static final Match.Rules LIVES = new Match.Rules(40, 10, 500, 100, 180, 20, 100, 20, 10, 200, 220);

	@Test
	void whoeverFallsEarlyIsBackAndWaitsLongerEachTime() {
		var match = new Match(LIVES);
		var p = players(2);
		match.start(p);
		for (int i = 0; i < 52; i++) match.tick();
		assertTrue(match.comingBack());
		assertTrue(match.fall(p.get(0), p.get(1)));
		assertFalse(match.fall(p.get(0), p.get(1)), "only once");
		assertFalse(match.isAlive(p.get(0)));
		assertEquals(List.of(new Event.Fell(p.get(0), p.get(1), 20)), match.tick());
		assertFalse(match.isAlive(p.get(0)));
		assertEquals(2, match.alive().size(), "still in the match");
		assertEquals(19, match.backIn(p.get(0)));
		for (int i = 0; i < 19; i++) assertEquals(List.of(), match.tick());
		assertEquals(List.of(new Event.Back(p.get(0))), match.tick());
		assertTrue(match.isAlive(p.get(0)));
		assertEquals(0, match.backIn(p.get(0)));
		assertTrue(match.fall(p.get(0), null));
		assertEquals(List.of(new Event.Fell(p.get(0), null, 30)), match.tick());
		assertEquals(2, match.falls(p.get(0)));
	}

	@Test
	void afterThatAFallIsFinalButWhoeverIsWaitingStillComesBack() {
		var match = new Match(LIVES);
		var p = players(3);
		match.start(p);
		for (int i = 0; i < 135; i++) match.tick();
		assertTrue(match.fall(p.get(0), null));
		var events = new ArrayList<Event>();
		for (int i = 0; i < 10; i++) events.addAll(match.tick());
		assertEquals(List.of(new Event.Fell(p.get(0), null, 20), new Event.LastLives(), new Event.ShrinkStarted(80)), events);
		assertFalse(match.fall(p.get(1), p.get(2)));
		assertEquals(List.of(new Event.Eliminated(p.get(1), p.get(2), 3)), match.tick());
		assertEquals(Phase.RUNNING, match.phase());
		events.clear();
		for (int i = 0; i < 15; i++) events.addAll(match.tick());
		assertEquals(List.of(new Event.Back(p.get(0))), events);
	}

	@Test
	void whoeverLeavesWhileWaitingIsOut() {
		var match = new Match(LIVES);
		var p = players(2);
		match.start(p);
		for (int i = 0; i < 60; i++) match.tick();
		match.fall(p.get(0), null);
		match.tick();
		match.eliminate(p.get(0), null);
		assertEquals(List.of(new Event.Eliminated(p.get(0), null, 2), new Event.Ended(p.get(1))), match.tick());
	}

	@Test
	void theLastCircleClosesTooAndTheClockSaysWhatsNext() {
		var match = new Match(LIVES);
		match.start(players(2));
		for (int i = 0; i < 41; i++) match.tick();
		var next = new ArrayList<Integer>();
		var events = new ArrayList<Event>();
		for (int i = 0; i < 220; i++) {
			if (i == 0 || i == 100 || i == 180 || i == 200) next.add(match.secondsLeft());
			events.addAll(match.tick());
		}
		assertEquals(List.of(5, 4, 1, 1), next);
		assertTrue(events.contains(new Event.GoneStarted(20)));
		assertTrue(match.going());
		assertTrue(match.over() >= 0, "nowhere is safe any more");
		assertEquals(0, match.secondsLeft());
	}

	@Test
	void aloneRunsUntilTheyFall() {
		var p = players(1);
		assertNull(match.start(p));
		run(500);
		assertEquals(Phase.RUNNING, match.phase());
		match.eliminate(p.get(0), null);
		assertEquals(new Event.Ended(null), match.tick().getLast());
	}

	@Test
	void leavingBeforeTheStart() {
		var p = players(3);
		match.start(p);
		run(5);
		match.eliminate(p.get(0), null);
		run(1);
		assertEquals(Phase.COUNTDOWN, match.phase(), "two left: still on");
		match.eliminate(p.get(1), null);
		assertEquals(List.of(new Event.Eliminated(p.get(1), null, 2), new Event.Cancelled(), new Event.Reset()), match.tick());
		assertEquals(Phase.LOBBY, match.phase());
	}

	@Test
	void whoCanStart() {
		assertNotNull(match.start(List.of()));
		assertNotNull(match.start(players(7)));
		assertNull(match.start(players(6)));
		assertNotNull(match.start(players(2)), "one at a time");
	}

	@Test
	void stopping() {
		assertFalse(match.stop());
		match.start(players(2));
		run(60);
		assertTrue(match.stop());
		assertEquals(List.of(new Event.Reset()), match.tick());
		assertEquals(List.of(), run(5));
	}

	@Test
	void strangersAndTheAlreadyFallenDontCount() {
		var p = players(3);
		match.start(p);
		run(60);
		match.eliminate(new UUID(9, 9), null);
		assertEquals(List.of(), match.tick());
		match.eliminate(p.get(0), p.get(1));
		match.eliminate(p.get(0), p.get(2));
		assertEquals(1, match.tick().size());
		match.eliminate(p.get(0), p.get(2));
		assertEquals(List.of(), match.tick());
	}
}
