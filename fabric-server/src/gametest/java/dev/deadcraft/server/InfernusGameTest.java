package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Press;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.match.Hero;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;

/** Infernus' four: what each does, how far, how long, and how soon again. */
final class InfernusGameTest extends SpellGameTest {
	private double before;
	private int shots;

	InfernusGameTest(GameTestHelper test) {
		super(test, Hero.INFERNUS);
	}

	@Override
	protected void tests(GameTestSequence play) {
		catalyst(play);
		dash(play);
		afterburn(play);
		bomb(play);
		laden(play);
	}

	private double spirit() {
		return fighter(a).spirit();
	}

	/** What a bullet of 10 does to them, without the gun. */
	private double ten() {
		return Combat.damage(b, new Combat.Blow(a, 10, Combat.Kind.BULLET, false, b.position(), a.position()));
	}

	private void catalyst(GameTestSequence play) {
		play.thenExecute(() -> {
			place(0, 11, 13.5);
			// Twenty metres are 12.3 blocks; at 11, it's 3.6 wide to either side.
			stand(c, 11, 5);
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(12).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 40, 0.001, "napalm");
			check(lost(c) == 0, "not to the side of it");
			about(fighter(b).amount(Effect.SLOW), 0.28, 0.01, "slower");
			about(fighter(b).left(Effect.SLOW), 4 - (time() - did.getFirst().at()), 0.03, "for seconds");
			about(ten(), 11.6, 0.001, "a bullet does more");
			about(fighter(a).castIn(0), 25 - (time() - 0.35), 0.01, "seconds until the next");
		}).thenIdle(160).thenExecute(() -> about(ten(), 10, 0.001, "for 8 seconds"));
		play.thenExecute(() -> {
			place(0, 13.5, -5);
			stand(c, 8, 2.5);
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(12).thenExecute(() -> check(lost(b) == 0 && lost(c) > 0, "20 metres, and a wide wave"));
		play.thenExecute(() -> place(souls(0, 3), 6, 25)).thenIdle(5).thenExecute(() -> {
			check(fighter(a).charges(0) == 2, "twice");
			Combat.damage(a, new Combat.Blow(null, 300, Combat.Kind.ABILITY, false, a.position(), a.position()));
			cast(0);
		}).thenIdle(12).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 40 + 0.6 * spirit(), 0.001, "napalm with every upgrade");
			about(fighter(b).amount(Effect.UNHEALING), 0.33, 0.01, "they heal less");
			before = Combat.health(a);
			about(ten(), 13.3, 0.001, "a bullet does even more");
			about(Combat.health(a) - before, 13.3 * 0.2, 0.01, "and heals him");
			about(fighter(a).castIn(0), 6 - (time() - 0.35), 0.03, "seconds until the second");
		});
	}

	private void dash(GameTestSequence play) {
		play.thenExecute(() -> {
			// Beside where he runs: 4.5 metres are 2.8 blocks.
			place(souls(1, 0), 10, 10);
			stand(b, 10, 2.5);
			stand(c, 10, -4);
			lookAt = a.position().add(40, 1, 0);
		}).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(30).thenExecute(() -> {
			check(fighter(a).casting(1), "running by himself");
			about(Math.hypot(HeroMoves.move(a).vx, HeroMoves.move(a).vz), 12 * 39.37, 0.01, "units a second");
			keys = () -> HeroMove.AHEAD;
		}).thenIdle(6).thenExecute(() -> {
			about(Math.hypot(HeroMoves.move(a).vx, HeroMoves.move(a).vz), 20 * 39.37, 0.01, "units a second with the key");
			keys = () -> 0;
			cast(1);
		}).thenIdle(3).thenExecute(() -> check(!fighter(a).casting(1), "the key again ends it")).thenIdle(110).thenExecute(() -> {
			double each = (30 + 0.7 * spirit()) / 2;
			long times = did.stream().filter(d -> d.blow().kind() == Combat.Kind.ABILITY).count();
			// Four seconds of fire, and one after.
			check(times >= 9 && times <= 13, times + " times burnt");
			about(dealt(Combat.Kind.ABILITY), each * times, 0.001, "burnt");
			check(lost(c) == 0, "not further off");
			about(fighter(a).castIn(1), 38 - (time() - 0.45), 0.01, "seconds until the next");
		});
		play.thenExecute(() -> {
			place(souls(1, 3), 10, 10);
			stand(b, 6, 1);
			lookAt = a.position().add(40, 1, 0);
		}).thenIdle(5).thenExecute(() -> {
			check(fighter(a).charges(1) == 3, "three times");
			cast(1);
			keys = () -> Press.MELEE | Press.FIRE;
		}).thenIdle(60).thenExecute(() -> {
			check(dealt(Combat.Kind.MELEE) == 0 && fighter(a).shots > 0, "he shoots, but doesn't punch");
			keys = () -> 0;
			check(fighter(a).casting(1), "three seconds");
		}).thenIdle(8).thenExecute(() -> check(!fighter(a).casting(1), "and no more")).thenIdle(95).thenExecute(() -> {
			var burns = did.stream().filter(d -> d.blow().kind() == Combat.Kind.ABILITY && d.blow().from() == a).toList();
			about(burns.getFirst().amount(), (50 + 0.7 * spirit()) / 2, 0.001, "burnt with every upgrade");
			about(burns.getLast().at() - burns.getFirst().at(), 6, 0.2, "seconds of it");
			about(fighter(a).castAgain(1), 14, 0.01, "seconds between them");
		});
		// Into a wall: nothing happens to him.
		play.thenExecute(() -> {
			place(souls(1, 1), 20, 25);
			wall(8, true);
		}).thenIdle(5).thenExecute(() -> {
			cast(1);
			keys = () -> HeroMove.AHEAD;
		}).thenIdle(30).thenExecute(() -> {
			check(a.getX() < middle.getX() + 8 && test.getLevel().noCollision(a), "stopped by a wall");
			about(fighter(a).castIn(1), 26 - (time() - 0.45), 0.01, "seconds until the next, better");
			wall(8, false);
		});
	}

	private void afterburn(GameTestSequence play) {
		play.thenExecute(() -> place(souls(2, 0), 5, 25)).thenIdle(5).thenExecute(() -> {
			for (int i = 0; i < 12; i++) ten();
			check(did.size() == 12, "twelve bullets");
		}).thenIdle(12).thenExecute(() -> {
			check(dealt(Combat.Kind.ABILITY) == 0, "aren't enough");
			ten();
		}).thenIdle(75).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), (14 + 0.66 * spirit()) * 3, 0.001, "burnt in 3 seconds");
			ten();
		}).thenIdle(12).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), (14 + 0.66 * spirit()) * 3, 0.001, "and it begins again from nothing");
			did.clear();
			// Heads count nearly twice as much.
			for (int i = 0; i < 7; i++) Combat.damage(b, new Combat.Blow(a, 10, Combat.Kind.BULLET, true, b.position(), a.position()));
		}).thenIdle(12).thenExecute(() -> check(dealt(Combat.Kind.ABILITY) > 0, "seven heads do"));
		play.thenExecute(() -> place(souls(2, 3), 5, 25)).thenIdle(5).thenExecute(() -> {
			for (int i = 0; i < 13; i++) ten();
			about(fighter(b).amount(Effect.FEEBLE), 0.35, 0.01, "their abilities do less");
			about(fighter(b).left(Effect.FEEBLE), 6, 0.02, "for seconds");
		}).thenIdle(40).thenExecute(() -> {
			ten();
			about(fighter(b).left(Effect.FEEBLE), 4.5, 0.03, "seconds, with one more bullet");
		}).thenIdle(110).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), (30 + 0.66 * spirit()) * 6.5, 0.001, "burnt in 6.5 seconds");
			check(!fighter(b).has(Effect.FEEBLE), "over");
		});
	}

	private void bomb(GameTestSequence play) {
		play.thenExecute(() -> place(souls(3, 0), 7, 8.2)).thenIdle(5).thenExecute(() -> {
			cast(3);
			keys = () -> Press.FIRE;
			shots = fighter(a).shots;
		}).thenIdle(62).thenExecute(() -> {
			check(did.stream().noneMatch(d -> d.amount() > 100) && fighter(a).casting(3), "not yet");
			check(fighter(a).shots > shots, "he shoots meanwhile");
			keys = () -> 0;
			did.clear();
		}).thenIdle(6).thenExecute(() -> {
			// He has an afterburn too, by now.
			check(did.stream().anyMatch(d -> Math.abs(d.amount() - (125 + 0.975 * spirit())) < 0.01), "a big blow: " + did);
			check(lost(c) == 0, "nobody past 12 metres");
			about(fighter(b).left(Effect.STUN), 1.25 - (time() - 3.5), 0.12, "seconds stunned");
			about(fighter(a).castIn(3), 190 - (time() - 0.25), 0.01, "seconds until the next");
		});
		play.thenExecute(() -> place(souls(3, 3), 7, 13)).thenIdle(5).thenExecute(() -> {
			Combat.damage(a, new Combat.Blow(null, 700, Combat.Kind.ABILITY, false, a.position(), a.position()));
			cast(3);
		}).thenIdle(65).thenExecute(() -> {
			check(did.size() == 1, "not yet, again");
			before = Combat.health(a);
		}).thenIdle(3).thenExecute(() -> {
			double each = 225 + 1.375 * spirit();
			about(dealt(Combat.Kind.ABILITY), each * 2, 0.001, "both of them, 22 metres");
			about(fighter(b).left(Effect.STUN), 2.15 - (time() - 3.5), 0.1, "seconds of a longer stun");
			about(Combat.health(a) - before, each * 2, 0.02, "heals him by it");
			about(fighter(a).castIn(3), 125 - (time() - 0.25), 0.01, "seconds until the next, better");
		});
	}

	/** Nobody dashes with the urn. */
	private void laden(GameTestSequence play) {
		play.thenExecute(() -> place(souls(1, 0), 25, -25)).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(10).thenExecute(() -> {
			check(fighter(a).casting(1), "off he goes");
			fighter(a).put(dev.deadcraft.fight.Effect.LADEN, 1, 5);
		}).thenIdle(2).thenExecute(() -> check(!fighter(a).casting(1), "until he picks up the urn"));
	}
}
