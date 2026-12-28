package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.HazeSkills;
import dev.deadcraft.server.Spells.Caster;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What Haze's abilities do to others. */
final class HazeSpells {
	private static final double B = 64;
	private static final Fixation FIXATION = new Fixation();

	private HazeSpells() {}

	static void register() {
		Combat.casts("haze", new SleepDagger(), new SmokeBomb(), FIXATION, new BulletDance());
	}

	private static final class SleepDagger extends Spell {
		private static final Arms.Gun FLIES = Arms.thrown(HazeSkills.SleepDagger.SPEED, HazeSkills.SleepDagger.FALL, HazeSkills.SleepDagger.LIFE, HazeSkills.SleepDagger.RADIUS);

		@Override
		void cast(Caster by) {
			var skill = skill(by.fighter(), HazeSkills.SleepDagger.class);
			var f = by.fighter();
			var from = by.gun();
			var way = by.way();
			var speed = new dev.deadcraft.fight.Shots.Point(way.x() * FLIES.speed(), way.y() * FLIES.speed(), way.z() * FLIES.speed());
			var shown = Spells.show("haze_dagger", by, from, speed, FLIES.gravity(), 1, FLIES.life());
			var origin = Hits.blocks(from);
			Spells.launch(by, FLIES, from, speed, new Spells.Missile() {
				@Override
				public boolean hits(Entity who, Vec3 at) {
					if (!(who instanceof LivingEntity to) || !Spells.may(by.player(), to)) {
						shown.gone(0, at);
						return false;
					}
					shown.gone(1, at);
					Spells.hurt(by, to, skill.n(f, HazeSkills.SleepDagger.DAMAGE), origin);
					double sleep = skill.n(f, HazeSkills.SleepDagger.SLEEP);
					Spells.put(by, to, Effect.SLEEP, 1, sleep);
					Spells.showWhile("haze_asleep", by.player(), to, 1, sleep, () -> Spells.has(to, Effect.SLEEP));
					Spells.put(by, to, Effect.BULLET_WEAK, skill.n(f, HazeSkills.SleepDagger.BULLET_WEAK), HazeSkills.SleepDagger.WEAK_S);
					Spells.put(by, to, Effect.SLOW, skill.n(f, HazeSkills.SleepDagger.SLOW), sleep + HazeSkills.SleepDagger.SLOW_S);
					Spells.put(by, to, Effect.SHORT_DASH, skill.n(f, HazeSkills.SleepDagger.DASH_SLOW), sleep + HazeSkills.SleepDagger.SLOW_S);
					int stacks = (int) skill.n(f, HazeSkills.SleepDagger.STACKS);
					if (stacks > 0 && f.tier(2) >= 0) FIXATION.add(by, to, stacks);
					return false;
				}

				@Override
				public void ends(Vec3 at, Vec3 side) {
					shown.gone(0, at);
				}
			});
		}
	}

	private static final class SmokeBomb extends Spell {
		@Override
		void cast(Caster by) {
			Spells.show("haze_smoke", by.player(), by.at(), 2, 2);
		}
	}

	private static final class Fixation extends Spell {
		private record Pair(UUID by, int to) {}

		private static final class Stack {
			double count, until;
			/** Since the last burst. */
			double since;
			boolean most;
		}

		private final Map<Pair, Stack> stacks = new HashMap<>();

		private Stack stack(Caster by, LivingEntity to) {
			var s = stacks.computeIfAbsent(new Pair(by.player().getUUID(), to.getId()), k -> new Stack());
			if (HeroMoves.now() > s.until) {
				s.count = s.since = 0;
				s.most = false;
			}
			return s;
		}

		void add(Caster by, LivingEntity to, int more) {
			var skill = skill(by.fighter(), HazeSkills.Fixation.class);
			var f = by.fighter();
			var s = stack(by, to);
			double most = skill.n(f, HazeSkills.Fixation.MOST), lasts = skill.n(f, HazeSkills.Fixation.LASTS);
			s.count = Math.min(most, s.count + more);
			s.until = HeroMoves.now() + lasts;
			if (s.count >= most && !s.most) {
				s.most = true;
				Spells.show("haze_fixated", by.player(), to, 1, lasts);
			}
			s.since += more;
			if (!skill.up(f, 1) || s.since < HazeSkills.Fixation.BURST_EVERY) return;
			s.since -= HazeSkills.Fixation.BURST_EVERY;
			Spells.show("haze_burst", by.player(), to, 1, 1);
			Spells.hurt(by, to, skill.n(f, HazeSkills.Fixation.BURST), by.at());
			Spells.put(by, to, Effect.SLOW, skill.n(f, HazeSkills.Fixation.SLOW), HazeSkills.Fixation.SLOW_S);
		}

		@Override
		double adds(Caster by, LivingEntity to, Combat.Blow blow) {
			if (blow.kind() != Combat.Kind.BULLET) return 0;
			var skill = skill(by.fighter(), HazeSkills.Fixation.class);
			return stack(by, to).count * skill.n(by.fighter(), HazeSkills.Fixation.EACH);
		}

		@Override
		void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {
			if (blow.kind() == Combat.Kind.BULLET && to.isAlive()) add(by, to, blow.head() ? HazeSkills.Fixation.HEAD : 1);
		}

		@Override
		void forget(UUID player) {
			stacks.keySet().removeIf(p -> p.by.equals(player));
		}
	}

	private static final class BulletDance extends Spell {
		@Override
		void cast(Caster by) {
			Spells.showWhile("haze_dance", by.player(), by.player(), HazeSkills.BulletDance.RADIUS / B, by.fighter().left(3) + 0.2, () -> by.fighter().casting(3));
		}

		@Override
		void step(Caster by) {
			var f = by.fighter();
			var skill = skill(f, HazeSkills.BulletDance.class);
			for (int i = 0; i < f.memory(3)[1]; i++) {
				var from = by.middle().add(0, 0.3, 0);
				List<LivingEntity> near = Spells.around(by.player(), from, HazeSkills.BulletDance.RADIUS / B, true);
				if (near.isEmpty()) return;
				// One after the other, if there are several.
				var to = near.get((int) (f.memory(3)[2] - i) % near.size());
				var at = Spells.middle(to);
				double amount = (f.arms.gun().damage(at.distanceTo(from) * B, Combat.level(by.player())) + f.sum(Effect.POWER)) * (1 + f.boost(Boost.BULLET_DAMAGE) + f.boost(at.distanceTo(from) * B <= dev.deadcraft.fight.Arms.CLOSE ? Boost.CLOSE_DAMAGE : Boost.FAR_DAMAGE)) + skill.n(f, HazeSkills.BulletDance.MORE);
				Spells.show("haze_dance_shot", by.player(), null, from, at.subtract(from), 0, 1, 0.1);
				Combat.damage(to, new Combat.Blow(by.player(), amount, Combat.Kind.BULLET, false, at, from));
			}
		}
	}
}
