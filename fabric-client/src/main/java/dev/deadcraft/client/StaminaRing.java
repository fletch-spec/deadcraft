package dev.deadcraft.client;

import dev.deadcraft.move.HeroMove;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Stamina as Deadlock shows it: a ring around the crosshair, an arc for each charge, and beside it what's been used of the air jump
 * and the air dash. Shapes (at 1080 lines), colours and timings are those of Deadlock's own layout files; where each arc begins and
 * when the ring shows are set in its code, so an even split from the top, and showing until it has been full a while, are guesses.
 */
final class StaminaRing {
	private static final float OUTER = 62.5f, WIDE = 8, BACK_OUTER = 61.5f, BACK_WIDE = 4;
	private static final int WHITE = 0xFFFFFF, FILLING = 0xFFEE00, SPENT = 0xEB592C, BLACK = 0x000000, WINDOW = 0x0091A2, USED = 0xFF410D, PIP = 0x10130D;
	/** Between two arcs, degrees: a guess. */
	private static final double GAP = 8;
	private static final float CHARGE = 0.5f, ALL = 0.8f;
	private static final double SPENT_S = 1, REFUSED_S = 0.8, SHAKE_S = 0.225, STAYS_S = 0.6, FADES_S = 0.3;
	/** The picture, at 1080 lines: the ring's middle is at (MIDDLE, MIDDLE), with room for the spent arc growing. */
	static final int MIDDLE = 82, ACROSS = 226, HIGH = 164;
	/** The signs beside the ring shrink half as much, or they couldn't be read. */
	private static final float SIGNS = 2;
	private static final Identifier ID = Identifier.fromNamespaceAndPath("deadcraft", "stamina_ring");

	/** What to draw. Times are seconds since; charges run from 0 to {@code most}. */
	record Look(int most, double stamina, double sinceSpent, double spentFrom, double spentTo, double sinceRefused, double untilDashJump, boolean airJump, boolean airDash) {}

	private static DynamicTexture picture;
	private static int[] pixels;
	private static double spentAt = -99, spentFrom, spentTo, refusedAt = -99, busyAt = -99;

	private StaminaRing() {}

	private static double now() {
		return System.nanoTime() / 1e9;
	}

	/** After each frame's steps: what they took. */
	static void moved(double before, HeroMove hero, boolean refused) {
		double now = now();
		if (hero.stamina < before - 0.2) {
			spentAt = now;
			spentFrom = before;
			spentTo = hero.stamina;
		}
		if (refused) refusedAt = now;
		if (refused || hero.stamina < hero.feel.get("stamina") || hero.airJumps() + hero.airDashes() > 0) busyAt = now;
	}

	/** Pixels to one of Deadlock's. Never so small that Minecraft's crosshair, whose arms reach 4.5 of its own pixels, covers the ring. */
	static float scale(int height, float gui, float share) {
		return Math.max(height / 1080f * share, 5.5f * gui / (OUTER - WIDE));
	}

	static void draw(GuiGraphicsExtractor g, HeroMove hero) {
		var mc = Minecraft.getInstance();
		double now = now(), idle = now - busyAt;
		float shown = (float) Math.clamp(1 - (idle - STAYS_S) / FADES_S, 0, 1);
		if (shown <= 0) return;
		var look = new Look((int) Math.round(hero.feel.get("stamina")), hero.stamina, now - spentAt, spentFrom, spentTo, now - refusedAt, hero.untilDashJump(), hero.airJumps() > 0, hero.airDashes() > 0);
		float scale = scale(mc.getWindow().getHeight(), (float) mc.getWindow().getGuiScale(), MoveSettings.RING.share());
		int w = Math.max(1, Math.round(ACROSS * scale)), h = Math.max(1, Math.round(HIGH * scale));
		if (picture == null || picture.getPixels().getWidth() != w || picture.getPixels().getHeight() != h) {
			picture = new DynamicTexture("deadcraft stamina ring", w, h, true);
			mc.getTextureManager().register(ID, picture);
			pixels = new int[w * h];
		}
		paint(look, scale, w, h, pixels);
		var image = picture.getPixels();
		for (int y = 0, i = 0; y < h; y++) for (int x = 0; x < w; x++) image.setPixel(x, y, pixels[i++]);
		picture.upload();
		// One of its pixels to one of the screen's.
		int shake = look.sinceRefused < SHAKE_S ? Math.round(2 * mc.getWindow().getHeight() / 1080f * ((int) (look.sinceRefused / 0.0375) % 2 == 0 ? 1 : -1)) : 0;
		float gui = 1f / mc.getWindow().getGuiScale();
		g.pose().pushMatrix();
		g.pose().scale(gui, gui);
		g.blit(RenderPipelines.GUI_TEXTURED, ID, Math.round(mc.getWindow().getWidth() / 2f - MIDDLE * scale) + shake, Math.round(mc.getWindow().getHeight() / 2f - MIDDLE * scale), 0, 0, w, h, w, h,
			Math.round(shown * 255) << 24 | 0xFFFFFF);
		g.pose().popMatrix();
	}

	/** Into {@code to}, as ARGB; {@code scale} pixels to one of Deadlock's. */
	static void paint(Look l, float scale, int w, int h, int[] to) {
		double span = 360.0 / l.most;
		boolean soon = l.untilDashJump <= 0.2, open = l.untilDashJump <= 0;
		float all = soon ? 1 : ALL, spentShare = (float) Math.clamp(l.sinceSpent / SPENT_S, 0, 1);
		float grown = spentShare < 0.2f ? 1 + spentShare / 0.2f * 0.15f : spentShare < 0.5f ? 1.15f + (spentShare - 0.2f) / 0.3f * 0.05f : 1.2f + (spentShare - 0.5f) / 0.5f * 0.05f;
		boolean red = l.sinceRefused < REFUSED_S;
		float redness = red ? 1 - (float) (l.sinceRefused / 0.2 % 1) : 0;
		// The colour is ten times too bright as the window opens, and settles.
		float bright = open ? 1 + 9 * (float) Math.clamp(1 + l.untilDashJump / 0.3, 0, 1) : 1;
		var c = new float[4];
		for (int y = 0, i = 0; y < h; y++) for (int x = 0; x < w; x++, i++) {
			float px = (x + 0.5f) / scale - MIDDLE, py = (y + 0.5f) / scale - MIDDLE, r = (float) Math.sqrt(px * px + py * py);
			c[0] = c[1] = c[2] = c[3] = 0;
			if (r > OUTER - 12 && r < OUTER * 1.25f + 2) {
				double turn = (Math.toDegrees(Math.atan2(px, -py)) + 360) % 360;
				int n = Math.min(l.most - 1, (int) (turn / span));
				double in = (turn - n * span - GAP / 2) / (span - GAP);  // 0 to 1 along this charge's arc
				float along = (float) (Math.toRadians(span - GAP) * r) * scale;
				float arc = edge((float) in * along) * edge((float) (1 - in) * along);
				double full = Math.clamp(l.stamina - n, 0, 1);
				over(c, mix(BLACK, SPENT, redness), arc * ring(r, BACK_OUTER, BACK_WIDE, scale));
				over(c, full >= 1 ? WHITE : FILLING, arc * (full >= 1 ? 1 : full <= 0 ? 0 : edge((float) (full - in) * along)) * ring(r, OUTER, WIDE, scale));
				c[3] *= CHARGE;
				if (soon) over(c, open ? brighter(WINDOW, bright) : WHITE, arc * ring(r, OUTER, open ? 10 : 10 * (float) (1 - l.untilDashJump / 0.2), scale));
				if (spentShare < 1) {
					double at = n + Math.clamp(in, 0, 1);
					if (at >= l.spentTo && at <= l.spentFrom) over(c, SPENT, (1 - spentShare) * arc * ring(r, OUTER * grown, WIDE * grown, scale));
				}
			}
			for (int k = 0; k < c.length - 1; k++) c[k] = Math.min(1, c[k]);
			c[3] *= all;
			if (px > 72) {
				if (l.airJump) used(c, (px - 86) / SIGNS, py / SIGNS + 8, true, scale * SIGNS);
				if (l.airDash) used(c, (px - 86) / SIGNS, py / SIGNS - 8, false, scale * SIGNS);
			}
			to[i] = Math.round(c[3] * 255) << 24 | Math.round(c[0] * 255) << 16 | Math.round(c[1] * 255) << 8 | Math.round(c[2] * 255);
		}
	}

	/** A row for a move that's used up: its sign (two chevrons, ours) and a pip, both red. */
	private static void used(float[] c, float x, float y, boolean up, float scale) {
		float a = up ? x : y, b = up ? -y : x, far = 99;
		for (int k = 0; k < 2; k++) {
			// A chevron: two strokes from its tip, back and out.
			float tip = 5 - k * 6, back = tip - b, out = Math.abs(a);
			float t = Math.clamp((back + out) / 2, 0, 6);
			far = Math.min(far, (float) Math.hypot(back - t, out - t));
		}
		over(c, USED, edge((1.1f - far) * scale + 0.5f));
		float r = (float) Math.hypot(x - 18, y);
		over(c, PIP, 0.6f * edge((4 - r) * scale + 0.5f));
		over(c, USED, ring(r, 4, 1, scale));
	}

	private static float ring(float r, float outer, float wide, float scale) {
		return edge((outer - r) * scale + 0.5f) * edge((r - outer + wide) * scale + 0.5f);
	}

	/** How much of a pixel this far (in pixels) inside an edge is covered. */
	private static float edge(float inside) {
		return Math.clamp(inside, 0, 1);
	}

	private static int mix(int a, int b, float share) {
		int out = 0;
		for (int s = 0; s <= 16; s += 8) out |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * share) << s;
		return out;
	}

	private static int brighter(int colour, float by) {
		int out = 0;
		for (int s = 0; s <= 16; s += 8) out |= Math.min(255, Math.round((colour >> s & 255) * by)) << s;
		return out;
	}

	/** {@code colour} over what's in {@code c} (red, green, blue, cover). */
	private static void over(float[] c, int colour, float cover) {
		if (cover <= 0) return;
		float under = c[3] * (1 - cover), sum = cover + under;
		for (int k = 0; k < 3; k++) c[k] = ((colour >> 16 - 8 * k & 255) / 255f * cover + c[k] * under) / sum;
		c[3] = sum;
	}
}
