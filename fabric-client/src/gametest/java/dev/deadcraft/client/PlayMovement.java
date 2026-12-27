package dev.deadcraft.client;

import dev.deadcraft.move.HeroMove;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs the movement course by itself, with the keys, in any world of its own ({@code tools/play-together.ps1 -Alone -World <world> -Jvm -Ddeadcraft.play=movement}):
 * a jump, a climb, both gaps, the stairs in a slide, the slot and the shaft. Then falls off. With -Ddeadcraft.local without the
 * server's part in it, and turns it all off again at the end. {@code tools/play-together.ps1 -Course}: several do it together, and what
 * each does and sees goes to {@code trace.csv}, for {@code tools/seen.py}.
 */
public final class PlayMovement implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	static final boolean TOGETHER = Boolean.getBoolean("deadcraft.course"), LOCAL = Boolean.getBoolean("deadcraft.local");
	private static final int INDEX = Integer.getInteger("deadcraft.index", 0), PLAYERS = Integer.getInteger("deadcraft.players", 1);
	/** What the second player tries that isn't possible, one after another, while the first watches. */
	private static final java.util.List<String> CHEATS = Boolean.getBoolean("deadcraft.cheat") ? java.util.List.of("honest", "speed", "teleport", "fly", "vanilla") : java.util.List.of();
	private int cheat;
	private static java.io.PrintWriter trace;
	private int t = -1, since, waited, dashedAt = -1;
	private String step = "start";
	private double x, y, z, x0, y0, z0, fastest;
	private boolean slid, glided;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("movement") || TOGETHER) {
			if (TOGETHER) HeroMovement.watcher = (step, h) -> trace("me", HeroMovement.session, step, h.x / 64, h.y / 64, h.z / 64);
			ClientTickEvents.END_CLIENT_TICK.register(this::tick);
			net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(context -> frame());
		}
	}

	private long frameAt;
	private double frameX, off;
	private int even;
	private int kicking, kickAt = -1;
	private boolean climbed;
	/** Where the other was in the last frame; between frames Minecraft may have moved them its own way. */
	private net.minecraft.world.phys.Vec3 drawn;

	private static void trace(String what, int session, double step, double x, double y, double z) {
		try {
			if (trace == null) trace = new java.io.PrintWriter(java.nio.file.Files.newBufferedWriter(java.nio.file.Path.of("trace.csv")), false);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		trace.printf(java.util.Locale.ROOT, "%s,%d,%.3f,%.4f,%.4f,%.4f%n", what, session, step, x, y, z);
	}

	/** Running straight, each frame should have moved as far as the time since the last says. */
	private void frame() {
		var mc = Minecraft.getInstance();
		if (mc.player == null || HeroMovement.hero() == null) return;
		if (TOGETHER) for (var p : mc.level.players()) if (p != mc.player && !Double.isNaN(Others.step(p.getId()))) {
			trace("saw " + p.getScoreboardName(), Others.session(p.getId()), Others.step(p.getId()), p.getX(), p.getY(), p.getZ());
			drawn = p.position();
		}
		long now = HeroMovement.frameNanos();
		double px = mc.player.getX(), dt = (now - frameAt) / 1e9;
		if (step.equals("run") && t - since > 80 && dt < 0.1 && HeroMovement.hero().speed() > 306) {
			off = Math.max(off, Math.abs(px - frameX - dt * HeroMovement.hero().speed() / 64));
			even++;
		}
		frameAt = now;
		frameX = px;
		var playing = dev.deadcraft.client.hero.HeroRenderer.playing();
		if (step.equals("wall jump") && playing != null && playing.clip().startsWith("dash_air_")) {
			if (kicking++ == 0) {
				kickAt = t;
				LOG.info("PLAY the kick off the wall plays {}", playing.clip());
			}
		}
	}

	private void next(Minecraft mc, String to) {
		LOG.info("PLAY {} done after {} ticks, at {} {} {}, {} blocks/s, stamina {}", step, t - since, f(x), f(y), f(z), f(HeroMovement.hero() == null ? 0 : HeroMovement.hero().speed() / 64),
			f(HeroMovement.hero() == null ? 0 : HeroMovement.hero().stamina));
		Screenshot.grab(mc.gameDirectory, "m-" + step + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
		step = to;
		since = t;
		dashedAt = -1;
	}

	private static String f(double v) {
		return String.format("%.2f", v);
	}

	private static void hold(KeyMapping key, boolean down) {
		key.setDown(down);
	}

	private static String hero() {
		return System.getProperty("deadcraft.playHero" + INDEX, System.getProperty("deadcraft.playHero", "unicorn"));
	}

	private static java.lang.reflect.Field field(String name) {
		try {
			var f = HeroMovement.class.getDeclaredField(name);
			f.setAccessible(true);
			return f;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Back at the start: the first hits the second, who is pushed and shown pushed. */
	private void hit(Minecraft mc, int in) {
		var other = mc.level.players().stream().filter(p -> p != mc.player).findFirst().orElse(null);
		if (INDEX == 0) {
			if (in < 100 || other == null) return;
			if (in == 100) mc.getConnection().sendCommand(String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f -90 10", other.getX() - 1.6, other.getY(), other.getZ()));
			var way = other.getEyePosition().subtract(mc.gameRenderer.mainCamera().position());
			mc.player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
			mc.player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
			if (in == 140) KeyMapping.click(mc.options.keyAttack.getDefaultKey());
			if (in == 143) Screenshot.grab(mc.gameDirectory, "m-hit.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
			if (in > 140) pushed = Math.max(pushed, Math.hypot(other.getX() - mc.player.getX(), other.getZ() - mc.player.getZ()));
			if (in == 200) {
				LOG.info("PLAY {}the other was hit, and seen pushed to {} blocks away", pushed > 1.9 ? "" : "FAILED: ", f(pushed));
				next(mc, "wait");
			}
		} else {
			if (in == 99) x0 = mc.player.getX();
			if (in > 99) pushed = Math.max(pushed, mc.player.getX() - x0);
			if (in == 300) {
				LOG.info("PLAY {}hit, and pushed {} blocks; health {}", pushed > 0.3 ? "" : "FAILED: ", f(pushed), mc.player.getHealth());
				next(mc, "wait");
			}
		}
	}

	private double pushed;

	private final java.util.ArrayDeque<double[]> ways = new java.util.ArrayDeque<>();
	private double quickest, highest;

	/** The other's fastest second and highest place, as shown here, each time they've begun something else. */
	private void watch(Minecraft mc, int in) {
		var other = mc.level.players().stream().filter(p -> p != mc.player).findFirst().orElse(null);
		if (other == null) {
			// Gone, after the last.
			if (cheat == CHEATS.size() - 1) judge();
			if (cheat == CHEATS.size()) done(mc);
			return;
		}
		if (drawn == null) return;
		double ox = drawn.x - x0, oy = drawn.y - y0, oz = drawn.z - z0;
		ways.add(new double[] {ox, oz});
		if (ways.size() <= 20) return;
		var was = ways.remove();
		double far = Math.hypot(ox - was[0], oz - was[1]);
		if (ox < 1 && was[0] > 3) {
			// Back at the start for the next one.
			ways.clear();
			judge();
			return;
		}
		quickest = Math.max(quickest, far);
		highest = Math.max(highest, oy);
	}

	private void judge() {
		LOG.info("PLAY {}{}: {} blocks in the fastest second, {} blocks up at most", quickest < 7.5 && highest < 1.5 ? "" : "FAILED: ", CHEATS.get(cheat++), f(quickest), f(highest));
		quickest = highest = 0;
	}

	/** Eight seconds of it, on the course's flat start; the other player and the server say what came of it. */
	private void cheat(Minecraft mc, int in) {
		mc.player.setYRot(-90);
		var hero = HeroMovement.hero();
		String what = CHEATS.get(cheat);
		hold(mc.options.keyUp, in < 160 && !what.equals("vanilla"));
		try {
			if (in < 160) switch (what) {
				case "honest" -> {}
				// Three times as many steps as there is time for.
				case "speed" -> field("rest").setDouble(null, field("rest").getDouble(null) + 0.1);
				case "teleport" -> {
					if (in % 40 == 20) hero.x += 15 * 64;
				}
				case "fly" -> {
					hero.y = Math.max(hero.y, y0 * 64 + in * 4);
					hero.vy = 0;
				}
				case "vanilla" -> {
					// Says it has stopped moving as a hero, and goes on in Minecraft's way.
					if (in == 0) HeroMovement.steer(new dev.deadcraft.net.Payloads.Steer(false, ""));
					mc.player.setPos(mc.player.getX() + 0.6, mc.player.getY(), mc.player.getZ());
				}
				default -> throw new AssertionError(what);
			}
		} catch (IllegalAccessException e) {
			throw new AssertionError(e);
		}
		if (in == 180) {
			LOG.info("PLAY tried {}: put {} times, now at {} {} {}", what, HeroMovement.timesPut, f(x), f(y), f(z));
			HeroMovement.steer(new dev.deadcraft.net.Payloads.Steer(true, hero()));
			mc.getConnection().sendCommand("dhg course");
		}
		if (in == 240) {
			if (++cheat == CHEATS.size()) done(mc);
			else since = t;
		}
	}

	private static void done(Minecraft mc) {
		if (trace != null) trace.close();
		LOG.info("PLAY movement finished");
		mc.stop();
	}

	private static KeyMapping dash() {
		return KeyMapping.get("key.deadcraft.dash");
	}

	private void tick(Minecraft mc) {
		if (trace != null) trace.flush();
		if (mc.player == null || mc.level == null) {
			var screen = mc.gui.screen();
			if (screen != null && ++waited % 40 == 0) for (var child : screen.children())
				if (child instanceof AbstractButton b && b.getMessage().getString().matches("(?i).*(I know what I'm doing|proceed|skip|without backup|continue|load anyway|yes).*")) {
					b.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
					return;
				}
			return;
		}
		if (TOGETHER && t < 0 && (mc.getConnection().getOnlinePlayers().size() < PLAYERS || INDEX == 0 && !mc.getSingleplayerServer().isPublished())) return;
		t++;
		int in = t - since;
		if (in > (step.equals("cheat") || step.equals("wait") ? 1200 : step.equals("watch") ? 3000 : 400)) {
			LOG.error("PLAY FAILED: stuck at {}, at {} {} {}", step, f(x), f(y), f(z));
			Screenshot.grab(mc.gameDirectory, "m-stuck.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
			mc.stop();
			return;
		}
		if (mc.gui.screen() instanceof GuideScreen) mc.gui.screen().onClose();
		if (t == 20 && INDEX == 0) mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().getCommands().performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack(), "time set noon"));
		// Nobody can be hit in creative.
		if (t == 25 && TOGETHER && INDEX == 0) mc.getConnection().sendCommand("gamemode adventure @a");
		var o = mc.options;
		x = mc.player.getX() - x0;
		y = mc.player.getY() - y0;
		z = mc.player.getZ() - z0;
		var hero = HeroMovement.hero();
		boolean ground = hero != null && hero.grounded;
		if (hero != null) fastest = Math.max(fastest, hero.speed() / 64);
		if (!step.equals("start") && !step.equals("fall") && !step.equals("off") && !step.equals("cheat") && !step.equals("hit") && !step.equals("wait")) {
			mc.player.setYRot(-90);
			mc.player.setXRot(8);
			if (y < -20) {
				LOG.error("PLAY FAILED: fell at {}, at {} {} {}", step, f(x), f(y), f(z));
				mc.stop();
				return;
			}
		}
		switch (step) {
			case "start" -> {
				if (in == 40 && LOCAL) {
					LOG.info("PLAY {}", dev.deadcraft.client.hero.HeroRenderer.command(hero()));
					HeroMovement.turn(true);
				}
				if (in == 60 + INDEX * 30) LOG.info("PLAY {}", HeroMovement.course());
				if (in == 100 && !LOCAL) mc.getConnection().sendCommand("dhg hero " + switch (hero()) {
					case "atlas" -> "abrams";
					case "inferno" -> "infernus";
					case "gigawatt" -> "seven";
					case "unicorn" -> "celeste";
					default -> hero();
				});
				if (in > 140 && HeroMovement.moving() && ground && (LOCAL || HeroMovement.steered())) {
					if (!dev.deadcraft.client.hero.HeroRenderer.heroName().equals(hero())) LOG.error("PLAY FAILED: playing {}", dev.deadcraft.client.hero.HeroRenderer.heroName());
					x0 = Math.floor(mc.player.getX()) + 0.5;
					y0 = mc.player.getY();
					z0 = mc.player.getZ();
					next(mc, CHEATS.isEmpty() ? "run" : INDEX == 0 ? "watch" : "cheat");
				}
			}
			case "cheat" -> cheat(mc, in);
			case "watch" -> watch(mc, in);
			case "run" -> {
				hold(o.keyUp, true);
				if (in == 30) hold(dash(), true);
				if (in == 33) Screenshot.grab(mc.gameDirectory, "m-dash.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
				if (in == 35) hold(dash(), false);
				if (x > 43.2) next(mc, "block");
			}
			case "block" -> {
				hold(o.keyJump, y < 0.9 && x < 45);
				if (x > 49.2) next(mc, "climb");
			}
			case "climb" -> {
				hold(o.keyJump, y < 1.9);
				if (y > 1.9 && ground) {
					hold(o.keyJump, false);
					next(mc, "gap");
				}
			}
			case "gap" -> {
				if (x > 57.3 && ground) hold(o.keyJump, true);
				if (x > 59) hold(o.keyJump, false);
				if (x > 62 && ground) next(mc, "far gap");
			}
			case "far gap" -> {
				// A dash from 65.3 to 66 and a jump just before the edge (69.5), held to climb the other one, gets every hero over.
				if (x > 65.3 && dashedAt < 0) {
					hold(dash(), true);
					dashedAt = t;
				}
				if (dashedAt > 0) hold(o.keyJump, x > 68.9);
				if (x > 73) hold(dash(), false);
				if (x > 80 && ground) {
					hold(o.keyJump, false);
					next(mc, "stairs");
				}
			}
			case "stairs" -> {
				if (x > 92 && dashedAt < 0) {
					hold(dash(), true);
					dashedAt = t;
				}
				if (dashedAt > 0 && t - dashedAt > 8) hold(o.keyShift, true);
				slid |= hero.mode == HeroMove.Mode.SLIDE;
				if (x > 106 && x < 106.6) Screenshot.grab(mc.gameDirectory, "m-slide.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
				if (x > 118 && x < 120) Screenshot.grab(mc.gameDirectory, "m-slide-flat.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
				if (x > 128) {
					hold(dash(), false);
					hold(o.keyShift, false);
					LOG.info(slid ? "PLAY slid under the slot" : "PLAY FAILED: didn't slide");
					next(mc, "shaft");
				}
			}
			case "shaft" -> {
				hold(o.keyUp, x < 148.3);
				if (x > 148.3 && hero.speed() < 40 || z > 0.5) {
					hold(o.keyRight, true);
					if (z > 1.15) next(mc, "wall jump");
				}
			}
			case "wall jump" -> {
				if (in == 2) hold(o.keyJump, true);
				if (in == 5) hold(o.keyJump, false);
				if (in == 8) hold(o.keyJump, true);
				if (in > 8) {
					hold(o.keyRight, false);
					hold(o.keyUp, true);
					hold(o.keyJump, hero.vy < 60);
				}
				if (kickAt >= 0 && t - kickAt <= 3) Screenshot.grab(mc.gameDirectory, "m-kick-" + (t - kickAt) + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
				climbed |= hero.mode == HeroMove.Mode.CLIMB;
				// Crouch held over the ledge: on into a slide.
				hold(o.keyShift, hero.mode == HeroMove.Mode.CLIMB || hero.mode == HeroMove.Mode.SLIDE);
				if (hero.mode == HeroMove.Mode.SLIDE && hero.speed() > 480) {
					if (x > 153) Screenshot.grab(mc.gameDirectory, "m-glide.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
					glided = true;
				}
				if (x > (glided ? 154.5 : 153) && ground) {
					hold(o.keyJump, false);
					hold(o.keyShift, false);
					hold(o.keyUp, false);
					LOG.info(glided ? "PLAY slid on out of the climb" : climbed ? "PLAY FAILED: no slide out of the climb" : "PLAY over the ledge without a climb");
					next(mc, "end");
				}
			}
			case "end" -> {
				if (in == 30) {
					LOG.info("PLAY {}frames move evenly: {} of them, at most {} blocks from where they should be", even > 50 && off < 0.002 ? "" : "FAILED: ", even, String.format("%.5f", off));
					// The settings: kept in a file, and back again.
					MoveSettings.RING.say(500);
					boolean set = MoveSettings.RING.share() == 1.5f && java.nio.file.Files.exists(java.nio.file.Path.of("config/deadcraft-movement.properties"));
					MoveSettings.reset();
					LOG.info("PLAY {}settings: {} {} {}", set && MoveSettings.RING.share() == 0.3f ? "" : "FAILED: ", MoveSettings.RING.say(null), MoveSettings.SOUND.say(null), MoveSettings.LAG.say(null));
					LOG.info("PLAY {}wall jumps showed for {} frames", kicking > 5 ? "" : "FAILED: ", kicking);
					LOG.info("PLAY top speed {} blocks/s; {}", f(fastest), HeroMovement.status());
					LOG.info("PLAY sounds: {}; of others: {}; put {} times", MoveSounds.played, MoveSounds.heard, HeroMovement.timesPut);
					mc.player.setYRot(0);
					next(mc, "fall");
				}
			}
			case "fall" -> {
				mc.player.setYRot(0);
				hold(o.keyUp, true);
				if (Math.abs(x) < 3 && Math.abs(y) < 0.1 && in > 40) {
					hold(o.keyUp, false);
					LOG.info("PLAY health after the fall: {}", mc.player.getHealth());
					if (LOCAL) LOG.info("PLAY {}", HeroMovement.turn(false));
					x0 = mc.player.getX();
					z0 = mc.player.getZ();
					next(mc, LOCAL ? "off" : TOGETHER ? "hit" : "wait");
				}
			}
			case "hit" -> hit(mc, in);
			case "wait" -> {
				// The host's world goes with the host: last.
				if (in == (INDEX == 0 && TOGETHER ? 120 : 20)) done(mc);
			}
			case "off" -> {
				// Minecraft's own movement again: Minecraft's jump is 1.25 blocks.
				if (in == 20) hold(o.keyJump, true);
				if (in == 22) hold(o.keyJump, false);
				if (in > 20) fastest = in == 21 ? 0 : Math.max(fastest, y);
				if (in == 50) {
					LOG.info(!HeroMovement.moving() && Math.abs(fastest - 1.25) < 0.05 ? "PLAY off again: Minecraft's own jump" : "PLAY FAILED: still not Minecraft's jump, " + f(fastest));
					done(mc);
				}
			}
			default -> {}
		}
	}
}
