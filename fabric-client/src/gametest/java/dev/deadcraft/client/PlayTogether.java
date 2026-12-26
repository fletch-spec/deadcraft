package dev.deadcraft.client;

import dev.deadcraft.client.hero.PlayerHeroes;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plays a match by itself with several real clients ({@code tools/play-together.ps1}): one opens a world to the
 * others, who join; they show their heroes off in the lobby, then fight until one is out. A stranger who wasn't
 * invited tries to get in. Does nothing without -Ddeadcraft.play.
 */
public final class PlayTogether implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private static final String ROLE = System.getProperty("deadcraft.play", "");
	/** Plain Minecraft players, no heroes. */
	private static final boolean PLAIN = Boolean.getBoolean("deadcraft.plain");
	private static final int INDEX = Integer.getInteger("deadcraft.index", 0), PLAYERS = Integer.getInteger("deadcraft.players", 4);
	/** After the countdown (10 s) and grace (15 s) the first two fight, the host watching. */
	private static final int FIGHT = 300 + 20 * 27, LONGEST_FIGHT = 700;
	private static final List<String> HEROES = List.of("haze", "infernus", "abrams", "seven", "wraith", "celeste");

	private int waited, together = -1;
	private Screen seen;
	private boolean published;
	private String statusBefore = "";
	private int over = -1;

	@Override
	public void onInitializeClient() {
		if (ROLE.equals("host") || ROLE.equals("join")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void tick(Minecraft mc) {
		Screen screen = mc.gui.screen();
		if (screen != seen) {
			seen = screen;
			waited = 0;
			if (screen != null) LOG.info("PLAY screen {} \"{}\"", screen.getClass().getSimpleName(), screen.getTitle().getString());
		}
		if (screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen) {
			if (++waited == 20) for (var child : screen.children()) if (child instanceof net.minecraft.client.gui.components.AbstractWidget w) LOG.info("PLAY disconnected: {}", w.getMessage().getString());
			if (waited == 30) mc.stop();
			return;
		}
		if (mc.player == null || mc.level == null) {
			// Opening an old world asks about a backup first: carry on.
			if (screen != null && ++waited == 40) for (var child : screen.children())
				if (child instanceof AbstractButton b) {
					LOG.info("PLAY button \"{}\"", b.getMessage().getString());
					if (b.getMessage().getString().matches("(?i).*(I know what I'm doing|proceed|skip|without backup|continue|load anyway|yes).*")) {
						b.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
						return;
					}
				}
			return;
		}
		boolean host = ROLE.equals("host");
		if (host && !published) {
			published = true;
			MinecraftServer server = mc.getSingleplayerServer();
			server.execute(() -> server.setUsesAuthentication(false));  // test names, no accounts
			var names = new StringBuilder("dhg host");
			for (int i = 1; i < PLAYERS; i++) names.append(" Tester").append(i);
			say(mc, names.toString());
		}
		if (together < 0) {
			if (mc.level.players().size() < PLAYERS) return;
			LOG.info("PLAY everyone is here");
		}
		step(mc, ++together, host);
	}

	private void step(Minecraft mc, int t, boolean host) {
		String status = PlayerHeroes.status();
		if (!status.equals(statusBefore) && t % 20 == 0) LOG.info("PLAY t={} {} fps, {}", t, mc.getFps(), statusBefore = status);
		if (t == 5 && host && !PLAIN) say(mc, "dhg play heroes");
		if (t == 20 && !PLAIN) say(mc, "dhg hero " + HEROES.get(INDEX));
		if (t == 60 && host) {
			say(mc, "tp @s 48 180 -183 180 5");
			for (int i = 1; i < PLAYERS; i++) say(mc, "tp Tester" + i + " " + (45.5 + (i - 1) * 2.2) + " 180 -188 0 0");
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		}
		if (host) {
			if (t == 100) shot(mc, "1-lobby-standing");
			if (t == 128) shot(mc, "2-lobby-running");
			if (t == 172) shot(mc, "3-lobby-jumping");
			if (t == 212) shot(mc, "4-lobby-crouched");
			if (t == 246) shot(mc, "5-lobby-punching");
			if (t == 260) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			if (t == 280) shot(mc, "6-lobby-own-hero");
			if (t == 285) mc.options.setCameraType(CameraType.FIRST_PERSON);
		} else {
			mc.options.keyLeft.setDown(t >= 120 && t < 130);
			mc.options.keyRight.setDown(t >= 135 && t < 145);
			mc.options.keyJump.setDown(t >= 168 && t < 171);
			mc.options.keyShift.setDown(t >= 195 && t < 220);
			if (t >= 235 && t < 260 && t % 7 == 0) KeyMapping.click(mc.options.keyAttack.getDefaultKey());
		}
		// Over the network, unlike in PlayAlone.
		if (INDEX == 2 && t == 262) KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(com.mojang.blaze3d.platform.InputConstants.KEY_F7));
		if (INDEX == 2 && t == 280) PlayAlone.type(mc, "From another computer");
		if (INDEX == 2 && t == 285 && mc.gui.screen() != null) mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
		if (t == 300) say(mc, "dhg ready");
		if (t == 420 && host) shot(mc, "7-start");
		if (t == 460 && host) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		if (t == 480 && host) shot(mc, "8-start-own-hero");
		if (host && t == FIGHT) {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			say(mc, "tp Tester1 92 122 27 -90 0");
			say(mc, "tp Tester2 93.4 122 27 90 0");
			if (PLAIN) for (String item : List.of("bow", "ender_pearl 4", "golden_apple", "iron_helmet", "bread 5")) say(mc, "give Tester2 " + item);
			say(mc, "tp @s 92.7 122 23.5 0 10");
		}
		var loser = mc.level.players().stream().filter(p -> p.getScoreboardName().equals("Tester2")).findFirst().orElse(null);
		// Players don't see those who watch, but the player list says who does.
		var listed = mc.getConnection().getPlayerInfo("Tester2");
		if (t > FIGHT + 40 && over < 0) {
			if (listed == null || listed.getGameMode() == net.minecraft.world.level.GameType.SPECTATOR) {
				over = t;
				LOG.info("PLAY Tester2 is out after {} s of fighting", (t - FIGHT - 40) / 20);
			} else if (t > FIGHT + LONGEST_FIGHT) {
				over = t;
				LOG.error("PLAY FAILED: Tester2 is still in, health {}", loser == null ? "?" : loser.getHealth());
			}
			if (INDEX == 1 && over >= 0) {
				mc.options.keyUp.setDown(false);
				mc.options.keyJump.setDown(false);
			} else if (INDEX == 1 && loser != null) {
				// Keeps after the other, looking at them.
				mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, loser.getEyePosition());
				double apart = loser.distanceTo(mc.player);
				mc.options.keyUp.setDown(apart > 1.8);
				mc.options.keyJump.setDown(apart > 1.8 && mc.player.horizontalCollision);
				if (t % 11 == 0) KeyMapping.click(mc.options.keyAttack.getDefaultKey());
			}
			if (host && t % 100 == 0 && loser != null) LOG.info("PLAY Tester2 has {} health", loser.getHealth());
		}
		if (host && t > FIGHT + 40 && t < FIGHT + 100 && t % 15 == 0) shot(mc, "9-fight-" + (t - FIGHT));
		if (over < 0) return;
		if (PLAIN && INDEX == 1) {
			// The killer picks one of three things the other had.
			if (t == over + 45) shot(mc, "11-kill-roll");
			if (t == over + 50) KeyMapping.click(mc.options.keyHotbarSlots[2].getDefaultKey());
			if (t == over + 75) LOG.info("PLAY the killer has {}", mc.player.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).toList());
		}
		if (host && t == over + 10) shot(mc, "10-out");
		if (host && t == over + 90) say(mc, "dhg stop");
		if (host && t == over + 15) LOG.info("PLAY playing on: {}", mc.getConnection().getOnlinePlayers().stream().map(p -> p.getProfile().name() + " " + p.getGameMode()).toList());
		if (INDEX == 2 && t == over + 15) LOG.info("PLAY watching from {}", mc.player.position());
		if (host && t == over + 110) {
			LOG.info("PLAY done, {} fps", mc.getFps());
		}
		if (t == over + (host ? 200 : 140)) mc.stop();
	}

	private static void say(Minecraft mc, String command) {
		mc.getConnection().sendCommand(command);
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> LOG.info("PLAY picture {}", text.getString()));
	}
}
