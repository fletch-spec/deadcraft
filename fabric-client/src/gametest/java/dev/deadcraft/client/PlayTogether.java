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
		// The course and the fight have scripts of their own, from here on.
		if (PlayMovement.TOGETHER || PlayFight.TOGETHER) return;
		if (together < 0) {
			if (mc.level.players().size() < PLAYERS) return;
			LOG.info("PLAY everyone is here");
		}
		step(mc, ++together, host);
	}

	private static final boolean NIGHT = Boolean.getBoolean("deadcraft.night");
	private int went = -1;

	/** On the islands at night: who is sent to the host, from near and far. */
	private void night(Minecraft mc, int t, boolean host) {
		if (mc.gui.screen() instanceof HeroScreen heroes) heroes.onClose();
		if (host && t == 5) say(mc, "dhg map islands");
		if (host && t == 40) say(mc, "dhg night on");
		if (host && t == 100) shot(mc, "n1-lobby");
		if (t == 110) say(mc, "dhg ready");
		if (went < 0) {
			if (t > 150 && NightFog.on() && NightFog.blocks() < 111) went = t;
			return;
		}
		int in = t - went;
		if (host) {
			if (in == 15) shot(mc, "n2-wide");
			if (in == 40) LOG.info("PLAY night, flying in: fog {}, sees {}", NightFog.blocks(), others(mc));
			if (in == 60) {
				say(mc, "tp @s 4096 215 10 0 -5");
				say(mc, "tp Tester1 4096 214 20");
				say(mc, "tp Tester2 " + (4096 - 28) + " 217 " + (-46));
			}
			if (in == 100) LOG.info("PLAY night, still wide: fog {}, sees {} (both)", NightFog.blocks(), others(mc));
			if (in == 640) {
				LOG.info("PLAY night, closed: fog {}, sees {} (Tester1)", NightFog.blocks(), others(mc));
				if (!others(mc).equals(List.of("Tester1"))) LOG.error("PLAY FAILED: hidden players");
				shot(mc, "n3-closed");
				say(mc, "tp Tester2 4100 214 18");
			}
			if (in == 660) {
				LOG.info("PLAY night, brought near: sees {} (both)", others(mc));
				if (others(mc).size() != 2) LOG.error("PLAY FAILED: a near player isn't there");
				shot(mc, "n4-near");
				say(mc, "tp Tester2 " + (4096 - 28) + " 217 " + (-46));
			}
			if (in == 680) {
				LOG.info("PLAY night, away again: sees {} (Tester1)", others(mc));
				if (!others(mc).equals(List.of("Tester1"))) LOG.error("PLAY FAILED: hidden players");
				say(mc, "dhg stop");
			}
			if (in == 720) say(mc, "dhg night off");
			if (in == 760) {
				LOG.info("PLAY day: fog {}, sees {}", NightFog.blocks(), others(mc));
				shot(mc, "n5-day");
			}
		}
		if (in == (host ? 800 : 780)) {
			LOG.info("PLAY done, {} fps", mc.getFps());
			mc.stop();
		}
	}

	private static List<String> others(Minecraft mc) {
		return mc.level.players().stream().filter(p -> p != mc.player).map(p -> p.getScoreboardName()).sorted().toList();
	}

	private void step(Minecraft mc, int t, boolean host) {
		if (NIGHT) {
			night(mc, t, host);
			return;
		}
		if (mc.gui.screen() instanceof HeroScreen heroes) heroes.onClose();
		String status = PlayerHeroes.status();
		if (!status.equals(statusBefore) && t % 20 == 0) LOG.info("PLAY t={} {} fps, {}", t, mc.getFps(), statusBefore = status);
		if (t == 20) say(mc, "dhg hero " + HEROES.get(INDEX));
		if (host && t == 100) {
			if (others(mc).size() != PLAYERS - 1) LOG.error("PLAY FAILED: only {} are here", others(mc));
			shot(mc, "1-lobby");
		}
		// Over the network, unlike in PlayAlone.
		if (INDEX == 2 && t == 262) KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(com.mojang.blaze3d.platform.InputConstants.KEY_F7));
		if (INDEX == 2 && t == 280) PlayAlone.type(mc, "From another computer");
		if (INDEX == 2 && t == 285 && mc.gui.screen() != null) mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
		if (t == 300) say(mc, "dhg ready");
		// Ten seconds of countdown, then some of the match.
		if (t == 620) {
			if (!HeroMovement.moving()) LOG.error("PLAY FAILED: not moving as a hero");
			shot(mc, "2-match");
		}
		if (host && t == 640) say(mc, "dhg stop");
		if (host && t == 700) LOG.info("PLAY done, {} fps", mc.getFps());
		if (t == (host ? 760 : 720)) mc.stop();
	}

	private static void say(Minecraft mc, String command) {
		mc.getConnection().sendCommand(command);
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> LOG.info("PLAY picture {}", text.getString()));
	}
}
