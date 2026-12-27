package dev.deadcraft.client.fx;

import dev.deadcraft.client.Shows;
import dev.deadcraft.client.Shows.Shown;
import net.minecraft.world.phys.Vec3;

/** What Infernus' abilities look and sound like: Deadlock's own effects, from his pack. */
public final class InfernusFx {
	private static final String HERO = "inferno", P = "particles/abilities/inferno/";
	private static final Vec3 UP = new Vec3(0, 1, 0);
	private static final float[] FIRE = {1, 0.4f, 0.1f};

	private InfernusFx() {}

	public static void register() {
		Shows.look("infernus_napalm", s -> {
			s.from("palm_L");
			Shows.fx(HERO, P + "inferno_napalm_tracking_proj.vpcf").size(3).bright(2).value(2, 1, 1, 1).on(s);
			// It's past in a third of a second, so what it leaves in the air shows where it went.
			var from = s.at().add(s.way().normalize().scale(2));
			Line.between(() -> from, () -> s.age() < 0.04 ? from : s.at(), 0.05, FIRE, 0.5, () -> s.age() < 0.6);
			s.sound(HERO, "Inferno.Incend.Cast");
		});
		Shows.look("infernus_soaked", s -> {
			Shows.fx(HERO, P + "inferno_napalm_debuff.vpcf").size(1.5).bright(4).on(s);
			s.sound(HERO, "Inferno.Incend.Hit");
		});
		Shows.look("infernus_dash", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				double r = s.news.size() * 64;
				Shows.fx(HERO, P + "inferno_flame_dash.vpcf").feet().value(2, r, r, r).place(1, s::at).on(s);
				s.sound(HERO, "Inferno.FlameDash.Modifier.Start");
				s.loop(HERO, "Inferno.FlameDash.Modifier.Lp");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				s.sound(HERO, "Inferno.FlameDash.Modifier.Stop");
			}
		});
		Shows.look("infernus_flames", s -> {
			double r = s.news.size() * 64;
			Shows.fx(HERO, P + "inferno_incendiary_debug.vpcf").value(1, r, 1, 0).value(5, 40, 0, 0).place(3, s::at).place(10, s::at).place(11, s::at).on(s);
			s.loop(HERO, "Inferno.FlameDash.Aura.Lp");
		});
		Shows.look("infernus_scorched", s -> {
			Shows.fx(HERO, P + "inferno_flame_dash_tag_enemy.vpcf").without("slow_arrow").place(1, s::middle).on(s);
			s.sound(HERO, "Infernus.FlameDash.Hit");
		});
		Shows.look("infernus_ignites", s -> {
			Shows.fx(HERO, P + "inferno_afterburn_explode.vpcf").value(1, 60, 60, 60).at(s.middle(), UP, 1);
			s.sound(HERO, "Inferno.Afterburn.Modifier.Start");
		});
		Shows.look("infernus_burns", s -> {
			Shows.fx(HERO, P + "inferno_afterburn_debuff.vpcf").place(1, s::middle).value(2, 3, 0, 0).on(s);
			s.loop(HERO, "Inferno.Afterburn.Modifier.Lp");
		});
		Shows.look("infernus_bomb", s -> {
			double r = s.news.size() * 64;
			Shows.fx(HERO, P + "inferno_fire_bomb_charge.vpcf").place(1, s::at).value(2, 3.25, r, 0).place(10, s::middle).place(12, s::middle).on(s);
			Line.round(s::at, () -> (double) s.news.size(), 0.06, FIRE, 0.8, () -> !s.over());
			s.sound(HERO, "Inferno.FireBomb.Cast");
		});
		Shows.look("infernus_explodes", s -> {
			double r = s.news.size() * 64;
			Shows.fx(HERO, P + "inferno_fire_bomb_explode.vpcf").bright(0.35).value(1, r, 1, 1).at(s.at(), UP, 3);
			Line.round(s::at, () -> s.news.size() * Math.min(1, s.age() / 0.2), 0.2, FIRE, 1.2, () -> s.age() < 0.5);
			s.sound(HERO, "Inferno.FireBomb.Explode");
		});
	}
}
