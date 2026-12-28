package dev.deadcraft.client;

import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Looks at all there is to do on a map in a real client, on a floor of its own in the sky, and takes pictures
 * ({@code tools/play-together.ps1 -Alone -Jvm '-Ddeadcraft.play=creatures'}). -Ddeadcraft.playWhat=camps,things,urn,captain... for only some.
 */
public final class PlayCreatures implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private static final List<String> WHAT = List.of(System.getProperty("deadcraft.playWhat", "camps,things,urn,captain,warden,wither,dragon").split(","));
	private static final int Y = 201;
	private int t = -1, waited, began = -1, at, since;
	private double lost, before = -1;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("creatures")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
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
		if (t == 20) say(mc, "dhg night " + System.getProperty("deadcraft.playNight", "off"));
		if (t == 30) say(mc, "dhg hero haze");
		if (t == 40) say(mc, "dhg bots 1");
		if (t == 90) say(mc, "dhg start");
		if (began < 0) {
			if (t > 900) fail(mc, "no match ever began");
			if (t < 130 + 20 * 28 || HeroMovement.fighter() == null) return;
			began = t;
			still();
			say(mc, "gamerule send_command_feedback false");
			say(mc, "dhg souls 5400");
			say(mc, "time set midnight");
			say(mc, "fill -30 200 -30 30 200 30 minecraft:grass_block");
			say(mc, "fill 12 201 -6 12 205 6 minecraft:stone_bricks");
			say(mc, "tp Bot1 -25 201 25 0 0");
			return;
		}
		if (t - began < 40) return;
		mc.gui.hud.getChat().clearMessages(false);
		if (at >= WHAT.size()) {
			LOG.info("PLAY done: {} hits for {}, lost {}; {} fps", Fights.struck, Math.round(Fights.dealt), Math.round(lost), mc.getFps());
			mc.stop();
			return;
		}
		var v = Fights.vitals(mc.player.getId());
		if (v != null) {
			if (before > v.health()) lost += before - v.health();
			before = v.health();
		}
		if (play(mc, WHAT.get(at), since++)) {
			mc.options.keyAttack.setDown(false);
			mc.options.keyUp.setDown(false);
			at++;
			since = 0;
		}
	}

	/** One of them, that many ticks after it began. Whether it's over. */
	private boolean play(Minecraft mc, String what, int n) {
		switch (what) {
			case "camps" -> {
				if (n == 0) {
					put(mc, "camp 1", -9, -12);
					put(mc, "camp 2", 0, -14);
					put(mc, "camp 3", 9, -12);
					stand(mc, 0, 6, 180, 5);
				}
				if (n == 40) shot(mc, "camps-1");
				if (n == 45) stand(mc, 0, -4, 180, 5);
				if (n > 50) fight(mc, null);
				if (n == 80 || n == 110 || n == 150) shot(mc, "camps-" + (n / 40));
				if (n == 200) stand(mc, 20, 25, 180, 5);
				return n > 260;
			}
			case "things" -> {
				if (n == 0) {
					for (int i = 0; i < 3; i++) put(mc, "crate", -5 + 2 * i, -20);
					String[] kinds = {"fire", "speed", "health", "cooldown"};
					for (int i = 0; i < 4; i++) put(mc, "pickup " + kinds[i], 1 + 2 * i, -20);
					stand(mc, 1, -13, 180, 10);
				}
				if (n == 30) shot(mc, "things-1");
				if (n == 40) stand(mc, 0, -20, -90, 5);
				if (n > 44 && n < 90) mc.options.keyUp.setDown(true);
				if (n == 95) mc.options.keyUp.setDown(false);
				if (n == 100) shot(mc, "things-2");
				if (n == 105) stand(mc, -5, -15, 180, 5);
				if (n > 110) {
					PlayAlone.aim(mc, new Vec3(-4.5, Y + 0.4, -19.5));
					mc.options.keyAttack.setDown(n < 125);
				}
				if (n == 119) shot(mc, "things-3");
				return n > 150;
			}
			case "urn" -> {
				if (n == 0) {
					put(mc, "dropoff", -20, 20);
					put(mc, "urn", 5, 0);
					stand(mc, -8, 0, -90, 5);
				}
				if (n == 30) shot(mc, "urn-1");
				// As large and as small as Minecraft's interface gets.
				if (n == 31) scale(mc, 3);
				if (n == 32) shot(mc, "scale-3");
				if (n == 33) scale(mc, 1);
				if (n == 34) shot(mc, "scale-1");
				if (n == 35) scale(mc, 0);
				// With the wall between, and looking away.
				if (n == 35) stand(mc, 20, 0, 90, 5);
				if (n == 50) shot(mc, "urn-2");
				if (n == 55) stand(mc, 20, 0, -60, 5);
				if (n == 65) shot(mc, "urn-3");
				if (n == 70) stand(mc, 5, 0, 60, 5);
				if (n == 90) shot(mc, "urn-4");
				if (n == 95) mc.options.keyUp.setDown(true);
				if (n == 110) shot(mc, "urn-5");
				if (n == 112) mc.options.keyUp.setDown(false);
				if (n == 120) say(mc, "tp @s -19.5 201 20.5 0 0");
				if (n == 135) shot(mc, "urn-6");
				if (n == 140) say(mc, "dhg pick 1");
				// The other has it.
				if (n == 160) put(mc, "urn", 5, 0);
				if (n == 162) stand(mc, -6, 0, -90, 5);
				if (n == 165) say(mc, "tp Bot1 5.5 201 0.5 90 0");
				if (n == 190) shot(mc, "urn-7");
				if (n == 195) stand(mc, 22, 3, 90, 5);
				if (n == 210) shot(mc, "urn-8");
				if (n == 215) say(mc, "tp Bot1 -19.5 201 20.5 0 0");
				return n > 240;
			}
			default -> {
				if (n == 0) {
					say(mc, "fill 12 201 -6 12 205 6 minecraft:air");
					put(mc, "boss " + what, 0, 0);
					stand(mc, 0, 29, 180, -5);
				}
				if (n == 20) shot(mc, what + "-0");
				if (n == 22) stand(mc, 0, 14, 180, -5);
				if (n > 50) fight(mc, what);
				for (int i = 0; i < 6; i++) if (n == 60 + i * 60) shot(mc, what + "-" + (i + 1));
				if (n == 440) {
					say(mc, "tp @s 25.5 201 -24.5 0 0");
					// Only it: a player killed by a command would be out.
					say(mc, "kill @e[type=!player,distance=..60]");
				}
				if (n == 455) shot(mc, what + "-fallen");
				return n > 560;
			}
		}
	}

	private static void fight(Minecraft mc, String boss) {
		Entity best = null;
		for (var e : mc.level.entitiesForRendering()) if (e instanceof Enemy && e instanceof LivingEntity l && l.isAlive() && (best == null || e.distanceTo(mc.player) < best.distanceTo(mc.player))) best = e;
		if (best != null) PlayAlone.aim(mc, best.position().add(0, best.getBbHeight() * (boss == null ? 0.6 : 0.4), 0));
		mc.options.keyAttack.setDown(best != null);
	}

	private static void scale(Minecraft mc, int to) {
		mc.options.guiScale().set(to);
		mc.resizeGui();
	}

	private static void put(Minecraft mc, String what, int x, int z) {
		say(mc, "execute positioned " + x + ".5 " + Y + " " + z + ".5 rotated 0 0 run dhg put " + what);
	}

	private static void stand(Minecraft mc, int x, int z, int yaw, int pitch) {
		say(mc, "tp @s " + x + ".5 " + Y + " " + z + ".5 " + yaw + " " + pitch);
	}

	/** The bot stands where it is: the world runs in here too, with the server's mod. */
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
