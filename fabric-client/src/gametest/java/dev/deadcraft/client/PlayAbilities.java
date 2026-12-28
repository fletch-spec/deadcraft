package dev.deadcraft.client;

import dev.deadcraft.fight.Skill;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Casts each of a hero's abilities in a real client, on a floor of its own in the sky, at two bots that stand still, and takes pictures of each
 * ({@code tools/play-together.ps1 -Alone -Jvm '-Ddeadcraft.play=abilities','-Ddeadcraft.playHero=haze'}). -Ddeadcraft.playSlots=02 for only some of
 * them, by slot; -Ddeadcraft.playFar how far off the bots stand, blocks; -Ddeadcraft.playFire to press the attack button too, so many ticks after the ability's,
 * looking down by -Ddeadcraft.playDown; -Ddeadcraft.playWhen the ticks the pictures are taken at.
 */
public final class PlayAbilities implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private static final String HERO = System.getProperty("deadcraft.playHero", "haze"), SLOTS = System.getProperty("deadcraft.playSlots", "0123");
	private static final int FIRE = Integer.getInteger("deadcraft.playFire", -1);
	private static final double FAR = Double.parseDouble(System.getProperty("deadcraft.playFar", "6"));
	/** What commands call them. */
	private static final java.util.Map<String, String> NAMES = java.util.Map.of("haze", "haze", "atlas", "abrams", "inferno", "infernus", "gigawatt", "seven", "wraith", "wraith", "unicorn", "celeste");
	/** Ticks after the key goes down when a picture is taken; it's held for the first of them if the ability is one to aim. */
	private static final int[] WHEN = java.util.Arrays.stream(System.getProperty("deadcraft.playWhen", "4,9,14,22,40,70").split(",")).mapToInt(Integer::parseInt).toArray();
	private static final int EACH = 110;
	private int t = -1, waited, began = -1;
	private double dealt;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("abilities")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			var screen = mc.gui.screen();
			if (screen != null && ++waited % 40 == 0) for (var child : screen.children())
				if (child instanceof net.minecraft.client.gui.components.AbstractButton b && b.getMessage().getString().matches("(?i).*(I know what I'm doing|proceed|skip|without backup|continue|load anyway|yes).*")) {
					b.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
					return;
				}
			return;
		}
		t++;
		if (mc.gui.screen() instanceof HeroScreen heroes) heroes.onClose();
		// Its border is round where the floor goes.
		if (t == 10) say(mc, "dhg arena build 0 150 0 force");
		if (t == 20) say(mc, "dhg night off");
		if (t == 30) say(mc, "dhg hero " + NAMES.get(HERO));
		if (t == 40) say(mc, "dhg bots 2");
		if (t == 90) say(mc, "dhg start");
		if (t < 130) return;
		var f = HeroMovement.fighter();
		if (began < 0) {
			if (t > 900) fail(mc, "no match ever began");
			// Ten seconds of countdown, and nobody can be hurt in the first fifteen.
			if (t < 130 + 20 * 28 || f == null) return;
			began = t;
			still();
			say(mc, "gamerule send_command_feedback false");
			say(mc, "dhg souls 20000");
			for (int i = 1; i < 3; i++) say(mc, "execute as Bot" + i + " run dhg souls 9200");
			say(mc, "time set " + System.getProperty("deadcraft.playTime", "midnight"));
			say(mc, "fill -30 200 -14 30 200 14 minecraft:stone_bricks");
			say(mc, "fill 24 201 -14 24 206 14 minecraft:stone_bricks");
			return;
		}
		int in = t - began, slotAt = (in - 30) / EACH, since = (in - 30) % EACH;
		if (in < 30) return;
		if (slotAt >= SLOTS.length()) {
			LOG.info("PLAY done as {}: {} hits for {}; shown: {}; sounds: {}, others' {}; {} fps", HERO, Fights.struck, Math.round(Fights.dealt), Shows.counts, MoveSounds.played, MoveSounds.heard, mc.getFps());
			mc.stop();
			return;
		}
		int slot = SLOTS.charAt(slotAt) - '0';
		var skill = Skill.of(HERO)[slot];
		if (f == null || skill == null) {
			fail(mc, "no hero, or no such ability");
			return;
		}
		mc.gui.hud.getChat().clearMessages(false);
		if (since == 0) {
			say(mc, "tp @s 0.5 201 0.5 -90 5");
			say(mc, "tp Bot1 " + (0.5 + FAR) + " 201 0.5 90 0");
			say(mc, "tp Bot2 " + (0.5 + FAR - 1) + " 201 3.5 90 0");
			dealt = Fights.dealt;
		}
		if (since < 12) return;
		for (var one : Others.bodies()) if (GunAim.blocks(one.body().middle(one.arms())).z < 2 && (since < 24 || skill.passive())) PlayAlone.aim(mc, GunAim.blocks(one.body().middle(one.arms())));
		int now = since - 20;
		// One that's always there shows when they shoot.
		var key = skill.passive() ? mc.options.keyAttack : KeyMapping.get("key.deadcraft.ability" + (slot + 1));
		if (now == 0 && !skill.passive()) KeyMapping.click(net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(key));
		key.setDown(now >= 0 && now < (skill.passive() ? 45 : skill.aims() ? 10 : 2));
		if (FIRE >= 0 && !skill.passive()) mc.options.keyAttack.setDown(now >= FIRE && now < FIRE + 3);
		// At what's below, by then: he's in the air.
		if (FIRE >= 0 && now == FIRE - 3) mc.player.setXRot(Integer.getInteger("deadcraft.playDown", 85));
		for (int i = 0; i < WHEN.length; i++) if (now == WHEN[i]) shot(mc, HERO + "-" + (slot + 1) + "-" + (i + 1));
		if (now == 85) LOG.info("PLAY {} {}: {} dealt, again in {} s", slot + 1, skill.name, Math.round(Fights.dealt - dealt), String.format("%.1f", f.castIn(slot)));
	}

	/** The bots stand where they are: the world runs in here too, with the server's mod. */
	private static void still() {
		try {
			var paused = Class.forName("dev.deadcraft.server.Bots").getDeclaredField("paused");
			paused.setAccessible(true);
			paused.setBoolean(null, true);
		} catch (ReflectiveOperationException e) {
			LOG.error("PLAY FAILED: can't stop the bots", e);
		}
	}

	private static void fail(Minecraft mc, String why) {
		LOG.error("PLAY FAILED: {}", why);
		mc.stop();
	}

	private static void say(Minecraft mc, String command) {
		mc.getConnection().sendCommand(command);
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> LOG.info("PLAY picture {}", text.getString()));
	}
}
