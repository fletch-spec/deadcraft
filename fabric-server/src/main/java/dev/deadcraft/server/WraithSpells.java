package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.fight.Shots.Point;
import dev.deadcraft.fight.WraithSkills.CardTrick;
import dev.deadcraft.fight.WraithSkills.FullAuto;
import dev.deadcraft.fight.WraithSkills.ProjectMind;
import dev.deadcraft.fight.WraithSkills.Telekinesis;
import dev.deadcraft.server.Spells.Caster;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What Wraith's abilities do to others. */
final class WraithSpells {
	private static final double B = 64;

	private WraithSpells() {}

	static void register() {
		Combat.casts("wraith", new Card(), new Mind(), new Auto(), new Lift());
	}

	enum Suit { SPADE, DIAMOND, CLUB, HEART, JOKER }

	/** For tests: what every card is, null for whatever comes. */
	static Suit always;

	private static final class Card extends Spell {
		private static final double LIFE = 5, TURNS = 0.6;
		private static final Random random = new Random();

		/** One in nine is a joker, two in nine each of the others. */
		private static Suit draw(double jokers) {
			if (always != null) return always;
			return random.nextDouble() * (8 + jokers) >= 8 ? Suit.JOKER : Suit.values()[random.nextInt(4)];
		}

		@Override
		void cast(Caster by) {
			var from = by.at().add(0, CardTrick.HEIGHT / B, 0);
			var way = new Vec3(by.way().x(), by.way().y(), by.way().z());
			toss(by, draw(skill(by.fighter(), CardTrick.class).n(by.fighter(), CardTrick.JOKERS)), from, Spells.reach(by.level(), Hits.blocks(by.gun()), way, 80), Spells.aimed(by, 80, CardTrick.DEGREES), List.of());
		}

		private static void toss(Caster by, Suit suit, Vec3 from, Vec3 to, LivingEntity at, List<LivingEntity> past) {
			var way = (at == null ? to : Spells.middle(at)).subtract(from).normalize().scale(CardTrick.SPEED);
			var speed = new Point(way.x, way.y, way.z);
			Spells.launch(by, Arms.thrown(CardTrick.SPEED, 0, LIFE, 15), Spells.units(from), speed, new Tossed(by, suit, at, past, from, way));
		}

		private static final class Tossed implements Spells.Missile {
			private final Caster by;
			private final Suit suit;
			private final LivingEntity after;
			/** Whom it goes past: hit by the card it came out of. */
			private final List<LivingEntity> past;
			private Vec3 way;
			private final Spells.Shown shown;
			private int steps;

			Tossed(Caster by, Suit suit, LivingEntity after, List<LivingEntity> past, Vec3 from, Vec3 way) {
				this.by = by;
				this.suit = suit;
				this.after = after;
				this.past = past;
				this.way = way;
				shown = Spells.show("wraith_card_" + suit.name().toLowerCase(java.util.Locale.ROOT), by.player(), null, from, way.scale(1 / B), 0, 1, LIFE);
			}

			/** Turns after whom it was thrown at, so many times a second; seen to only when it has turned by much. */
			@Override
			public boolean flies(Shots.Bullet at) {
				if (after == null || !after.isAlive() || ++steps % 4 != 0) return true;
				var here = Hits.blocks(at.at);
				var to = Spells.middle(after).subtract(here).normalize();
				var now = way.normalize().scale(1 - TURNS).add(to.scale(TURNS)).normalize();
				boolean much = now.dot(way.normalize()) < 0.9995;
				way = now.scale(CardTrick.SPEED);
				at.speed = new Point(way.x, way.y, way.z);
				if (much) shown.goes(here, way.scale(1 / B));
				return true;
			}

			@Override
			public boolean hits(Entity who, Vec3 at) {
				if (past.contains(who)) return true;
				bursts(by, suit, at);
				shown.gone(1, at);
				return false;
			}

			@Override
			public void ends(Vec3 at, Vec3 side) {
				if (side != null) bursts(by, suit, at.add(side.scale(0.1)));
				shown.gone(1, at);
			}
		}

		/** A joker is all of the others, and throws one more at somebody else: what it does in Deadlock isn't in its data. */
		private static void bursts(Caster by, Suit suit, Vec3 at) {
			var f = by.fighter();
			var skill = skill(f, CardTrick.class);
			boolean joker = suit == Suit.JOKER, hero = false;
			var hit = Spells.around(by.player(), at, CardTrick.RADIUS / B, true);
			for (var e : hit) {
				Spells.hurt(by, e, skill.n(f, CardTrick.DAMAGE) * (joker || suit == Suit.SPADE ? 1 + skill.n(f, CardTrick.SPADE) : 1), at);
				if (joker || suit == Suit.DIAMOND) Spells.put(by, e, Effect.ABILITY_WEAK, skill.n(f, CardTrick.DIAMOND), CardTrick.DIAMOND_S);
				if (joker || suit == Suit.CLUB) Spells.keep(by, e, Effect.SLOW, skill.n(f, CardTrick.CLUB), CardTrick.CLUB_S);
				hero |= e instanceof ServerPlayer;
			}
			if (hit.isEmpty()) return;
			if (joker || suit == Suit.HEART) Combat.heal(by.player(), skill.n(f, CardTrick.HEART) * (hero ? 1 : CardTrick.HEART_OFF_CREATURES));
			if (!joker) return;
			var more = Spells.around(by.player(), at, CardTrick.ANOTHER / B, true);
			more.removeAll(hit);
			// As the others are now, not as they were on her screen when she threw the first.
			var now = Caster.of(by.player());
			if (!more.isEmpty() && now != null && now.fighter().arms.hero().equals(f.arms.hero())) toss(now, Suit.values()[random.nextInt(4)], at, null, more.getFirst(), hit);
		}

		/** Bullets and fists bring the next card. */
		@Override
		void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {
			var f = by.fighter();
			if (blow.kind() == Combat.Kind.ABILITY || f.chargesLeft(0) >= f.charges(0)) return;
			var skill = skill(f, CardTrick.class);
			boolean heavy = (f.happened & Fighter.HITS_HEAVY) != 0;
			double brings = blow.kind() == Combat.Kind.MELEE ? heavy ? CardTrick.HEAVY : CardTrick.LIGHT : blow.head() ? CardTrick.HEAD : CardTrick.BULLET;
			var m = f.memory(0);
			m[0] += brings * skill.n(f, CardTrick.GAINS) * (to instanceof ServerPlayer ? 1 : CardTrick.OFF_CREATURES);
			if (m[0] >= CardTrick.CARD) {
				f.recharge(0, 1);
				m[0] = f.chargesLeft(0) < f.charges(0) ? m[0] - CardTrick.CARD : 0;
				Spells.show("wraith_new_card", by.player(), by.player(), 1, 1);
			}
			HeroMoves.changed(by.player());
		}
	}

	private static final class Mind extends Spell {
		private final Map<UUID, Vec3> from = new HashMap<>();

		@Override
		void begins(Caster by) {
			Spells.show("wraith_goes", by.player(), by.player(), 1, ProjectMind.DELAY);
			from.put(by.player().getUUID(), by.at());
		}

		/** Until then, for where she left. */
		@Override
		void tick(Caster by) {
			if (by.fighter().beginning(1)) from.put(by.player().getUUID(), by.at());
		}

		@Override
		void cast(Caster by) {
			var player = by.player();
			var f = by.fighter();
			var left = from.getOrDefault(player.getUUID(), by.at());
			Spells.show("wraith_gone", player, null, left, by.at().subtract(left), 0, 1, 0.1);
			double barrier = skill(f, ProjectMind.class).n(f, ProjectMind.BARRIER);
			if (barrier <= 0) return;
			Combat.barrier(player, barrier, ProjectMind.BARRIER_S);
			Spells.showWhile("wraith_shield", player, player, 1, ProjectMind.BARRIER_S, () -> Combat.barrier(player) > 0);
		}

		@Override
		void forget(UUID player) {
			from.remove(player);
		}
	}

	private static final class Auto extends Spell {
		@Override
		void cast(Caster by) {
			var f = by.fighter();
			Spells.showWhile("wraith_auto", by.player(), by.player(), 1, skill(f, FullAuto.class).lasts(f) + 0.2, () -> f.casting(2));
		}

		@Override
		void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {
			var f = by.fighter();
			if (blow.kind() == Combat.Kind.BULLET && f.casting(2)) Spells.hurt(by, to, skill(f, FullAuto.class).n(f, FullAuto.DAMAGE), by.at());
		}
	}

	private static final class Lift extends Spell {
		private static final class Held {
			/** Whom, and where each is held. */
			final Map<LivingEntity, Vec3> who = new HashMap<>();
			/** By her own time, as the ability goes: her steps can come late, and many at once. */
			final double until;

			Held(double until) {
				this.until = until;
			}
		}

		/** They're let go of by her, not by the time; this much later all the same, should she not. */
		private static final double AT_LAST = 1;

		private final Map<UUID, Held> held = new HashMap<>();

		@Override
		void begins(Caster by) {
			Spells.show("wraith_lifts", by.player(), by.player(), 1, Telekinesis.DELAY);
		}

		@Override
		void cast(Caster by) {
			var player = by.player();
			var f = by.fighter();
			var on = new Held(f.time() + Telekinesis.LIFTS);
			held.put(player.getUUID(), on);
			var from = Hits.blocks(by.gun());
			for (var e : Spells.cone(player, from, new Vec3(by.way().x(), by.way().y(), by.way().z()), skill(f, Telekinesis.class).n(f, Telekinesis.RANGE) / B, Telekinesis.DEGREES, true)) {
				Spells.put(by, e, Effect.LIFTED, 1, Telekinesis.LIFTS + AT_LAST);
				if (!Spells.has(e, Effect.LIFTED)) continue;
				on.who.put(e, e.position().add(0, Telekinesis.HEIGHT / B, 0));
				Spells.show("wraith_lifted", player, e, 1, Telekinesis.LIFTS + Telekinesis.SLAM);
			}
			if (!on.who.isEmpty()) return;
			// Nobody there: as if it hadn't been cast.
			f.end(3, by.hero());
			f.recharge(3, 1);
			HeroMoves.changed(player);
		}

		@Override
		void step(Caster by) {
			var on = held.get(by.player().getUUID());
			if (on != null) on.who.forEach((e, to) -> Spells.carry(e, to, Vec3.ZERO));
		}

		@Override
		void over(Caster by) {
			var on = held.remove(by.player().getUUID());
			if (on == null) return;
			// Stopped before its time, she only lets go of them.
			if (by.fighter().time() < on.until - 0.1) {
				on.who.keySet().forEach(e -> Spells.take(e, Effect.LIFTED));
				return;
			}
			var player = by.player();
			var f = by.fighter();
			var skill = skill(f, Telekinesis.class);
			double yaw = Math.toRadians(by.press().aimYaw());
			var way = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
			var hit = new HashSet<LivingEntity>();
			for (var e : List.copyOf(on.who.keySet())) {
				if (!e.isAlive() || !Spells.has(e, Effect.LIFTED)) continue;
				Spells.take(e, Effect.LIFTED);
				Spells.put(by, e, Effect.LIFTED, 1, Telekinesis.SLAM + 0.1);
				// Over the ground there, and onto it.
				var over = Spells.reach(by.level(), Spells.middle(e), way, skill.n(f, Telekinesis.TOSS) / B);
				var down = Spells.reach(by.level(), over, new Vec3(0, -1, 0), 8);
				// Evenly, and there a little early: still flying when she lets go, they'd slide on for blocks.
				var from = e.position();
				double thrown = HeroMoves.now(), takes = Telekinesis.SLAM - 0.1;
				Spells.every(player, 0.05, Telekinesis.SLAM - 0.05, () -> {
					double t = (HeroMoves.now() - thrown) / takes;
					Spells.carry(e, from.lerp(down, Math.min(1, t)), t < 1 ? down.subtract(from).scale(1 / takes) : Vec3.ZERO);
				});
				Spells.after(player, Telekinesis.SLAM, () -> slam(by, skill, e, hit));
			}
		}

		private static void slam(Caster by, Telekinesis skill, LivingEntity e, HashSet<LivingEntity> hit) {
			var f = by.fighter();
			var at = Spells.middle(e);
			Spells.halt(e);
			Spells.take(e, Effect.LIFTED);
			Spells.show("wraith_slam", by.player(), e.position(), Telekinesis.SLAM_RADIUS / B, 1);
			var near = new ArrayList<>(Spells.around(by.player(), at, Telekinesis.SLAM_RADIUS / B, true));
			if (!near.contains(e) && e.isAlive()) near.add(e);
			for (var one : near) {
				if (!hit.add(one)) continue;
				Spells.hurt(by, one, skill.n(f, Telekinesis.DAMAGE), at);
				double lasts = skill.n(f, Telekinesis.SLOW_S);
				Spells.put(by, one, Effect.SLOW, Telekinesis.SLOW, lasts);
				Spells.put(by, one, Effect.SHORT_DASH, 1, lasts);
				Spells.show("wraith_slowed", by.player(), one, 1, lasts);
			}
		}

		@Override
		void forget(UUID player) {
			var on = held.remove(player);
			if (on != null) on.who.keySet().forEach(e -> Spells.take(e, Effect.LIFTED));
		}
	}
}
