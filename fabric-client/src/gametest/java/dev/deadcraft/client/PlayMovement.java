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
 * a jump, a climb, both gaps, the stairs in a slide, the slot and the shaft. Then falls off, and turns it all off again.
 */
public final class PlayMovement implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private int t = -1, since, waited, dashedAt = -1;
	private String step = "start";
	private double x, y, z, x0, y0, z0, fastest;
	private boolean slid, glided;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("movement")) {
			ClientTickEvents.END_CLIENT_TICK.register(this::tick);
			net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(context -> frame());
		}
	}

	private long frameAt;
	private double frameX, off;
	private int even;
	private int kicking, kickAt = -1;
	private boolean climbed;

	/** Running straight, each frame should have moved as far as the time since the last says. */
	private void frame() {
		var mc = Minecraft.getInstance();
		if (mc.player == null || HeroMovement.hero() == null) return;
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

	private static KeyMapping dash() {
		return KeyMapping.get("key.deadcraft.dash");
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
		if (in > 400) {
			LOG.error("PLAY FAILED: stuck at {}, at {} {} {}", step, f(x), f(y), f(z));
			Screenshot.grab(mc.gameDirectory, "m-stuck.png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
			mc.stop();
			return;
		}
		if (mc.gui.screen() instanceof GuideScreen) mc.gui.screen().onClose();
		if (t == 20) mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().getCommands().performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack(), "time set noon"));
		var o = mc.options;
		x = mc.player.getX() - x0;
		y = mc.player.getY() - y0;
		z = mc.player.getZ() - z0;
		var hero = HeroMovement.hero();
		boolean ground = hero != null && hero.grounded;
		if (hero != null) fastest = Math.max(fastest, hero.speed() / 64);
		if (!step.equals("start") && !step.equals("fall") && !step.equals("off")) {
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
				if (in == 40) LOG.info("PLAY {}", dev.deadcraft.client.hero.HeroRenderer.command(System.getProperty("deadcraft.playHero", "unicorn")));
				if (in == 60) LOG.info("PLAY {}", HeroMovement.course());
				if (in > 100 && HeroMovement.moving() && ground) {
					x0 = Math.floor(mc.player.getX()) + 0.5;
					y0 = mc.player.getY();
					z0 = mc.player.getZ();
					next(mc, "run");
				}
			}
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
				if (x > (System.getProperty("deadcraft.playHero", "unicorn").equals("unicorn") ? 64.5 : 65.4) && dashedAt < 0) {
					hold(dash(), true);
					dashedAt = t;
				}
				if (dashedAt > 0) hold(o.keyJump, t - dashedAt > 8 && t - dashedAt < 14);
				if (t - dashedAt == 14) hold(dash(), false);
				if (x > 80 && ground) next(mc, "stairs");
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
					LOG.info("PLAY sounds: {}", MoveSounds.played);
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
					LOG.info("PLAY {}", HeroMovement.turn(false));
					next(mc, "off");
				}
			}
			case "off" -> {
				// Minecraft's own movement again: Minecraft's jump is 1.25 blocks.
				if (in == 20) hold(o.keyJump, true);
				if (in == 22) hold(o.keyJump, false);
				if (in > 20) fastest = in == 21 ? 0 : Math.max(fastest, y);
				if (in == 50) {
					LOG.info(!HeroMovement.moving() && Math.abs(fastest - 1.25) < 0.05 ? "PLAY off again: Minecraft's own jump" : "PLAY FAILED: still not Minecraft's jump, " + f(fastest));
					LOG.info("PLAY movement finished");
					mc.stop();
				}
			}
			default -> {}
		}
	}
}
