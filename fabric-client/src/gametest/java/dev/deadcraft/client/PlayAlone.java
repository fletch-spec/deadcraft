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
	private int t = -1, greeting, waited, since, hits;
	private String step = "start";
	private double highest, last;
	private boolean opened;
	private Vec3 from = Vec3.ZERO;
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
		KeyMapping.get("key.deadcraft.dash").setDown(false);
		if (t == 20) mc.getConnection().sendCommand("dhg hero abrams");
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
				// It comes with the server's greeting, which can take a moment on a busy computer.
				if (t == 30 && !(mc.gui.screen() instanceof HeroScreen) && greeting++ < 100) {
					t--;
					return;
				}
				if (t == 30) {
					if (mc.gui.screen() instanceof HeroScreen) shot(mc, "0-heroes-first");
					else LOG.error("PLAY FAILED: no heroes, but {}", mc.gui.screen());
				}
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
				if (t == 175) hold(mc);
				if (t == 195) toss(mc);
				if (t == 225) shot(mc, "0-practice-roll");
				if (t == 230) KeyMapping.click(mc.options.keyHotbarSlots[0].getDefaultKey());
				if (t == 240) LOG.info(mc.player.getInventory().getNonEquipmentItems().stream().allMatch(i -> i.isEmpty() || i.is(net.minecraft.world.item.Items.SNOWBALL)) ? "PLAY practice gave nothing" : "PLAY FAILED: practice gave something");
				// Without wings, in the lobby: both moves.
				if (t == 250) mc.getConnection().sendCommand("tp @s 40.5 180 -175.5 -90 0");
				if (t == 262) from = mc.player.position();
				if (t == 264) dash();
				if (t == 280) moved(mc, "dash in the lobby", mc.player.position().distanceTo(from) > 2.5 && stamina() < 2.95);
				if (t == 285) mc.getConnection().sendCommand("tp @s 40.5 180 -175.5 -90 0");
				if (t == 300) from = mc.player.position();
				if (t == 300 || t == 308) mc.options.keyJump.setDown(true);
				if (t == 303 || t == 311) mc.options.keyJump.setDown(false);
				if (t >= 300 && t < 330) highest = Math.max(highest, mc.player.getY());
				if (t == 330) {
					moved(mc, "double jump in the lobby, up " + (highest - from.y), highest > from.y + 2);
					highest = 0;
				}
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
				if (in == 62) hold(mc);
				if (in >= 70 && in % 20 == 0 && hits++ == 0) toss(mc);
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
				// A free hand: snowballs or an axe would do, but not as fast.
				if (in == 50) mc.player.getInventory().setSelectedSlot(8);
				if (in == 60) shot(mc, "7-machine");
				if (in >= 70 && in % 30 == 0 && hits < 3) {
					punch(mc);
					hits++;
				}
				// Slow enough for an axe, if that's what the statue gave.
				if (in == 93) shot(mc, "8-machine-hit");
				var needle = ArenaProps.needle();
				if (needle != null && hits == 3 && mc.player.getAttackStrengthScale(0) >= 1 && needle.at() > needle.from() + 0.03f && needle.at() < needle.to() - 0.03f) {
					shot(mc, "9-needle");
					punch(mc);
					next("enhanced");
				}
			}
			case "enhanced" -> {
				if (in == 8) shot(mc, "10-broken");
				if (in == 45) shot(mc, "11-enhanced");
				if (in == 50) KeyMapping.click(mc.options.keyHotbarSlots[0].getDefaultKey());
				// With wings on: a dash, and jumping again opens them instead.
				if (in == 60) dash();
				if (in == 63) moved(mc, "dash with wings on", stamina() < 2.95 && wings(mc));
				if (in == 140 || in == 147) mc.options.keyJump.setDown(true);
				if (in == 143 || in == 150) mc.options.keyJump.setDown(false);
				if (in >= 147 && in < 160) opened |= mc.player.isFallFlying();
				if (in == 160) moved(mc, "jumping again opens the wings: " + opened, opened && stamina() > 2.5 && wings(mc));
				if (in == 170) {
					LOG.info("PLAY got {}", mc.player.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).toList());
					mc.getConnection().sendCommand("dhg stop");
				}
				if (in == 210) {
					LOG.info("PLAY done, {} fps", mc.getFps());
					mc.stop();
				}
			}
			default -> throw new IllegalStateException(step);
		}
	}

	/** The key goes up again with the next {@link #tick}. */
	static void dash() {
		KeyMapping.get("key.deadcraft.dash").setDown(true);
	}

	static double stamina() {
		return HeroMovement.hero() == null ? 0 : HeroMovement.hero().stamina;
	}

	/** Which way to look for the crosshair to be on something: from the camera, over the shoulder. */
	static void aim(Minecraft mc, Vec3 at) {
		if (!HeroMovement.moving()) {
			mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
			return;
		}
		var way = at.subtract(mc.gameRenderer.mainCamera().position());
		mc.player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
		mc.player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
	}

	private static boolean wings(Minecraft mc) {
		return mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(net.minecraft.world.item.Items.ELYTRA);
	}

	private void moved(Minecraft mc, String what, boolean right) {
		if (right) LOG.info("PLAY {}, stamina {}", what, stamina());
		else LOG.error("PLAY FAILED: {}: from {} to {}, stamina {}, allowed {}", what, from, mc.player.position(), stamina(), HeroMovement.moving());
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
		double off = prop.machine() ? 1.2 : 3;
		var at = Vec3.atBottomCenterOf(prop.at()).add(-Math.sin(a) * off, 0, Math.cos(a) * off);
		LOG.info("PLAY to {} at {}", prop.machine() ? "machine" : "statue", prop.at());
		mc.getConnection().sendCommand(String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f", at.x, at.y, at.z));
	}

	private void look(Minecraft mc) {
		aim(mc, Vec3.atBottomCenterOf(target.at()).add(0, 1.2, 0));
	}

	private static void hold(Minecraft mc) {
		int slot = mc.player.getInventory().findSlotMatchingItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SNOWBALL));
		if (slot < 0 || slot > 8) LOG.error("PLAY FAILED: no snowballs in hand's reach, but {}", slot);
		else mc.player.getInventory().setSelectedSlot(slot);
	}

	private static void toss(Minecraft mc) {
		KeyMapping.click(mc.options.keyUse.getDefaultKey());
	}

	private static void punch(Minecraft mc) {
		KeyMapping.click(KeyMapping.get("key.deadcraft.melee").getDefaultKey());
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> LOG.info("PLAY picture {}", text.getString()));
	}
}
