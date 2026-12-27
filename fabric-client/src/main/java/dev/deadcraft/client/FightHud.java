package dev.deadcraft.client;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.net.Payloads;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** A hero's screen: health, level and souls where Minecraft has hearts and experience; ammunition and abilities; what hits and what hurts. */
final class FightHud {
	private static final int BACK = 0xA0101318, WHITE = 0xFFFFFFFF, DIM = 0xFF8A9099, HEALTH = 0xFF58D68A, HURT = 0xFFE8503A, LOST = 0xFFFFFFFF, SOULS = 0xFF7FE8D8, HEAD = 0xFFFFC23C, FOE = 0xFFE05A4A;
	private static final int WIDE = 182, HIGH = 9, SLOT = 18;
	/** What the bar still shows of what was just lost, as a share, and when it was last drawn. */
	private static double trail = 1, drawnAt;

	private FightHud() {}

	static void register() {
		for (var id : new Identifier[] {VanillaHudElements.HEALTH_BAR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL})
			HudElementRegistry.replaceElement(id, old -> (g, delta) -> {
				if (!on()) old.extractRenderState(g, delta);
			});
		// The level stands where the newest line of chat would.
		HudElementRegistry.replaceElement(VanillaHudElements.CHAT, old -> (g, delta) -> {
			g.pose().pushMatrix();
			if (on()) g.pose().translate(0, -12);
			old.extractRenderState(g, delta);
			g.pose().popMatrix();
		});
		HudElementRegistry.attachElementBefore(VanillaHudElements.HOTBAR, Identifier.fromNamespaceAndPath("deadcraft", "fight"), (g, delta) -> draw(g));
	}

	/** Whether the player is a hero here, with a hero's health. */
	static boolean on() {
		var p = Minecraft.getInstance().player;
		return p != null && !p.isSpectator() && !p.isCreative() && HeroMovement.steered() && Fights.vitals(p.getId()) != null;
	}

	private static void draw(GuiGraphicsExtractor g) {
		var mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		others(g, mc);
		numbers(g, mc);
		if (!on()) return;
		health(g, mc, Fights.vitals(mc.player.getId()));
		harms(g, mc);
		cross(g);
		var fighter = HeroMovement.fighter();
		if (fighter != null) hands(g, mc, fighter);
	}

	private static void health(GuiGraphicsExtractor g, Minecraft mc, Payloads.Vitals v) {
		int x = g.guiWidth() / 2 - WIDE / 2, y = g.guiHeight() - 35;
		double share = Math.clamp(v.health() / Math.max(1, v.most()), 0, 1), now = Fights.now(), dt = Math.min(0.1, now - drawnAt);
		drawnAt = now;
		trail = trail < share ? share : Math.max(share, trail - dt * 0.5);
		bar(g, x, y, WIDE, HIGH, share, trail, share < 0.3 ? HURT : HEALTH);
		String text = Math.round(Math.ceil(v.health())) + " / " + Math.round(v.most());
		g.text(mc.font, text, x + WIDE / 2 - mc.font.width(text) / 2, y + 1, WHITE, true);
		int next = Arms.souls(v.level() + 1);
		String level = "Level " + v.level(), souls = next < 0 ? v.souls() + " souls" : v.souls() + " / " + next + " souls";
		g.text(mc.font, level, x, y - 10, WHITE, true);
		g.text(mc.font, souls, x + WIDE - mc.font.width(souls), y - 10, SOULS, true);
	}

	private static void bar(GuiGraphicsExtractor g, int x, int y, int wide, int high, double share, double trail, int colour) {
		g.fill(x - 1, y - 1, x + wide + 1, y + high + 1, BACK);
		int to = (int) Math.round(wide * share), lost = (int) Math.round(wide * trail);
		if (lost > to) g.fill(x + to, y, x + lost, y + high, LOST);
		if (to > 0) g.fill(x, y, x + to, y + high, colour);
	}

	/** The gun, melee's and the parry's keys, and the four abilities, right of the hotbar. */
	private static void hands(GuiGraphicsExtractor g, Minecraft mc, Fighter f) {
		int right = g.guiWidth() - 6, bottom = g.guiHeight() - 6;
		for (int i = 3; i >= 0; i--) {
			int x = right - (4 - i) * (SLOT + 3) + 3, y = bottom - SLOT;
			boolean there = f.skills[i] != null;
			double in = there ? f.castIn(i) : 0;
			g.fill(x, y, x + SLOT, y + SLOT, BACK);
			if (there) {
				if (in > 0) g.fill(x, y + SLOT - (int) Math.round(SLOT * (1 - Math.min(1, in / f.skills[i].cooldown()))), x + SLOT, y + SLOT, 0x60FFFFFF);
				String text = in > 0 ? String.valueOf((int) Math.ceil(in)) : String.valueOf(i + 1);
				g.text(mc.font, text, x + SLOT / 2 - mc.font.width(text) / 2, y + 5, in > 0 ? DIM : WHITE, true);
			}
		}
		int y = bottom - SLOT - 14;
		double parry = f.parryIn();
		String keys = FightKeys.melee() + " melee   " + FightKeys.parry() + (parry > 0 ? String.format(" parry %.0f", Math.ceil(parry)) : " parry");
		g.text(mc.font, keys, right - mc.font.width(keys), y, parry > 0 ? DIM : WHITE, true);
		double reload = f.reload();
		String ammo = f.ammo() + " / " + f.magazine();
		int colour = f.ammo() == 0 ? HURT : FightKeys.gun() ? WHITE : DIM;
		g.pose().pushMatrix();
		g.pose().translate(right - mc.font.width(ammo) * 1.5f, y - 16);
		g.pose().scale(1.5f, 1.5f);
		g.text(mc.font, ammo, 0, 0, colour, true);
		g.pose().popMatrix();
		if (reload >= 0) {
			int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2 + 14;
			g.fill(cx - 16, cy - 1, cx + 16, cy + 3, BACK);
			g.fill(cx - 15, cy, cx - 15 + (int) Math.round(30 * reload), cy + 2, WHITE);
		}
	}

	/** On the crosshair for a moment after each hit: white, gold for the head, red for the last one. */
	private static void cross(GuiGraphicsExtractor g) {
		double now = Fights.now();
		boolean killed = now - Fights.killedAt < 0.5;
		if (!killed && now - Fights.hitAt > 0.18) return;
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2, colour = killed ? HURT : (Fights.hitHow & Payloads.Struck.HEAD) != 0 ? HEAD : WHITE;
		for (int i = 4; i < (killed ? 9 : 7); i++) for (int s = 0; s < 4; s++) {
			int x = cx + (s % 2 == 0 ? i : -i - 1), y = cy + (s < 2 ? i : -i - 1);
			g.fill(x, y, x + 1, y + 1, colour);
		}
	}

	/** Red towards whatever has just hurt them, around the crosshair. */
	private static void harms(GuiGraphicsExtractor g, Minecraft mc) {
		double now = Fights.now();
		for (var h : Fights.harms) {
			Vec3 to = h.from().subtract(mc.player.position());
			if (Math.hypot(to.x, to.z) < 0.5) continue;
			double turn = Math.atan2(-to.x, to.z) - Math.toRadians(mc.player.getYRot());
			int alpha = (int) (220 * Math.clamp(1 - (now - h.at()) / 1.5, 0, 1));
			if (alpha < 8) continue;
			for (int i = -9; i <= 9; i++) {
				double a = turn + i * 0.035;
				int x = (int) Math.round(g.guiWidth() / 2.0 + Math.sin(a) * 48), y = (int) Math.round(g.guiHeight() / 2.0 - Math.cos(a) * 48);
				g.fill(x - 1, y - 1, x + 1, y + 1, alpha << 24 | 0xE8402A);
			}
		}
	}

	/** Where something in the world is on the screen; null if it isn't. */
	private static Vec3 onScreen(GuiGraphicsExtractor g, Minecraft mc, Vec3 at) {
		var camera = mc.gameRenderer.mainCamera();
		var f = camera.forwardVector();
		if (at.subtract(camera.position()).dot(new Vec3(f.x(), f.y(), f.z())) < 0.2) return null;
		var p = mc.gameRenderer.projectPointToScreen(at);
		if (Math.abs(p.x) > 1.05 || Math.abs(p.y) > 1.05) return null;
		return new Vec3((p.x + 1) / 2 * g.guiWidth(), (1 - p.y) / 2 * g.guiHeight(), 0);
	}

	private static void numbers(GuiGraphicsExtractor g, Minecraft mc) {
		double now = Fights.now();
		for (var n : Fights.numbers) {
			var at = onScreen(g, mc, n.at.add(0, 0.6, 0));
			if (at == null) continue;
			double age = now - n.since;
			int alpha = (int) (255 * Math.clamp((Fights.NUMBER_S - (now - n.last)) / 0.35, 0.05, 1));
			String text = (n.how & Payloads.Struck.PARRIED) != 0 ? "Parried" : String.valueOf(Math.round(n.damage));
			int colour = (n.how & Payloads.Struck.PARRIED) != 0 ? FOE : (n.how & Payloads.Struck.HEAD) != 0 ? HEAD : WHITE;
			g.text(mc.font, text, (int) at.x + 10, (int) (at.y - 6 - Math.min(10, age * 14)), alpha << 24 | colour & 0xFFFFFF, true);
		}
	}

	/** Health over the others' heads, if they can be seen. */
	private static void others(GuiGraphicsExtractor g, Minecraft mc) {
		for (var o : Others.bodies()) {
			var v = Fights.vitals(o.entity());
			if (v == null || v.health() <= 0 || !(mc.level.getEntity(o.entity()) instanceof Player p) || p.isInvisible() || !mc.player.hasLineOfSight(p)) continue;
			var head = GunAim.blocks(o.body().head(o.arms()));
			double far = head.distanceTo(mc.player.getEyePosition());
			if (far > 64) continue;
			var at = onScreen(g, mc, head.add(0, 0.62, 0));
			if (at == null) continue;
			int wide = far < 16 ? 40 : far < 32 ? 30 : 22, x = (int) at.x - wide / 2, y = (int) at.y;
			bar(g, x, y, wide, 3, Math.clamp(v.health() / Math.max(1, v.most()), 0, 1), 0, FOE);
			String level = String.valueOf(v.level());
			g.text(mc.font, level, x - 3 - mc.font.width(level), y - 3, WHITE, true);
		}
	}
}
