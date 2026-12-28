package dev.deadcraft.client.hero;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * A red curtain where the border stands, in place of Minecraft's stripes: only near the player, so it isn't in the way of the view, and
 * through the fog, so nobody walks out unawares. Render thread only.
 */
public final class BorderWall {
	/** Blocks: how near it shows, and the size of its cells. */
	private static final double SEEN = 36;
	private static final int CELL = 3, COLOUR = 0xFF3A2E;
	private static boolean failed;

	private BorderWall() {}

	/** While the level collects what to draw. */
	public static void render(LevelRenderContext ctx) {
		var mc = Minecraft.getInstance();
		if (failed || mc.level == null || !ArenaProps.any()) return;
		try {
			var border = mc.level.getWorldBorder();
			var eye = mc.gameRenderer.mainCamera().position();
			double west = border.getMinX(), east = border.getMaxX(), north = border.getMinZ(), south = border.getMaxZ();
			for (double x : new double[] {west, east}) if (Math.abs(x - eye.x) < SEEN) side(ctx, true, x - eye.x, eye.z, eye.y, north, south);
			for (double z : new double[] {north, south}) if (Math.abs(z - eye.z) < SEEN) side(ctx, false, z - eye.z, eye.x, eye.y, west, east);
		} catch (Throwable t) {
			failed = true;
			HeroRenderer.LOG.error("Deadcraft: can't draw the border", t);
		}
	}

	/** One side, {@code off} blocks from the eye; {@code along} is the eye's place along it, from {@code from} to {@code to}. */
	private static void side(LevelRenderContext ctx, boolean alongZ, double off, double along, double eyeY, double from, double to) {
		double a0 = Math.max(from, Math.floor((along - SEEN) / CELL) * CELL), a1 = Math.min(to, along + SEEN);
		double y0 = Math.floor((eyeY - SEEN) / CELL) * CELL, y1 = eyeY + SEEN;
		double time = System.nanoTime() / 1e9;
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, out) -> {
			for (double a = a0; a < a1; a += CELL) {
				double b = Math.min(a1, a + CELL);
				for (double y = y0; y < y1; y += CELL) {
					double[][] corners = {{a, y}, {b, y}, {b, y + CELL}, {a, y + CELL}};
					for (double[] c : corners) {
						double s = c[0] - along, up = c[1] - eyeY, near = 1 - Math.sqrt(off * off + s * s + up * up) / SEEN;
						// Bands that climb, so it reads as a wall and not as red light.
						double strength = Math.max(0, near) * (0.7 + 0.3 * Math.sin(c[1] * 0.7 - time * 2));
						out.addVertex(pose, (float) (alongZ ? off : s), (float) up, (float) (alongZ ? s : off)).setColor((int) (170 * strength) << 24 | COLOUR);
					}
				}
			}
		});
	}
}
