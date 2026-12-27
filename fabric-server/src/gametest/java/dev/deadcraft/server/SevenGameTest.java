package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Press;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.match.Hero;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;

/** Seven's four: what each does, how far, how long, and how soon again. */
final class SevenGameTest extends SpellGameTest {
	private int shots;

	SevenGameTest(GameTestHelper test) {
		super(test, Hero.SEVEN);
	}

	@Override
	protected void tests(GameTestSequence play) {
		ball(play);
		charge(play);
		surge(play);
		storm(play);
		stopped(play);
	}

	private double spirit() {
		return fighter(a).spirit();
	}

	private void ball(GameTestSequence play) {
		play.thenExecute(() -> {
			place(0, 9, -5);
			stand(c, 9, 4);
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(12).thenExecute(() -> check(!did.isEmpty(), "there at once, or nearly")).thenIdle(106).thenExecute(() -> {
			// Four and a quarter metres are 2.6 blocks; it crawls through those at 1.23 a second, and lives five.
			long times = did.size();
			about(times, 47, 0.06, "shocks");
			about(dealt(Combat.Kind.ABILITY), 7.5 * times, 0.001, "damage");
			check(lost(c) == 0 && !fighter(b).has(Effect.SLOW), "not further off, and no slower");
			about(fighter(a).castIn(0), 26 - (time() - 0.45), 0.02, "seconds until the next");
		});
		play.thenExecute(() -> {
			place(souls(0, 3), 9, -5);
			wall(11, true);
			lookAt = a.position().add(20, 1, 0);
			stand(b, 9.5, 3);
		}).thenIdle(5).thenExecute(() -> {
			check(fighter(a).charges(0) == 2, "twice");
			cast(0);
		}).thenIdle(30).thenExecute(() -> {
			about(fighter(b).amount(Effect.SLOW), 0.28, 0.01, "slower, once");
			about(fighter(a).castIn(0), 6 - (time() - 0.45), 0.05, "seconds until the second");
			Combat.heal(b, 500);
		}).thenIdle(110).thenExecute(() -> {
			about(did.size(), 58, 0.05, "shocks");
			about(did.getFirst().amount(), (133.5 + 0.5 * spirit()) / 10, 0.001, "a shock with every upgrade");
			about(did.getLast().at() - did.getFirst().at(), 5.8, 0.05, "seconds of it, stuck at a wall");
			check(!fighter(b).has(Effect.SLOW), "over");
			wall(11, false);
		});
	}

	private void charge(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(1, 0), 9, 11.5);
		}).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(60).thenExecute(() -> check(did.isEmpty() && !fighter(b).has(Effect.STUN), "not yet")).thenIdle(20).thenExecute(() -> {
			about(did.stream().filter(d -> d.blow().at().x < b.getX() + 1).mapToDouble(Did::amount).sum(), 35 + 0.792 * spirit(), 0.001, "a shock");
			check(lost(c) > 0, "5 metres around them");
			about(did.getFirst().at(), 0.25 + 0.2 + 3.5, 0.04, "seconds from the key");
			about(fighter(b).left(Effect.STUN), 0.9 - (time() - did.getFirst().at()), 0.15, "seconds stunned");
			about(fighter(a).castIn(1), 42 - (time() - 0.45), 0.01, "seconds until the next");
		});
		// Fifteen metres are 9.2 blocks.
		play.thenExecute(() -> place(souls(1, 0), 11, 20)).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(100).thenExecute(() -> check(did.isEmpty() && fighter(a).castIn(1) == 0, "nobody that far, and it's not lost"));
		play.thenExecute(() -> place(souls(1, 3), 11, 18)).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(82).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 2 * (195 + 0.792 * spirit()), 0.001, "both of them, 12 metres around");
			about(fighter(b).left(Effect.STUN), 2 - (time() - did.getFirst().at()), 0.1, "seconds of a longer stun");
			about(fighter(a).castIn(1), 22 - (time() - 0.45), 0.02, "seconds until the next, better");
		});
	}

	private void surge(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(2, 0), 8, 13);
			stand(c, 8, 6.7);
		}).thenIdle(5).thenExecute(() -> cast(2)).thenIdle(6).thenExecute(() -> check(fighter(a).casting(2), "charged up")).thenExecute(() -> {
			for (int i = 0; i < 3; i++) Combat.damage(b, new Combat.Blow(a, 10, Combat.Kind.BULLET, false, b.position(), a.position()));
			about(dealt(Combat.Kind.ABILITY), 10 + 0.32 * spirit(), 0.001, "one shock, and nobody else that far");
			stand(c, 8, 4);
			did.clear();
		}).thenIdle(6).thenExecute(() -> {
			Combat.damage(b, new Combat.Blow(a, 10, Combat.Kind.BULLET, false, b.position(), a.position()));
			about(dealt(Combat.Kind.ABILITY), 20 + 0.46 * spirit(), 0.001, "and it jumps on");
			check(!fighter(b).has(Effect.ABILITY_WEAK) && !fighter(a).has(Effect.HASTE), "no more than that");
		}).thenIdle(196).thenExecute(() -> {
			check(!fighter(a).casting(2), "ten seconds");
			about(fighter(a).castIn(2), 50 - (time() - 0.45), 0.01, "seconds until the next");
		});
		play.thenExecute(() -> {
			place(souls(2, 3), 8, 13);
			stand(c, 8, 4);
		}).thenIdle(5).thenExecute(() -> cast(2)).thenIdle(6).thenExecute(() -> {
			Combat.damage(b, new Combat.Blow(a, 10, Combat.Kind.BULLET, false, b.position(), a.position()));
			about(dealt(Combat.Kind.ABILITY), 36 + 0.92 * spirit(), 0.001, "shocks with every upgrade");
			about(fighter(b).amount(Effect.ABILITY_WEAK), 0.15, 0.01, "weaker to abilities");
			about(fighter(b).left(Effect.ABILITY_WEAK), 10, 0.01, "for seconds");
			about(fighter(a).sum(Effect.HASTE), 3 * 39.37, 0.01, "units a second faster");
		}).thenIdle(20).thenExecute(() -> {
			Combat.damage(b, new Combat.Blow(a, 10, Combat.Kind.BULLET, false, b.position(), a.position()));
			about(fighter(b).amount(Effect.ABILITY_WEAK), 0.15, 0.01, "that doesn't add up");
			// Past them, or they'd be dead.
			lookAt = a.position().add(-20, 5, 0);
			keys = () -> Press.FIRE;
		}).thenIdle(370).thenExecute(() -> {
			check(fighter(a).casting(2) && fighter(a).shots > 50, "nearly twenty seconds, shooting");
		}).thenIdle(12).thenExecute(() -> {
			check(!fighter(a).casting(2) && !fighter(a).has(Effect.HASTE), "over");
			about(fighter(a).castIn(2), 32 - (time() - 0.45), 0.02, "seconds until the next, better");
		});
	}

	private void storm(GameTestSequence play) {
		// Ten metres at first are 6.2 blocks, thirty 18.5.
		play.thenExecute(() -> place(souls(3, 0), 5, 14)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(12).thenExecute(() -> check(dealt(Combat.Kind.ABILITY) > 0 && lost(c) == 0, "near him at once")).thenIdle(17).thenExecute(() -> {
			about(a.getY() - middle.getY() - 1, 120 / B, 0.12, "blocks up");
			check(fighter(a).boost(dev.deadcraft.fight.Boost.BULLET_ARMOUR) == 0, "bullets hurt as ever");
			keys = () -> HeroMove.AHEAD;
		}).thenIdle(20).thenExecute(() -> {
			about(Math.abs(HeroMoves.move(a).vx), 1.5 * 39.37, 0.02, "units a second, flying");
			keys = () -> 0;
		}).thenIdle(50).thenExecute(() -> check(lost(c) > 0, "further off later")).thenIdle(60).thenExecute(() -> {
			check(!fighter(a).casting(3), "seven seconds");
			double each = (95 + 0.6 * spirit()) * 0.3;
			var hits = did.stream().filter(d -> d.blow().at().x < b.getX() + 1).toList();
			about(hits.size(), 23, 0.05, "bolts");
			about(hits.getFirst().amount(), each, 0.001, "damage of one");
			about(fighter(a).castIn(3), 205 - (time() - 0.25), 0.01, "seconds until the next");
			check(a.getY() < middle.getY() + 1.2 && test.getLevel().noCollision(a), "down again");
		});
		play.thenExecute(() -> {
			place(souls(3, 3), 22, 24.7);
			wall(2, true);
		}).thenIdle(5).thenExecute(() -> {
			cast(3);
			keys = () -> HeroMove.AHEAD;
		}).thenIdle(30).thenExecute(() -> {
			check(a.getX() < middle.getX() + 2 && test.getLevel().noCollision(a), "not through a wall");
			about(fighter(a).boost(dev.deadcraft.fight.Boost.BULLET_ARMOUR), 0.55, 0.01, "bullets hurt less");
			keys = () -> 0;
			wall(2, false);
			did.clear();
		}).thenIdle(75).thenExecute(() -> {
			check(!did.isEmpty(), "forty metres");
			about(did.getFirst().amount(), (160 + 0.6 * spirit()) * 0.3, 0.001, "damage of one, better");
			did.clear();
			shots = fighter(a).shots;
			keys = () -> Press.FIRE;
		}).thenIdle(3).thenExecute(() -> keys = () -> 0).thenIdle(5).thenExecute(() -> {
			keys = () -> Press.FIRE;
		}).thenIdle(12).thenExecute(() -> {
			keys = () -> 0;
			// Both stand in it, and only one bolt may be thrown.
			about(did.stream().filter(d -> Math.abs(d.amount() - (75 + 0.5 * spirit())) < 0.01).count(), 2, 0, "struck");
			check(fighter(a).casting(3) && fighter(a).shots == shots, "his gun is put away");
			// Out of it, or they'd be dead.
			stand(b, 28, 0);
			stand(c, -28, 0);
		}).thenIdle(140).thenExecute(() -> check(fighter(a).casting(3), "nearly fourteen seconds")).thenExecute(() -> cast(3)).thenIdle(3).thenExecute(() -> check(!fighter(a).casting(3), "the key again ends it"));
	}

	/** Another hero from the middle of it, or a new life: his feet are his own again. */
	private void stopped(GameTestSequence play) {
		play.thenExecute(() -> place(souls(3, 0), 25, -25)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(30).thenExecute(() -> {
			check(fighter(a).casting(3) && HeroMoves.move(a).mode == dev.deadcraft.move.HeroMove.Mode.LUNGE, "up there");
			Combat.drop(a);
			check(!fighter(a).casting(3) && HeroMoves.move(a).mode == dev.deadcraft.move.HeroMove.Mode.MOVE, "over");
		}).thenIdle(60).thenExecute(() -> check(HeroMoves.move(a).grounded, "and down"));
	}
}
