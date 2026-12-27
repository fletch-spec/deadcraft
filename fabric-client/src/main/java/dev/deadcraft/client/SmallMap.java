package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.deadcraft.client.hero.ArenaProps;
import dev.deadcraft.net.Payloads;
import java.util.ArrayList;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * The map from above ({@link Payloads.Ground}): the streets around the player in the top left corner, and all of it, with names, while its key is held.
 * North is up. One picture made when it arrives; a frame only draws it and a few marks. Other players aren't on it.
 */
final class SmallMap {
	private static final Identifier PICTURE = Identifier.fromNamespaceAndPath("deadcraft", "small_map");
	private static final KeyMapping KEY = new KeyMapping("key.deadcraft.map", InputConstants.KEY_M, KeyMapping.Category.GAMEPLAY);
	private static final int BACK = 0xE0101318, FRAME = 0xFF5A5046, NAME = 0xFFE8DCC0, BORDER = 0xFFFF3A2E, ME = 0xFFFFFFFF;
	/** Blocks across the small one, and how far off the map someone may be and still see it (the lobby is outside). */
	private static final int AROUND = 150, OFF = 120;

	private static Payloads.Ground ground = Payloads.Ground.NONE;

	private SmallMap() {}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		// Over the chat.
		HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("deadcraft", "map"), (g, delta) -> draw(g));
	}

	static void set(Payloads.Ground now) {
		clear();
		if (now.wide() == 0 || now.deep() == 0) return;
		var image = new NativeImage(now.wide(), now.deep(), false);
		for (int i = 0; i < now.colours().length; i++) image.setPixel(i % now.wide(), i / now.wide(), now.colours()[i] == 0 ? 0 : 0xFF000000 | now.colours()[i]);
		Minecraft.getInstance().getTextureManager().register(PICTURE, new DynamicTexture(() -> "deadcraft map", image));
		ground = now;
	}

	static void clear() {
		if (ground.wide() > 0) Minecraft.getInstance().getTextureManager().release(PICTURE);
		ground = Payloads.Ground.NONE;
	}

	/** What the key is called on this keyboard. */
	static String key() {
		return KEY.getTranslatedKeyMessage().getString();
	}

	private static void draw(GuiGraphicsExtractor g) {
		var mc = Minecraft.getInstance();
		if (ground.wide() == 0 || mc.player == null || mc.debugEntries.isOverlayVisible()) return;
		double x = mc.player.getX() - ground.x(), z = mc.player.getZ() - ground.z();
		if (x < -OFF || z < -OFF || x > ground.wide() + OFF || z > ground.deep() + OFF) return;
		if (KEY.isDown()) {
			// Under the boss bar.
			int size = Math.min(g.guiWidth() - 12, g.guiHeight() - 42), wide = ground.wide() >= ground.deep() ? size : size * ground.wide() / ground.deep(), deep = size * ground.deep() / Math.max(ground.wide(), ground.deep());
			new View(g, (g.guiWidth() - wide) / 2, 36, wide, deep, 0, 0, (double) wide / ground.wide()).draw(mc, true);
			return;
		}
		// The boss bar in the middle is 182 wide; a narrow screen has little beside it.
		int size = Math.min(Math.clamp(g.guiHeight() * 26 / 100, 52, 120), (g.guiWidth() - 182) / 2 - 8);
		int across = Math.min(AROUND, Math.min(ground.wide(), ground.deep()));
		new View(g, 5, HeroMovement.talks() ? 62 : 5, size, size, Math.clamp(x - across / 2.0, 0, ground.wide() - across), Math.clamp(z - across / 2.0, 0, ground.deep() - across), (double) size / across).draw(mc, false);
	}

	/** Part of the map in a box of the screen: from {@code fromX}, {@code fromZ} on it, {@code scale} pixels to a block. */
	private record View(GuiGraphicsExtractor g, int left, int top, int wide, int deep, double fromX, double fromZ, double scale) {
		private float x(double worldX) {
			return (float) (left + (worldX - ground.x() - fromX) * scale);
		}

		private float y(double worldZ) {
			return (float) (top + (worldZ - ground.z() - fromZ) * scale);
		}

		void draw(Minecraft mc, boolean all) {
			var font = mc.font;
			var me = mc.player;
			g.fill(left - 2, top - 2, left + wide + 2, top + deep + 2, FRAME);
			g.fill(left - 1, top - 1, left + wide + 1, top + deep + 1, BACK);
			g.enableScissor(left, top, left + wide, top + deep);
			g.pose().pushMatrix();
			g.pose().translate((float) (left - fromX * scale), (float) (top - fromZ * scale));
			g.pose().scale((float) scale, (float) scale);
			g.blit(RenderPipelines.GUI_TEXTURED, PICTURE, 0, 0, 0, 0, ground.wide(), ground.deep(), ground.wide(), ground.deep());
			g.pose().popMatrix();
			border(mc);
			g.disableScissor();
			if (all) names(mc);
			for (var m : Marks.now()) mark(mc, m, all);
			arrow(Math.clamp(x(me.getX()), left, left + wide), Math.clamp(y(me.getZ()), top, top + deep), me.getYRot(), all ? 1.3f : 1);
			var here = district(me.getX(), me.getY(), me.getZ());
			if (all) {
				g.centeredText(font, here == null ? "Map" : here.name(), left + wide / 2, top - 13, NAME);
			} else {
				if (here != null) small(font, here.name(), left + wide / 2f, top + deep + 4, wide, NAME);
			}
		}

		/** Outside it is red; only while a match is on, when it's what matters. */
		private void border(Minecraft mc) {
			if (!ArenaProps.any()) return;
			var b = mc.level.getWorldBorder();
			int x0 = edge(x(b.getMinX()), left, wide), x1 = edge(x(b.getMaxX()), left, wide), y0 = edge(y(b.getMinZ()), top, deep), y1 = edge(y(b.getMaxZ()), top, deep);
			int shade = 0x60C02018;
			g.fill(left, top, left + wide, y0, shade);
			g.fill(left, y1, left + wide, top + deep, shade);
			g.fill(left, y0, x0, y1, shade);
			g.fill(x1, y0, left + wide, y1, shade);
			g.fill(x0 - 1, y0 - 1, x1 + 1, y0, BORDER);
			g.fill(x0 - 1, y1, x1 + 1, y1 + 1, BORDER);
			g.fill(x0 - 1, y0, x0, y1, BORDER);
			g.fill(x1, y0, x1 + 1, y1, BORDER);
		}

		private static int edge(float at, int from, int size) {
			return (int) Math.clamp(at, from - 2, from + size + 2);
		}

		/** The districts'; where two are on top of one another, the upper one's. */
		private void names(Minecraft mc) {
			var taken = new ArrayList<int[]>();
			// On a small screen they'd be in each other's way.
			float s = Math.clamp(wide / 380f, 0.5f, 1);
			var upperFirst = ground.names().stream().sorted((a, b) -> b.y() - a.y()).toList();
			for (var n : upperFirst) {
				int w = Math.round(mc.font.width(n.name()) * s), cx = (int) Math.clamp(x(n.x()), left + w / 2 + 2, left + wide - w / 2 - 2), cy = (int) y(n.z());
				if (taken.stream().anyMatch(t -> Math.abs(t[0] - cx) < (t[2] + w) / 2 && Math.abs(t[1] - cy) < 10 * s)) continue;
				taken.add(new int[] {cx, cy, w});
				g.pose().pushMatrix();
				g.pose().translate(cx, cy);
				g.pose().scale(s, s);
				int half = mc.font.width(n.name()) / 2 + 2;
				g.fill(-half, -5, half, 6, 0x90101318);
				g.centeredText(mc.font, n.name(), 0, -4, NAME);
				g.pose().popMatrix();
			}
		}

		/** A small diamond, at the map's edge if it's further off. */
		private void mark(Minecraft mc, Payloads.Mark m, boolean all) {
			var at = Marks.at(m);
			float x = Math.clamp(x(at.x), left + 2, left + wide - 2), y = Math.clamp(y(at.z), top + 2, top + deep - 2);
			int colour = switch (m.kind()) {
				case "urn" -> 0xFF7FE8D8;
				case "dropoff" -> 0xFFFFC23C;
				case "boss" -> 0xFFE8503A;
				default -> 0xFFD0C8E8;
			};
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			g.pose().rotate((float) (Math.PI / 4));
			int r = all ? 4 : 2;
			g.fill(-r - 1, -r - 1, r + 1, r + 1, 0xFF101318);
			g.fill(-r, -r, r, r, colour);
			g.pose().popMatrix();
			if (all && !m.text().isEmpty()) small(mc.font, m.text(), x, y + 7, 200, colour);
		}

		/** The player, pointing where they look: north, up, is a turn of 180. */
		private void arrow(float x, float y, float yaw, float size) {
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			g.pose().rotate((float) Math.toRadians(yaw + 180));
			g.pose().scale(size * 0.5f, size * 0.5f);
			for (int i = 0; i < 12; i++) g.fill(-i / 2 - 2, i - 8, i / 2 + 2, i - 7, 0xFF101318);
			g.fill(-8, 4, 8, 6, 0xFF101318);
			for (int i = 0; i < 10; i++) g.fill(-i / 2 - 1, i - 6, i / 2 + 1, i - 5, ME);
			g.pose().popMatrix();
		}

		/** Smaller than usual, and smaller still where it wouldn't fit. */
		private void small(net.minecraft.client.gui.Font font, String text, float x, float y, int most, int colour) {
			float s = Math.min(0.75f, (float) most / font.width(text));
			g.pose().pushMatrix();
			g.pose().translate(x - font.width(text) * s / 2, y);
			g.pose().scale(s, s);
			g.text(font, text, 0, 0, colour, true);
			g.pose().popMatrix();
		}
	}

	/** Whose part of the map that is: the nearest for its size, and rather one on the same level. */
	private static Payloads.Named district(double x, double y, double z) {
		Payloads.Named best = null;
		double least = 3;
		for (var n : ground.names()) {
			double far = Math.hypot(n.x() - x, n.z() - z) / Math.max(1, n.radius()) + Math.abs(n.y() - y) / 24;
			if (far < least) {
				least = far;
				best = n;
			}
		}
		return best;
	}
}
