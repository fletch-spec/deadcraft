package dev.deadcraft.client.hero;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The heroes' data files, and each exported hero (skipped without its export) played through the animator. */
class HeroDataTest {
	private static final String SAMPLE = """
		{"version": 1, "hero": "x", "muzzle": "muzzle_fx",
		 "weapon": {"name": "gun", "bulletSpeed": 6400, "gravityScale": 0.8, "lifetime": 2, "radius": 3, "damage": 3.78, "pellets": 9,
		  "cycleTime": 0.63, "burst": 1, "falloffStart": 640, "falloffEnd": 1280, "falloffEndScale": 0.1},
		 "abilities": [
		  {"name": "a_dash", "cast": "press", "castDelay": 0.2, "duration": 3, "clip": "s", "loop": "l", "until": "time", "wholeBody": true},
		  {"name": "b", "cast": "event", "castDelay": 0, "duration": 0, "clip": "c"},
		  {"name": "c", "cast": "passive", "castDelay": 0, "duration": 0},
		  {"name": "d", "cast": "press", "castDelay": 0, "duration": 0, "clip": "c", "from": 0, "rate": 1.4, "fastUntil": 0.5}],
		 "standIns": {"jump_air": "jump_ground"}}""";

	@Test
	void readsAFile() throws Exception {
		HeroData d = HeroData.parse(SAMPLE);
		assertEquals(100, d.weapon().speed(), 1e-9);
		assertEquals(10, d.weapon().gravity(), 1e-9);
		assertEquals(1, d.weapon().falloff(10), 1e-6);
		assertEquals(0.55, d.weapon().falloff(15), 1e-6);
		assertEquals(0.1, d.weapon().falloff(40), 1e-6);
		assertNull(d.weapon().ricochet());
		assertEquals(0, d.slot("A_Dash"));
		assertEquals(-1, d.slot("citadel_ability_dash"));
		assertTrue(d.abilities().get(0).held() && d.abilities().get(0).wholeBody());
		assertEquals(HeroData.Cast.PASSIVE, d.abilities().get(2).cast());
		assertNull(d.abilities().get(2).clip());
		assertEquals(1.4f, d.abilities().get(3).pace().rate());
		assertEquals("jump_ground", d.standIns().get("jump_air"));
	}

	@Test
	void refusesABadFile() {
		assertThrows(IOException.class, () -> HeroData.parse(SAMPLE.replace("\"version\": 1", "\"version\": 2")));
		assertThrows(IOException.class, () -> HeroData.parse(SAMPLE.replace("\"until\": \"time\"", "\"until\": \"someday\"")));
		assertThrows(IOException.class, () -> HeroData.parse(SAMPLE.replace("\"bulletSpeed\": 6400, ", "")));
		assertThrows(IOException.class, () -> HeroData.parse("not json"));
	}

	private static HeroModel model(String hero) throws Exception {
		Path file = HeroRenderer.heroFile(hero + ".dchero");
		assumeTrue(Files.exists(file), "no exported " + hero + " on this machine");
		return HeroModel.load(file);
	}

	/** Celeste's exported data says what the built-in one does (the damage follows Deadlock's patches). */
	@Test
	void celesteIsAsBuiltIn() throws Exception {
		Path file = HeroRenderer.heroFile("unicorn.json");
		assumeTrue(Files.exists(file), "no exported Celeste data on this machine");
		HeroData d = HeroData.load(file, "unicorn");
		for (int i = 0; i < 4; i++) {
			HeroData.Ability a = d.abilities().get(i), b = HeroData.CELESTE.abilities().get(i);
			assertEquals(b, a);
		}
		assertEquals(HeroData.CELESTE.muzzle(), d.muzzle());
		assertTrue(d.standIns().isEmpty());
	}

	/** Every clip the animator can ask for is the hero's own or has a stand-in, and so are the abilities'. */
	@ParameterizedTest
	@ValueSource(strings = {"unicorn", "haze", "inferno", "atlas", "gigawatt", "wraith"})
	void hasEveryClip(String hero) throws Exception {
		HeroModel m = model(hero);
		HeroData d = HeroData.load(HeroRenderer.heroFile(hero + ".json"), hero);
		var names = new java.util.ArrayList<String>();
		for (String stance : new String[] {"out_of_combat_", "weapon_"}) {
			names.add(stance + "stand_idle");
			names.add(stance + "crouch_idle");
			for (String dir : new String[] {"n", "ne", "e", "se", "s", "sw", "w", "nw"}) {
				names.add(stance + "run_" + dir);
				names.add(stance + "crouch_run_" + dir);
			}
		}
		for (String aim : new String[] {"aim_out_of_combat_idle", "aim_weapon_idle", "aim_weapon_run", "aim_weapon_crouch", "aim_weapon_slide"}) {
			for (String way : new String[] {"", "_up", "_down"}) names.add(aim + way);
		}
		names.addAll(java.util.List.of("jump_ground", "jump_air", "in_air_loop_down", "landing_impact_idle", "run_to_stop_stand", "slide_start", "slide_loop",
			"dash_ground", "dash_air_forward", "dash_air_back", "dash_air_left", "dash_air_right", "mantle_32", "mantle_64", "mantle_96", "mantle_128",
			"wall_attach_forward", "wall_attach_left", "wall_attach_right", "shoot_idle_start", "shoot_idle_loop", "shoot_crouch_start", "shoot_crouch_loop",
			"reload_idle", "reload_run", "reload_crouch_idle", "melee_quick_1", "melee_quick_2", "melee_quick_in_air_1", "melee_quick_in_air_2",
			"melee_start", "melee_hit", "melee_in_air_start", "melee_in_air_hit", "parry", "parry_inair", "cast_start"));
		for (HeroData.Ability a : d.abilities()) for (String c : new String[] {a.clip(), a.loop(), a.end(), a.airEnd(), a.aim()}) if (c != null) names.add(c);
		for (String n : names) assertNotNull(m.clips.get(d.standIns().getOrDefault(n, n)), hero + " has no " + n);
	}

	/**
	 * Scripted play for each hero: standing, running round every direction, shooting, reloading, crouching, a jump, a
	 * fall and the landing, a dash, melee, then each ability from its button to its end. The body stays over the
	 * player, no joint flies off, and nothing is left running.
	 */
	@ParameterizedTest
	@ValueSource(strings = {"unicorn", "haze", "inferno", "atlas", "gigawatt", "wraith"})
	void playsOnTheBody(String hero) throws Exception {
		HeroModel m = model(hero);
		HeroData d = HeroData.load(HeroRenderer.heroFile(hero + ".json"), hero);
		HeroAnimator anim = new HeroAnimator(m, d);
		boolean[] props = m.subtree(HeroAnimator.ROOT_PROPS), body = new boolean[m.nodeCount()];
		for (int v = 0; v < m.vertexCount(); v++) body[m.skinNodes[m.joints[v * HeroModel.INFLUENCES]]] = true;
		for (int n = 0; n < body.length; n++) body[n] &= !props[n];
		int pelvis = m.node("pelvis");
		float dt = 1 / 60f;
		double[] worst = new double[2];
		String[] at = new String[2];
		for (int i = 0; i < 60 * 14; i++) {
			float t = i * dt;
			double angle = (t - 1) * Math.PI / 2;
			boolean run = t > 1 && t < 5, crouched = t > 6 && t < 7.5, air = t > 8 && t < 9.5, reload = t > 5 && t < 6;
			long buttons = t > 2 && t < 4 ? HeroAnimator.ATTACK : 0;
			var in = new HeroAnimator.Input(run ? 6 * Math.cos(angle) : 0, run ? 6 * Math.sin(angle) : 0, air ? (8.4 - t) * 10 : 0, !air,
				crouched ? 55 : 86, crouched ? 64 : 112, HeroAnimator.Wall.NONE, (float) Math.sin(t * 2) * 60, buttons, false, 0, reload ? t - 5 : -1);
			if (t > 2 && t < 4 && i % 6 == 0) anim.shot();
			if (i == 60 * 8) anim.ability("citadel_ability_jump", in, Double.NaN);
			if (i == 60 * 10) anim.ability("citadel_ability_dash", in, Double.NaN);
			if (i == 60 * 11) anim.ability("citadel_ability_melee_x", in, Double.NaN);
			step(m, anim, in, dt, body, pelvis, worst, at);
		}
		for (int slot = 0; slot < 4; slot++) {
			HeroData.Ability a = d.abilities().get(slot);
			if (a.clip() == null) continue;
			boolean played = false;
			double looping = m.clips.get(a.clip()).duration() + 0.8;
			for (int i = 0; i < 60 * 10; i++) {
				float t = i * dt;
				boolean leap = a.until() == HeroData.Until.GROUND && t > 0.2 && t < looping + 0.5;
				boolean channeling = a.until() == HeroData.Until.CHANNEL && t > 0.6 && t < looping + 0.5;
				var in = new HeroAnimator.Input(0, 0, leap ? 3 : 0, !leap, 86, 112, HeroAnimator.Wall.NONE, 0, i < 3 ? HeroAnimator.abilityButton(slot) : 0, channeling);
				if (i == 24) anim.ability(a.name(), in, Double.NaN);
				step(m, anim, in, dt, body, pelvis, worst, at);
				played |= anim.debugLine().contains(" " + a.clip() + " ");
				if (a.loop() != null && i == (int) (looping * 60)) assertTrue(anim.debugLine().contains(a.loop()), a.name() + " isn't held: " + anim.debugLine());
			}
			assertTrue(played, a.name() + " never played " + a.clip());
			assertTrue(anim.debugLine().contains("action NONE"), a.name() + " never finished: " + anim.debugLine());
		}
		System.out.printf("%s: furthest joint %.2f m from the pelvis (%s); pelvis at most %.2f m off (%s)%n", hero, worst[0], at[0], worst[1], at[1]);
		assertTrue(worst[0] < 2.6, "a joint " + worst[0] + " m from the pelvis: " + at[0]);
		assertTrue(worst[1] < 1.2, "the body " + worst[1] + " m from the player: " + at[1]);
	}

	private static void step(HeroModel m, HeroAnimator anim, HeroAnimator.Input in, float dt, boolean[] body, int pelvis, double[] worst, String[] at) {
		anim.update(in, dt);
		float[] w = anim.lastWorld();
		int p = pelvis * 12;
		double off = Math.hypot(w[p + 3], w[p + 11]);
		if (off > worst[1]) {
			worst[1] = off;
			at[1] = anim.debugLine();
		}
		for (int n = 0; n < body.length; n++) {
			if (!body[n]) continue;
			double x = w[n * 12 + 3] - w[p + 3], y = w[n * 12 + 7] - w[p + 7], z = w[n * 12 + 11] - w[p + 11], far = Math.sqrt(x * x + y * y + z * z);
			assertTrue(Double.isFinite(far), m.nodeNames[n] + ": " + anim.debugLine());
			if (far > worst[0]) {
				worst[0] = far;
				at[0] = m.nodeNames[n] + ", " + anim.debugLine();
			}
		}
	}
}
