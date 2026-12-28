package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.HazeSkills;
import dev.deadcraft.fight.Press;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.match.Hero;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;

/** Haze's four: what each does, how far, how long, and how soon again. */
final class HazeGameTest extends SpellGameTest {
	private double x, before;

	HazeGameTest(GameTestHelper test) {
		super(test, Hero.HAZE);
	}

	@Override
	protected void tests(GameTestSequence play) {
		dagger(play);
		smoke(play);
		fixation(play);
		dance(play);
		together(play);
	}

	private void dagger(GameTestSequence play) {
		play.thenExecute(() -> place(0, 12, 25)).thenIdle(5).thenExecute(() -> {
			check(fighter(a).tier(0) == 0 && fighter(a).tier(1) == -1, "one ability to begin with");
			cast(0);
			cast(1);
		}).thenIdle(3).thenExecute(() -> check(lost(b) == 0 && !fighter(b).has(Effect.SLEEP), "not before its delay and its way there")).thenIdle(8).thenExecute(() -> {
			about(dealt(Combat.Kind.ABILITY), 65, 0.001, "a dagger");
			check(fighter(b).has(Effect.SLEEP) && !fighter(c).has(Effect.SLEEP), "asleep, and nobody else");
			check(!fighter(a).has(Effect.INVISIBLE), "and no smoke bomb yet");
			about(fighter(a).castIn(0), 30, 0.03, "seconds until the next");
			theirs = () -> HeroMove.AHEAD | Press.FIRE;
			x = b.getX();
			cast(0);
		}).thenIdle(20).thenExecute(() -> {
			check(Math.abs(b.getX() - x) < 0.2 && fighter(b).ammo() == fighter(b).magazine(), "asleep they do nothing");
			about(dealt(Combat.Kind.ABILITY), 65, 0.001, "and she has no second one");
		}).thenIdle(36).thenExecute(() -> {
			check(!fighter(b).has(Effect.SLEEP), "awake again after 2.75 s");
			check(Math.abs(b.getX() - x) > 0.3, "and off");
		});
		// Hurt, they wake.
		play.thenExecute(() -> place(souls(0, 1), 12, 25)).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(20).thenExecute(() -> {
			check(fighter(b).has(Effect.SLEEP) && fighter(b).has(Effect.BULLET_WEAK), "asleep, and weaker to bullets");
			about(dealt(Combat.Kind.ABILITY), 65 + 2.2 * 0.5, 0.001, "a dagger at level 2");
			before = lost(b);
			Combat.damage(b, new Combat.Blow(c, 10, Combat.Kind.BULLET, false, b.position(), c.position()));
			about(lost(b) - before, 11, 0.02, "a bullet does more");
		}).thenIdle(3).thenExecute(() -> check(!fighter(b).has(Effect.SLEEP) && !fighter(b).has(Effect.STUN), "and wakes them"));
		// Past its reach: two seconds in the air, and it falls.
		play.thenExecute(() -> {
			place(souls(0, 3), 12, 25);
			stand(b, 12, 10);
			lookAt = a.position().add(20, 1, -6);
		}).thenIdle(5).thenExecute(() -> cast(0)).thenIdle(45).thenExecute(() -> {
			check(lost(b) == 0, "missed");
			about(fighter(a).castIn(0), 13 - 2.05, 0.04, "seconds until the next with every upgrade");
		});
	}

	private void smoke(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(1, 0), 25, -25);
			// Too far to see her once she's gone.
		}).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(20).thenExecute(() -> {
			check(fighter(a).has(Effect.INVISIBLE) && !Stealth.hides(a, b), "fading");
		}).thenIdle(14).thenExecute(() -> {
			check(Stealth.hides(a, b) && Stealth.hides(a, c), "gone");
			check(!a.broadcastToPlayer(b), "and not sent to anyone");
			stand(b, 9, 0);
		}).thenIdle(3).thenExecute(() -> {
			check(!Stealth.hides(a, b) && Stealth.hides(a, c), "whoever is near sees her, and only they");
			stand(b, 25, 0);
		}).thenIdle(14).thenExecute(() -> {
			check(Stealth.hides(a, b), "gone again");
			Combat.damage(a, new Combat.Blow(b, 10, Combat.Kind.BULLET, false, a.position(), b.position()));
			check(!Stealth.hides(a, c), "hurt, everyone sees her");
		}).thenIdle(32).thenExecute(() -> {
			check(Stealth.hides(a, c), "for a moment");
			about(fighter(a).castIn(1), 33 - time() + 0.3, 0.02, "seconds until the next");
		}).thenIdle(85).thenExecute(() -> check(!fighter(a).has(Effect.INVISIBLE) && !Stealth.hides(a, b), "8 seconds are up"));
		// Shooting ends it.
		play.thenExecute(() -> place(souls(1, 3), 25, -25)).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(40).thenExecute(() -> {
			check(Stealth.hides(a, b) && fighter(a).has(Effect.HASTE), "gone, and faster");
			check(fighter(a).chargesLeft(1) == 2, "with two more: " + fighter(a).chargesLeft(1));
			keys = () -> Press.FIRE;
		}).thenIdle(3).thenExecute(() -> {
			check(!Stealth.hides(a, b) && !fighter(a).has(Effect.HASTE), "shooting ends it");
			check(fighter(a).has(Effect.LIFESTEAL), "and heals by what her bullets do");
		});
	}

	private void fixation(GameTestSequence play) {
		play.thenExecute(() -> place(souls(2, 0), 5, 25)).thenIdle(5).thenExecute(() -> keys = () -> Press.FIRE).thenIdle(40).thenExecute(() -> {
			keys = () -> 0;
			var bullets = did.stream().filter(d -> d.blow().kind() == Combat.Kind.BULLET && !d.blow().head()).toList();
			int hits = did.size();
			check(hits > 12, hits + " hits");
			// The first with none before it, the last with all of them.
			double last = bullets.getLast().amount() - bullets.getFirst().amount();
			int stacks = did.subList(0, did.indexOf(bullets.getLast())).stream().mapToInt(d -> d.blow().head() ? HazeSkills.Fixation.HEAD : 1).sum();
			about(last, 0.2 * Math.min(40, stacks), 0.05, "more damage after " + stacks);
		}).thenIdle(125).thenExecute(() -> {
			did.clear();
			keys = () -> fighter(a).shots % 25 == 24 ? 0 : Press.FIRE;
		}).thenIdle(3).thenExecute(() -> {
			check(!did.isEmpty(), "shooting again");
			about(did.getFirst().amount() / (did.getFirst().blow().head() ? 1.65 : 1), 5.26 + 0.143 * 4, 0.02, "forgotten after 6 seconds");
		});
		play.thenExecute(() -> place(souls(2, 1), 5, 25)).thenIdle(5).thenExecute(() -> keys = () -> Press.FIRE).thenIdle(50).thenExecute(() -> {
			double each = 40 + 0.8 * fighter(a).spirit();
			long bursts = did.stream().filter(d -> d.blow().kind() == Combat.Kind.ABILITY).count();
			check(bursts >= 1, "a burst every 20");
			about(dealt(Combat.Kind.ABILITY), each * bursts, 0.01, bursts + " bursts");
			check(fighter(b).has(Effect.SLOW), "and slower");
		});
	}

	private void dance(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(3, 0), 8, 13);
			stand(c, 0, 9);
			lookAt = a.position().add(-20, 0, 0);
		}).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(6).thenExecute(() -> check(did.isEmpty(), "not at once")).thenIdle(90).thenExecute(() -> {
			var f = fighter(a);
			double lasts = 3.5 + 0.03 * f.spirit(), every = f.arms.gun().cycle() / 1.25;
			did.removeIf(d -> d.blow().kind() == Combat.Kind.ABILITY);
			check(did.stream().anyMatch(d -> d.blow().at().z > a.getZ() + 5) && did.stream().anyMatch(d -> d.blow().at().x > a.getX() + 5), "both of them in turn");
			about(did.size(), lasts / every, 0.05, "shots, though she looks away");
			about(did.getLast().at() - did.getFirst().at(), lasts, 0.05, "seconds");
			double least = did.stream().mapToDouble(Did::amount).min().orElse(0);
			about(least, f.arms.gun().damage(8 * B, f.level()) + 7, 0.02, "damage of the first");
			about(f.castIn(3), 165 - (time() - 0.65), 0.01, "seconds until the next");
		});
		play.thenExecute(() -> place(souls(3, 0), 10.8, -10.8)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(40).thenExecute(() -> check(did.isEmpty(), "nobody further than 16 metres"));
		// Hard to hit meanwhile.
		play.thenExecute(() -> place(souls(3, 3), 25, -25)).thenIdle(5).thenExecute(() -> cast(3)).thenIdle(12).thenExecute(() -> {
			int hit = 0;
			for (int i = 0; i < 400; i++) if (Combat.damage(a, new Combat.Blow(b, 0.01, Combat.Kind.BULLET, false, a.position(), b.position())) > 0) hit++;
			about(hit, 120, 0.25, "of 400 bullets, those that hit her with every upgrade");
			check(Combat.damage(a, new Combat.Blow(b, 5, Combat.Kind.ABILITY, false, a.position(), b.position())) > 0, "abilities always do");
			Combat.effect(a, Effect.STUN, 1, 0.5);
		}).thenIdle(2).thenExecute(() -> check(!fighter(a).casting(3) && !fighter(a).has(Effect.EVASION), "a stun ends it"));
	}

	/** What a pickup gave her outlasts the smoke bomb. */
	private void together(GameTestSequence play) {
		play.thenExecute(() -> {
			place(souls(1, 3), 25, -25);
			fighter(a).put(Effect.HASTE, 64, 60);
		}).thenIdle(5).thenExecute(() -> cast(1)).thenIdle(20).thenExecute(() -> {
			check(fighter(a).sum(Effect.HASTE) > 200, "both");
			keys = () -> Press.FIRE;
		}).thenIdle(3).thenExecute(() -> about(fighter(a).sum(Effect.HASTE), 64, 0.001, "speed left of the two"));
	}
}
