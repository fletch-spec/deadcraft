package dev.deadcraft.client.fx;

import dev.deadcraft.client.Shows;
import dev.deadcraft.client.Shows.Shown;
import net.minecraft.world.phys.Vec3;

/** What Seven's abilities look and sound like: Deadlock's own effects, from his pack, with his lightning drawn by hand ({@link Line}). */
public final class SevenFx {
	private static final String HERO = "gigawatt", P = "particles/abilities/gigawatt/";
	private static final Vec3 UP = new Vec3(0, 1, 0);
	private static final float[] BOLT = {1, 0.55f, 0.2f}, STORM = {0.45f, 0.7f, 1};

	private SevenFx() {}

	public static void register() {
		Shows.look("seven_ball", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				double r = s.news.size() * 64;
				if (s.way().length() > 10) {
					s.from("palm_L");
					s.sound(HERO, "Gigawatt.LightningBall.Cast");
				}
				Shows.fx(HERO, P + "gigawatt_lightning_ball.vpcf").without("explode").bright(0.35).value(2, r, 0, 0).place(3, s::at).on(s);
				Line.round(() -> s.at().add(0, -0.08, 0), () -> (double) s.news.size(), 0.03, BOLT, 0.5, () -> !s.over() && s.way().length() < 10);
				s.loop(HERO, "Gigawatt.LightningBall.Proj.Lp");
			}

			/** 2: only going on at another speed. */
			@Override
			public void gone(Shown s, int how, Vec3 at) {
				if (how == 2) return;
				Shows.fx(HERO, P + "gigawatt_lightning_ball_explode.vpcf").place(3, () -> at).at(at, UP, 1.5);
				s.sound(HERO, "Gigawatt.LightningBall.Proj.Explo");
			}
		});
		Shows.look("seven_zap", s -> {
			var from = new Vec3(s.news.x(), s.news.y(), s.news.z());
			Line.bolt(() -> from, s::middle, 0.05, BOLT, 1.6, 0.08, 0.12);
			s.sound(HERO, "Gigawatt.LightningBall.Damage");
		});
		Shows.look("seven_charge_cast", s -> {
			var from = new Vec3(s.news.x(), s.news.y(), s.news.z());
			Line.bolt(() -> from, s::middle, 0.07, BOLT, 2, 0.06, 0.25);
			Shows.fx(HERO, P + "gigawatt_static_charge_cast.vpcf").place(1, s::middle).place(3, s::middle).at(s.middle(), UP, 1);
			s.sound(HERO, "Gigawatt.StaticCharge.Cast");
		});
		Shows.look("seven_charged", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				double r = s.news.size() * 64;
				Shows.fx(HERO, P + "gigawatt_static_charge_debuff.vpcf").value(2, r, 3.5, 50).on(s);
				Line.round(s::at, () -> (double) s.news.size(), 0.05, BOLT, 0.8, () -> !s.over());
				s.sound(HERO, "Gigawatt.StaticCharge.Start");
				s.loop(HERO, "Gigawatt.StaticCharge.Lp");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				Shows.fx(HERO, P + "gigawatt_static_charge_explosion.vpcf").at(at, UP, 1.5);
				Line.round(() -> at, () -> (double) s.news.size(), 0.15, BOLT, 1.4, still(0.35));
				s.sound(HERO, "Gigawatt.StaticCharge.Proc");
			}
		});
		Shows.look("seven_surge", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				Shows.fx(HERO, P + "gigawatt_power_surge_cast.vpcf").place(2, s::middle).place(10, s::middle).at(s.middle(), UP, 1);
				Shows.fx(HERO, P + "gigawatt_power_surge_buff_base_ring_pnt.vpcf").feet().place(11, s::at).on(s);
				Shows.fx(HERO, P + "gigawatt_voltage_drain_buff.vpcf").place(1, s::middle).on(s);
				s.sound(HERO, "Gigawatt.PowerSurge.Cast");
				s.loop(HERO, "Gigawatt.PowerSurge.Lp");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				s.sound(HERO, "Gigawatt.PowerSurge.End");
			}
		});
		Shows.look("seven_chain", s -> {
			var from = new Vec3(s.news.x(), s.news.y(), s.news.z());
			Line.bolt(() -> from, s::middle, 0.05, BOLT, 1.6, 0.08, 0.2);
			s.sound(HERO, "Gigawatt.PowerSurge.ChainMod.Proc");
		});
		Shows.look("seven_storm", new Shows.Look() {
			@Override
			public void begins(Shown s) {
				double r = s.news.size() * 64;
				Shows.fx(HERO, P + "gigawatt_storm_cloud_cast.vpcf").without("halo").without("aoe_center").bright(0.35).value(1, r, 1, 157).value(2, 20, 0, 0).place(3, s::middle).place(10, s::middle).on(s);
				// It gets wider, from as far as it reaches at first: a third or so of that.
				Line.round(s::at, () -> s.news.size() * Math.min(1, 0.35 + 0.65 * s.age() / 3.5), 0.08, STORM, 1, () -> !s.over());
				s.sound(HERO, "Gigawatt.StormCloud.Cast");
				s.loop(HERO, "Gigawatt.StormCloud.Lp");
			}

			@Override
			public void gone(Shown s, int how, Vec3 at) {
				s.sound(HERO, "Gigawatt.StormCloud.End");
			}
		});
		Shows.look("seven_storm_bolt", s -> {
			Line.bolt(() -> s.caster().add(0, 1, 0), s::middle, 0.07, STORM, 1.8, 0.07, 0.25);
			Shows.fx(HERO, P + "gigawatt_lightning_ball_zap_impact.vpcf").place(1, s::middle).at(s.middle(), UP, 0.4);
		});
		Shows.look("seven_strike", s -> {
			double r = s.news.size() * 64;
			Shows.fx(HERO, P + "gigawatt_storm_cloud_ground_bolt.vpcf").value(2, r, 0.25, 0).at(s.at(), UP, 0.3);
			Line.round(s::at, () -> (double) s.news.size(), 0.08, STORM, 1.2, still(0.25));
			s.sound(HERO, "Gigawatt.StormCloud.Bolt.Cast");
		});
		Shows.look("seven_strikes", s -> {
			double r = s.news.size() * 64;
			var at = s.at();
			Shows.fx(HERO, P + "gigawatt_storm_cloud_ground_bolt_endcap.vpcf").value(2, r, 0, 0).at(at, UP, 2);
			Line.bolt(s::to, () -> at, 0.25, STORM, 2.5, 0.05, 0.3);
			s.sound(HERO, "Gigawatt.StormCloud.Bolt.Detonate");
		});
	}

	private static java.util.function.BooleanSupplier still(double seconds) {
		long until = System.nanoTime() + (long) (seconds * 1e9);
		return () -> System.nanoTime() < until;
	}
}
