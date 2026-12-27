package dev.deadcraft.client.fx;

import dev.deadcraft.client.Shows;
import dev.deadcraft.client.Shows.Shown;
import net.minecraft.world.phys.Vec3;

/** What Wraith's abilities look and sound like: Deadlock's own effects, from her pack. */
public final class WraithFx {
	private static final String HERO = "wraith", P = "particles/abilities/wraith/";
	private static final Vec3 UP = new Vec3(0, 1, 0), EAST = new Vec3(1, 0, 0);
	private static final float[] MIND = {0.6f, 0.3f, 1};

	private WraithFx() {}

	public static void register() {
		for (String suit : new String[] {"spade", "diamond", "club", "heart", "joker"}) Shows.look("wraith_card_" + suit, new Shows.Look() {
			@Override
			public void begins(Shown s) {
				var card = Shows.fx(HERO, P + "wraith_card_trick_" + suit + ".vpcf");
				// A dark light, which comes out as a black square.
				if (suit.equals("spade")) card.without("glow");
				card.on(s);
				if (s.mine()) s.sound(HERO, "Wraith.CardTrick.Cast");
				s.loop(HERO, "Wraith.CardTrick.Proj.Lp");
			}

			/** 2: only going on another way. */
			@Override
			public void gone(Shown s, int how, Vec3 at) {
				if (how == 2) return;
				Shows.fx(HERO, P + "wraith_royal_flush_projectile_impact.vpcf").without("energy").value(1, 157, 0, 0).at(at, UP, 1.5);
				s.sound(HERO, "Wraith.CardTrick.Proj.Impact");
			}
		});
		Shows.look("wraith_new_card", s -> {
			if (s.mine()) s.sound(HERO, "Wraith.CardTrick.Proc");
		});
		Shows.look("wraith_goes", s -> {
			Shows.fx(HERO, P + "wraith_project_mind_start.vpcf").bright(0.3).on(s);
			s.sound(HERO, "Wraith.ProjectMind.Cast");
		});
		Shows.look("wraith_gone", s -> {
			var from = s.at().add(0, 0.9, 0);
			var to = s.to().add(0, 0.9, 0);
			Shows.fx(HERO, P + "wraith_project_mind_end.vpcf").bright(0.3).at(to, EAST, 1.5);
			Shows.fx(HERO, P + "wraith_project_mind_trail.vpcf").place(1, () -> to).value(2, 1.5, 0, 0).place(3, () -> from).at(from, UP, 1.5);
			Line.between(() -> from, () -> to, 0.06, MIND, 0.8, Line.still(0.4));
			s.sound(HERO, "Wraith.ProjectMind.Arrive");
		});
		Shows.look("wraith_shield", s -> {
			Shows.fx(HERO, P + "wraith_projectmind_shield.vpcf").bright(0.12).on(s);
			s.sound(HERO, "Player.Barrier.Activate");
		});
		Shows.look("wraith_auto", s -> {
			Shows.fx(HERO, P + "wraith_rapid_fire_cast.vpcf").place(1, s::at).place(3, s::middle).at(s.at(), UP, 1);
			Shows.fx(HERO, P + "wraith_rapid_fire_buff.vpcf").place(1, s::at).on(s);
			s.sound(HERO, "Wraith.RapidFire.Cast");
		});
		Shows.look("wraith_lifts", s -> {
			Shows.fx(HERO, P + "wraith_ult_cast.vpcf").without("body_aura").bright(0.5).place(1, s::middle).place(3, s::middle).on(s);
			s.sound(HERO, "Wraith.Telekenisis.Cast.Delay");
		});
		Shows.look("wraith_lifted", s -> {
			var from = s.at();
			Shows.fx(HERO, P + "wraith_psychic_lift.vpcf").feet().place(1, s::middle).value(2, 1.25, 1, 0).on(s);
			Line.between(s::caster, s::middle, 0.05, MIND, 1.2, () -> s.age() < 1.25 && !s.over());
			Shows.fx(HERO, P + "wraith_psychic_lift_cast.vpcf").place(1, s::middle).at(from, UP, 1);
			s.sound(HERO, "Wraith.Telekenisis.Cast");
		});
		Shows.look("wraith_slam", s -> {
			Shows.fx(HERO, P + "wraith_psychic_lift_impact.vpcf").at(s.at(), UP, 2);
			Line.round(s::at, () -> (double) s.news.size(), 0.1, MIND, 1.2, Line.still(0.4));
			s.sound(HERO, "Wraith.Telekenisis.Slam");
		});
		Shows.look("wraith_slowed", s -> Shows.fx(HERO, P + "wraith_psychic_lift_disarm_debuff.vpcf").place(3, () -> s.at().add(0, 1.9, 0)).place(10, s::at).on(s));
	}
}
