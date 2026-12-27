package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Press;
import dev.deadcraft.server.match.Hero;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;

/** Abrams' four: what each does, how far, how long, and how soon again. */
final class AbramsGameTest extends SpellGameTest {
	private double health;

	AbramsGameTest(GameTestHelper test) {
		super(test, Hero.ABRAMS);
	}

	@Override
	protected void tests(GameTestSequence play) {
		siphon(play);
		charge(play);
		resilience(play);
		impact(play);
	}

	private double spirit() {
		return fighter(a).spirit();
	}

	private void siphon(GameTestSequence play) {
		play.thenExecute(() -> place(0, 5, -5.6)).thenIdle(5).thenExecute(() -> {
			Combat.damage(a, new Combat.Blow(null, 300, Combat.Kind.ABILITY, false, a.position(), a.position()));
			health = Combat.health(a);
			cast(0);
		}).thenIdle(5).thenExecute(() -> check(!did.isEmpty() && fighter(a).casting(0), "it begins at once")).thenIdle(95).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 22 * 4, 0.001, "siphoned in 4 seconds");
			check(lost(c) == 0, "nobody past 8 metres");
			about(did.getLast().at() - did.getFirst().at(), 3.75, 0.1, "seconds from the first to the last");
			about(Combat.health(a) - health, 88 * 0.7 + 1.5 * 5, 0.05, "healed");
			about(fighter(a).castIn(0), 42 - (time() - 0.25), 0.01, "seconds until the next");
		});
		play.thenExecute(() -> place(souls(0, 1), 5, -5.6)).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(20).thenExecute(() -> about(fighter(a).castIn(0), 22 - (time() - 0.25), 0.01, "seconds until the next, better"));
		play.thenExecute(() -> place(souls(0, 3), 6, -7)).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(130).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), (44 + 0.72 * spirit()) * 6, 0.01, "siphoned with every upgrade");
			check(lost(b) > 0 && lost(c) == 0, "10 metres, and no more");
		});
		// Nothing keeps it from going on while he shoots; a wall does.
		play.thenExecute(() -> {
			place(0, 4, 20);
			wall(2, true);
		}).thenIdle(5).thenExecute(() -> {
			cast(0);
			keys = () -> Press.FIRE;
		}).thenIdle(15).thenExecute(() -> {
			check(fighter(a).shots > 0, "he shoots meanwhile");
			check(lost(b) == 0, "not through a wall");
			wall(2, false);
		});
	}

	private void charge(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(1, 0), 5, 26);
		}).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(18).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 30 + 1.4 * spirit(), 0.001, "run into, once");
			check(fighter(b).has(Effect.LIFTED), "taken along");
			about(b.getX() - a.getX(), 120 / B, 0.5, "blocks in front of him");
		}).thenIdle(14).thenExecute(() -> {
			check(!fighter(a).casting(1) && !fighter(b).has(Effect.LIFTED), "over");
			about(a.getX() - middle.getX() - 0.5, (18.75 + 30) / 2 * 39.37 * 1.4 / B, 0.15, "blocks he ran, and he has run on a little");
			check(b.getY() > middle.getY() + 1.5 && !fighter(b).has(Effect.STUN), "thrown up, not stunned");
			about(fighter(a).castIn(1), 33 - (time() - 0.25), 0.01, "seconds until the next");
		});
		// Into a wall, 12 blocks off; nobody may end up in it.
		play.thenExecute(() -> {
			place(souls(1, 0), 5, -5);
			wall(12, true);
		}).thenIdle(5).thenExecute(() -> cast(1)).thenWaitUntil(() -> check(fighter(b).has(Effect.STUN), "stunned at the wall")).thenExecute(() -> {
			check(!fighter(a).casting(1), "and it's over");
			about(fighter(b).left(Effect.STUN), 0.3, 0.2, "seconds stunned");
			check(test.getLevel().noCollision(b) && test.getLevel().noCollision(a) && b.getX() < middle.getX() + 12, "nobody in the wall");
			check(!fighter(b).has(Effect.SLOW) && lost(c) == 0, "no more than that");
		});
		play.thenExecute(() -> place(souls(1, 3), 5, -5)).thenIdle(5).thenExecute(() -> cast(1)).thenWaitUntil(() -> check(fighter(b).has(Effect.STUN), "stunned at the wall again")).thenExecute(() -> {
			about(fighter(b).left(Effect.STUN), 1.1, 0.1, "seconds stunned, better");
			about(fighter(b).amount(Effect.SLOW), 0.32, 0.01, "slower");
			about(fighter(b).left(Effect.SLOW), 3, 0.05, "for seconds");
			about(fighter(a).sum(Effect.POWER), 1.5, 0.01, "more damage a bullet");
			about(fighter(a).castIn(1), 15 - (time() - 0.25), 0.02, "seconds until the next, better");
			wall(12, false);
		});
	}

	private void resilience(GameTestSequence play) {
		play.thenExecute(() -> place(souls(2, 0), 5, 20)).thenIdle(5).thenExecute(() -> {
			Combat.damage(a, new Combat.Blow(b, 200, Combat.Kind.BULLET, false, a.position(), b.position()));
			health = Combat.health(a);
		}).thenIdle(100).thenExecute(() -> about(Combat.health(a) - health, 5 * (200 * 0.13 / 20 + 1.5 + 1), 0.02, "back in 5 seconds")).thenIdle(320).thenExecute(() -> health = Combat.health(a)).thenIdle(20).thenExecute(() -> about(Combat.health(a) - health, 2.5, 0.05, "a second, once it's all back"));
		play.thenExecute(() -> {
			place(souls(2, 0), 5, 20);
			health = Combat.most(a);
			place(souls(2, 1), 5, 20);
			about(Combat.most(a) - health, 200 + 51 * (fighter(a).levelFor(2, 1) - fighter(a).levelFor(2, 0)), 0.001, "more health");
			place(souls(2, 3), 1.5, 20);
		}).thenIdle(5).thenExecute(() -> {
			Combat.damage(a, new Combat.Blow(null, 400, Combat.Kind.ABILITY, false, a.position(), a.position()));
			health = Combat.health(a);
			Combat.effect(a, Effect.SLOW, 0.2, 5);
			about(fighter(a).left(Effect.SLOW), 4, 0.01, "seconds of five");
			keys = () -> Press.MELEE;
		}).thenIdle(3).thenExecute(() -> keys = () -> 0).thenIdle(10).thenExecute(() -> {
			double melee = dealt(Combat.Kind.MELEE);
			check(melee > 0, "a punch");
			about(Combat.health(a) - health, melee * 0.18 + 0.65 * (400 * 0.22 / 20 + 2.5), 0.05, "heals by it");
		});
	}

	private void impact(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(3, 0), 20, 5);
		}).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(3).thenExecute(() -> check(!fighter(a).casting(3), "not at once")).thenIdle(39).thenExecute(() -> {
			about(a.getY() - middle.getY() - 1, 850 * 1.5 / B, 0.12, "blocks up");
			check(fighter(a).casting(3) && did.isEmpty(), "in the air");
			keys = () -> Press.FIRE;
		}).thenIdle(3).thenExecute(() -> keys = () -> 0).thenIdle(25).thenExecute(() -> {
			check(!fighter(a).casting(3), "landed");
			about(a.getX(), b.getX(), 0.1, "where he aimed");
			check(a.getY() < middle.getY() + 1.2 && test.getLevel().noCollision(a), "on the floor");
			about(dealt(Combat.Kind.ABILITY), 100 + 2.325 * spirit(), 0.001, "crushed");
			check(lost(c) == 0, "nobody past 9 metres");
			check(fighter(b).has(Effect.STUN), "stunned");
			about(fighter(b).left(Effect.STUN), 1.6 - (time() - did.getFirst().at()), 0.1, "seconds of it left");
			about(fighter(a).castIn(3), 215 - (time() - 0.45), 0.01, "seconds until the next");
		});
		// Without a word he comes down by himself, after three seconds; further is hit now.
		play.thenExecute(() -> {
			place(souls(3, 3), 20, 26.5);
		}).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(6).thenExecute(() -> {
			Combat.effect(a, Effect.STUN, 1, 2);
			check(fighter(a).has(Effect.UNSTOPPABLE) && !fighter(a).has(Effect.STUN), "nothing stops him");
			about(fighter(a).left(Effect.UNSTOPPABLE), 5, 0.06, "for seconds");
		}).thenIdle(80).thenExecute(() -> check(fighter(a).casting(3) && did.isEmpty(), "still up")).thenIdle(35).thenExecute(() -> {
			check(!fighter(a).casting(3), "down by himself");
			check(lost(b) > 0 && lost(c) > 0, "both of them, 15 metres");
			about(fighter(b).left(Effect.STUN), 2.4 - (time() - did.getFirst().at()), 0.1, "seconds of a longer stun left");
			about(fighter(a).castIn(3), 185 - (time() - 0.45), 0.01, "seconds until the next, better");
		});
	}
}
