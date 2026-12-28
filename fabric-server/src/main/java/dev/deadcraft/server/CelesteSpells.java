package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.CelesteSkills.DazzlingOrb;
import dev.deadcraft.fight.CelesteSkills.LuminousStrike;
import dev.deadcraft.fight.CelesteSkills.PrismaticGuard;
import dev.deadcraft.fight.CelesteSkills.RadiantBlast;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.fight.Shots.Point;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.Spells.Caster;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What Celeste's abilities do to others. */
final class CelesteSpells {
	private static final double B = 64;

	private CelesteSpells() {}

	static void register() {
		Combat.casts("unicorn", new Blast(), new Guard(), new Strike(), new Orb());
	}

	private static Vec3 way(Caster by) {
		return new Vec3(by.way().x(), by.way().y(), by.way().z());
	}

	private static final class Blast extends Spell {
		/** By who marked whom: until when. */
		private final Map<UUID, Map<UUID, Double>> marks = new HashMap<>();

		private boolean marked(Caster by, LivingEntity e) {
			return marks.getOrDefault(by.player().getUUID(), Map.of()).getOrDefault(e.getUUID(), 0.0) > HeroMoves.now();
		}

		@Override
		void begins(Caster by) {
			Spells.show("celeste_blast_begins", by.player(), by.player(), 1, RadiantBlast.DELAY);
		}

		@Override
		void cast(Caster by) {
			var player = by.player();
			var f = by.fighter();
			var skill = skill(f, RadiantBlast.class);
			double range = skill.range(f) / B, lasts = skill.n(f, RadiantBlast.LASTS);
			Spells.show("celeste_blast", player, player, by.at(), way(by), 0, range, 0.1);
			for (var e : Spells.cone(player, Hits.blocks(by.gun()), way(by), range, RadiantBlast.DEGREES, true)) {
				// First that, so the flare heals her too.
				boolean before = marked(by, e);
				marks.computeIfAbsent(player.getUUID(), u -> new HashMap<>()).put(e.getUUID(), HeroMoves.now() + lasts);
				Spells.hurt(by, e, skill.n(f, RadiantBlast.FLARE), by.at());
				Spells.show("celeste_flare", player, e, 1, 0.1);
				if (!before) Spells.showWhile("celeste_marked", player, e, 1, 120, () -> marked(by, e));
			}
		}

		@Override
		void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {
			if (blow.kind() == Combat.Kind.MELEE || !marked(by, to)) return;
			var skill = skill(by.fighter(), RadiantBlast.class);
			if (blow.kind() == Combat.Kind.BULLET) {
				Spells.hurt(by, to, skill.n(by.fighter(), RadiantBlast.BULLET), by.at());
				Spells.show("celeste_marked_hit", by.player(), to, 1, 0.1);
			} else if (to instanceof ServerPlayer) Combat.heal(by.player(), amount * skill.n(by.fighter(), RadiantBlast.HEALS));
		}

		@Override
		void forget(UUID player) {
			marks.remove(player);
			marks.values().forEach(m -> m.remove(player));
		}
	}

	private static final class Guard extends Spell {
		/** What the barrier was that they have now. */
		private final Map<UUID, Double> guarded = new HashMap<>();

		@Override
		void cast(Caster by) {
			var player = by.player();
			var f = by.fighter();
			double barrier = skill(f, PrismaticGuard.class).n(f, PrismaticGuard.BARRIER);
			guarded.put(player.getUUID(), barrier);
			Combat.barrier(player, barrier, PrismaticGuard.LASTS);
			Spells.showWhile("celeste_guard", player, player, 1, PrismaticGuard.LASTS, () -> f.casting(1));
		}

		@Override
		void step(Caster by) {
			if (Combat.barrier(by.player()) > 0) return;
			by.fighter().end(1, by.hero());
			HeroMoves.changed(by.player());
			over(by);
		}

		/** Bolts go to everyone near, through walls too, and always arrive. */
		@Override
		void over(Caster by) {
			var player = by.player();
			var barrier = guarded.remove(player.getUUID());
			if (barrier == null || !player.isAlive()) return;
			var f = by.fighter();
			var skill = skill(f, PrismaticGuard.class);
			var at = by.middle();
			Spells.show("celeste_guard_bursts", player, at, PrismaticGuard.RADIUS / B, 0.1);
			for (var e : Spells.around(player, at, PrismaticGuard.RADIUS / B, false)) {
				if (!(e instanceof ServerPlayer)) continue;
				var to = Spells.middle(e).subtract(at);
				// As long as Deadlock's take, slow at first and then ever faster, to within a tenth of a second.
				double flies = 0.1 + to.length() * B / 890;
				Spells.show("celeste_bolt", player, null, at, to.scale(1 / flies), 0, 1, flies);
				Spells.after(player, flies, () -> {
					if (!Spells.may(player, e)) return;
					Spells.hurt(by, e, barrier * PrismaticGuard.SHARE, at);
					double lasts = skill.n(f, PrismaticGuard.SILENCE);
					Spells.put(by, e, Effect.SILENCE, 1, lasts);
					Spells.showWhile("celeste_silenced", player, e, 1, lasts, () -> Spells.has(e, Effect.SILENCE));
				});
			}
		}

		@Override
		void forget(UUID player) {
			guarded.remove(player);
		}
	}

	private static final class Strike extends Spell {
		/** How far down it looks for the ground under where she aims, blocks: a guess. */
		private static final double DOWN = 16;

		@Override
		void cast(Caster by) {
			var player = by.player();
			var f = by.fighter();
			var skill = skill(f, LuminousStrike.class);
			var aimed = Spells.reach(by.level(), Hits.blocks(by.gun()), way(by), skill.n(f, LuminousStrike.RANGE) / B);
			var at = Spells.reach(by.level(), aimed, new Vec3(0, -1, 0), DOWN);
			Spells.show("celeste_strike", player, at, LuminousStrike.RADIUS / B, LuminousStrike.FALLS + 1);
			Spells.after(player, LuminousStrike.FALLS, () -> {
				int heroes = 0;
				Spells.show("celeste_strikes", player, at, LuminousStrike.RADIUS / B, 0.1);
				for (var e : Spells.around(player, at.add(0, 0.5, 0), LuminousStrike.RADIUS / B, true)) {
					Spells.hurt(by, e, skill.n(f, LuminousStrike.DAMAGE), at.add(0, 10, 0));
					Spells.show("celeste_struck", player, e, 1, 0.5);
					if (e instanceof ServerPlayer) heroes++;
				}
				int more = heroes;
				if (more > 0) Spells.after(player, LuminousStrike.COMES, () -> stronger(player, more));
			});
		}

		private static void stronger(ServerPlayer player, int more) {
			var f = HeroMoves.fighter(player);
			if (f == null || !(f.skills[2] instanceof LuminousStrike skill)) return;
			boolean first = skill.stacks(f) == 0;
			skill.stack(f, more);
			HeroMoves.changed(player);
			Spells.show(skill.stacks(f) == LuminousStrike.MOST ? "celeste_strongest" : "celeste_stronger", player, player, 1, 1);
			if (first) Spells.showWhile("celeste_strong", player, player, 1, 600, () -> skill.stacks(f) > 0);
		}
	}

	private static final class Orb extends Spell {
		@Override
		void begins(Caster by) {
			var f = by.fighter();
			Spells.showWhile("celeste_orb_held", by.player(), by.player(), 1, 9999, () -> f.beginning(3) || f.casting(3));
		}

		/** Stopped before she threw it, it's gone. */
		@Override
		void over(Caster by) {
			if (skill(by.fighter(), DazzlingOrb.class).thrown(by.fighter())) new Thrown(by).flies(Hits.blocks(by.gun()), way(by), null);
		}

		/** One orb, from her hand until it's gone. */
		private static final class Thrown {
			/** LIFE: straight on, until it meets something: a guess. */
			private static final double LIFE = 5, SEEN = 60;
			private final ServerPlayer player;
			private final DazzlingOrb skill;
			private final int most;
			private Spells.Shown shown, marked;
			private LivingEntity last;
			private int bounces;

			Thrown(Caster by) {
				player = by.player();
				skill = skill(by.fighter(), DazzlingOrb.class);
				most = (int) skill.n(by.fighter(), DazzlingOrb.BOUNCES);
			}

			/** On, to someone, or for null only that way. */
			void flies(Vec3 from, Vec3 first, LivingEntity to) {
				var by = Caster.of(player);
				if (by == null) return;
				var speed = first.scale(DazzlingOrb.speed(0));
				if (shown == null) shown = Spells.show("celeste_orb", player, null, from, speed.scale(1 / B), 0, 1, SEEN);
				else shown.goes(from, speed.scale(1 / B));
				Spells.launch(by, Arms.thrown(1, 0, LIFE, DazzlingOrb.RADIUS), Spells.units(from), new Point(speed.x, speed.y, speed.z), new Spells.Missile() {
					private Vec3 way = first;
					private int steps;

					@Override
					public boolean flies(Shots.Bullet at) {
						double since = steps * HeroMove.STEP;
						var here = Hits.blocks(at.at);
						if (to != null && to.isAlive()) {
							double turns = 0.3 * Math.min(1, since / DazzlingOrb.TURNS + 0.2);
							way = way.scale(1 - turns).add(Spells.middle(to).subtract(here).normalize().scale(turns)).normalize();
						}
						var now = way.scale(DazzlingOrb.speed(since));
						at.speed = new Point(now.x, now.y, now.z);
						if (steps++ % 6 == 5) shown.goes(here, now.scale(1 / B));
						return true;
					}

					@Override
					public boolean hits(Entity who, Vec3 at) {
						if (who == last || !(who instanceof LivingEntity e) || !Spells.may(player, e)) return true;
						hit(by, e, at);
						return false;
					}

					@Override
					public void ends(Vec3 at, Vec3 side) {
						if (side == null) {
							gone(at);
							return;
						}
						Spells.show("celeste_orb_bounces", player, at, 1, 0.1);
						next(at.add(side.scale(0.7)));
					}
				});
			}

			private void hit(Caster by, LivingEntity e, Vec3 at) {
				var f = by.fighter();
				last = e;
				Spells.show(bounces >= most ? "celeste_orb_last" : "celeste_orb_hits", player, e, 1, 0.5);
				Spells.hurt(by, e, skill.n(f, DazzlingOrb.DAMAGE), at);
				Spells.put(by, e, Effect.SLOW, skill.n(f, DazzlingOrb.SLOW), DazzlingOrb.SLOW_S);
				Spells.put(by, e, Effect.SHORT_DASH, skill.n(f, DazzlingOrb.SHORT_DASH), DazzlingOrb.SLOW_S);
				next(at);
			}

			private void next(Vec3 at) {
				if (marked != null) marked.gone(0, at);
				marked = null;
				if (bounces >= most) {
					gone(at);
					return;
				}
				if (jumps(at)) return;
				// Nobody there: it waits for somebody to come.
				shown.goes(at, Vec3.ZERO);
				var waits = new Spells.Task[1];
				waits[0] = Spells.every(player, 0.05, DazzlingOrb.WAITS, () -> {
					if (jumps(at)) waits[0].stop();
				});
				Spells.after(player, DazzlingOrb.WAITS + 0.05, () -> {
					if (!waits[0].over()) gone(at);
				});
			}

			/** To the nearest, heroes first; never back to the one it has just hit: a guess. */
			private boolean jumps(Vec3 at) {
				var to = Spells.around(player, at, DazzlingOrb.NEAR / B, true).stream().filter(e -> e != last)
					.min(Comparator.comparing((LivingEntity e) -> !(e instanceof ServerPlayer) || Spells.far(e, at) > DazzlingOrb.NEARER / B).thenComparing(e -> Spells.far(e, at))).orElse(null);
				if (to == null) return false;
				bounces++;
				marked = Spells.show("celeste_orb_next", player, to, 1, 4);
				flies(at, Spells.middle(to).subtract(at).normalize().add(0, 0.3, 0).normalize(), to);
				return true;
			}

			private void gone(Vec3 at) {
				if (marked != null) marked.gone(0, at);
				shown.gone(1, at);
			}
		}
	}
}
