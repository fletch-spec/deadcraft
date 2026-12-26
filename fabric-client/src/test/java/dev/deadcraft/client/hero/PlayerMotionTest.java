package dev.deadcraft.client.hero;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PlayerMotionTest {
	private static final float DT = 1 / 60f;
	private final PlayerMotion m = new PlayerMotion();

	private HeroAnimator.Input run(int frames, double dx, double dy, double dz, boolean ground, boolean crouch, float yaw, float swing) {
		HeroAnimator.Input in = null;
		for (int i = 0; i < frames; i++) in = m.step(dx, dy, dz, ground, crouch, yaw, 0, swing, DT);
		return in;
	}

	@Test
	void speedIsRelativeToWhereTheyLook() {
		// Yaw 0 looks south (+z), 90 west (-x); their right is west, then north.
		var in = run(60, 0, 0, 4, true, false, 0, 0);
		assertEquals(4, in.forward(), 0.05);
		assertEquals(0, in.right(), 0.05);
		in = run(60, -4, 0, 0, true, false, 0, 0);
		assertEquals(4, in.right(), 0.05);
		in = run(60, -4, 0, 0, true, false, 90, 0);
		assertEquals(4, in.forward(), 0.05);
		in = run(60, 0, 0, -4, true, false, 90, 0);
		assertEquals(4, in.right(), 0.05);
	}

	@Test
	void jumpsOnceAndNotOffLedges() {
		run(10, 0, 0, 4, true, false, 0, 0);
		int jumps = 0;
		for (int i = 0; i < 30; i++) {
			run(1, 0, 8 - i * 0.5, 4, false, false, 0, 0);
			if (m.jumped) jumps++;
		}
		assertEquals(1, jumps);
		run(5, 0, 0, 4, true, false, 0, 0);
		for (int i = 0; i < 30; i++) {
			run(1, 0, -i * 0.5, 4, false, false, 0, 0);
			assertFalse(m.jumped);
		}
	}

	@Test
	void eachSwingIsOnePunchButNotFasterThanAnArm() {
		int punches = 0;
		for (int f = 0; f < 120; f++) {  // two seconds of clicking, a swing every 0.3 s
			run(1, 0, 0, 0, true, false, 0, (f % 18 + 1) / 18f);
			if (m.punched) punches++;
		}
		assertTrue(punches >= 3 && punches <= 5, punches + " punches");
		run(60, 0, 0, 0, true, false, 0, 0);
		assertFalse(m.punched);
	}

	@Test
	void aTeleportIsNotARun() {
		assertEquals(0, run(1, 0, 0, 2000, true, false, 0, 0).forward(), 0.01);
	}
}
