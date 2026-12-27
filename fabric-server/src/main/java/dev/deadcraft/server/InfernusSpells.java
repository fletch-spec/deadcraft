package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.InfernusSkills.Afterburn;
import dev.deadcraft.fight.InfernusSkills.Catalyst;
import dev.deadcraft.fight.InfernusSkills.ConcussiveCombustion;
import dev.deadcraft.fight.InfernusSkills.FlameDash;
import dev.deadcraft.fight.Num;
import dev.deadcraft.server.Spells.Caster;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What Infernus' abilities do to others. */
final class InfernusSpells {
	private static final double B = 64;

	private InfernusSpells() {}

	static void register() {
		Combat.casts("inferno", new Napalm(), new Dash(), new Burning(), new Bomb());
	}

	private static final class Napalm extends Spell {
		/** Who has it on them, by whose it is, and until when. */
		private final Map<UUID, Map<LivingEntity, Double>> soaked = new HashMap<>();

		private boolean soaked(Caster by, LivingEntity e) {
			return soaked.getOrDefault(by.player().getUUID(), Map.of()).getOrDefault(e, 0.0) > HeroMoves.now();
		}

		/** A wave that gets wider as it goes on; as high as it's wide, which is a guess. */
		@Override
		void cast(Caster by) {
			var from = Hits.blocks(by.gun());
			var way = new Vec3(by.way().x(), by.way().y(), by.way().z());
			var level = by.level();
			double range = Catalyst.RANGE / B, lasts = Catalyst.RANGE / Catalyst.SPEED, began = HeroMoves.now();
			for (int i = -2; i <= 2; i++) {
				var side = way.cross(new Vec3(0, 1, 0)).normalize().scale(i / 2.0 * Catalyst.WIDER / 2);
				Spells.show("infernus_napalm", by.player(), null, from, way.add(side).scale(Catalyst.SPEED / B), 0, 1, lasts);
			}
			var hit = new HashSet<LivingEntity>();
			Spells.every(by.player(), 0.05, lasts + 0.05, () -> {
				double far = Math.min(range, (HeroMoves.now() - began) * Catalyst.SPEED / B);
				for (var e : Spells.around(by.player(), from, far, false)) {
					var to = Spells.middle(e).subtract(from);
					double along = to.dot(way), wide = (Catalyst.WIDE / B + Catalyst.WIDER * along) / 2;
					if (along < 0 || to.subtract(way.scale(along)).length() > wide + e.getBbWidth() / 2 || hit.contains(e) || !Spells.sees(level, from, e)) continue;
					hit.add(e);
					soak(by, e);
				}
			});
		}

		private void soak(Caster by, LivingEntity e) {
			var f = by.fighter();
			var skill = skill(f, Catalyst.class);
			Spells.hurt(by, e, skill.n(f, Catalyst.DAMAGE), by.at());
			Spells.put(by, e, Effect.SLOW, Catalyst.SLOW, Catalyst.SLOW_S);
			Spells.put(by, e, Effect.UNHEALING, skill.n(f, Catalyst.UNHEALING), Catalyst.LASTS);
			boolean already = soaked(by, e);
			soaked.computeIfAbsent(by.player().getUUID(), k -> new HashMap<>()).put(e, HeroMoves.now() + Catalyst.LASTS);
			if (!already) Spells.showWhile("infernus_soaked", by.player(), e, 1, 60, () -> soaked(by, e));
		}

		@Override
		double adds(Caster by, LivingEntity to, Combat.Blow blow) {
			return soaked(by, to) ? blow.amount() * skill(by.fighter(), Catalyst.class).n(by.fighter(), Catalyst.MORE) : 0;
		}

		@Override
		void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {
			if (soaked(by, to)) Combat.heal(by.player(), amount * skill(by.fighter(), Catalyst.class).n(by.fighter(), Catalyst.LIFESTEAL));
		}

		@Override
		void forget(UUID player) {
			soaked.remove(player);
		}
	}

	private static final class Dash extends Spell {
		private record Flame(Vec3 at, double until) {}

		private static final class Trail {
			final List<Flame> flames = new ArrayList<>();
			/** Until when each burns who has been in it. */
			final Map<LivingEntity, Double> burnt = new HashMap<>();
			Vec3 last;
			int laid;
		}

		private final Map<UUID, Trail> trails = new HashMap<>();

		@Override
		void cast(Caster by) {
			var player = by.player();
			var f = by.fighter();
			var skill = skill(f, FlameDash.class);
			var trail = new Trail();
			trails.put(player.getUUID(), trail);
			Spells.showWhile("infernus_dash", player, player, FlameDash.RADIUS / B, FlameDash.LASTS + 0.2, () -> f.casting(1));
			double lasts = FlameDash.LASTS + skill.n(f, FlameDash.FLAMES) + FlameDash.LINGERS;
			Spells.every(player, FlameDash.TICK, lasts, () -> {
				var now = Caster.of(player);
				if (now == null) return;
				double t = HeroMoves.now();
				trail.flames.removeIf(at -> at.until <= t);
				for (var flame : trail.flames)
					// Flat rings that high, on the ground.
					for (var e : Spells.around(player, flame.at, FlameDash.RADIUS / B, false))
						if (e.getY() - flame.at.y < FlameDash.HEIGHT / B && flame.at.y - e.getY() < 1.5) trail.burnt.put(e, t + FlameDash.LINGERS);
				trail.burnt.values().removeIf(until -> until <= t);
				for (var e : List.copyOf(trail.burnt.keySet())) {
					if (!e.isAlive()) continue;
					Spells.hurt(now, e, skill.n(now.fighter(), FlameDash.DPS) * FlameDash.TICK, e.position());
					Spells.show("infernus_scorched", player, e, 1, 0.5);
				}
			});
		}

		@Override
		void step(Caster by) {
			var trail = trails.get(by.player().getUUID());
			if (trail == null || trail.last != null && trail.last.distanceTo(by.at()) < FlameDash.SPACING / B) return;
			trail.last = by.at();
			// In the air they fall to the ground, if it isn't far.
			var ground = Spells.reach(by.level(), by.at().add(0, 0.3, 0), new Vec3(0, -1, 0), 4);
			if (by.at().y + 0.3 - ground.y > 3.9) return;
			double lasts = skill(by.fighter(), FlameDash.class).n(by.fighter(), FlameDash.FLAMES);
			trail.flames.add(new Flame(ground, HeroMoves.now() + lasts));
			// They're so close together that every third is enough to look at.
			if (trail.laid++ % 3 == 0) Spells.show("infernus_flames", by.player(), ground, FlameDash.RADIUS / B, lasts);
		}

		@Override
		void forget(UUID player) {
			trails.remove(player);
		}
	}

	private static final class Burning extends Spell {
		private static final class Heat {
			/** 0 to 1, and when that was so. */
			double full, since;
			/** When it's over, once they burn, and when it next hurts. */
			double until, next;

			boolean burns() {
				return until > HeroMoves.now();
			}
		}

		private final Map<UUID, Map<LivingEntity, Heat>> heats = new HashMap<>();

		@Override
		void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {
			if (blow.kind() == Combat.Kind.ABILITY) return;
			boolean gun = blow.kind() == Combat.Kind.BULLET, heavy = (by.fighter().happened & Fighter.HITS_HEAVY) != 0;
			double t = HeroMoves.now(), lasts = n(by, Afterburn.LASTS);
			var heat = heats.computeIfAbsent(by.player().getUUID(), k -> new HashMap<>()).computeIfAbsent(to, k -> new Heat());
			if (heat.burns()) {
				heat.until = Math.min(t + lasts, heat.until + (gun ? blow.head() ? Afterburn.HEAD_S : Afterburn.BULLET_S : heavy ? Afterburn.HEAVY_S : Afterburn.LIGHT_S));
				feeble(by, to, heat);
				return;
			}
			heat.full = Math.max(0, heat.full - (t - heat.since) / Afterburn.COOLS) + (gun ? blow.head() ? Afterburn.HEAD : Afterburn.BULLET : heavy ? Afterburn.HEAVY : Afterburn.LIGHT);
			heat.since = t;
			if (heat.full < 1) return;
			heat.full = 0;
			heat.until = t + lasts;
			heat.next = t + Afterburn.TICK;
			feeble(by, to, heat);
			Spells.show("infernus_ignites", by.player(), to, 1, 1);
			Spells.showWhile("infernus_burns", by.player(), to, 1, 60, heat::burns);
		}

		private static double n(Caster by, Num of) {
			return skill(by.fighter(), Afterburn.class).n(by.fighter(), of);
		}

		/** Their abilities do less as long as they burn. */
		private static void feeble(Caster by, LivingEntity to, Heat heat) {
			Spells.take(to, Effect.FEEBLE);
			Spells.put(by, to, Effect.FEEBLE, n(by, Afterburn.FEEBLE), heat.until - HeroMoves.now());
		}

		@Override
		void tick(Caster by) {
			var all = heats.get(by.player().getUUID());
			if (all == null) return;
			double t = HeroMoves.now();
			all.keySet().removeIf(e -> !e.isAlive() || e.isRemoved());
			for (var one : List.copyOf(all.entrySet())) {
				var heat = one.getValue();
				if (heat.until <= 0 || t < heat.next || heat.next > heat.until + 0.01) continue;
				heat.next += Afterburn.TICK;
				Spells.hurt(by, one.getKey(), n(by, Afterburn.DPS) * Afterburn.TICK, one.getKey().position());
			}
		}

		@Override
		void forget(UUID player) {
			heats.remove(player);
		}
	}

	private static final class Bomb extends Spell {
		@Override
		void cast(Caster by) {
			var f = by.fighter();
			Spells.showWhile("infernus_bomb", by.player(), by.player(), radius(by), ConcussiveCombustion.LASTS + 0.2, () -> f.casting(3));
		}

		private static double radius(Caster by) {
			return skill(by.fighter(), ConcussiveCombustion.class).n(by.fighter(), ConcussiveCombustion.RADIUS) / B;
		}

		@Override
		void over(Caster by) {
			var f = by.fighter();
			var skill = skill(f, ConcussiveCombustion.class);
			Spells.show("infernus_explodes", by.player(), by.middle(), radius(by), 3);
			for (var e : Spells.around(by.player(), by.middle(), radius(by), true)) {
				double did = Spells.hurt(by, e, skill.n(f, ConcussiveCombustion.DAMAGE), by.middle());
				Spells.put(by, e, Effect.STUN, 1, skill.n(f, ConcussiveCombustion.STUN));
				Combat.heal(by.player(), did * skill.n(f, ConcussiveCombustion.LIFESTEAL));
			}
		}
	}
}
