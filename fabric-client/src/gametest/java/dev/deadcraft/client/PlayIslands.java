package dev.deadcraft.client;

import dev.deadcraft.client.hero.ArenaProps;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Switches a world to the floating islands, looks at them, starts a match, glides, falls off, and switches back
 * ({@code tools/play-together.ps1 -Alone -Jvm '-Ddeadcraft.play=islands'}).
 */
public final class PlayIslands implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private int t = -1, since, waited;
	private String step = "switch";

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("islands")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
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
		net.minecraft.client.KeyMapping.get("key.deadcraft.dash").setDown(false);
		if (t == 10) say(mc, "dhg hero abrams");
		if (mc.gui.screen() instanceof HeroScreen heroes) heroes.onClose();
		int in = t - since;
		if (in > 900) {
			LOG.error("PLAY FAILED: stuck at {}, at {}", step, mc.player.position());
			mc.stop();
			return;
		}
		boolean there = mc.player.getX() > 2000;
		switch (step) {
			case "switch" -> {
				if (Boolean.getBoolean("deadcraft.trace") && there) {
					say(mc, "gamemode adventure");
					view(mc, 4096 + 56, 217, 4, 0, 0);
					next("route");
					return;
				}
				if (in == 20) say(mc, "dhg map");
				if (in == 25) say(mc, "dhg map islands");
				if (there) next("lobby");
			}
			case "lobby" -> {
				if (in == 100) shot(mc, "1-lobby");
				if (in == 100) LOG.info(NightFog.on() ? "PLAY it starts at night" : "PLAY FAILED: not night");
				if (in == 100) LOG.info(mc.options.keyShift.saveString().equals("key.keyboard.left.control") && DashKey.name().equals("Left Shift") ? "PLAY keys: dash {}, crouch {}, sprint {}" : "PLAY FAILED: keys {} {} {}", DashKey.name(), mc.options.keyShift.saveString(), mc.options.keySprint.saveString());
				if (in == 101) LOG.info("PLAY practice: statue {}, machine {}", ArenaProps.practice(false).isPresent(), ArenaProps.practice(true).isPresent());
				if (in == 102) say(mc, "gamemode spectator");
				// The machine up close, then from the side.
				if (in == 60) view(mc, 4096 + 4.5, 228, -126.6, 0, 8);
				if (in == 90) shot(mc, "0a-machine");
				if (in == 105) view(mc, 4096, 300, -100, 0, 45);
				if (in == 160) shot(mc, "2-above");
				if (in == 161) view(mc, 4096 - 95, 235, -50, -60, 15);
				if (in == 200) shot(mc, "3-side");
				if (in == 201) view(mc, 4096 - 30, 190, -62, -25, -20);
				if (in == 240) shot(mc, "4-below");
				if (in == 241) view(mc, 4096 + 8, 218, -20, 20, 10);
				if (in == 280) {
					shot(mc, "5-main");
					say(mc, "gamemode adventure");
					view(mc, 4096 + 56, 217, 4, 0, 0);
					next("route");
				}
			}
			case "route" -> {
				if (in == 30) {
					LOG.info("PLAY stamina {}", PlayAlone.stamina());
					// The gold pillars from the first start island up to the first high one.
					for (int z = 5; z < 33; z++) for (int x = 48; x < 72; x++) for (int y = 205; y < 230; y++) {
						var at = new net.minecraft.core.BlockPos(4096 + x, y, z);
						if (gold(mc, at) && gold(mc, at.east()) && gold(mc, at.west()) && gold(mc, at.north()) && gold(mc, at.south())) ways.add(at.above());
					}
					ways.add(new net.minecraft.core.BlockPos(4096 + 60, 224, 33));
					LOG.info("PLAY route {}", ways);
				}
				if (in > 30) route(mc, in);
			}
			case "start" -> {
				// Ready with a button on the tree: alone, that starts it.
				if (in == 1) view(mc, 4096 - 2.5, 228, -129.5, 122, 5);
				if (in == 20) shot(mc, "6-tree");
				if (in == 21) view(mc, 4096 - 3.2, 228, -131.5, 90, 5);
				if (in == 35) net.minecraft.client.KeyMapping.click(mc.options.keyUse.getDefaultKey());
				if (in == 45) shot(mc, "6b-pressed");
				if (in == 60 && mc.player.getZ() < -100) LOG.error("PLAY FAILED: the button didn't start it");
				if (in == 120) shot(mc, "6c-start");
				if (NightFog.on() && NightFog.blocks() < 111) next("landed");
			}
			case "landed" -> {
				if (in == 40) {
					boolean wings = !mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty();
					LOG.info(wings || mc.player.getY() > 220 || mc.player.getHealth() < 20 ? "PLAY FAILED: wings {}, at {}" : "PLAY on foot: {}, at {}", !wings, mc.player.position());
					shot(mc, "7-go");
					view(mc, 4096 + 7.5, 214, 0.5, -90, 0);
				}
				// Along the way out to the first start island.
				if (in == 60) mc.options.keyUp.setDown(true);
				if (in == 66 || in == 80 || in == 100) LOG.info("PLAY speed after {} ticks: {} blocks a second, sprinting {}", in - 60, Math.round(HeroMovement.hero().speed() / 64 * 100) / 100.0, mc.player.isSprinting());
				if (in == 101) mc.options.keyUp.setDown(false);
				if (in == 110) view(mc, 4096 - 3, 220, -40, 20, 12);
				if (in == 111) say(mc, "gamemode spectator");
				if (in == 112) view(mc, 4096 - 3, 226, -40, 10, 20);
				if (in == 260) {
					LOG.info("PLAY fog closed to {}", NightFog.blocks());
					shot(mc, "7b-night");
				}
				// The border: from inside, then outside, where it hurts a little at a time.
				if (in == 261) view(mc, 4096 + 70, 217, 0, -70, 5);
				if (in == 290) shot(mc, "7c-border");
				if (in == 291) {
					var one = ArenaProps.nearest(true).orElseThrow();
					double a = Math.toRadians(one.yaw());
					view(mc, one.at().getX() + 0.5 - Math.sin(a) * 5, one.at().getY(), one.at().getZ() + 0.5 + Math.cos(a) * 5, one.yaw() + 180, 0);
				}
				if (in == 320) shot(mc, "7d-machine");
				if (in == 321) {
					say(mc, "gamemode creative");
					say(mc, "fill 4200 213 -1 4204 213 3 minecraft:stone");
					view(mc, 4202, 215, 1, 90, 0);
				}
				if (in == 322) say(mc, "gamemode adventure");
				if (in == 340) health = mc.player.getHealth();
				if (in == 370) shot(mc, "7e-outside");
				if (in == 380) {
					float lost = health - mc.player.getHealth();
					LOG.info(lost > 2 && lost < 7 ? "PLAY outside the border: {} health lost in 2 s" : "PLAY FAILED: border took {}", lost);
					say(mc, "fill 4200 213 -1 4204 213 3 minecraft:air");
				}
				if (in == 381) {
					say(mc, "gamemode adventure");
					// Between the islands.
					say(mc, "tp @s " + (4096 + 45) + " 205 25");
					next("fall");
				}
			}
			case "fall" -> {
				if (mc.player.isSpectator()) {
					LOG.info("PLAY fell and watches from {}", mc.player.position());
					next("over");
				}
			}
			case "over" -> {
				if (in == 5) shot(mc, "8-fallen");
				if (!mc.player.isSpectator() && in > 10) {
					LOG.info("PLAY back in the lobby at {}, {} fps", mc.player.position(), mc.getFps());
					say(mc, "dhg map city");
					next("own");
				}
			}
			case "own" -> {
				if (!there && in > 20) {
					say(mc, "dhg map islands");
					next("again");
				}
			}
			case "again" -> {
				if (there && in > 40) {
					LOG.info("PLAY done");
					mc.stop();
				}
			}
			default -> throw new IllegalStateException(step);
		}
	}

	private static boolean gold(Minecraft mc, net.minecraft.core.BlockPos at) {
		return mc.level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK);
	}

	private final java.util.List<net.minecraft.core.BlockPos> ways = new java.util.ArrayList<>();
	private float health;
	private int way, air, jumped;
	private boolean dashed, islet;

	/** Runs, jumps, jumps again and dashes from one pillar to the next, waiting on each for stamina. */
	private void route(Minecraft mc, int in) {
		var o = mc.options;
		var to = net.minecraft.world.phys.Vec3.atBottomCenterOf(ways.get(way));
		var me = mc.player.position();
		double far = Math.hypot(to.x - me.x, to.z - me.z);
		mc.player.setYRot((float) Math.toDegrees(Math.atan2(-(to.x - me.x), to.z - me.z)));
		mc.player.setXRot(20);
		boolean ground = mc.player.onGround();
		if (me.y < to.y - 9) {
			LOG.error("PLAY FAILED: fell on the way to pillar {} {}, now {}", way, to, me);
			mc.stop();
			return;
		}
		if (Boolean.getBoolean("deadcraft.trace") && !ground) LOG.info("PLAY trace {} air {} at {} {} {} far {} speed {} stamina {}", way, air, me.x, me.y, me.z, far, mc.player.getDeltaMovement(), PlayAlone.stamina());
		o.keyJump.setDown(false);
		if (ground && far < 1.4 && Math.abs(me.y - to.y) < 0.6) {
			o.keyUp.setDown(false);
			o.keySprint.setDown(false);
			LOG.info("PLAY reached pillar {} after {} ticks, stamina {}", way, in, PlayAlone.stamina());
			if (++way == ways.size()) {
				way = 0;
				if (islet) {
					next("start");
				} else {
					// The other kind: a long gap, to the nearest islet.
					shot(mc, "5b-high");
					islet = true;
					view(mc, 4096 + 53, 217, 3, 0, 0);
					ways.clear();
					for (int z = 2; z < 18; z++) for (int x = 34; x < 50; x++) for (int y = 205; y < 230; y++) {
						var at = new net.minecraft.core.BlockPos(4096 + x, y, z);
						if (gold(mc, at) && gold(mc, at.east()) && gold(mc, at.west()) && gold(mc, at.north()) && gold(mc, at.south())) ways.add(at.above());
					}
					ways.add(new net.minecraft.core.BlockPos(4096 + 36, 217, 17));
					LOG.info("PLAY route {}", ways);
				}
			}
			air = 0;
			return;
		}
		if (ground) {
			air = jumped = 0;
			dashed = false;
			// Enough for both.
			boolean go = PlayAlone.stamina() >= 2.5;
			o.keyUp.setDown(go);
			o.keySprint.setDown(go);
			double dx = (to.x - me.x) / far, dz = (to.z - me.z) / far;
			var ahead = net.minecraft.core.BlockPos.containing(me.x + dx * 0.5, me.y - 0.5, me.z + dz * 0.5);
			if (go && mc.level.getBlockState(ahead).isAir()) o.keyJump.setDown(true);
			return;
		}
		air++;
		o.keyUp.setDown(far > 0.7);
		double up = HeroMovement.hero() == null ? 0 : HeroMovement.hero().vy / 64 / 20;
		if (jumped == 0 && air > 3 && up < 0.05) {
			o.keyJump.setDown(true);
			jumped = air;
		} else if (jumped > 0 && !dashed && air > jumped + 3 && up < 0.05 && far > 5) {
			KeyMappings.dash();
			dashed = true;
			if (way == 0) shot(mc, "5a-dash");
		} else if (air > jumped + 3 && me.y < to.y && far < 2.5) o.keyJump.setDown(true);  // up the edge
	}

	private static final class KeyMappings {
		static void dash() {
			PlayAlone.dash();
		}
	}

	private static void say(Minecraft mc, String command) {
		mc.getConnection().sendCommand(command);
	}

	private static void view(Minecraft mc, double x, double y, double z, float yaw, float pitch) {
		say(mc, String.format(java.util.Locale.ROOT, "tp @s %.1f %.1f %.1f %.1f %.1f", x, y, z, yaw, pitch));
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> {});
	}
}
