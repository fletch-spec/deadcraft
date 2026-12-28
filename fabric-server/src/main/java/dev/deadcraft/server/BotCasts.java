package dev.deadcraft.server;

import static dev.deadcraft.fight.Num.METRE;

import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.Bots.Bot;
import net.minecraft.world.phys.Vec3;

/** When bots use which ability, and where they aim it. */
final class BotCasts {
	private static final double B = 64;
	/** Creatures with less than this, in heroes' damage, aren't worth one. */
	private static final double WORTH_IT = 300;

	/** Where it's aimed: as the gun is; away from whoever they flee; or at the ground under the other one, where they'll be when it comes down. */
	enum Way { GUN, AWAY, GROUND }

	/** One under way: its key is held for that many more steps. */
	static final class Cast {
		final int slot;
		final Way way;
		int steps;

		Cast(int slot, Way way, int steps) {
			this.slot = slot;
			this.way = way;
			this.steps = steps;
		}
	}

	private BotCasts() {}

	/** What a bot sees of the fight it's in. */
	private record Fight(Bot b, HeroMove h, Fighter f, double far, boolean player, boolean big, boolean flees, double health, int around) {
		/** Whether they could cast it now. */
		boolean can(int slot) {
			return f.tier(slot) >= 0 && !f.skills[slot].passive() && f.castIn(slot) <= 0 && !f.casting(slot) && !f.beginning(slot);
		}

		/** Nothing over them for that many blocks. */
		boolean sky(double blocks) {
			var head = new Shots.Point(h.x, h.y + 90, h.z);
			return Shots.ray(Bots.paths(), head, new Shots.Point(h.x, h.y + 90 + blocks * B, h.z)) > 1;
		}

		/** Ground to run on for that many blocks: only asked where falling off is the end. */
		boolean ground(double blocks) {
			if (!Bots.abyss()) return true;
			double a = Math.toRadians(b.yaw);
			for (double d = 1; d <= blocks; d++) if (!Bots.paths().floor(h.x / B - Math.sin(a) * d, h.y / B, h.z / B + Math.cos(a) * d, 6)) return false;
			return true;
		}
	}

	/** Once a tick: begins one, if there's a use for it and they think of it. */
	static void think(Bot b, HeroMove h, Fighter f) {
		if (b.cast != null || f.aiming() >= 0 || f.helpless() || b.goal != null && b.goal.kind() == BotGoals.Kind.BRING) return;
		boolean flees = b.goal != null && b.goal.kind() == BotGoals.Kind.FLEE && b.threat != null, player = b.target != null && b.sees;
		boolean creature = !player && b.sees && b.mark != null && b.mark.thing() instanceof net.minecraft.world.entity.LivingEntity;
		if (!flees && !player && !creature || b.random.nextDouble() >= Bots.strength().casts) return;
		Vec3 at = player ? Spells.middle(b.target) : creature ? b.mark.at() : Spells.middle(b.threat);
		double far = Math.hypot(Math.hypot(at.x * B - h.x, at.z * B - h.z), at.y * B - h.y - 60);
		boolean big = creature && ((net.minecraft.world.entity.LivingEntity) b.mark.thing()).getMaxHealth() * 10 >= WORTH_IT;
		int around = player ? (int) b.player.level().players().stream().filter(o -> o != b.player && !o.isSpectator() && o.distanceTo(b.player) < 10).count() : 0;
		var fight = new Fight(b, h, f, far, player && !flees, big && !flees, flees, Combat.health(b.player) / Combat.most(b.player), around);
		b.cast = switch (f.arms.hero()) {
			case "atlas" -> abrams(fight);
			case "haze" -> haze(fight);
			case "inferno" -> infernus(fight);
			case "gigawatt" -> seven(fight);
			case "wraith" -> wraith(fight);
			case "unicorn" -> celeste(fight);
			default -> null;
		};
	}

	private static Cast now(int slot) {
		return new Cast(slot, Way.GUN, 3);
	}

	/** One that's aimed as long as its key is held. */
	private static Cast aimed(int slot, Way way) {
		return new Cast(slot, way, 22);
	}

	private static Cast abrams(Fight f) {
		if (f.player && f.can(3) && f.far > 3 * B && f.far < 15 * B && f.sky(8) && f.ground(10)) return now(3);
		if ((f.player || f.big) && f.can(0) && f.far < 7 * METRE && f.health < 0.85) return now(0);
		if (f.player && f.can(1) && f.far > 4 * B && f.far < 17 * B && f.b.clear && f.ground(f.far / B + 6)) return now(1);
		if (f.flees && f.can(1) && f.ground(24)) return new Cast(1, Way.AWAY, 90);
		return null;
	}

	private static Cast haze(Fight f) {
		if (f.player && f.can(3) && f.far < 11 * METRE) return now(3);
		if (f.player && f.can(0) && f.b.clear && f.far > 2 * B && f.far < 17 * B) return now(0);
		if (f.can(1) && (f.flees || f.player && f.far > 16 * B && f.far < 40 * B)) return now(1);
		return null;
	}

	private static Cast infernus(Fight f) {
		if (f.player && f.can(3) && f.far < 11 * METRE) return now(3);
		if ((f.player || f.big) && f.can(0) && f.b.clear && f.far < 18 * METRE) return now(0);
		if (f.can(1) && (f.flees || f.player && f.far > 9 * B && f.far < 26 * B) && f.ground(14)) return now(1);
		return null;
	}

	private static Cast seven(Fight f) {
		if (f.player && f.can(3) && f.far < 20 * METRE && f.sky(3) && f.health > 0.35) return now(3);
		if ((f.player || f.big) && f.can(0) && f.b.clear && f.far < 16 * B) return now(0);
		if (f.player && f.can(1) && f.far < 14 * METRE) return aimed(1, Way.GUN);
		if ((f.player || f.big) && f.can(2) && f.far < 18 * B) return now(2);
		return null;
	}

	private static Cast wraith(Fight f) {
		if (f.player && f.can(3) && f.b.clear && f.far < 9 * METRE) return aimed(3, Way.GUN);
		if ((f.player || f.big) && f.can(2) && f.b.clear && f.far < 16 * B) return now(2);
		if ((f.player || f.big) && f.can(0) && f.b.clear && f.far < 22 * B) return now(0);
		if (f.can(1) && f.flees && !Bots.abyss()) return aimed(1, Way.AWAY);
		if (f.can(1) && f.player && f.b.clear && f.far > 20 * B && f.health > 0.5 && !Bots.abyss()) return aimed(1, Way.GUN);
		return null;
	}

	private static Cast celeste(Fight f) {
		if (f.player && f.can(3) && f.b.clear && f.far < 20 * B) return now(3);
		if ((f.player || f.flees) && f.can(1) && f.health < 0.75 && f.far < 16 * B) return now(1);
		if ((f.player || f.big) && f.can(0) && f.b.clear && f.far < 9 * METRE) return now(0);
		if ((f.player || f.big) && f.can(2) && f.far < 24 * METRE) return aimed(2, Way.GROUND);
		return null;
	}

	/** Every step: the keys for it. Where it's aimed goes into {@link Bot#castYaw} and {@link Bot#castPitch}, not numbers for where the gun is. */
	static int keys(Bot b, HeroMove h, Fighter f) {
		b.castYaw = b.castPitch = Float.NaN;
		var c = b.cast;
		if (c != null) {
			if (c.way == Way.AWAY && b.threat != null) {
				b.castYaw = (float) Math.toDegrees(Math.atan2(b.threat.getX() * B - h.x, h.z - b.threat.getZ() * B));
				b.castPitch = -4;
			} else if (c.way == Way.GROUND) ground(b, h);
			if (c.steps-- > 0) return Press.ABILITY << c.slot;
			b.cast = null;
		}
		return goesOn(b, h, f);
	}

	private static void ground(Bot b, HeroMove h) {
		Vec3 at;
		double ahead = 1.2;
		if (b.target != null && b.sees) {
			var v = HeroMoves.move(b.target);
			at = b.target.position().add(v == null ? Vec3.ZERO : new Vec3(v.vx, 0, v.vz).scale(ahead * Bots.strength().leads / B));
		} else if (b.mark != null && b.mark.thing() != null) at = b.mark.thing().position();
		else return;
		double x = at.x * B - h.x, z = at.z * B - h.z;
		b.castYaw = (float) (Math.toDegrees(Math.atan2(-x, z)) + b.offYaw);
		b.castPitch = (float) Math.toDegrees(Math.atan2(h.y + 87 - at.y * B, Math.max(1, Math.hypot(x, z))));
	}

	/** What one that has begun still wants. */
	private static int goesOn(Bot b, HeroMove h, Fighter f) {
		boolean there = b.sees && (b.target != null || b.mark != null);
		b.lost = there ? 0 : b.lost + 1;
		if (f.skills[3] == null || !f.casting(3)) return 0;
		return switch (f.arms.hero()) {
			// Down on them, once he's up there and looks at them.
			case "atlas" -> f.memory(3)[0] == 1 && there && b.off < 12 ? Press.FIRE : 0;
			// She lets go of the orb.
			case "unicorn" -> {
				if (!(b.clear && b.off < 10 && b.random.nextInt(20) == 0) && b.lost < 200) yield 0;
				b.cast = new Cast(3, Way.GUN, 1);
				yield 0;
			}
			// Nobody left in his storm.
			case "gigawatt" -> {
				if (b.lost < 200) yield 0;
				b.lost = 0;
				b.cast = new Cast(3, Way.GUN, 1);
				yield 0;
			}
			default -> 0;
		};
	}

	/** Whether shooting now would give them away. */
	static boolean hushed(Bot b, Fighter f, double across) {
		return f.arms.hero().equals("haze") && f.casting(1) && across > 9 * B;
	}
}
