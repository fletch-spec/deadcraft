package dev.deadcraft.client.fx;

import dev.deadcraft.client.Shows;
import dev.deadcraft.client.Shows.Shown;
import net.minecraft.world.phys.Vec3;

/** What Abrams' abilities look and sound like: Deadlock's own effects, from his pack. */
public final class AbramsFx {
	private static final String HERO = "atlas", P = "particles/abilities/abrams/";
	private static final Vec3 UP = new Vec3(0, 1, 0);
	private static final float[] BLUE = {0.15f, 0.5f, 1};

	private AbramsFx() {}

	public static void register() {
		Shows.look("abrams_siphon", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				double r = s.news.size() * 64;
				Shows.fx(HERO, P + "abrams_siphon_life_buff.vpcf").feet().value(1, r, r, r).place(2, s::middle).place(4, s::at).without("proj_ground").without("buff_cards").on(s);
				Line.round(s::at, () -> s.news.size() * 1.0, 0.05, BLUE, 0.7, () -> !s.over());
				s.sound(HERO, "Abrams.A1.SiphonLife.Cast");
				s.loop(HERO, "Abrams.A1.SiphonLife.Loop");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				s.sound(HERO, "Abrams.A1.SiphonLife.End");
			}
		});
		Shows.look("abrams_drain", s -> {
			Shows.fx(HERO, P + "abrams_siphon_life_debuff.vpcf").value(2, 1, 0, 0).place(1, s::middle).place(10, s::caster).place(11, s::middle).on(s);
			Line.between(s::middle, s::caster, 0.06, BLUE, 0.9, () -> !s.over());
		});
		Shows.look("abrams_charge", s -> {
			Shows.fx(HERO, P + "abrams_charge.vpcf").without("dust_puff").bright(0.6).place(10, s::middle).on(s);
			s.sound(HERO, "Abrams.Charge.Cast");
		});
		Shows.look("abrams_charge_hit", s -> s.sound(HERO, "Abrams.Charge.HitEnemy"));
		Shows.look("abrams_charge_wall", s -> {
			Shows.fx(HERO, P + "abrams_charge_wall_impact.vpcf").place(1, s::at).value(2, 1, 1, 1).at(s.at(), s.way(), 2);
			s.sound(HERO, "Abrams.Charge.Wall.Impact");
		});
		Shows.look("abrams_power", s -> Shows.fx(HERO, "particles/items/berserker_buff.vpcf").on(s));
		Shows.look("abrams_melee", s -> Shows.fx(HERO, "particles/upgrades/melee_lifestrike_impact.vpcf").at(s.middle(), UP, 1));
		Shows.look("abrams_leap_start", s -> {
			Shows.fx(HERO, P + "abrams_leap_start.vpcf").at(s.at(), UP, 2);
			s.sound(HERO, "Abrams.A4.Leap.Cast");
		});
		Shows.look("abrams_leap", s -> {
			Shows.fx(HERO, P + "abrams_leap_buff_trail.vpcf").on(s);
			Shows.fx(HERO, P + "abrams_leap_hover.vpcf").on(s);
			s.loop(HERO, "Abrams.A4.Leap.Float.Lp");
		});
		Shows.look("abrams_leap_crash", s -> {
			Shows.fx(HERO, P + "abrams_leap_crash_trail.vpcf").on(s);
			Shows.fx(HERO, P + "abrams_leap_dive.vpcf").at(s.middle(), UP, 1);
			s.sound(HERO, "Abrams.A4.Leap.Descend");
		});
		Shows.look("abrams_leap_impact", s -> {
			double r = s.news.size() * 64;
			Shows.fx(HERO, P + "abrams_leap_impact.vpcf").value(1, r, r, r).place(3, s::at).at(s.at(), UP, 3);
			Line.round(s::at, () -> s.news.size() * Math.min(1, s.age() / 0.15), 0.12, BLUE, 1, () -> s.age() < 0.6);
			s.sound(HERO, "Abrams.A4.Leap.Impact");
		});
		Shows.look("abrams_unstoppable", s -> Shows.fx(HERO, P + "abrams_leap_immunity_buff.vpcf").feet().on(s));
	}
}
