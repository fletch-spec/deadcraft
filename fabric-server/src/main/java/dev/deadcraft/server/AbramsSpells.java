package dev.deadcraft.server;

import dev.deadcraft.fight.AbramsSkills.InfernalResilience;
import dev.deadcraft.fight.AbramsSkills.SeismicImpact;
import dev.deadcraft.fight.AbramsSkills.ShoulderCharge;
import dev.deadcraft.fight.AbramsSkills.SiphonLife;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.server.Spells.Caster;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What Abrams' abilities do to others. */
final class AbramsSpells {
	private static final double B = 64;

	private AbramsSpells() {}

	static void register() {
		Combat.casts("atlas", new Siphon(), new Charge(), new Resilience(), new Impact());
	}

	private static final class Siphon extends Spell {
		@Override
		void cast(Caster by) {
			var player = by.player();
			var skill = skill(by.fighter(), SiphonLife.class);
			double lasts = skill.lasts(by.fighter()), radius = skill.n(by.fighter(), SiphonLife.RADIUS) / B;
			Spells.show("abrams_siphon", player, player, radius, lasts);
			// Whoever a stream leads to him from now.
			Set<Integer> drained = new HashSet<>();
			Spells.every(player, SiphonLife.TICK, lasts, () -> {
				var now = Caster.of(player);
				if (now == null) return;
				var near = Spells.around(player, now.middle(), radius, true);
				drained.retainAll(near.stream().map(LivingEntity::getId).toList());
				for (var e : near) {
					if (drained.add(e.getId())) Spells.showWhile("abrams_drain", player, e, 1, now.fighter().left(0) + 0.1, () -> drained.contains(e.getId()));
					double did = Spells.hurt(now, e, skill.n(now.fighter(), SiphonLife.DPS) * SiphonLife.TICK, now.at());
					Combat.heal(player, did * (e instanceof ServerPlayer ? SiphonLife.HEALS : SiphonLife.HEALS_OFF_CREATURES));
				}
			});
		}
	}

	private static final class Charge extends Spell {
		/** Those he's run into and takes along. */
		private final Map<UUID, List<LivingEntity>> caught = new HashMap<>();

		@Override
		void cast(Caster by) {
			caught.put(by.player().getUUID(), new ArrayList<>());
			Spells.showWhile("abrams_charge", by.player(), by.player(), 1, ShoulderCharge.LASTS + 0.2, () -> by.fighter().casting(1));
		}

		@Override
		void step(Caster by) {
			var f = by.fighter();
			var skill = skill(f, ShoulderCharge.class);
			var with = caught.computeIfAbsent(by.player().getUUID(), k -> new ArrayList<>());
			for (var e : Spells.around(by.player(), by.middle(), ShoulderCharge.RADIUS / B, true)) {
				if (with.contains(e)) continue;
				with.add(e);
				Spells.hurt(by, e, skill.n(f, ShoulderCharge.DAMAGE), by.at());
				Spells.put(by, e, Effect.LIFTED, 1, f.left(1) + 0.1);
				Spells.show("abrams_charge_hit", by.player(), e, 1, 1);
				if (skill.up(f, 3) && e instanceof ServerPlayer && !f.has(Effect.POWER)) {
					Combat.effect(by.player(), Effect.POWER, skill.n(f, ShoulderCharge.POWER), ShoulderCharge.POWER_S);
					Spells.show("abrams_power", by.player(), by.player(), 1, ShoulderCharge.POWER_S);
				}
			}
			double way = skill.way(f);
			var to = by.at().add(new Vec3(-Math.sin(way) * ShoulderCharge.AHEAD, ShoulderCharge.UP, Math.cos(way) * ShoulderCharge.AHEAD).scale(1 / B));
			for (var e : with) if (e.isAlive()) Spells.carry(e, to, new Vec3(by.hero().vx, 0, by.hero().vz).scale(1 / B));
		}

		@Override
		void over(Caster by) {
			var f = by.fighter();
			var skill = skill(f, ShoulderCharge.class);
			var with = caught.remove(by.player().getUUID());
			boolean wall = skill.wall(f);
			if (wall) {
				double way = skill.way(f);
				var ahead = new Vec3(-Math.sin(way), 0, Math.cos(way));
				Spells.show("abrams_charge_wall", by.player(), null, by.middle().add(ahead.scale(0.4)), ahead.scale(-1), 0, 1, 2);
			}
			if (with != null) for (var e : with) {
				Spells.take(e, Effect.LIFTED);
				if (!wall) {
					Spells.push(e, new Vec3(0, ShoulderCharge.TOSS / B, 0));
					continue;
				}
				Spells.put(by, e, Effect.STUN, 1, skill.n(f, ShoulderCharge.STUN));
				Spells.put(by, e, Effect.SLOW, skill.n(f, ShoulderCharge.SLOW), ShoulderCharge.SLOW_S);
			}
		}

		@Override
		void forget(UUID player) {
			caught.remove(player);
		}
	}

	private static final class Resilience extends Spell {
		/** What still comes back to them: how much a second, and until when. */
		private final Map<UUID, List<double[]>> back = new HashMap<>();

		@Override
		void hurt(Caster on, Combat.Blow blow, double amount) {
			double share = skill(on.fighter(), InfernalResilience.class).n(on.fighter(), InfernalResilience.SHARE);
			back.computeIfAbsent(on.player().getUUID(), k -> new ArrayList<>()).add(new double[] {amount * share / InfernalResilience.OVER, HeroMoves.now() + InfernalResilience.OVER});
		}

		@Override
		void tick(Caster by) {
			var all = back.get(by.player().getUUID());
			if (all == null) return;
			all.removeIf(b -> b[1] <= HeroMoves.now());
			Combat.heal(by.player(), all.stream().mapToDouble(b -> b[0]).sum() / 20);
		}

		@Override
		void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {
			double share = skill(by.fighter(), InfernalResilience.class).n(by.fighter(), InfernalResilience.MELEE);
			if (blow.kind() != Combat.Kind.MELEE || share == 0) return;
			Combat.heal(by.player(), amount * share * (to instanceof ServerPlayer ? 1 : InfernalResilience.OFF_CREATURES));
			Spells.show("abrams_melee", by.player(), to, 1, 1);
		}

		@Override
		void forget(UUID player) {
			back.remove(player);
		}
	}

	private static final class Impact extends Spell {
		private final Set<UUID> crashing = new HashSet<>();

		@Override
		void begins(Caster by) {
			Spells.show("abrams_leap_start", by.player(), by.at(), 1, 2);
		}

		@Override
		void cast(Caster by) {
			var f = by.fighter();
			crashing.remove(by.player().getUUID());
			Spells.showWhile("abrams_leap", by.player(), by.player(), 1, 10, () -> f.casting(3) && !skill(f, SeismicImpact.class).crashing(f));
			if (f.has(Effect.UNSTOPPABLE)) Spells.showWhile("abrams_unstoppable", by.player(), by.player(), 1, f.left(Effect.UNSTOPPABLE), () -> f.has(Effect.UNSTOPPABLE));
		}

		@Override
		void step(Caster by) {
			var f = by.fighter();
			if (skill(f, SeismicImpact.class).crashing(f) && crashing.add(by.player().getUUID()))
				Spells.showWhile("abrams_leap_crash", by.player(), by.player(), 1, 5, () -> f.casting(3));
		}

		@Override
		void over(Caster by) {
			var f = by.fighter();
			var skill = skill(f, SeismicImpact.class);
			if (!skill.landed(f)) return;
			double radius = skill.n(f, SeismicImpact.RADIUS) / B;
			var at = by.at().add(0, 0.2, 0);
			Spells.show("abrams_leap_impact", by.player(), at, radius, 3);
			for (var e : Spells.around(by.player(), at, radius, false)) {
				// Not through a floor, but whoever stands behind a step is hit all the same.
				if (Math.abs(e.getY() - at.y) > SeismicImpact.HEIGHT / B || !Spells.sees(by.level(), at.add(0, 1, 0), e)) continue;
				Spells.hurt(by, e, skill.n(f, SeismicImpact.DAMAGE), at);
				Spells.put(by, e, Effect.STUN, 1, skill.n(f, SeismicImpact.STUN));
				Spells.push(e, new Vec3(0, SeismicImpact.TOSS / B, 0));
			}
		}

		@Override
		void forget(UUID player) {
			crashing.remove(player);
		}
	}
}
