package dev.deadcraft.server;

import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Press;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.match.Hero;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;

/** Celeste's four: what each does, how far, how long, and how soon again. */
final class CelesteGameTest extends SpellGameTest {
	private double before, x, spirit;

	CelesteGameTest(GameTestHelper test) {
		super(test, Hero.CELESTE);
	}

	@Override
	protected void tests(GameTestSequence play) {
		blast(play);
		guard(play);
		strike(play);
		orb(play);
	}

	private double spirit() {
		return fighter(a).spirit();
	}

	private void bullet(net.minecraft.server.level.ServerPlayer from, net.minecraft.server.level.ServerPlayer to, double amount) {
		Combat.damage(to, new Combat.Blow(from, amount, Combat.Kind.BULLET, false, to.position(), from.position()));
	}

	private void blast(GameTestSequence play) {
		// Ten metres are 6.2 blocks.
		play.thenExecute(() -> {
			place(0, 5, 8);
			bullet(b, a, 300);
			before = Combat.health(a);
			did.clear();
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(4).thenExecute(() -> check(did.isEmpty(), "not at once")).thenIdle(8).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 40, 0.001, "the flare");
			check(lost(b) > 0 && lost(c) == 0, "nobody past 10 metres");
			about(Combat.health(a) - before, 40 * 0.18, 0.2, "heals her");
			did.clear();
			bullet(a, b, 10);
			about(dealt(Combat.Kind.ABILITY), 15, 0.001, "more a bullet");
			bullet(a, c, 10);
			about(dealt(Combat.Kind.ABILITY), 15, 0.001, "and on nobody else");
			about(fighter(a).castIn(0), 20 - (time() - 0.55), 0.01, "seconds until the next");
		}).thenIdle(140).thenExecute(() -> {
			did.clear();
			bullet(a, b, 10);
			about(dealt(Combat.Kind.ABILITY), 15, 0.001, "still, after 7.5 seconds");
		}).thenIdle(18).thenExecute(() -> {
			did.clear();
			bullet(a, b, 10);
			about(dealt(Combat.Kind.ABILITY), 0, 0, "and no more after 8");
		});
		// She hangs in the air for it.
		play.thenExecute(() -> {
			place(0, 5, 20);
			keys = () -> HeroMove.JUMP_PRESSED;
		}).thenIdle(3).thenExecute(() -> keys = () -> 0).thenIdle(12).thenExecute(() -> cast(0)).thenIdle(3).thenExecute(() -> before = a.getY()).thenIdle(2).thenExecute(() -> {
			check(a.getY() > middle.getY() + 1.2 && Math.abs(a.getY() - before) < 0.05, "she hangs in the air: " + (a.getY() - before));
		});
		play.thenExecute(() -> {
			place(souls(0, 3), 5, 7.7);
			bullet(b, a, 300);
			before = Combat.health(a);
			did.clear();
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(12).thenExecute(() -> {
			check(lost(b) > 0 && lost(c) > 0, "both, 13 metres");
			about(Combat.health(a) - before, 2 * (40 + 0.47 * spirit()) * 0.33, 0.06, "heals her, better");
			did.clear();
			bullet(a, b, 10);
			about(dealt(Combat.Kind.ABILITY), 37 + 0.54 * spirit(), 0.001, "more a bullet, better");
			about(fighter(a).castIn(0), 10 - (time() - 0.55), 0.02, "seconds until the next, better");
		});
	}

	private void guard(GameTestSequence play) {
		// Fourteen metres are 8.6 blocks.
		play.thenExecute(() -> {
			place(souls(1, 0), 7, 10);
			keys = () -> HeroMove.BACK;
		}).thenIdle(5).thenExecute(() -> {
			keys = () -> 0;
			cast(1);
		}).thenIdle(2).thenExecute(() -> {
			spirit = spirit();
			about(Combat.barrier(a), 100 + 0.8 * spirit, 0.001, "a barrier");
			bullet(b, a, 50);
			check(lost(a) == 0, "that takes what's done to her");
			did.clear();
			stand(a, 0, 0);
		}).thenIdle(74).thenExecute(() -> check(did.isEmpty() && fighter(a).casting(1), "nothing until it's over")).thenIdle(23).thenExecute(() -> {
			check(Combat.barrier(a) == 0, "over after four seconds");
			about(dealt(Combat.Kind.ABILITY), (100 + 0.8 * spirit) / 2, 0.001, "then half of it");
			check(lost(c) == 0, "to nobody past 14 metres");
			check(fighter(b).has(Effect.SILENCE) && !fighter(c).has(Effect.SILENCE), "silenced");
			about(fighter(b).left(Effect.SILENCE), 1.75 - (time() - did.getFirst().at()), 0.05, "for seconds");
			about(fighter(a).castIn(1), 38 - (time() - 0.25), 0.01, "seconds until the next");
		});
		// Broken, it bursts at once.
		play.thenExecute(() -> place(souls(1, 3), 7, 10)).thenIdle(5).thenExecute(() -> {
			cast(1);
			lookAt = a.position().add(0, 0, 20);
			keys = () -> HeroMove.AHEAD;
		}).thenIdle(26).thenExecute(() -> {
			spirit = spirit();
			about(Combat.barrier(a), 170 + 1.56 * spirit, 0.001, "a barrier, better");
			about(HeroMoves.move(a).speed() - HeroMoves.move(a).top(), 3.5 * 39.37, 0.03, "faster by");
			bullet(b, a, 1000);
			did.clear();
			stand(a, 0, 0);
			keys = () -> 0;
		}).thenIdle(20).thenExecute(() -> {
			check(!fighter(a).casting(1), "broken");
			about(dealt(Combat.Kind.ABILITY), (170 + 1.56 * spirit) / 2, 0.001, "half of it");
			about(fighter(b).left(Effect.SILENCE), 2.5 - (time() - did.getFirst().at()), 0.05, "silenced, longer");
			about(fighter(a).castIn(1), 18 - (time() - 0.25), 0.02, "seconds until the next, better");
		});
	}

	private void strike(GameTestSequence play) {
		// Twenty-five metres are 15.4 blocks, eight are 4.9.
		play.thenExecute(() -> {
			place(souls(2, 0), 14, 21.5);
			lookAt = net.minecraft.world.phys.Vec3.atCenterOf(middle).add(14, 0.5, 0);
		}).thenIdle(5).thenExecute(() -> {
			cast(2);
			spirit = spirit();
		}).thenIdle(29).thenExecute(() -> check(did.isEmpty(), "not at once")).thenIdle(8).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 55 + 0.63 * spirit, 0.001, "struck");
			check(lost(c) == 0, "nobody past 8 metres");
			// It begins, falls and lands on a tick each: up to three late.
			about(did.getFirst().at(), 0.25 + 0.2 + 1.4, 0.082, "seconds later");
			about(spirit(), spirit, 0, "spirit, not yet more");
		}).thenIdle(18).thenExecute(() -> {
			about(spirit(), spirit + 6, 0.001, "spirit, for one hit");
			about(fighter(a).boost(Boost.FIRE_RATE), 0, 0, "no faster shooting");
			about(fighter(a).castIn(2), 33 - (time() - 0.45), 0.01, "seconds until the next");
			stand(b, 4, 0);
			// Aimed past what it reaches: as far as it goes.
			fighter(a).recharge(2, 1);
			lookAt = net.minecraft.world.phys.Vec3.atCenterOf(middle).add(26, 0.5, 0);
			cast(2);
			did.clear();
		}).thenIdle(40).thenExecute(() -> check(did.isEmpty(), "twenty-five metres")).thenIdle(520).thenExecute(() -> about(spirit(), spirit + 6, 0.001, "still there")).thenIdle(60).thenExecute(() -> about(spirit(), spirit, 0.001, "over after thirty seconds"));
		play.thenExecute(() -> {
			place(souls(2, 3), 14, 16);
			lookAt = net.minecraft.world.phys.Vec3.atCenterOf(middle).add(15, 0.5, 0);
		}).thenIdle(5).thenExecute(() -> {
			about(fighter(a).charges(2), 3, 0, "of them, with the first upgrade");
			cast(2);
			spirit = spirit();
		}).thenIdle(10).thenExecute(() -> cast(2)).thenIdle(10).thenExecute(() -> about(fighter(a).chargesLeft(2), 2, 0, "left: two seconds between them")).thenIdle(27).thenExecute(() -> {
			about(did.getFirst().amount(), 125 + 0.63 * spirit, 0.001, "struck, better");
			about(did.size(), 2, 0, "both");
			about(fighter(a).skills[2].cooldown(fighter(a)), 11, 0.001, "seconds for the next, better");
			cast(2);
		}).thenIdle(55).thenExecute(() -> {
			about(spirit(), spirit + 4 * 11, 0.001, "spirit, for four hits");
			about(fighter(a).boost(Boost.FIRE_RATE), 0.36, 0.001, "shoots faster");
			for (var p : new net.minecraft.server.level.ServerPlayer[] {b, c}) Combat.heal(p, 2000);
			cast(2);
		}).thenIdle(55).thenExecute(() -> about(spirit(), spirit + 6 * 11, 0.001, "spirit, at most"));
	}

	/** Not her bullets: the button that throws it shoots too, if it's held on. */
	private long orbs() {
		return did.stream().filter(d -> d.blow().kind() == Combat.Kind.ABILITY).count();
	}

	private void orb(GameTestSequence play) {
		// Fifteen metres are 9.2 blocks.
		play.thenExecute(() -> place(souls(3, 0), 9, 16)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(40).thenExecute(() -> {
			check(fighter(a).casting(3) && did.isEmpty(), "she holds it");
			spirit = spirit();
			about(fighter(a).castIn(3), 170 - (time() - 1), 0.01, "seconds until the next");
			cast(3);
		}).thenIdle(3).thenExecute(() -> check(!fighter(a).casting(3), "thrown")).thenIdle(27).thenExecute(() -> {
			check(!did.isEmpty() && did.getFirst().blow().from() == a && lost(b) > 0, "it hits");
			about(did.getFirst().amount(), 125 + 0.6 * spirit, 0.001, "for");
			about(fighter(b).amount(Effect.SLOW), 0.28, 0.01, "slower");
			about(fighter(b).amount(Effect.SHORT_DASH), 0.22, 0.01, "dashes shorter");
			for (var p : new net.minecraft.server.level.ServerPlayer[] {b, c}) Combat.heal(p, 2000);
		}).thenIdle(60).thenExecute(() -> {
			for (var p : new net.minecraft.server.level.ServerPlayer[] {b, c}) Combat.heal(p, 2000);
		}).thenIdle(60).thenExecute(() -> {
			for (var p : new net.minecraft.server.level.ServerPlayer[] {b, c}) Combat.heal(p, 2000);
		}).thenIdle(100).thenExecute(() -> {
			about(did.size(), 9, 0, "hits: the first and eight more");
			for (int i = 1; i < did.size(); i++) check(did.get(i).at() - did.get(i - 1).at() >= 0.2, "one after the other");
		});
		// Nobody near enough: it waits, and goes on when somebody comes.
		play.thenExecute(() -> place(souls(3, 0), 6, 20)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(20).thenExecute(() -> keys = () -> Press.FIRE).thenIdle(2).thenExecute(() -> keys = () -> 0).thenIdle(48).thenExecute(() -> {
			about(orbs(), 1, 0, "only the one within fifteen metres");
			stand(c, 12, 0);
			stand(b, -25, 0);
		}).thenIdle(25).thenExecute(() -> {
			about(orbs(), 2, 0, "and whoever comes");
			check(lost(c) > 0, "them");
			stand(c, 28, 0);
		}).thenIdle(90).thenExecute(() -> {
			stand(b, 12, 0);
			did.clear();
		}).thenIdle(20).thenExecute(() -> check(did.isEmpty(), "gone after a while"));
		// In the air she sinks slowly at first; stunned, she loses it.
		play.thenExecute(() -> {
			place(souls(3, 0), 9, 16);
			stand(a, 0, 0);
			HeroMoves.change(a, h -> h.vy = 700);
		}).thenIdle(8).thenExecute(() -> cast(3)).thenIdle(25).thenExecute(() -> before = a.getY()).thenIdle(20).thenExecute(() -> {
			about(before - a.getY(), 35 / B, 0.4, "blocks she sinks in a second");
			Combat.effect(a, Effect.STUN, 1, 0.5);
		}).thenIdle(3).thenExecute(() -> check(!fighter(a).casting(3), "stunned, it's lost")).thenIdle(40).thenExecute(() -> check(did.isEmpty(), "and nobody's hit"));
		play.thenExecute(() -> place(souls(3, 3), 6, 12)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(20).thenExecute(() -> {
			spirit = spirit();
			about(fighter(a).castIn(3), 140 - (time() - 1), 0.01, "seconds until the next, better");
			cast(3);
		});
		for (int i = 0; i < 24; i++) play.thenIdle(14).thenExecute(() -> {
			for (var p : new net.minecraft.server.level.ServerPlayer[] {b, c}) Combat.heal(p, 2000);
			if (did.size() != 1) return;
			about(did.getFirst().amount(), 215 + 1.05 * spirit, 0.001, "for, better");
			about(fighter(b).amount(Effect.SLOW), 0.42, 0.01, "slower, better");
			about(fighter(b).amount(Effect.SHORT_DASH), 0.36, 0.01, "dashes shorter, better");
		});
		play.thenExecute(() -> about(did.size(), 15, 0, "hits: the first and fourteen more"));
	}
}
