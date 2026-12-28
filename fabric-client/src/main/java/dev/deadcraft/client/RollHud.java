package dev.deadcraft.client;

import dev.deadcraft.client.hero.ArenaProps;
import dev.deadcraft.client.hero.RollArt;
import dev.deadcraft.net.Payloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Deadlock's Street Brawl roll: the cylinder turns a chamber for each of three things, and one is
 * picked with 1, 2 or 3. The player can still move and look round. Also the needle for a machine's last hit.
 * Sizes and times are from citadel_item_draft_panel.vcss, for a screen 1080 high.
 */
final class RollHud {
	private static final float FIRST = 0.2f, BETWEEN = 0.4f, REVEAL = 0.4f, LEAVE = 0.8f;
	private static final int WHEEL = 3500, WHEEL_DOWN = 380, RING = 400, ICON = 140, APART = 420, ROW = -60, LINE = 27;
	private static final int ENHANCED = 0xFFE39BFF, PLAIN = 0xFFF0E6D2;

	private static Payloads.Offer offer;
	private static long start, hurryFrom, hurryUntil, pickedAt;
	private static int clicked, picked = -1;

	private RollHud() {}

	static void open(Payloads.Offer now) {
		offer = now;
		start = System.nanoTime();
		hurryFrom = hurryUntil = pickedAt = 0;
		clicked = 0;
		picked = -1;
		sound(SoundEvents.CROSSBOW_LOADING_START, 0.8f);
	}

	static void hurry(Payloads.Hurry now) {
		if (offer == null || now.id() != offer.id()) return;
		hurryFrom = System.nanoTime();
		hurryUntil = hurryFrom + now.ticks() * 50_000_000L;
	}

	static void picked(Payloads.Picked now) {
		if (offer == null || now.id() != offer.id()) return;
		if (now.index() < 0) {
			offer = null;
			return;
		}
		picked = now.index();
		pickedAt = System.nanoTime();
		sound(offer.choices().get(picked).enhanced() ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP, 1);
	}

	static void clear() {
		offer = null;
	}

	/** Whether 1 to 3 pick now. */
	static boolean picking() {
		return offer != null && pickedAt == 0;
	}

	/** Before Minecraft reads its keys, so 1 to 3 pick and don't change what's held. */
	static void keys(Minecraft mc) {
		if (offer == null || pickedAt != 0 || mc.gui.screen() != null) return;
		for (int i = 0; i < offer.choices().size(); i++) {
			boolean pressed = false;
			while (mc.options.keyHotbarSlots[i].consumeClick()) pressed = true;
			if (pressed && seconds() >= FIRST + i * BETWEEN) ClientPlayNetworking.send(new Payloads.Pick(offer.id(), i));
		}
	}

	private static float seconds() {
		return (System.nanoTime() - start) / 1e9f;
	}

	private static void sound(Holder<SoundEvent> sound, float pitch) {
		sound(sound.value(), pitch);
	}

	private static void sound(SoundEvent sound, float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 0.8f));
	}

	static void draw(GuiGraphicsExtractor g) {
		needle(g);
		if (offer == null) return;
		float t = seconds(), leaving = pickedAt == 0 ? 0 : (System.nanoTime() - pickedAt) / 1e9f / LEAVE;
		if (leaving >= 1) {
			offer = null;
			return;
		}
		int n = offer.choices().size();
		while (clicked < n && t >= FIRST + clicked * BETWEEN) {
			sound(clicked == n - 1 ? SoundEvents.CROSSBOW_LOADING_END : SoundEvents.CROSSBOW_LOADING_MIDDLE, 1 + clicked * 0.1f);
			clicked++;
		}
		float s = g.guiHeight() / 1080f, fade = Math.min(1, t / 0.2f) * (1 - leaving);
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;

		// A chamber (60 degrees) for each thing, each turn easing out as it clicks home.
		float turn = 0, speed = 0;
		for (int i = 0; i < n; i++) {
			float p = Math.clamp((t - FIRST - i * BETWEEN + BETWEEN) / BETWEEN, 0f, 1f);
			turn += 60 * (1 - (1 - p) * (1 - p) * (1 - p));
			if (p > 0 && p < 0.6f) speed = 1;
		}
		float wheel = WHEEL * s, wy = cy + WHEEL_DOWN * s;
		picture(g, "wheel_outer", cx, wy, wheel, -turn / 3 - t * 2, 0.35f * fade, 0xFFFFFF);
		picture(g, speed > 0 ? "wheel_blurred" : "wheel_inner", cx, wy, wheel, turn, 0.75f * fade, 0xFFFFFF);
		picture(g, "wheel_centre", cx, wy, wheel, 0, 0.6f * fade, 0xFFFFFF);

		var font = Minecraft.getInstance().font;
		text(g, offer.title(), cx, cy + (ROW - RING / 2f - 40) * s, 44 * s, alpha(offer.choices().getFirst().enhanced() ? ENHANCED : PLAIN, fade));
		for (int i = 0; i < n; i++) {
			float p = (t - FIRST - i * BETWEEN) / REVEAL;
			if (p <= 0) continue;
			var choice = offer.choices().get(i);
			boolean mine = picked == i;
			// itemReveal: half size, a little past full, then settle. itemSelect: a jump.
			float size = p < 0.4f ? 0.5f + 0.6f * (p / 0.4f) : p < 1 ? 1.1f - 0.1f * (p - 0.4f) / 0.6f : 1;
			if (mine) size *= 1 + 0.3f * (1 - leaving);
			float show = Math.min(1, p / 0.4f) * (picked < 0 ? 1 : mine ? Math.min(1, 2 * (1 - leaving)) : Math.max(0, 1 - 4 * leaving));
			if (show <= 0.02f) continue;
			float x = cx + (i - (n - 1) / 2f) * APART * s, y = cy + ROW * s;
			picture(g, "ring", x, y, RING * s * size, 0, show, 0xFFFFFF);
			if (choice.enhanced()) picture(g, "ring_rare", x, y, RING * s * size * 1.05f, t * 12, show, ENHANCED & 0xFFFFFF);
			if (RollArt.get("ring") == null) g.fill((int) (x - 150 * s), (int) (y - 150 * s), (int) (x + 150 * s), (int) (y + 150 * s), alpha(0xFF201828, show * 0.8f));

			float icon = ICON * s * size / 16;
			g.pose().pushMatrix();
			g.pose().translate(x, y - 25 * s);
			g.pose().scale(icon, icon);
			var art = RollArt.item(choice.icon());
			if (art == null) g.item(choice.icon(), -8, -8);
			else {
				g.fill(-9, -9, 9, 9, alpha(choice.enhanced() ? ENHANCED : 0xFF201828, show));
				g.blit(RenderPipelines.GUI_TEXTURED, art, -8, -8, 0, 0, 16, 16, 16, 16, alpha(0xFFFFFFFF, show));
			}
			g.pose().popMatrix();
			text(g, choice.name(), x, y + 62 * s, 32 * s, alpha(choice.enhanced() ? ENHANCED : PLAIN, show));
			if (choice.enhanced()) text(g, "ENHANCED", x, y + 98 * s, 24 * s, alpha(ENHANCED, show));
			if (picked < 0) text(g, "[" + (i + 1) + "]", x, y + (choice.enhanced() ? 128 : 104) * s, 36 * s, alpha(0xFFFFFFFF, show));
			// What it does, under the ring.
			var lore = choice.icon().get(net.minecraft.core.component.DataComponents.LORE);
			float line = y + 212 * s;
			if (lore != null) for (var each : lore.lines()) {
				var colour = each.getStyle().getColor();
				text(g, each.getString(), x, line, 24 * s, alpha(colour == null ? PLAIN : colour.getValue(), show));
				line += LINE * s;
			}
		}
		if (hurryUntil != 0 && picked < 0) {
			float left = Math.clamp((hurryUntil - System.nanoTime()) / (float) (hurryUntil - hurryFrom), 0f, 1f);
			int w = (int) (300 * s), y = (int) (cy + (ROW + 430) * s), h = Math.max(2, (int) (12 * s));
			text(g, "Under attack: pick now", cx, y - 34 * s, 28 * s, 0xFFFF6A5A);
			g.fill(cx - w, y, cx + w, y + h, 0xA0000000);
			g.fill(cx - w, y, (int) (cx - w + 2 * w * left), y + h, 0xFFFF6A5A);
		}
	}

	/** Deadlock's pictures over the vanilla things that stand for its items in the hotbar; and beside it all nine, and what armour they wear. */
	static void hotbar(GuiGraphicsExtractor g) {
		var player = Minecraft.getInstance().player;
		if (player == null || player.isSpectator()) return;
		if (FightHud.on()) worn(g, player);
		for (int i = 0; i < 9; i++) {
			var stack = player.getInventory().getItem(i);
			var art = stack.isEmpty() ? null : RollArt.item(stack);
			if (art == null) continue;
			int x = g.guiWidth() / 2 - 88 + i * 20, y = g.guiHeight() - 19;
			if (RollArt.enhanced(stack)) g.fill(x - 1, y - 1, x + 17, y + 17, ENHANCED);
			g.blit(RenderPipelines.GUI_TEXTURED, art, x, y, 0, 0, 16, 16, 16, 16, 0xFFFFFFFF);
		}
	}

	private static void worn(GuiGraphicsExtractor g, net.minecraft.world.entity.player.Player player) {
		var bag = player.getInventory();
		int n = 0, y = g.guiHeight() - 3 * CELL - 1, right = g.guiWidth() / 2 + 91 + 6, left = g.guiWidth() / 2 - 91 - 29 - 6 - 2 * CELL;
		for (int i = 0; i < bag.getNonEquipmentItems().size() && n < 9; i++) if (RollArt.isItem(bag.getItem(i))) cell(g, bag.getItem(i), right + n % 3 * CELL, y + n++ / 3 * CELL);
		for (; n < 9; n++) cell(g, net.minecraft.world.item.ItemStack.EMPTY, right + n % 3 * CELL, y + n / 3 * CELL);
		var armour = new net.minecraft.world.entity.EquipmentSlot[] {net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET};
		for (int i = 0; i < 4; i++) cell(g, player.getItemBySlot(armour[i]), left + i % 2 * CELL, y + CELL + i / 2 * CELL);
		var weapon = player.getOffhandItem();
		if (!weapon.is(net.minecraft.world.item.Items.BOW) && !weapon.is(net.minecraft.world.item.Items.CROSSBOW)) return;
		int arrows = 0;
		for (int i = 0; i < bag.getContainerSize(); i++) if (bag.getItem(i).is(net.minecraft.world.item.Items.ARROW)) arrows += bag.getItem(i).getCount();
		text(g, arrows + (arrows == 1 ? " arrow" : " arrows"), g.guiWidth() / 2f - 91 - 18, g.guiHeight() - 31, 6, arrows == 0 ? 0xFFE8503A : 0xFFFFFFFF);
	}

	/** Of the small grids, pixels. */
	private static final int CELL = 13;

	private static void cell(GuiGraphicsExtractor g, net.minecraft.world.item.ItemStack stack, int x, int y) {
		g.fill(x, y, x + CELL - 1, y + CELL - 1, 0xA0101318);
		if (stack.isEmpty()) return;
		var art = RollArt.item(stack);
		if (art != null) {
			if (RollArt.enhanced(stack)) g.fill(x, y, x + CELL - 1, y + CELL - 1, ENHANCED);
			g.blit(RenderPipelines.GUI_TEXTURED, art, x + 1, y + 1, 0, 0, CELL - 3, CELL - 3, CELL - 3, CELL - 3, 0xFFFFFFFF);
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale((CELL - 1) / 16f, (CELL - 1) / 16f);
		g.item(stack, 0, 0);
		g.pose().popMatrix();
	}

	/** Under the crosshair: hit when the needle is in the bright part. */
	private static void needle(GuiGraphicsExtractor g) {
		var needle = ArenaProps.needle();
		if (needle == null) return;
		int w = 91, x = g.guiWidth() / 2 - w, y = g.guiHeight() / 2 + 18;
		boolean in = needle.at() >= needle.from() && needle.at() <= needle.to();
		g.fill(x - 1, y - 1, x + 2 * w + 1, y + 9, 0xC0000000);
		g.fill(x + (int) (2 * w * needle.from()), y, x + (int) (2 * w * needle.to()), y + 8, in ? 0xFFFFF3A0 : 0xFFE0A030);
		int at = x + (int) (2 * w * needle.at());
		g.fill(at - 1, y - 3, at + 1, y + 11, 0xFFFFFFFF);
		text(g, "Hit in the light", g.guiWidth() / 2f, y + 13, 9, 0xFFFFE8B0);
	}

	private static int alpha(int argb, float a) {
		return Math.clamp((int) (255 * a), 5, 255) << 24 | argb & 0xFFFFFF;
	}

	/** Centred on x, {@code height} tall. */
	private static void text(GuiGraphicsExtractor g, String text, float x, float y, float height, int argb) {
		var font = Minecraft.getInstance().font;
		float scale = height / font.lineHeight;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.text(font, text, -font.width(text) / 2, 0, argb);
		g.pose().popMatrix();
	}

	private static void picture(GuiGraphicsExtractor g, String name, float x, float y, float size, float degrees, float a, int rgb) {
		var id = RollArt.get(name);
		if (id == null || a <= 0.02f) return;
		int whole = 256;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().rotate((float) Math.toRadians(degrees));
		g.pose().scale(size / whole, size / whole);
		g.blit(RenderPipelines.GUI_TEXTURED, id, -whole / 2, -whole / 2, 0, 0, whole, whole, whole, whole, alpha(rgb, a));
		g.pose().popMatrix();
	}
}
