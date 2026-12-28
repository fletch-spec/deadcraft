package dev.deadcraft.client;

import dev.deadcraft.net.Payloads;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** {@link Marks} on the screen, through walls and with how far it is, at its edge for those behind; light standing over the urn and its drop-off; and health over creatures that have been hurt. */
final class MarkHud {
	private static final int URN = 0xFF4CFFC8, DROPOFF = 0xFFFFC23C, BOSS = 0xFFE07AFF, BACK = 0xB0101318, WHITE = 0xFFFFFFFF, FOE = 0xFFE05A4A;
	/** A boss this near has its bar and needs no mark. Creatures' health shows this near. Blocks. */
	private static final double BOSS_THERE = 24, HURT_SEEN = 32;
	private static final double BEAM_HIGH = 48, BEAM_WIDE = 0.35;
	private static final Map<String, Item> BOSSES = Map.of("The Illager Captain", Items.CROSSBOW, "The Warden", Items.SCULK_SHRIEKER, "The Wither", Items.WITHER_SKELETON_SKULL, "The Ender Dragon", Items.DRAGON_HEAD);
	/** Where marks have been put in this picture. */
	private static final java.util.List<int[]> DRAWN = new java.util.ArrayList<>();
	private static boolean failed;

	private MarkHud() {}

	static void draw(GuiGraphicsExtractor g) {
		var mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		creatures(g, mc);
		DRAWN.clear();
		for (var m : Marks.now()) {
			// On one's own back it needs no telling where.
			if (m.entity() == mc.player.getId()) continue;
			var at = Marks.at(m);
			double far = at.distanceTo(mc.player.getEyePosition());
			boolean boss = m.kind().equals("boss");
			if (boss && far < BOSS_THERE) continue;
			mark(g, mc, m, at.add(0, m.entity() >= 0 && !boss ? 1.6 : 0, 0), far);
		}
	}

	private static void mark(GuiGraphicsExtractor g, Minecraft mc, Payloads.Mark m, Vec3 at, double far) {
		int colour = colour(m), w = g.guiWidth(), h = g.guiHeight();
		var camera = mc.gameRenderer.mainCamera();
		var to = at.subtract(camera.position());
		var f = camera.forwardVector();
		var on = to.dot(new Vec3(f.x(), f.y(), f.z())) < 0.2 ? null : mc.gameRenderer.projectPointToScreen(at);
		// Clear of the bars above, and of health, abilities and the hotbar below.
		double left = 26, right = w - 26, top = Math.min(44, h * 0.2), bottom = h - Math.min(84, h * 0.32);
		double x = on == null ? 0 : (on.x + 1) / 2 * w, y = on == null ? 0 : (1 - on.y) / 2 * h;
		boolean edge = on == null || x < left || x > right || y < top || y > bottom;
		if (edge) {
			// Which way to turn: to the side it's on, as seen from the middle.
			var l = camera.leftVector();
			var u = camera.upVector();
			double dx = -to.dot(new Vec3(l.x(), l.y(), l.z())), dy = -to.dot(new Vec3(u.x(), u.y(), u.z()));
			// Behind them only left or right helps.
			if (on == null) dy = Math.abs(dx) * 0.2;
			double cx = w / 2.0, cy = (top + bottom) / 2, k = Math.min(Math.abs(dx) < 1e-6 ? 1e9 : (right - left) / 2 / Math.abs(dx), Math.abs(dy) < 1e-6 ? 1e9 : (bottom - top) / 2 / Math.abs(dy));
			x = cx + dx * k;
			y = cy + dy * k;
		}
		// Not on the ammunition either.
		if (x > w - 100) y = Math.min(y, h - 101);
		int ix = (int) Math.round(x), iy = (int) Math.round(y);
		// Two at one place, as the last circle and its boss: one under the other, or both could not be read.
		for (int i = 0; i < DRAWN.size(); i++) if (Math.abs(DRAWN.get(i)[0] - ix) < 50 && Math.abs(DRAWN.get(i)[1] - iy) < 38 && iy + 38 < bottom + 26) {
			iy = DRAWN.get(i)[1] + 38;
			i = -1;
		}
		DRAWN.add(new int[] {ix, iy});
		g.fill(ix - 9, iy - 9, ix + 9, iy + 9, colour);
		g.fill(ix - 8, iy - 8, ix + 8, iy + 8, 0xFF000000 | BACK);
		g.fakeItem(new ItemStack(icon(m)), ix - 8, iy - 8);
		String text = m.text(), away = Math.round(far) + " m";
		label(g, mc, text, ix, iy + 11, colour);
		label(g, mc, away, ix, iy + 19, WHITE);
	}

	private static void label(GuiGraphicsExtractor g, Minecraft mc, String text, int x, int y, int colour) {
		float size = 0.75f, wide = mc.font.width(text) * size;
		g.pose().pushMatrix();
		g.pose().translate(Math.clamp(x - wide / 2, 2, Math.max(2, g.guiWidth() - wide - 2)), y);
		g.pose().scale(size, size);
		g.fill(-2, -1, mc.font.width(text) + 1, 9, 0x70101318);
		g.text(mc.font, text, 0, 0, colour, true);
		g.pose().popMatrix();
	}

	private static int colour(Payloads.Mark m) {
		return switch (m.kind()) {
			case "urn" -> URN;
			case "dropoff" -> DROPOFF;
			case "boss" -> BOSS;
			default -> WHITE;
		};
	}

	private static Item icon(Payloads.Mark m) {
		return switch (m.kind()) {
			case "urn" -> Items.DECORATED_POT;
			case "dropoff" -> Items.LODESTONE;
			case "boss" -> BOSSES.getOrDefault(m.text(), Items.WITHER_SKELETON_SKULL);
			default -> Items.MAP;
		};
	}

	/** Those that have lost some and can be seen; bosses have a bar of their own. */
	private static void creatures(GuiGraphicsExtractor g, Minecraft mc) {
		var eye = mc.player.getEyePosition();
		for (var e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(HURT_SEEN), e -> e instanceof Enemy && e instanceof LivingEntity)) {
			var c = (LivingEntity) e;
			double far = c.distanceTo(mc.player);
			if (!c.isAlive() || c.getHealth() >= c.getMaxHealth() || far > HURT_SEEN || Marks.now().stream().anyMatch(m -> m.entity() == c.getId() || c.getVehicle() != null && m.entity() == c.getVehicle().getId()) || !mc.player.hasLineOfSight(c)) continue;
			var at = FightHud.onScreen(g, mc, c.position().add(0, c.getBbHeight() + 0.35, 0));
			if (at == null) continue;
			int wide = far < 12 ? 32 : 22;
			FightHud.bar(g, (int) at.x - wide / 2, (int) at.y, wide, 2, Math.clamp(c.getHealth() / c.getMaxHealth(), 0f, 1f), 0, FOE);
		}
	}

	/** Light standing over the urn, unless somebody has it, and over where it's to be brought: seen from afar through the night and its fog, but not through walls. */
	static void beams(LevelRenderContext ctx) {
		var mc = Minecraft.getInstance();
		if (failed || mc.level == null || Marks.now().isEmpty()) return;
		try {
			var eye = mc.gameRenderer.mainCamera().position();
			for (var m : Marks.now()) if (m.entity() < 0 && !m.kind().equals("boss")) beam(ctx, new Vec3(m.x(), m.y() - 0.8, m.z()).subtract(eye), colour(m));
		} catch (Throwable t) {
			failed = true;
			Follow.LOG.error("Deadcraft: can't draw the light over the urn", t);
		}
	}

	private static void beam(LevelRenderContext ctx, Vec3 at, int colour) {
		// Two sheets across one another, wider the further off, so it never gets too thin to see.
		double wide = BEAM_WIDE * Math.max(1, at.horizontalDistance() / 30), pulse = 0.85 + 0.15 * Math.sin(System.nanoTime() / 4e8);
		int strong = (int) (150 * pulse) << 24 | colour & 0xFFFFFF, none = colour & 0xFFFFFF;
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, out) -> {
			for (int i = 0; i < 2; i++) for (int s = -1; s <= 1; s += 2) {
				float x = (float) (i == 0 ? wide * s : 0), z = (float) (i == 0 ? 0 : wide * s), ax = (float) at.x, ay = (float) at.y, az = (float) at.z;
				// Bright in the middle, nothing at the sides and at the top.
				out.addVertex(pose, ax, ay, az).setColor(strong);
				out.addVertex(pose, ax + x, ay, az + z).setColor(none);
				out.addVertex(pose, ax + x, ay + (float) BEAM_HIGH, az + z).setColor(none);
				out.addVertex(pose, ax, ay + (float) BEAM_HIGH, az).setColor(none);
			}
		});
	}
}
