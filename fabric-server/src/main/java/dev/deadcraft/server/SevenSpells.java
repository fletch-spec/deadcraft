package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.SevenSkills;
import dev.deadcraft.fight.SevenSkills.LightningBall;
import dev.deadcraft.fight.SevenSkills.PowerSurge;
import dev.deadcraft.fight.SevenSkills.StaticCharge;
import dev.deadcraft.fight.SevenSkills.StormCloud;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.fight.Shots.Point;
import dev.deadcraft.server.Spells.Caster;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What Seven's abilities do to others. */
final class SevenSpells {
	private static final double B = 64;

	private SevenSpells() {}

	static void register() {
		Combat.casts("gigawatt", new Ball(), new Charge(), new Surge(), new Storm());
	}

	private static final class Ball extends Spell {
		@Override
		void cast(Caster by) {
			var skill = skill(by.fighter(), LightningBall.class);
			var gun = Arms.thrown(LightningBall.SPEED, 0, skill.n(by.fighter(), LightningBall.LIFE), 4);
			Spells.launch(by, gun, new Flying(by, skill, by.way()));
		}

		private static final class Flying implements Spells.Missile {
			private final Caster by;
			private final Point way;
			private final double radius, dps, slow, dies;
			/** Until when each is shocked at least. */
			private final Map<LivingEntity, Double> shocked = new HashMap<>();
			private double speed, next;
			private Spells.Shown shown;

			Flying(Caster by, LightningBall skill, Point way) {
				this.by = by;
				this.way = way;
				var f = by.fighter();
				radius = skill.n(f, LightningBall.RADIUS) / B;
				dps = skill.n(f, LightningBall.DPS);
				slow = skill.n(f, LightningBall.SLOW);
				dies = HeroMoves.now() + skill.n(f, LightningBall.LIFE);
			}

			@Override
			public boolean flies(Shots.Bullet at) {
				var here = Hits.blocks(at.at);
				var near = Spells.around(by.player(), here, radius, true);
				double now = near.isEmpty() ? LightningBall.SPEED : near.stream().anyMatch(e -> e instanceof ServerPlayer) ? LightningBall.SLOWLY : LightningBall.SLOWLY_OFF;
				if (now != speed) {
					speed = now;
					at.speed = new Point(way.x() * now, way.y() * now, way.z() * now);
					show(here, Hits.blocks(at.speed));
				}
				shock(here, near);
				return true;
			}

			/** Seen elsewhere from now, or going at another speed. */
			private void show(Vec3 here, Vec3 speed) {
				if (shown != null) shown.gone(2, here);
				shown = Spells.show("seven_ball", by.player(), null, here, speed, 0, radius, Math.max(0.12, dies - HeroMoves.now()));
			}

			private void shock(Vec3 here, List<LivingEntity> near) {
				double now = HeroMoves.now();
				if (now < next) return;
				next = Math.max(next + LightningBall.TICK, now);
				for (var e : near) shocked.putIfAbsent(e, now + LightningBall.LEAST);
				shocked.entrySet().removeIf(e -> !e.getKey().isAlive() || e.getValue() < now && !near.contains(e.getKey()));
				for (var e : shocked.keySet()) {
					Spells.hurt(by, e, dps * LightningBall.TICK * (e instanceof ServerPlayer ? 1 : SevenSkills.OFF_CREATURES), here);
					Spells.keep(by, e, Effect.SLOW, slow, 0.4);
					Spells.show("seven_zap", by.player(), e, here, Spells.middle(e).subtract(here), 0, 1, 0.12);
				}
			}

			@Override
			public boolean hits(Entity who, Vec3 at) {
				return true;
			}

			/** At something solid it stays there; otherwise its time is up. */
			@Override
			public void ends(Vec3 at, Vec3 side) {
				double left = dies - HeroMoves.now();
				if (side == null || left <= 0) {
					shown.gone(1, at);
					return;
				}
				var here = at.add(side.scale(0.15));
				show(here, Vec3.ZERO);
				Spells.every(by.player(), 0.05, left, () -> shock(here, Spells.around(by.player(), here, radius, true)));
				Spells.after(by.player(), left, () -> shown.gone(1, here));
			}
		}
	}

	private static final class Charge extends Spell {
		@Override
		void cast(Caster by) {
			var f = by.fighter();
			var skill = skill(f, StaticCharge.class);
			var at = Spells.aimed(by, skill.n(f, StaticCharge.RANGE) / B, StaticCharge.DEGREES);
			if (at == null) {
				// Nobody there: as if it hadn't been cast.
				f.recharge(1, 1);
				HeroMoves.changed(by.player());
				return;
			}
			double radius = skill.n(f, StaticCharge.RADIUS) / B;
			Spells.show("seven_charge_cast", by.player(), at, Hits.blocks(by.gun()), Vec3.ZERO, 0, 1, 1);
			var shown = Spells.show("seven_charged", by.player(), at, radius, StaticCharge.AFTER + 0.2);
			Spells.after(by.player(), StaticCharge.AFTER, () -> {
				var middle = Spells.middle(at);
				shown.gone(1, middle);
				for (var e : Spells.around(by.player(), middle, radius, true)) {
					Spells.hurt(by, e, skill.n(f, StaticCharge.DAMAGE), middle);
					Spells.put(by, e, Effect.STUN, 1, skill.n(f, StaticCharge.STUN));
				}
			});
		}
	}

	private static final class Surge extends Spell {
		private final Map<UUID, Double> next = new HashMap<>();

		@Override
		void cast(Caster by) {
			var f = by.fighter();
			Spells.showWhile("seven_surge", by.player(), by.player(), 1, skill(f, PowerSurge.class).lasts(f) + 0.2, () -> f.casting(2));
		}

		/** Both the shock and where it jumps on to come once every so often, however many bullets hit. */
		@Override
		void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {
			var f = by.fighter();
			double now = HeroMoves.now();
			if (blow.kind() != Combat.Kind.BULLET || !f.casting(2) || next.getOrDefault(by.player().getUUID(), 0.0) > now + 1e-6) return;
			next.put(by.player().getUUID(), now + PowerSurge.EVERY);
			var skill = skill(f, PowerSurge.class);
			var from = Spells.middle(to);
			shock(by, skill, to, skill.n(f, PowerSurge.BONUS), from);
			int left = PowerSurge.OTHERS;
			for (var e : Spells.around(by.player(), from, PowerSurge.RADIUS / B, true)) {
				if (e == to || left-- <= 0) continue;
				shock(by, skill, e, skill.n(f, PowerSurge.CHAIN), from);
				Spells.show("seven_chain", by.player(), e, from, Spells.middle(e).subtract(from), 0, 1, 0.3);
			}
		}

		private static void shock(Caster by, PowerSurge skill, LivingEntity e, double amount, Vec3 from) {
			Spells.hurt(by, e, amount * (e instanceof ServerPlayer ? 1 : SevenSkills.OFF_CREATURES), from);
			Spells.keep(by, e, Effect.ABILITY_WEAK, skill.n(by.fighter(), PowerSurge.WEAK), PowerSurge.WEAK_S);
		}

		@Override
		void forget(UUID player) {
			next.remove(player);
		}
	}

	private static final class Storm extends Spell {
		private static final class Going {
			double next = HeroMoves.now() + StormCloud.TICK;
			int struck;
		}

		private final Map<UUID, Going> going = new HashMap<>();

		@Override
		void cast(Caster by) {
			var f = by.fighter();
			going.put(by.player().getUUID(), new Going());
			Spells.showWhile("seven_storm", by.player(), by.player(), skill(f, StormCloud.class).n(f, StormCloud.RADIUS) / B, 20, () -> f.casting(3));
		}

		@Override
		void step(Caster by) {
			var f = by.fighter();
			var skill = skill(f, StormCloud.class);
			var on = going.computeIfAbsent(by.player().getUUID(), k -> new Going());
			while (on.struck < skill.strikes(f)) {
				on.struck++;
				strike(by, skill);
			}
			double now = HeroMoves.now();
			if (now < on.next) return;
			on.next += StormCloud.TICK;
			var from = by.middle();
			for (var e : Spells.around(by.player(), from, skill.radius(f) / B, true)) {
				Spells.hurt(by, e, skill.n(f, StormCloud.DPS) * StormCloud.TICK, from);
				Spells.show("seven_storm_bolt", by.player(), e, from, Spells.middle(e).subtract(from), 0, 1, 0.25);
			}
		}

		/** A bolt where he aims, as far as the storm reaches. */
		private static void strike(Caster by, StormCloud skill) {
			var f = by.fighter();
			var at = Spells.reach(by.level(), Hits.blocks(by.gun()), new Vec3(by.way().x(), by.way().y(), by.way().z()), skill.n(f, StormCloud.RADIUS) / B);
			double radius = StormCloud.STRIKE_RADIUS / B;
			Spells.show("seven_strike", by.player(), null, at, by.middle().subtract(at), 0, radius, 0.1);
			Spells.after(by.player(), StormCloud.STRIKE_DELAY, () -> {
				Spells.show("seven_strikes", by.player(), null, at, by.middle().subtract(at), 0, radius, 0.1);
				for (var e : Spells.around(by.player(), at, radius, true)) {
					Spells.hurt(by, e, skill.n(f, StormCloud.STRIKE), at);
					var away = Spells.middle(e).subtract(at);
					Spells.push(e, (away.length() < 0.1 ? new Vec3(0, 1, 0) : away.normalize()).scale(StormCloud.STRIKE_PUSH / B));
				}
			});
		}

		@Override
		void forget(UUID player) {
			going.remove(player);
		}
	}
}
