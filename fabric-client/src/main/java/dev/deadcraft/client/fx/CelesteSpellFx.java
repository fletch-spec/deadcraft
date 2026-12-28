package dev.deadcraft.client.fx;

import dev.deadcraft.client.Shows;
import dev.deadcraft.client.Shows.Shown;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** What Celeste's abilities look and sound like when the server decides them: the ones built by hand ({@link CelesteFx}), and Deadlock's own for the rest. */
public final class CelesteSpellFx {
	private static final String HERO = "unicorn", P = "particles/abilities/unicorn/", HORN = "horn_tip_fx", WAND = "weapon_top_fx";
	private static final Vec3 EAST = new Vec3(1, 0, 0);
	private static final float[] MARK = {0.7f, 0.35f, 1};
	private static long seed = 1;

	private CelesteSpellFx() {}

	/** One built by hand. */
	private static void play(Function<FxPack, Vfx> what) {
		var pack = Effects.pack(HERO);
		if (pack != null) Effects.play(what.apply(pack));
	}

	private static long seed() {
		return seed++ * 7919;
	}

	/** A place on her, as she's drawn, or so far above her middle. Null once it's over: then nothing more comes out of there. */
	private static Supplier<Vec3> on(Shown s, String attachment, double above) {
		return () -> {
			if (s.over()) return null;
			var at = s.mine() ? Effects.attachmentWorld(attachment) : null;
			return at != null ? at : s.caster().add(0, above, 0);
		};
	}

	public static void register() {
		Shows.look("celeste_blast_begins", s -> s.sound(HERO, "Unicorn.Radiant.Flare.Cast.Delay"));
		Shows.look("celeste_blast", s -> {
			var wand = on(s, WAND, 0.3).get();
			var way = s.way().normalize();
			play(pack -> CelesteFx.radiantBlast(pack, wand, way, s.at(), seed()));
			double r = s.news.size();
			var side = way.cross(new Vec3(0, 1, 0)).normalize();
			var end = wand.add(way.scale(r));
			Shows.fx(HERO, P + "unicorn_radiant_blast.vpcf").without("blast_core").bright(0.2).place(1, () -> end.add(side.scale(r * 0.7))).place(2, () -> end.add(side.scale(-r * 0.7))).place(3, () -> wand).place(4, () -> end).place(5, () -> wand)
				.place(10, () -> end).place(15, () -> end).at(wand, way, 1.5);
			s.sound(HERO, "Unicorn.Radiant.Flare.Cast");
		});
		Shows.look("celeste_flare", s -> {
			Shows.fx(HERO, P + "unicorn_radiant_blast_impact.vpcf").at(s.middle(), EAST, 1.5);
			s.sound(HERO, "Unicorn.Radiant.Flare.Hit");
		});
		Shows.look("celeste_marked", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				Shows.fx(HERO, P + "unicorn_radiant_blast_debuff.vpcf").without("debuff_glow").value(2, 1, 0, 0).on(s);
				Line.round(s::at, () -> 0.6, 0.04, MARK, 1, () -> !s.over());
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				s.sound(HERO, "Unicorn.Radiant.Flare.Debuff.Expire");
			}
		});
		Shows.look("celeste_marked_hit", s -> {
			var at = s.middle();
			play(pack -> CelesteFx.pop(pack, at, new Vec3(0, 1, 0), seed()));
			s.sound(HERO, "Unicorn.Radiant.Flare.BuffedBullet.Hit");
		});
		Shows.look("celeste_guard", s -> {
			play(pack -> CelesteFx.prismaticGuard(pack, on(s, HORN, 0.9), () -> s.over() ? null : s.middle(), seed()));
			s.sound(HERO, "Unicorn.Prismatic.Guard.Cast");
			s.sound(HERO, "Unicorn.Prismatic.Guard.Mod.Start");
			s.loop(HERO, "Unicorn.Prismatic.Guard.Mod.Lp");
		});
		Shows.look("celeste_guard_bursts", s -> {
			// How far it reaches, out from her. The splinters of glass come out as big white plates.
			long began = System.nanoTime();
			Line.round(s::at, () -> s.news.size() * Math.min(1, (System.nanoTime() - began) / 0.35e9), 0.08, MARK, 1, Line.still(0.5));
			Shows.fx(HERO, P + "unicorn_prismatic_shield_silence_explode.vpcf").without("_shard").bright(0.4).place(8, s::at).at(s.at(), EAST, 2);
			s.sound(HERO, "Unicorn.Prismatic.Guard.Explode");
		});
		Shows.look("celeste_bolt", s -> play(pack -> CelesteFx.radiantDagger(pack, () -> s.over() ? null : s.at(), seed())));
		Shows.look("celeste_silenced", s -> {
			Shows.fx(HERO, "particles/modifiers/silenced_debuff.vpcf").on(s);
			s.sound(HERO, "Unicorn.Prismatic.Guard.Proj.Impact");
		});
		Shows.look("celeste_strike", s -> {
			var left = Minecraft.getInstance().gameRenderer.mainCamera().leftVector();
			var right = new Vec3(-left.x(), 0, -left.z()).normalize();
			play(pack -> CelesteFx.luminousStrike(pack, on(s, HORN, 0.9), s.at(), right, seed()));
			s.sound(HERO, "Unicorn.Luminous.Flux.Cast");
			s.sound(HERO, "Unicorn.Luminous.Strike.AOE.Warning");
		});
		Shows.look("celeste_strikes", s -> s.sound(HERO, "Unicorn.Luminous.Flux.Impact"));
		Shows.look("celeste_struck", s -> {
			Shows.fx(HERO, P + "unicorn_flux_hero.vpcf").place(1, s::middle).on(s);
			s.sound(HERO, "Unicorn.Luminous.Flux.Hit");
		});
		stronger("celeste_stronger", "Unicorn.Luminous.Flux.Buff");
		stronger("celeste_strongest", "Unicorn.Luminous.Flux.Buff.Max");
		Shows.look("celeste_strong", s -> {
			var horn = on(s, HORN, 0.9);
			Shows.fx(HERO, P + "unicorn_flux_buff.vpcf").place(1, at(s, horn)).place(2, at(s, horn)).place(3, at(s, horn)).place(6, s::at).on(s);
		});
		Shows.look("celeste_orb_held", s -> {
			var wand = on(s, WAND, 0.9);
			var horn = on(s, HORN, 0.9);
			play(pack -> CelesteFx.orbCharge(pack, wand, horn, seed()));
			s.sound(HERO, "Unicorn.Dazzling.Orb.Cast.Delay");
			s.loop(HERO, "Unicorn.Dazzling.Orb.Channel.Lp");
		});
		Shows.look("celeste_orb", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				s.from(WAND);
				play(pack -> CelesteFx.orbFlight(pack, () -> s.over() ? null : s.at(), seed()));
				s.sound(HERO, "Unicorn.Dazzling.Orb.Cast");
				s.loop(HERO, "Unicorn.Dazzling.Orb.Proj.Lp");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				play(pack -> CelesteFx.pop(pack, at, new Vec3(0, 1, 0), seed()));
				s.sound(HERO, "Unicorn.Dazzling.Orb.Expire");
			}
		});
		bursts("celeste_orb_hits", "Unicorn.Dazzling.Orb.Hit");
		bursts("celeste_orb_last", "Unicorn.Dazzling.Orb.Hit.Final");
		bursts("celeste_orb_bounces", "Unicorn.Dazzling.Orb.World.Impact");
		Shows.look("celeste_orb_next", s -> Shows.fx(HERO, P + "unicorn_ball_next_target_debuff.vpcf").place(1, s::middle).on(s));
	}

	/** Never null. */
	private static Supplier<Vec3> at(Shown s, Supplier<Vec3> place) {
		return () -> {
			var at = place.get();
			return at != null ? at : s.middle();
		};
	}

	private static void stronger(String what, String sound) {
		Shows.look(what, s -> {
			var horn = at(s, on(s, HORN, 0.9));
			Shows.fx(HERO, P + "unicorn_flux_buff_incoming.vpcf").place(2, horn).place(3, horn).place(4, s::at).place(5, s::at).on(s);
			s.sound(HERO, sound);
		});
	}

	private static void bursts(String what, String sound) {
		Shows.look(what, s -> {
			var at = s.at();
			play(pack -> CelesteFx.orbBurst(pack, at, new Vec3(0, 1, 0), seed()));
			s.sound(HERO, sound);
		});
	}
}
