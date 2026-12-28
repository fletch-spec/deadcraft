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
 * What someone meets the first time, in a real client with an empty game folder: "Play Deadcraft" on the title screen makes the world, the heroes open by
 * themselves, how to play, feedback, bots, a match that begins; then the world is left and opened again
 * ({@code tools/play-together.ps1 -First}).
 */
public final class PlayAlone implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private static final int[][] SIZES = {{1920, 1080}, {854, 480}};
	private int t = -1, waited, visits, greeting, inMatch = -1;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("first")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void check(boolean right, String what) {
		if (right) LOG.info("PLAY {}", what);
		else LOG.error("PLAY FAILED: not {}; the screen is {}", what, Minecraft.getInstance().gui.screen());
	}

	private void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			t = -1;
			if (!(mc.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen screen)) {
				if (++waited > 2400) {
					check(false, "in the world after two minutes");
					mc.stop();
				}
				return;
			}
			if (++waited == 160) shot(mc, "0-title-" + visits);
			if (waited < 180) return;
			waited = 0;
			var button = screen.children().stream().filter(c -> c instanceof AbstractButton b && b.getMessage().getString().equals("Play Deadcraft")).findFirst();
			check(button.isPresent(), "a button to play");
			if (button.isEmpty()) mc.stop();
			else ((AbstractButton) button.get()).onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
			visits++;
			return;
		}
		waited = 0;
		t++;
		if (visits > 1) {
			if (t == 60) check(mc.player.getY() > 200 && mc.gameMode.getPlayerMode() == net.minecraft.world.level.GameType.ADVENTURE, "back in the lobby at " + mc.player.position());
			if (t == 80) {
				LOG.info("PLAY done, {} fps", mc.getFps());
				mc.stop();
			}
			return;
		}
		// They come with the server's greeting, which can take a moment on a busy computer.
		if (t == 40 && !(mc.gui.screen() instanceof HeroScreen) && greeting++ < 100) t--;
		if (t == 41) check(mc.gui.screen() instanceof HeroScreen, "the heroes by themselves");
		if (t == 48) shot(mc, "1-heroes-first");
		if (t == 50 && mc.gui.screen() != null) mc.gui.screen().onClose();
		if (t == 54) {
			check(mc.player.getY() > 200 && mc.gameMode.getPlayerMode() == net.minecraft.world.level.GameType.ADVENTURE, "in the lobby at " + mc.player.position());
			check(NightFog.on(), "night");
			shot(mc, "2-lobby");
		}
		if (t == 60) KeyMapping.click(key(com.mojang.blaze3d.platform.InputConstants.KEY_H));
		for (int i = 0; i < SIZES.length; i++) {
			if (t == 64 + i * 12) {
				check(mc.gui.screen() instanceof GuideScreen, "how to play");
				mc.getWindow().setWindowed(SIZES[i][0], SIZES[i][1]);
				mc.resizeGui();
			}
			if (t == 72 + i * 12) shot(mc, "3-guide-" + SIZES[i][0]);
		}
		if (t == 90 && mc.gui.screen() != null) mc.gui.screen().onClose();
		if (t == 92) mc.gui.setPauseScreen(false, false);
		if (t == 98) shot(mc, "4-pause");
		if (t == 100) mc.gui.setScreen(null);
		if (t == 104) KeyMapping.click(key(com.mojang.blaze3d.platform.InputConstants.KEY_F7));
		if (t == 119) type(mc, "A \"test\" of the picture");
		if (t == 124) shot(mc, "5-feedback-picture");
		if (t == 129 && mc.gui.screen() != null) mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
		if (t == 170) KeyMapping.click(key(com.mojang.blaze3d.platform.InputConstants.KEY_F6));
		if (t == 176) type(mc, "Only words");
		if (t == 180 && mc.gui.screen() != null) mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
		if (t == 190) mc.getConnection().sendCommand("dhg bots 5");
		if (t == 230) check(mc.getConnection().getOnlinePlayers().size() == 6, "five bots");
		// The city may still be going up.
		if (t >= 240 && t % 40 == 0 && inMatch < 0) mc.getConnection().sendCommand("dhg ready");
		if (inMatch < 0 && ArenaProps.standing().stream().anyMatch(p -> p.id() < dev.deadcraft.net.Payloads.PRACTICE)) inMatch = t;
		if (inMatch < 0 && t > 1600) {
			check(false, "in a match after 80 seconds");
			mc.stop();
		}
		if (inMatch >= 0 && t == inMatch + 300) {
			check(HeroMovement.moving(), "moving as a hero in a match, " + t / 20 + " s after the lobby opened");
			shot(mc, "6-match");
		}
		// "Save and Quit to Title", in the middle of a match.
		if (inMatch >= 0 && t == inMatch + 310) mc.disconnectFromWorld(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE);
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

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> LOG.info("PLAY picture {}", text.getString()));
	}
}
