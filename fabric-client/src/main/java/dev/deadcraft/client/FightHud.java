package dev.deadcraft.client;

import dev.deadcraft.client.hero.AbilityArt;
import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.net.Payloads;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** A hero's screen: health, level and souls where Minecraft has hearts and experience; ammunition and abilities; what hits and what hurts. */
final class FightHud {
	private static final int BACK = 0xA0101318, WHITE = 0xFFFFFFFF, DIM = 0xFF8A9099, HEALTH = 0xFF58D68A, HURT = 0xFFE8503A, LOST = 0xFFFFFFFF, SOULS = 0xFF7FE8D8, HEAD = 0xFFFFC23C, FOE = 0xFFE05A4A, BARRIER = 0xFFE8F4FF;
	private static final int WIDE = 182, HIGH = 9, SLOT = 20, BETWEEN = 4;
	/** From the bottom of the screen: the abilities' lower edge, over the level and their keys; and how far Minecraft's messages go up to stand over them. */
	private static final int ABILITIES = 55, OVER = 31;
	/** The ammunition under the crosshair, from Deadlock's own layout files: this far down at 1080 lines, which is just outside the stamina ring. */
	private static final double AMMO = 80 / 1080.0;
	/** What the bar still shows of what was just lost, as a share, and when it was last drawn. */
	private static double trail = 1, drawnAt;

	private FightHud() {}

	static void register() {
		for (var id : new Identifier[] {VanillaHudElements.HEALTH_BAR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL})
			HudElementRegistry.replaceElement(id, old -> (g, delta) -> {
				if (!on()) old.extractRenderState(g, delta);
			});
		// The abilities stand where the newest lines of chat would.
		HudElementRegistry.replaceElement(VanillaHudElements.CHAT, old -> (g, delta) -> {
			g.pose().pushMatrix();
			if (on()) g.pose().translate(0, -OVER - 14);
			old.extractRenderState(g, delta);
			g.pose().popMatrix();
		});
		for (var id : new Identifier[] {VanillaHudElements.OVERLAY_MESSAGE, VanillaHudElements.HELD_ITEM_TOOLTIP})
			HudElementRegistry.replaceElement(id, old -> (g, delta) -> {
				g.pose().pushMatrix();
				if (on()) g.pose().translate(0, -OVER);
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
		if (fighter != null) {
			hands(g, mc, fighter);
			effects(g, mc, fighter);
		}
	}

	private static void health(GuiGraphicsExtractor g, Minecraft mc, Payloads.Vitals v) {
		int x = g.guiWidth() / 2 - WIDE / 2, y = g.guiHeight() - 35;
		double share = Math.clamp(v.health() / Math.max(1, v.most()), 0, 1), now = Fights.now(), dt = Math.min(0.1, now - drawnAt);
		drawnAt = now;
		trail = trail < share ? share : Math.max(share, trail - dt * 0.5);
		bar(g, x, y, WIDE, HIGH, share, trail, share < 0.3 ? HURT : HEALTH);
		if (v.barrier() > 0) g.fill(x, y - 1, x + (int) Math.round(WIDE * Math.min(1, v.barrier() / Math.max(1, v.most()))), y + 2, BARRIER);
		String text = Math.round(Math.ceil(v.health())) + " / " + Math.round(v.most()) + (v.barrier() > 0 ? "  +" + Math.round(v.barrier()) : "");
		g.text(mc.font, text, x + WIDE / 2 - mc.font.width(text) / 2, y + 1, WHITE, true);
		int next = Arms.souls(v.level() + 1);
		String level = "Level " + v.level(), souls = next < 0 ? v.souls() + " souls" : v.souls() + " / " + next + " souls";
		g.text(mc.font, level, x, y - 10, WHITE, true);
		g.text(mc.font, souls, x + WIDE - mc.font.width(souls), y - 10, SOULS, true);
	}

	static void bar(GuiGraphicsExtractor g, int x, int y, int wide, int high, double share, double trail, int colour) {
		g.fill(x - 1, y - 1, x + wide + 1, y + high + 1, BACK);
		int to = (int) Math.round(wide * share), lost = (int) Math.round(wide * trail);
		if (lost > to) g.fill(x + to, y, x + lost, y + high, LOST);
		if (to > 0) g.fill(x, y, x + to, y + high, colour);
	}

	/** The four abilities in the middle over the health, melee's and the parry's keys beside them, and the ammunition under the crosshair. All from the middle: a wide screen's corners are far away. */
	private static void hands(GuiGraphicsExtractor g, Minecraft mc, Fighter f) {
		int mid = g.guiWidth() / 2, y = g.guiHeight() - ABILITIES - SLOT;
		for (int i = 0; i < 4; i++) {
			int x = mid + (i - 2) * (SLOT + BETWEEN) + BETWEEN / 2;
			if (f.skills[i] != null) ability(g, mc, f, i, x, y);
			else g.fill(x, y, x + SLOT, y + SLOT, BACK);
		}
		double parry = f.parryIn();
		int beside = mid + 2 * (SLOT + BETWEEN) + 3;
		left(g, mc, FightKeys.melee() + " melee", beside, y + 4, WHITE);
		left(g, mc, FightKeys.parry() + (parry > 0 ? String.format(" parry %.0f", Math.ceil(parry)) : " parry"), beside, y + 12, parry > 0 ? DIM : WHITE);
		double reload = f.reload();
		String ammo = f.ammo() + " / " + f.magazine();
		int colour = f.ammo() == 0 ? HURT : FightKeys.gun() ? WHITE : DIM;
		int under = ammoAt(g.guiHeight());
		g.text(mc.font, ammo, mid - mc.font.width(ammo) / 2, under, colour, true);
		if (reload >= 0) {
			int cx = mid, cy = under + 11;
			g.fill(cx - 16, cy - 1, cx + 16, cy + 3, BACK);
			g.fill(cx - 15, cy, cx - 15 + (int) Math.round(30 * reload), cy + 2, WHITE);
		}
	}

	/** Where the ammunition begins, on a screen that high. */
	static int ammoAt(int high) {
		return high / 2 + (int) Math.round(high * AMMO);
	}

	private static void left(GuiGraphicsExtractor g, Minecraft mc, String text, int x, int y, int colour) {
		small(g, mc, text, x + mc.font.width(text) * 0.3f, y, colour);
	}

	/** One of the four: its picture, what's left until it can be used again, its upgrades, its key; or the level it needs. */
	private static void ability(GuiGraphicsExtractor g, Minecraft mc, Fighter f, int i, int x, int y) {
		var skill = f.skills[i];
		int tier = f.tier(i);
		boolean on = f.casting(i) || f.beginning(i), aims = f.aiming() == i, ready = tier >= 0 && (skill.passive() || f.castIn(i) <= 0);
		g.fill(x - 1, y - 1, x + SLOT + 1, y + SLOT + 1, on || aims ? 0xFFFFD27A : 0);
		g.fill(x, y, x + SLOT, y + SLOT, tier < 0 ? 0xD0101318 : skill.passive() ? 0xC0303A48 : BACK | 0xFF000000);
		var art = AbilityArt.get(f.arms.hero(), i);
		int tint = tier < 0 ? 0xFF4A5058 : ready || on ? WHITE : 0xFF6A7078;
		if (art != null) g.blit(RenderPipelines.GUI_TEXTURED, art, x + 1, y + 1, 0, 0, SLOT - 2, SLOT - 2, SLOT - 2, SLOT - 2, tint);
		if (tier < 0) {
			String text = "Lv " + f.levelFor(i, 0);
			small(g, mc, text, x + SLOT / 2f, y + SLOT + 2, DIM);
			return;
		}
		if (f.casting(i)) {
			double left = f.left(i);
			if (left > 0 && left < 999) small(g, mc, String.format("%.1f", left), x + SLOT / 2f, y - 8, 0xFFFFD27A);
		}
		if (!ready) {
			double in = f.castIn(i), all = f.castAgain(i);
			g.fill(x, y, x + SLOT, y + (int) Math.round(SLOT * Math.min(1, in / Math.max(all, 0.01))), 0xA0000000);
			String text = skill.waits(f) != null ? skill.waits(f) : in < 1 ? String.format("%.1f", in) : String.valueOf((int) Math.ceil(in));
			g.text(mc.font, text, x + SLOT / 2 - mc.font.width(text) / 2, y + (SLOT - 8) / 2, WHITE, true);
		}
		if (f.charges(i) > 1) small(g, mc, String.valueOf(f.chargesLeft(i)), x + SLOT - 3, y + 1, SOULS);
		for (int n = 0; n < 3; n++) g.fill(x + 3 + n * 5, y + SLOT - 2, x + 6 + n * 5, y + SLOT, n < tier ? 0xFFFFD27A : 0x80404850);
		small(g, mc, skill.passive() ? "always" : FightKeys.ability(i), x + SLOT / 2f, y + SLOT + 2, DIM);
	}

	private static void small(GuiGraphicsExtractor g, Minecraft mc, String text, float x, float y, int colour) {
		g.pose().pushMatrix();
		g.pose().translate(x - mc.font.width(text) * 0.3f, y);
		g.pose().scale(0.6f, 0.6f);
		g.text(mc.font, text, 0, 0, colour, true);
		g.pose().popMatrix();
	}

	private static final Map<Effect, String> EFFECTS = Map.ofEntries(Map.entry(Effect.SLOW, "Slowed"), Map.entry(Effect.STUN, "Stunned"), Map.entry(Effect.SILENCE, "Silenced"), Map.entry(Effect.INVISIBLE, "Invisible"),
		Map.entry(Effect.LIFTED, "Lifted"), Map.entry(Effect.SLEEP, "Asleep"), Map.entry(Effect.UNHEALING, "Healing less"), Map.entry(Effect.WEAK, "Hurt more"), Map.entry(Effect.BULLET_WEAK, "Bullets hurt more"),
		Map.entry(Effect.ABILITY_WEAK, "Abilities hurt more"), Map.entry(Effect.EVASION, "Evading"), Map.entry(Effect.UNSTOPPABLE, "Unstoppable"), Map.entry(Effect.LIFESTEAL, "Healing by bullets"),
		Map.entry(Effect.FRENZY, "Shooting faster"), Map.entry(Effect.HASTE, "Faster"), Map.entry(Effect.MENDING, "Healing"), Map.entry(Effect.READY, "Shorter cooldowns"), Map.entry(Effect.LADEN, "Carrying the Soul Urn"));

	/** What's on them, left of the abilities and up: the worst first, nearest. */
	private static void effects(GuiGraphicsExtractor g, Minecraft mc, Fighter f) {
		// Two of a kind to a line, or a few of them would reach the crosshair.
		var lines = new java.util.ArrayList<String>();
		var good = new java.util.ArrayList<Boolean>();
		for (var e : Effect.values()) {
			double left = f.has(e) ? f.left(e) : 0;
			String name = EFFECTS.get(e);
			if (left <= 0 || name == null) continue;
			String text = e == Effect.LADEN ? name + ", " + FightKeys.melee() + " drops it" : left < 60 ? String.format("%s %.1f", name, left) : left < 600 ? String.format("%s %d:%02d", name, (int) left / 60, (int) left % 60) : name;
			int last = lines.size() - 1;
			if (last >= 0 && good.get(last) == e.good && !lines.get(last).contains("   ") && mc.font.width(lines.get(last) + text) < 160) lines.set(last, lines.get(last) + "   " + text);
			else {
				lines.add(text);
				good.add(e.good);
			}
		}
		int y = g.guiHeight() - ABILITIES - 9, right = g.guiWidth() / 2 - 2 * (SLOT + BETWEEN) - 6;
		for (int i = 0; i < lines.size(); i++) {
			g.text(mc.font, lines.get(i), right - mc.font.width(lines.get(i)), y, good.get(i) ? 0xFF9FE0B0 : 0xFFFF9A7A, true);
			y -= 10;
		}
		if (!f.has(Effect.INVISIBLE)) return;
		int w = g.guiWidth(), h = g.guiHeight(), deep = h / 5;
		g.fillGradient(0, 0, w, deep, 0x703A2060, 0x003A2060);
		g.fillGradient(0, h - deep, w, h, 0x003A2060, 0x703A2060);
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
	static Vec3 onScreen(GuiGraphicsExtractor g, Minecraft mc, Vec3 at) {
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
