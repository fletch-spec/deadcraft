package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Press;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.WraithSpells.Suit;
import dev.deadcraft.server.match.Hero;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;

/** Wraith's four: what each does, how far, how long, and how soon again. */
final class WraithGameTest extends SpellGameTest {
	private double x, before;

	WraithGameTest(GameTestHelper test) {
		super(test, Hero.WRAITH);
	}

	@Override
	protected void tests(GameTestSequence play) {
		cards(play);
		mind(play);
		auto(play);
		lift(play);
		late(play);
		hidden(play);
	}

	private double spirit() {
		return fighter(a).spirit();
	}

	private void bullets(int n) {
		for (int i = 0; i < n; i++) Combat.damage(b, new Combat.Blow(a, 1, Combat.Kind.BULLET, false, b.position(), a.position()));
	}

	private void cards(GameTestSequence play) {
		play.thenExecute(() -> {
			WraithSpells.always = Suit.SPADE;
			place(0, 10, 13);
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(20).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 45 * 1.6, 0.001, "a spade");
			check(lost(c) == 0, "nobody past 4 metres");
			about(fighter(a).chargesLeft(0), 1, 0, "cards left");
			WraithSpells.always = Suit.HEART;
			stand(c, 10, 2);
			Combat.damage(a, new Combat.Blow(null, 200, Combat.Kind.ABILITY, false, a.position(), a.position()));
			before = Combat.health(a);
			did.clear();
			cast(0);
		}).thenIdle(20).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 45 * 2, 0.001, "a heart, on both");
			about(Combat.health(a) - before, 45 + 1 * 1, 0.03, "heals her");
			check(fighter(a).chargesLeft(0) == 0 && fighter(a).castIn(0) > 1000, "none left, and waiting brings none");
			bullets(36);
			about(fighter(a).chargesLeft(0), 0, 0, "cards after 36 bullets");
			bullets(1);
			about(fighter(a).chargesLeft(0), 1, 0, "and after 37");
		});
		// Somebody who runs: it goes after them.
		play.thenExecute(() -> {
			WraithSpells.always = Suit.CLUB;
			place(souls(0, 1), 14, -5);
			theirs = () -> HeroMove.LEFT;
		}).thenIdle(12).thenExecute(() -> {
			about(fighter(a).charges(0), 4, 0, "cards with the first upgrade");
			cast(0);
			x = b.getZ();
		}).thenIdle(26).thenExecute(() -> {
			check(Math.abs(b.getZ() - x) > 2, "they ran");
			about(dealt(Combat.Kind.ABILITY), 45 + 0.55 * spirit(), 0.001, "a club, and it found them");
			about(fighter(b).amount(Effect.SLOW), 0.24, 0.01, "slower");
			about(fighter(b).left(Effect.SLOW), 3 - (time() - did.getFirst().at()), 0.03, "for seconds");
		});
		play.thenExecute(() -> {
			WraithSpells.always = Suit.DIAMOND;
			place(souls(0, 2), 6, -5);
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(14).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 85 + 0.95 * spirit(), 0.001, "a diamond with two upgrades");
			about(fighter(b).amount(Effect.ABILITY_WEAK), 0.07, 0.01, "weaker to abilities");
			cast(0);
		}).thenIdle(14).thenExecute(() -> about(fighter(b).amount(Effect.ABILITY_WEAK), 1 - 0.93 * 0.93, 0.01, "and weaker again"));
		// Twenty metres are 12.3 blocks.
		play.thenExecute(() -> {
			WraithSpells.always = Suit.JOKER;
			place(souls(0, 3), 6, 14);
			Combat.damage(a, new Combat.Blow(null, 400, Combat.Kind.ABILITY, false, a.position(), a.position()));
			before = Combat.health(a);
			did.clear();
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(24).thenExecute(() -> {
			double each = 85 + 0.95 * spirit();
			about(did.getFirst().amount(), each * 2, 0.001, "a joker with every upgrade");
			check(did.size() == 2 && lost(c) >= each - 1, "and another card to somebody else");
			about(fighter(b).amount(Effect.ABILITY_WEAK), 0.11, 0.01, "weaker to abilities, better");
			about(fighter(b).amount(Effect.SLOW), 0.36, 0.01, "slower, better");
			check(Combat.health(a) - before >= 120 + 1 * spirit(), "heals her more: " + (Combat.health(a) - before));
			for (int i = 0; i < 3; i++) cast(0);
			WraithSpells.always = null;
			// A little more than the time between two cards, which is 12 ticks to a hair.
		}).thenIdle(14).thenExecute(() -> cast(0)).thenIdle(12).thenExecute(() -> {
			about(fighter(a).chargesLeft(0), 1, 0, "one left");
			bullets(33);
			about(fighter(a).chargesLeft(0), 2, 0, "after 33 bullets");
		});
	}

	private void mind(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(1, 0), 25, -25);
			lookAt = a.position().add(20, 0, -3);
		}).thenIdle(5).thenExecute(() -> {
			cast(1);
			keys = () -> HeroMove.AHEAD;
		}).thenIdle(15).thenExecute(() -> {
			check(fighter(a).beginning(1), "not at once");
			about(HeroMoves.move(a).speed(), 5.1 * 39.37, 0.03, "units a second meanwhile");
			keys = () -> 0;
			// Where she aimed when it began counts.
			lookAt = a.position().add(-20, 0, 0);
			x = a.getX();
		}).thenIdle(9).thenExecute(() -> {
			// 25 metres are 15.4 blocks.
			about(Math.hypot(a.getX() - middle.getX() - 0.5, a.getZ() - middle.getZ() - 0.5), 15.4, 0.07, "blocks away");
			check(a.getZ() < middle.getZ() - 1.5 && test.getLevel().noCollision(a), "where she aimed");
			check(Combat.barrier(a) == 0, "no barrier");
			about(fighter(a).castIn(1), 50 - (time() - 1.25), 0.01, "seconds until the next");
		});
		// At a wall, and past the end of the floor nobody falls into anything.
		play.thenExecute(() -> {
			place(souls(1, 0), 25, -25);
			wall(8, true);
			lookAt = a.position().add(20, 1.5, 0);
		}).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(25).thenExecute(() -> {
			check(test.getLevel().noCollision(a), "not in the wall");
			about(a.getX() - middle.getX(), 8 - 0.4, 0.06, "right in front of it");
			wall(8, false);
		});
		play.thenExecute(() -> {
			place(souls(1, 3), -29, -25);
			lookAt = a.position().add(26, 0, 0);
		}).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(24).thenExecute(() -> {
			about(a.getX() - middle.getX() - 0.5, 24.6, 0.04, "blocks away, further");
			about(Combat.barrier(a), 300 + 1.7 * spirit(), 0.01, "a barrier");
			Combat.damage(a, new Combat.Blow(null, 100, Combat.Kind.ABILITY, false, a.position(), a.position()));
			check(lost(a) == 0, "that takes what's done to her");
			about(fighter(a).castIn(1), 18 - (time() - 1.25), 0.02, "seconds until the next, better");
		}).thenIdle(100).thenExecute(() -> check(Combat.barrier(a) == 0, "for five seconds"));
	}

	private void auto(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(2, 0), 6, 25);
			lookAt = a.position().add(-20, 5, 0);
		}).thenIdle(5).thenExecute(() -> {
			cast(2);
			before = fighter(a).shots;
			keys = () -> Press.FIRE;
		}).thenIdle(60).thenExecute(() -> {
			about(fighter(a).shots - before, 3 / 0.0945 * 1.2, 0.06, "shots in 3 seconds");
			keys = () -> 0;
			bullets(1);
			about(dealt(Combat.Kind.ABILITY), 2 + 0.045 * spirit(), 0.001, "more a bullet");
			about(fighter(a).castIn(2), 45 - (time() - 0.25), 0.01, "seconds until the next");
		}).thenIdle(45).thenExecute(() -> {
			check(!fighter(a).casting(2) && !fighter(a).has(Effect.FRENZY), "five seconds");
			did.clear();
			bullets(1);
			check(dealt(Combat.Kind.ABILITY) == 0, "and no more");
		});
		play.thenExecute(() -> {
			place(souls(2, 3), 6, 25);
			lookAt = a.position().add(-20, 5, 0);
		}).thenIdle(5).thenExecute(() -> {
			cast(2);
			before = fighter(a).shots;
			keys = () -> Press.FIRE;
		}).thenIdle(150).thenExecute(() -> {
			about(fighter(a).shots - before, 7.5 / 0.0945 * 1.3, 0.04, "shots in 7.5 seconds, better");
			check(fighter(a).casting(2) && fighter(a).ammo() == fighter(a).magazine(), "out of nothing");
			bullets(1);
			about(dealt(Combat.Kind.ABILITY), 2 + 0.075 * spirit(), 0.001, "more a bullet, better");
			about(fighter(a).castIn(2), 25 - (time() - 0.25), 0.02, "seconds until the next, better");
		}).thenIdle(12).thenExecute(() -> check(!fighter(a).casting(2), "eight seconds"));
	}

	private void lift(GameTestSequence play) {
		// Ten metres are 6.2 blocks.
		play.thenExecute(() -> {
			place(souls(3, 0), 5, 8);
			before = fighter(a).shots;
		}).thenIdle(5).thenExecute(() -> {
			cast(3);
			theirs = () -> HeroMove.AHEAD | Press.FIRE;
		}).thenIdle(6).thenExecute(() -> check(!fighter(b).has(Effect.LIFTED), "not at once")).thenIdle(20).thenExecute(() -> {
			check(fighter(b).has(Effect.LIFTED) && !fighter(c).has(Effect.LIFTED), "lifted, and nobody further off");
			about(b.getY() - middle.getY() - 1, 80 / B, 0.1, "blocks up");
			check(did.isEmpty(), "unhurt so far");
			lookAt = a.position().add(0, 0, -20);
			x = b.getZ();
		}).thenIdle(24).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 100 + spirit(), 0.001, "slammed");
			about(x - b.getZ(), 13 * 39.37 / B, 0.1, "blocks thrown, where she looks now");
			check(b.getY() < middle.getY() + 1.5 && test.getLevel().noCollision(b), "on the floor");
			check(!fighter(b).has(Effect.LIFTED), "let go");
			about(fighter(b).amount(Effect.SLOW), 0.32, 0.01, "slower");
			about(fighter(b).left(Effect.SLOW), 2.25 - (time() - did.getFirst().at()), 0.05, "for seconds");
			theirs = () -> HeroMove.AHEAD;
			about(fighter(a).castIn(3), 150 - (time() - 0.7), 0.01, "seconds until the next");
		}).thenIdle(3).thenExecute(() -> {
			theirs = () -> HeroMove.AHEAD | HeroMove.DASH_PRESSED;
		}).thenIdle(3).thenExecute(() -> check(HeroMoves.move(b).mode == HeroMove.Mode.MOVE, "can't dash"));
		// A wall stops them; nobody there, and it isn't lost; a stun, and she lets go.
		play.thenExecute(() -> {
			place(souls(3, 0), 5, 20);
			wall(8, true);
		}).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(48).thenExecute(() -> {
			check(dealt(Combat.Kind.ABILITY) > 0 && b.getX() < middle.getX() + 8 && test.getLevel().noCollision(b), "thrown at a wall, not into it");
			wall(8, false);
		});
		play.thenExecute(() -> place(souls(3, 0), 8, 20)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(20).thenExecute(() -> check(!fighter(a).casting(3) && fighter(a).castIn(3) == 0, "nobody there, and it isn't lost"));
		play.thenExecute(() -> place(souls(3, 0), 5, 20)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(20).thenExecute(() -> {
			check(fighter(b).has(Effect.LIFTED), "lifted again");
			Combat.effect(a, Effect.STUN, 1, 0.5);
		}).thenIdle(3).thenExecute(() -> check(!fighter(b).has(Effect.LIFTED), "she lets go")).thenIdle(30).thenExecute(() -> check(did.isEmpty(), "and does nothing to them"));
		play.thenExecute(() -> place(souls(3, 3), 5, 9.5)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(26).thenExecute(() -> {
			check(fighter(b).has(Effect.LIFTED) && fighter(c).has(Effect.LIFTED), "both of them, 16 metres");
			x = b.getX();
		}).thenIdle(24).thenExecute(() -> {
			about(did.getFirst().amount(), 200 + spirit(), 0.001, "slammed with every upgrade");
			about(did.size(), 2, 0, "once each");
			about(b.getX() - x, 19 * 39.37 / B, 0.1, "blocks thrown, further");
			about(fighter(b).left(Effect.SLOW), 3.75 - (time() - did.getFirst().at()), 0.05, "seconds slower, longer");
			about(fighter(a).castIn(3), 105 - (time() - 0.7), 0.01, "seconds until the next, better");
		});
	}

	/** Her steps hang for a moment, just as it ends: they're thrown all the same. */
	private void late(GameTestSequence play) {
		play.thenExecute(() -> place(souls(3, 0), 6, 25)).thenIdle(5).thenExecute(() -> cast(3)).thenWaitUntil(() -> check(fighter(a).casting(3), "begun")).thenExecute(() -> x = fighter(a).left(3)).thenWaitUntil(() -> {
			check(fighter(a).casting(3) && fighter(a).left(3) < 0.35, "nearly over");
		}).thenExecute(() -> late = 12).thenIdle(45).thenExecute(() -> {
			check(!fighter(a).casting(3) && !fighter(b).has(Effect.LIFTED), "over");
			check(dealt(Combat.Kind.ABILITY) > 0, "and it hurt");
		});
	}

	private Spells.Shown on, there;

	/** Her cards don't find someone she can't see, and nobody's game hears what's on them, or where it was. */
	private void hidden(GameTestSequence play) {
		play.thenExecute(() -> place(0, 20, -25)).thenIdle(5).thenExecute(() -> {
			check(Spells.aimed(Spells.Caster.of(a), 60, 10) == b, "she aims at them");
			on = Spells.show("wraith_slowed", b, b, 1, 20);
			check(on.told(a) && on.told(c), "seen");
			fighter(b).put(Effect.INVISIBLE, 1, 5);
		}).thenIdle(45).thenExecute(() -> {
			check(Stealth.hides(b, a), "gone");
			check(Spells.aimed(Spells.Caster.of(a), 60, 10) == null, "she can't aim at them");
			check(!on.told(a) && on.told(b), "nor see what's on them");
			there = Spells.show("wraith_slowed", b, b, 1, 20);
			check(!there.told(a) && !there.told(c), "nor what's new");
		}).thenIdle(75).thenExecute(() -> {
			check(!Stealth.hides(b, a), "back");
			check(on.told(a) && there.told(a) && there.told(c), "and so is all of it");
			on.gone(0, b.position());
			there.gone(0, b.position());
			check(!on.told(a), "over");
		});
	}
}
