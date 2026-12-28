package dev.deadcraft.client.fx;

import dev.deadcraft.client.Shows;
import dev.deadcraft.client.Shows.Shown;
import net.minecraft.world.phys.Vec3;

/** What Haze's abilities look and sound like: Deadlock's own effects, from her pack. */
public final class HazeFx {
	private static final String HERO = "haze", P = "particles/abilities/haze/";
	private static final Vec3 UP = new Vec3(0, 1, 0);

	private HazeFx() {}

	public static void register() {
		Shows.look("haze_dagger", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				s.from("palm_L");
				Shows.fx(HERO, P + "haze_sleep_dagger_proj.vpcf").without("halo").bright(0.3).on(s);
				s.loop(HERO, "Haze.Finesse.Dagger.Projectile.Lp");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				Shows.fx(HERO, P + "haze_sleep_dagger_impact.vpcf").at(at, s.way().normalize().scale(-1), 2);
				if (how == 1) s.sound(HERO, "Haze.Finesse.Dagger.Projectile.Hit");
			}
		});
		Shows.look("haze_asleep", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				Shows.fx(HERO, P + "haze_sleep_dagger_debuff.vpcf").on(s);
				s.loop(HERO, "Haze.Finesse.Dagger.Sleep");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				s.sound(HERO, "Haze.Finesse.Dagger.Wake");
			}
		});
		Shows.look("haze_smoke", s -> {
			Shows.fx(HERO, P + "haze_invis_smoke_bomb.vpcf").without("flash").at(s.at(), UP, 3);
			s.sound(HERO, "Haze.Smoke.Bomb.Cast");
		});
		Shows.look("haze_fixated", s -> Shows.fx(HERO, P + "haze_max_stacks_debuff.vpcf").on(s));
		Shows.look("haze_burst", s -> Shows.fx(HERO, P + "haze_sleep_dagger_impact.vpcf").at(s.middle(), UP, 1));
		Shows.look("haze_dance", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				double r = s.news.size() * 64;
				Shows.fx(HERO, P + "haze_flurry.vpcf").feet().value(1, r, r, r).place(5, s::middle).on(s);
				Shows.fx(HERO, P + "haze_bullet_flurry_cast.vpcf").value(1, r, r, r).at(s.at(), UP, 1);
				s.sound(HERO, "Haze.BulletFlurry.Modifier.Start");
				s.loop(HERO, "Haze.BulletFlurry.Modifier.Lp");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				s.sound(HERO, "Haze.BulletFlurry.Modifier.End");
			}
		});
		Shows.look("haze_dance_shot", s -> Effects.streak(HERO, s.at(), s.to()));
	}
}
