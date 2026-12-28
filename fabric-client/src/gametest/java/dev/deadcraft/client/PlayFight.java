package dev.deadcraft.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fights bots in a real client: looks at the nearest, holds the gun's key, sidesteps, reloads, hits, and takes pictures
 * ({@code tools/play-together.ps1 -Alone -Jvm '-Ddeadcraft.play=fight'}); or players one another, with {@code -Fight}. -Ddeadcraft.playHero0 is the hero, -Ddeadcraft.bots how many.
 */
public final class PlayFight implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	static final boolean TOGETHER = Boolean.getBoolean("deadcraft.fight");
	private static final int INDEX = Integer.getInteger("deadcraft.index", 0), PLAYERS = TOGETHER ? Integer.getInteger("deadcraft.players", 1) : 1;
	private int apart, seen, watched;
	private static final int BOTS = Integer.getInteger("deadcraft.bots", TOGETHER ? 0 : 1), LONGEST = 20 * 55;
	private int t = -1, waited, began, pictures, reloads, melees, over;
	private double seemed, shot;
	private boolean on, reloading;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("fight") || TOGETHER) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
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
		if (t < 0 && mc.getConnection().getOnlinePlayers().size() < PLAYERS) return;
		t++;
		if (mc.gui.screen() instanceof HeroScreen heroes) heroes.onClose();
		if (t == 30) say(mc, "dhg hero " + System.getProperty("deadcraft.playHero" + INDEX, System.getProperty("deadcraft.playHero", "haze")));
		if (t == 40 && INDEX == 0) say(mc, "dhg bots " + BOTS);
		if (t == 100) shot(mc, "0-lobby");
		if (t == 110 && INDEX == 0) say(mc, "dhg start");
		if (t < 130) return;
		var near = nearest(mc);
		var f = HeroMovement.fighter();
		if (!on) {
			if (t > 900) fail(mc, "no fight ever began");
			if (HeroMovement.fighting() && mc.player.getZ() > -100 && t > 130 && near != null && f != null && t > 130 + 20 * 11) {
				on = true;
				began = t;
				LOG.info("PLAY fight begins as {}", f.arms.hero());
			}
			return;
		}
		int in = t - began;
		boolean out = mc.player.isSpectator();
		if (out || in > LONGEST || !HeroMovement.fighting() || mc.player.getZ() < -100) {
			if (over++ == 5) shot(mc, "9-over");
			let(mc);
			if (over < 40 && in <= LONGEST) return;
			LOG.info("PLAY {} after {} s: {} shots drawn, {} hits for {}, {} times hurt, {} reloads, {} melees, {} fps", out ? "out" : in > LONGEST ? "still at it" : "last one standing", in / 20,
				Fights.shotsDrawn, Fights.struck, Math.round(Fights.dealt), Fights.harmed, reloads, melees, mc.getFps());
			LOG.info("PLAY in sight of the nearest for {}% of the time", 100 * seen / Math.max(1, watched));
			LOG.info("PLAY bullets seen to hit for {}, and by the server for {}", Math.round(Fights.seemed - seemed), Math.round(Fights.shot - shot));
			if (Fights.struck == 0) LOG.error("PLAY FAILED: never hit anybody");
			if (Fights.harmed == 0) LOG.error("PLAY FAILED: never hurt");
			mc.stop();
			return;
		}
		over = 0;
		// Nobody can be hurt in the first 15 seconds.
		if (in == 340) {
			seemed = Fights.seemed;
			shot = Fights.shot;
		}
		if (near == null) {
			// Somewhere in the dark: they'll come.
			let(mc);
			return;
		}
		var body = near.body();
		var mid = body.middle(near.arms());
		var at = GunAim.blocks(mid);
		double far = at.distanceTo(mc.player.position());
		PlayAlone.aim(mc, at);
		// Two scripts don't find their way round a wall.
		boolean sees = clear(mc, mc.player.getEyePosition(), at);
		if (sees) seen++;
		watched++;
		apart = far > 10 || !sees ? apart + 1 : 0;
		if (TOGETHER && INDEX == 0 && in > 200 && apart > 60) {
			apart = 0;
			for (int i = 1; i < PLAYERS; i++) say(mc, "tp Tester" + i + " Tester0");
		}
		if (f.reload() >= 0 && !reloading) reloads++;
		reloading = f.reload() >= 0;
		mc.options.keyAttack.setDown(sees && in % 30 < 24 && far < f.arms.gun().far() / 64);
		// Towards them, then from side to side.
		boolean close = far < 9 && sees;
		// Not both to the same side at the same time, and not behind something.
		boolean left = (in + INDEX * 17) % 60 < 30;
		if (close && !clear(mc, aside(mc, left ? -90 : 90), at)) left = !left;
		close &= clear(mc, aside(mc, left ? -90 : 90), at);
		mc.options.keyUp.setDown((!close || in % 200 > 180) && floor(mc, 0));
		mc.options.keyLeft.setDown(close && left && floor(mc, -90));
		mc.options.keyRight.setDown(close && !left && floor(mc, 90));
		boolean melee = far < 2.6 && in % 50 < (in % 100 < 50 ? 14 : 2);
		if (melee && !key("melee").isDown()) melees++;
		key("melee").setDown(melee);
		var v = Fights.vitals(mc.player.getId());
		var theirs = Fights.vitals(near.entity());
		if (in % 100 == 0) LOG.info("PLAY {} s: {} of {}, {} blocks away from {} with {}; ammo {}; {} shots, {} hits, {} dealt", in / 20, v == null ? null : v.health(), v == null ? null : v.most(), Math.round(far), near.arms().hero(),
			theirs == null ? null : theirs.health(), f.ammo(), Fights.shotsDrawn, Fights.struck, Math.round(Fights.dealt));
		if (in % 230 == 60 || in == 20 || f.reload() > 0 && pictures == 2 || melee && pictures == 3) shot(mc, ++pictures + "-fight");
	}

	private static net.minecraft.world.phys.Vec3 aside(Minecraft mc, double turn) {
		double a = Math.toRadians(mc.player.getYRot() + turn);
		return mc.player.getEyePosition().add(-Math.sin(a) * 1.5, 0, Math.cos(a) * 1.5);
	}

	private static boolean clear(Minecraft mc, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to) {
		return mc.level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
	}

	private static Others.Shown nearest(Minecraft mc) {
		Others.Shown best = null;
		double least = 1e9;
		for (var one : Others.bodies()) {
			double far = GunAim.blocks(one.body().middle(one.arms())).distanceTo(mc.player.position());
			if (far < least) {
				least = far;
				best = one;
			}
		}
		return best;
	}

	/** Whether there's ground a little way off, that far round from where they look. */
	private static boolean floor(Minecraft mc, double turn) {
		double a = Math.toRadians(mc.player.getYRot() + turn);
		for (double far = 0.5; far <= 2.5; far += 0.5) {
			var at = net.minecraft.core.BlockPos.containing(mc.player.getX() - Math.sin(a) * far, mc.player.getY() - 0.2, mc.player.getZ() + Math.cos(a) * far);
			boolean any = false;
			for (int down = 0; down < 3; down++) any |= !mc.level.getBlockState(at.below(down)).isAir();
			if (!any) return false;
		}
		return true;
	}

	private static KeyMapping key(String name) {
		return KeyMapping.get("key.deadcraft." + name);
	}

	private static void let(Minecraft mc) {
		for (var k : new KeyMapping[] {mc.options.keyAttack, mc.options.keyUp, mc.options.keyLeft, mc.options.keyRight, key("melee")}) k.setDown(false);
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
