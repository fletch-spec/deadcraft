package dev.deadcraft.client;

import dev.deadcraft.client.hero.ArenaProps;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plays a plain match alone in a world with a map ({@code tools/play-together.ps1 -Alone}): flies from the start, breaks a
 * statue and a machine with good timing, picks from both rolls, and takes pictures. Needs -Ddeadcraft.play=alone.
 */
public final class PlayAlone implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	/** Starts before the arena has loaded, and only sees whether everyone gets to fly. */
	private static final boolean EARLY = Boolean.getBoolean("deadcraft.early");
	private int t = -1, waited, since, hits;
	private String step = "start";
	private double highest, last;
	private dev.deadcraft.net.Payloads.Prop target;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("alone")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void next(String to) {
		LOG.info("PLAY {} done after {} ticks", step, t - since);
		step = to;
		since = t;
		hits = 0;
	}

	private void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			var screen = mc.gui.screen();
			if (screen != null && ++waited % 40 == 0) for (var child : screen.children())
				if (child instanceof AbstractButton b && b.getMessage().getString().matches("(?i).*(I know what I'm doing|proceed|skip|without backup|continue|load anyway|yes).*")) {
					b.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
					return;
				}
			return;
		}
		t++;
		int in = t - since;
		if (in > 1100) {
			LOG.error("PLAY FAILED: stuck at {}", step);
			mc.stop();
			return;
		}
		switch (step) {
			case "start" -> {
				// Opens by itself in a new folder; then with the key; then from the pause menu.
				boolean lobby = mc.player.getZ() < -100;
				if (EARLY && lobby && t % 3 == 0) mc.getConnection().sendCommand("dhg start");
				if (EARLY) {
					if (!lobby && mc.player.getY() > 135) next("fly");
					return;
				}
				if (t == 30) guide(mc, "0-guide-first");
				if (t == 36) mc.gui.screen().onClose();
				if (t == 38) KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(com.mojang.blaze3d.platform.InputConstants.KEY_H));
				if (t == 44) guide(mc, "0-guide-key");
				if (t == 46) mc.gui.screen().onClose();
				if (t == 48) mc.gui.setPauseScreen(false, false);
				if (t == 54) shot(mc, "0-pause");
				if (t == 56) mc.gui.setScreen(null);
				if (t == 60) KeyMapping.click(key(com.mojang.blaze3d.platform.InputConstants.KEY_F7));
				if (t == 75) type(mc, "A \"test\" of the picture");
				if (t == 80) shot(mc, "0-feedback-picture");
				if (t == 85) mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
				if (t == 130) KeyMapping.click(key(com.mojang.blaze3d.platform.InputConstants.KEY_F6));
				if (t == 136) type(mc, "Only words");
				if (t == 138) shot(mc, "0-feedback");
				if (t == 140) mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
				if (t == 145) mc.getConnection().sendCommand("tp @s 44.6 180 -173.5 90 32");
				if (t == 165) shot(mc, "0-practice");
				if (t == 166) at(mc, ArenaProps.practice(false).orElseThrow());
				if (t > 166 && t < 200) look(mc);
				if (t == 195) punch(mc);
				if (t == 225) shot(mc, "0-practice-roll");
				if (t == 230) KeyMapping.click(mc.options.keyHotbarSlots[0].getDefaultKey());
				if (t == 240) LOG.info(mc.player.getInventory().isEmpty() ? "PLAY practice gave nothing" : "PLAY FAILED: practice gave something");
				if (t == 350) LOG.info(ArenaProps.practice(false).isPresent() ? "PLAY practice statue is back" : "PLAY FAILED: practice statue is gone");
				if (t == 600) mc.getConnection().sendCommand("dhg start");
				if (t > 100 && t % 100 == 0) LOG.info("PLAY waiting at {}", mc.player.position());
				// On the pedestal by now; then well above it.
				if (t == 740) last = mc.player.getY();
				if (t > 740 && mc.player.getY() > last + 6) next("fly");
			}
			case "fly" -> {
				highest = Math.max(highest, mc.player.getY());
				if (in == 15) shot(mc, "1-launch");
				if (in > 30 && !Boolean.getBoolean("deadcraft.nowings")) mc.options.keyJump.setDown(in % 6 < 3 && !mc.player.isFallFlying() && !mc.player.onGround());
				mc.player.setXRot(10);
				if (in == 70) shot(mc, "2-gliding");
				if (in == 90) {
					LOG.info("PLAY flying {}, highest {}, now {}", mc.player.isFallFlying(), highest, mc.player.position());
					if (Boolean.getBoolean("deadcraft.nowings")) {
						LOG.info("PLAY health after falling: {}", mc.player.getHealth());
						mc.stop();
						return;
					}
					if (!mc.player.isFallFlying()) LOG.error("PLAY FAILED: not gliding");
					if (EARLY) {
						mc.stop();
						return;
					}
					go(mc, false);
					next("statue");
				}
			}
			case "statue" -> {
				look(mc);
				if (in == 60) shot(mc, "3-statue");
				if (in >= 70 && in % 20 == 0 && hits++ == 0) punch(mc);
				if (in == 78 || in == 86 || in == 93) shot(mc, "4-roll-" + in);
				if (in == 115) shot(mc, "5-roll-ready");
				if (in == 120) KeyMapping.click(mc.options.keyHotbarSlots[1].getDefaultKey());
				if (in == 126) shot(mc, "6-roll-picked");
				if (in == 160) {
					LOG.info("PLAY got {}, wearing {}, slot {}", mc.player.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).toList(),
						mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST), mc.player.getInventory().getSelectedSlot());
					go(mc, true);
					next("machine");
				}
			}
			case "machine" -> {
				look(mc);
				if (in == 60) shot(mc, "7-machine");
				if (in >= 70 && in % 20 == 0 && hits < 3) {
					punch(mc);
					hits++;
				}
				if (in == 73) shot(mc, "8-machine-hit");
				var needle = ArenaProps.needle();
				if (needle != null && hits == 3 && needle.at() > needle.from() + 0.03f && needle.at() < needle.to() - 0.03f) {
					shot(mc, "9-needle");
					punch(mc);
					next("enhanced");
				}
			}
			case "enhanced" -> {
				if (in == 8) shot(mc, "10-broken");
				if (in == 45) shot(mc, "11-enhanced");
				if (in == 50) KeyMapping.click(mc.options.keyHotbarSlots[0].getDefaultKey());
				if (in == 90) {
					LOG.info("PLAY got {}", mc.player.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).toList());
					mc.getConnection().sendCommand("dhg stop");
				}
				if (in == 130) {
					LOG.info("PLAY done, {} fps", mc.getFps());
					mc.stop();
				}
			}
			default -> throw new IllegalStateException(step);
		}
	}

	private static void guide(Minecraft mc, String name) {
		if (mc.gui.screen() instanceof GuideScreen) shot(mc, name);
		else LOG.error("PLAY FAILED: no guide for {}, but {}", name, mc.gui.screen());
	}

	/** In front of the nearest one, on whichever side is open. */
	private void go(Minecraft mc, boolean machine) {
		at(mc, ArenaProps.nearest(machine).orElseThrow());
	}

	private static com.mojang.blaze3d.platform.InputConstants.Key key(int code) {
		return com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(code);
	}

	static void type(Minecraft mc, String text) {
		if (!(mc.gui.screen() instanceof FeedbackScreen screen)) {
			LOG.error("PLAY FAILED: no feedback box, but {}", mc.gui.screen());
			return;
		}
		text.codePoints().forEach(c -> screen.charTyped(new net.minecraft.client.input.CharacterEvent(c)));
	}

	private void at(Minecraft mc, dev.deadcraft.net.Payloads.Prop prop) {
		target = prop;
		mc.options.keyJump.setDown(false);
		double a = Math.toRadians(prop.yaw());
		var at = Vec3.atBottomCenterOf(prop.at()).add(-Math.sin(a) * 1.2, 0, Math.cos(a) * 1.2);
		LOG.info("PLAY to {} at {}", prop.machine() ? "machine" : "statue", prop.at());
		mc.getConnection().sendCommand(String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f", at.x, at.y, at.z));
	}

	private void look(Minecraft mc) {
		mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, Vec3.atBottomCenterOf(target.at()).add(0, 1.2, 0));
	}

	private static void punch(Minecraft mc) {
		KeyMapping.click(mc.options.keyAttack.getDefaultKey());
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> LOG.info("PLAY picture {}", text.getString()));
	}
}
