package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Waits for the city to be built in a new match world, looks at it from many places, then plays six heroes in its busiest square and counts frames
 * ({@code tools/play-together.ps1 -Alone -Jvm '-Ddeadcraft.play=city'}). Other places to look from, relative to the city's middle:
 * {@code -Ddeadcraft.views=name,x,y,z,yaw,pitch;...}; {@code -Ddeadcraft.day=true}: without fog; {@code -Ddeadcraft.frames=false}: only look;
 * {@code tour}: without the six, but what there is to do.
 */
public final class PlayCity implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private static final int X = 4096, Y = 214, Z = 4096;
	/** Streets, roofs, below and above. */
	private static final String VIEWS = "square,0,8,-40,180,-8;lantern,-60,2,-52,90,-4;park,-80,4,60,45,2;canal,-40,7,0,-90,2;bridge,0,2,26,180,-5;hotel,0,3,40,0,-12;yard,90,3,70,-45,0;"
		+ "harbour,96,6,-50,-140,0;under,0,-14,10,180,0;roofs,-20,30,-60,120,12;above,0,95,120,180,35;down,0,150,0,180,90";

	/** With something of ours nine blocks ahead, or five. */
	private static final View[] LIFE = {new View("camp", 34.5, 6, -62, 180, 5), new View("pickup", 35.5, 6, -38, 180, 10), new View("boss:captain", 126.5, 0, 127, 180, 5), new View("boss:wither", 0.5, 26, -71, 180, -8),
		new View("boss:warden", 0.5, -16, 9, 180, 0), new View("boss:dragon", -118, 0, 125, 180, -20), new View("urn:", 0.5, 0, 129, 180, 10)};

	private record View(String name, double x, double y, double z, float yaw, float pitch) {}

	private final List<View> views = new ArrayList<>();
	private final List<Integer> frames = new ArrayList<>();
	private int t = -1, since, waited, stands;
	private long longest;
	private String step = "wait";

	@Override
	public void onInitializeClient() {
		if (!System.getProperty("deadcraft.play", "").equals("city")) return;
		for (String v : System.getProperty("deadcraft.views", VIEWS).split(";")) {
			var p = v.split(",");
			views.add(new View(p[0], number(p[1]), number(p[2]), number(p[3]), (float) number(p[4]), (float) number(p[5])));
		}
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private static double number(String s) {
		return Double.parseDouble(s);
	}

	/** Only what there is to do, with nobody about to end the match meanwhile. */
	private static boolean tour() {
		return System.getProperty("deadcraft.frames", "").equals("tour");
	}

	private void next(String to) {
		LOG.info("PLAY {} done after {} ticks", step, t - since);
		step = to;
		since = t;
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
		int in = t - since;
		var server = mc.getSingleplayerServer();
		if (in > 1500) {
			LOG.error("PLAY FAILED: stuck at {}, at {}", step, mc.player.position());
			mc.stop();
			return;
		}
		switch (step) {
			case "wait" -> {
				if (t == 5) say(mc, "gamerule send_command_feedback false");
				if (t == 1) {
					mc.options.enableVsync().set(false);
					mc.options.framerateLimit().set(260);
					mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
					mc.options.guiScale().set(Integer.getInteger("deadcraft.scale", 2));
					if (Boolean.getBoolean("deadcraft.big")) mc.getWindow().setWindowed(1920, 1080);
					mc.resizeGui();
				}
				for (long tick : server.getTickTimesNanos()) if (t > 150 || stands > 0) longest = Math.max(longest, tick);
				if (in == 60) shot(mc, "0-lobby");
				if (in == 30) say(mc, "dhg start");
				// The last of it to go up.
				if (stands == 0 && in % 10 == 0 && !server.overworld().getBlockState(new BlockPos(X + 160, Y - 1, Z + 167)).isAir()) stands = t;
				// Its light, and sending it.
				if (stands > 0 && t == stands + 60) {
					LOG.info("PLAY the city stands after {} s; the longest tick {} ms", stands / 20, longest / 1_000_000);
					if (Boolean.getBoolean("deadcraft.day")) say(mc, "dhg night off");
					say(mc, "gamemode spectator");
					next("look");
				}
			}
			case "look" -> {
				int k = (in - 20) / 40, turn = (in - 20) % 40;
				if (in < 20) return;
				if (k >= views.size()) {
					next(System.getProperty("deadcraft.frames", "true").equals("false") ? "end" : "start");
					return;
				}
				var v = views.get(k);
				if (turn == 0) go(mc, v);
				if (turn == 38) {
					LOG.info("PLAY {}: {} fps", v.name, mc.getFps());
					shot(mc, "1-" + (char) ('a' + k) + "-" + v.name);
				}
			}
			case "start" -> {
				if (in == 1) say(mc, "gamemode adventure");
				if (in == 2) say(mc, "dhg night on");
				if (in == 3) say(mc, "dhg bots " + (tour() ? 1 : 5));
				if (in == 30) say(mc, "dhg start");
				if (in == 100) shot(mc, "2-start");
				if (NightFog.on() && NightFog.blocks() < 60) next(tour() ? "life" : "fight");
			}
			case "fight" -> {
				// All six before the cathedral, where the most is in sight.
				if (in == 1) for (int i = 1; i <= 5; i++) say(mc, "tp Bot" + i + " " + (X - 9 + i * 3) + " " + (Y + 6) + " " + (Z - 46 - i % 2 * 3));
				if (in == 1) say(mc, "tp @s " + X + " " + (Y + 6) + " " + (Z - 38) + " 180 -5");
				if (in > 20 && in % 20 == 0) frames.add(mc.getFps());
				if (in % 100 == 0) shot(mc, "3-fight" + in);
				// Marks as the server would send them.
				if (in == 101) Marks.set(new dev.deadcraft.net.Payloads.Marks(List.of(mark("urn", 20, 60, "Soul Urn"), mark("dropoff", -97, -10, "Drowned Steps"), mark("boss", 126, 118, "The Captain"))));
				// And the border, partly closed.
				if (in == 102) say(mc, "worldborder set 200");
				if (in == 130) KeyMapping.set(map(), true);
				if (in == 150) {
					shot(mc, "4-map");
					KeyMapping.set(map(), false);
				}
				if (in >= 420) {
					LOG.info("PLAY six in the square: fps second by second {}", frames);
					Marks.clear();
					next("life");
				}
			}
			// What there is to do, each where the city has it.
			case "life" -> {
				if (in == 1) say(mc, "worldborder set 340");
				if (in == 2) say(mc, "dhg souls 9200");
				if (in == 3) for (int i = 1; i <= 5; i++) say(mc, "tp Bot" + i + " " + (X + 142) + " " + (Y + 1) + " " + (Z - 100 - i * 3));
				int k = (in - 10) / 90, turn = (in - 10) % 90;
				if (in < 10) return;
				if (k >= LIFE.length) {
					LOG.info("PLAY the longest tick since the match began {} ms", longest / 1_000_000);
					next("end");
					return;
				}
				var v = LIFE[k];
				if (turn == 0) {
					go(mc, v);
					longest = 0;
				}
				// A boss or an urn before its minute.
				if (turn == 5 && v.name.contains(":")) say(mc, String.format(java.util.Locale.ROOT, "execute positioned %.1f %.1f %.1f run dhg put %s", X + v.x, Y + v.y, Z + v.z - (v.name.startsWith("boss") ? 9 : 5), v.name.replace(':', ' ').replace("urn ", "urn")));
				for (long tick : server.getTickTimesNanos()) if (turn > 60) longest = Math.max(longest, tick);
				if (v.name.startsWith("urn") && turn == 55) KeyMapping.set(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_W), true);
				if (turn == 50 || turn == 85) {
					LOG.info("PLAY {}: {} fps, a tick {} ms", v.name, mc.getFps(), String.format("%.1f", server.getAverageTickTimeNanos() / 1e6));
					shot(mc, "5-" + (char) ('a' + k) + "-" + v.name.replace(':', '-') + turn);
				}
				if (turn == 86) KeyMapping.set(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_W), false);
			}
			case "end" -> {
				if (in == 5) {
					LOG.info("PLAY done");
					mc.stop();
				}
			}
			default -> throw new IllegalStateException(step);
		}
	}

	private static dev.deadcraft.net.Payloads.Mark mark(String kind, int x, int z, String text) {
		return new dev.deadcraft.net.Payloads.Mark(kind, -1, X + x, Y, Z + z, text);
	}

	private static InputConstants.Key map() {
		return InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_M);
	}

	private static void go(Minecraft mc, View v) {
		say(mc, String.format(java.util.Locale.ROOT, "tp @s %.1f %.1f %.1f %.1f %.1f", X + v.x, Y + v.y, Z + v.z, v.yaw, v.pitch));
	}

	private static void say(Minecraft mc, String command) {
		mc.getConnection().sendCommand(command);
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> {});
	}
}
