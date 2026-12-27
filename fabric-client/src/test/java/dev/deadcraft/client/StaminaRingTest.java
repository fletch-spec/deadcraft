package dev.deadcraft.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** What the ring shows; all of it in one picture, build/stamina-ring.png, to look at. */
class StaminaRingTest {
	private static final int W = 226, H = 164, MIDDLE = 82;

	private static int[] paint(StaminaRing.Look look) {
		int[] p = new int[W * H];
		StaminaRing.paint(look, 1, W, H, p);
		return p;
	}

	/** The pixel in the middle of the ring's line, this far round from the top. */
	private static int at(int[] p, double degrees) {
		double a = Math.toRadians(degrees), r = 58.5;
		return p[(int) (MIDDLE - r * Math.cos(a)) * W + (int) (MIDDLE + r * Math.sin(a))];
	}

	/** 30% of Deadlock's where there's room, and always outside the crosshair. */
	@Test
	void staysOutsideTheCrosshair() {
		assertEquals(0.4f, StaminaRing.scale(1440, 2, 0.3f), 1e-4);
		assertEquals(0.3f, StaminaRing.scale(1080, 2, 0.3f), 1e-4);
		for (int gui = 1; gui <= 6; gui++) assertTrue(StaminaRing.scale(1080, gui, 0.1f) * 54.5f >= 4.5f * gui + 0.5f, "at interface scale " + gui);
	}

	@Test
	void showsWhatIsLeft() throws Exception {
		var full = new StaminaRing.Look(3, 3, 99, 0, 0, 99, Double.NaN, false, false);
		var some = new StaminaRing.Look(3, 1.5, 0.15, 2.5, 1.5, 99, Double.NaN, true, true);
		var soon = new StaminaRing.Look(3, 2, 99, 0, 0, 99, 0.05, false, false);
		var now = new StaminaRing.Look(3, 2, 99, 0, 0, 99, -0.2, false, false);
		var none = new StaminaRing.Look(4, 0.3, 99, 0, 0, 0.05, Double.NaN, true, false);
		int[] f = paint(full), s = paint(some);
		assertEquals(0xFFFFFF, at(f, 60) & 0xFFFFFF, "a full charge is white");
		assertEquals(0, at(f, 120) >>> 24, "nothing between two");
		assertEquals(0xFFFFFF, at(s, 60) & 0xFFFFFF);
		assertEquals(0, at(s, 300) & 0xFFFFFF, "an empty one is black");
		int filling = at(s, 135);
		assertTrue((filling >> 16 & 255) > 200 && (filling >> 8 & 255) > 180 && (filling & 255) < 40, "one that's coming back is yellow: " + Integer.toHexString(filling));

		var sheet = new BufferedImage(W * 5, H, BufferedImage.TYPE_INT_RGB);
		var looks = new StaminaRing.Look[] {full, some, soon, now, none};
		for (int i = 0; i < looks.length; i++) {
			int[] p = paint(looks[i]);
			for (int k = 0; k < p.length; k++) {
				int a = p[k] >>> 24, out = 0;
				for (int shift = 0; shift <= 16; shift += 8) out |= ((p[k] >> shift & 255) * a + 110 * (255 - a)) / 255 << shift;
				sheet.setRGB(i * W + k % W, k / W, out);
			}
		}
		Files.createDirectories(Path.of("build"));
		ImageIO.write(sheet, "png", Path.of("build/stamina-ring.png").toFile());
	}
}
