package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deadcraft.client.hero.ArenaProps;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pictures of what's on the screen, at 16:9 and at 21:9: standing, crouched, sliding, the map and the table on Tab, a match, a machine near and far
 * ({@code tools/play-together.ps1 -Alone -Jvm '-Ddeadcraft.play=screens'}). {@code -Ddeadcraft.playHero}: as whom.
 */
public final class PlayScreens implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private static final int[][] SIZES = {{1280, 720}, {1680, 720}};

	private record Step(int ticks, Runnable what) {}

	private final List<Step> steps = new ArrayList<>();
	private int t = -1, at, next = 40, waited;
	/** Whether the screen on F8 is there for its picture; when it opens by itself it's in the way. */
	private boolean heroes;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").matches("screens|weapons")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void then(int ticks, Runnable what) {
		steps.add(new Step(ticks, what));
	}

	private void both(Minecraft mc, String name) {
		for (var size : SIZES) {
			then(8, () -> {
				mc.getWindow().setWindowed(size[0], size[1]);
				mc.resizeGui();
			});
			then(4, () -> Screenshot.grab(mc.gameDirectory, name + "-" + size[0] + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> {}));
		}
	}

	/** Every hero with a weapon: on the back from both sides, two blows with it, a drawn bow. */
	private void weapons(Minecraft mc) {
		then(1, () -> {
			mc.options.framerateLimit().set(120);
			mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
			mc.getWindow().setWindowed(1280, 720);
			say(mc, "gamerule send_command_feedback false");
			hide(mc, true);
		});
		for (String hero : System.getProperty("deadcraft.playHeroes", "celeste,haze,infernus,abrams,seven,wraith").split(",")) {
			then(20, () -> say(mc, "dhg hero " + hero));
			then(5, () -> gear(mc, "diamond_sword", "SWORD", 3, 0));
			then(50, () -> look(mc, 60, 8));
			shot(mc, 20, hero + "-0back");
			then(1, () -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
			shot(mc, 6, hero + "-1front");
			for (int i = 0; i < 2; i++) {
				// First with the weapon, then as in Deadlock.
				var key = i == 0 ? mc.options.keyUse : FightKeys.MELEE;
				then(20, () -> down(key, true));
				then(2, () -> down(key, false));
				shot(mc, 3, hero + "-" + (2 + i) + "melee");
			}
			then(20, () -> gear(mc, "crossbow", "CROSSBOW", 1, 0));
			then(20, () -> say(mc, "give @s arrow 9"));
			// Another kind lies there until the key is pressed.
			then(50, () -> click(mc.options.keyInventory));
			then(10, () -> LOG.info("PLAY {} has {} and {}", hero, mc.player.getOffhandItem(), mc.gui.screen()));
			shot(mc, 10, hero + "-4crossbow");
			then(5, () -> down(mc.options.keyUse, true));
			shot(mc, 14, hero + "-5drawn");
			then(1, () -> down(mc.options.keyUse, false));
			shot(mc, 5, hero + "-6shot");
			then(1, () -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
		}
		then(10, () -> LOG.info("PLAY done"));
		then(1, mc::stop);
	}

	private void shot(Minecraft mc, int after, String name) {
		then(after, () -> Screenshot.grab(mc.gameDirectory, "w-" + name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> {}));
	}

	private void plan(Minecraft mc) {
		if (System.getProperty("deadcraft.play", "").equals("weapons")) {
			weapons(mc);
			return;
		}
		String hero = System.getProperty("deadcraft.playHero", "celeste");
		then(1, () -> {
			mc.options.framerateLimit().set(120);
			mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
			mc.options.guiScale().set(0);
			mc.resizeGui();
			say(mc, "gamerule send_command_feedback false");
		});
		then(20, () -> say(mc, "dhg hero " + hero));
		then(60, () -> look(mc, 60, 12));
		then(1, () -> hide(mc, true));
		both(mc, "0-stands");
		then(20, () -> down(mc.options.keyShift, true));
		both(mc, "1-crouches");
		then(20, () -> down(mc.options.keyShift, false));
		then(14, () -> down(mc.options.keyUp, true));
		then(9, () -> down(mc.options.keyShift, true));
		then(20, () -> Screenshot.grab(mc.gameDirectory, "2-slides.png", mc.gameRenderer.mainRenderTarget(), 1, text -> {}));
		then(10, () -> {
			down(mc.options.keyShift, false);
			down(mc.options.keyUp, false);
			hide(mc, false);
			say(mc, "dhg bots 5");
			down(mc.options.keyPlayerList, true);
		});
		both(mc, "3-tab-lobby");
		then(5, () -> down(mc.options.keyPlayerList, false));
		then(40, () -> {
			heroes = true;
			click(HeroScreen.KEY);
		});
		both(mc, "3-heroes-lobby");
		for (int i = 0; i < HeroCards.ALL.size(); i++) {
			int which = i;
			then(20, () -> press(mc, InputConstants.KEY_1 + which));
			then(1, () -> Screenshot.grab(mc.gameDirectory, "3-heroes-" + HeroCards.ALL.get(which).id() + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> {}));
		}
		// As small as the words get.
		then(4, () -> {
			mc.getWindow().setWindowed(854, 480);
			mc.options.guiScale().set(2);
			mc.resizeGui();
		});
		then(4, () -> Screenshot.grab(mc.gameDirectory, "3-heroes-small.png", mc.gameRenderer.mainRenderTarget(), 1, text -> {}));
		then(1, () -> {
			mc.options.guiScale().set(0);
			press(mc, InputConstants.KEY_ESCAPE);
		});
		then(200, () -> say(mc, "dhg start"));
		then(200, () -> say(mc, "dhg souls 3000"));
		then(5, () -> {
			gear(mc, "bow", "BOW", 1, 2);
			gear(mc, "diamond_chestplate", "CHESTPLATE", 3, 1);
			gear(mc, "golden_boots", "BOOTS", 2, 0);
			gear(mc, "iron_helmet", "HELMET", 1, 0);
			say(mc, "give @s arrow 12");
			say(mc, "give @s apple 2");
			for (var item : new String[] {"slime_ball upgrade_health", "iron_nugget upgrade_clip_size", "quartz upgrade_improved_spirit", "diamond upgrade_chonky", "feather upgrade_improved_stamina"})
				say(mc, "give @s " + item.split(" ")[0] + "[custom_data={deadcraft_item:\"" + item.split(" ")[1] + "\"}]");
		});
		then(20, () -> {});
		both(mc, "4-match");
		then(1, () -> down(mc.options.keyUse, true));
		then(3, () -> down(mc.options.keyUse, false));
		then(20, () -> hide(mc, true));
		then(1, () -> Screenshot.grab(mc.gameDirectory, "8-bow.png", mc.gameRenderer.mainRenderTarget(), 1, text -> {}));
		then(1, () -> hide(mc, false));
		then(1, () -> Screenshot.grab(mc.gameDirectory, "7-arrow.png", mc.gameRenderer.mainRenderTarget(), 1, text -> {}));
		then(5, () -> down(mc.options.keyPlayerList, true));
		both(mc, "5-tab");
		then(5, () -> down(mc.options.keyPlayerList, false));
		// The first souls came before the match was under way, when nothing counts.
		then(20, () -> say(mc, "dhg souls 2500"));
		then(40, () -> click(HeroScreen.KEY));
		both(mc, "5-heroes-match");
		then(5, () -> press(mc, InputConstants.KEY_ESCAPE));
		for (int far : new int[] {6, 22, 45}) {
			then(30, () -> {
				say(mc, "gamemode spectator");
				var p = ArenaProps.standing().stream().filter(o -> o.machine() && o.id() < dev.deadcraft.net.Payloads.PRACTICE).findFirst().orElseThrow();
				double yaw = Math.toRadians(p.yaw());
				say(mc, String.format(java.util.Locale.ROOT, "tp @s %.1f %.1f %.1f facing %.1f %.1f %.1f", p.at().getX() + 0.5 - Math.sin(yaw) * far, p.at().getY() + 1 + far * 0.2, p.at().getZ() + 0.5 + Math.cos(yaw) * far, p.at().getX() + 0.5, p.at().getY() + 1.0, p.at().getZ() + 0.5));
			});
			then(1, () -> Screenshot.grab(mc.gameDirectory, "6-machine-" + far + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> {}));
		}
		then(10, () -> LOG.info("PLAY done"));
		then(1, mc::stop);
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
		if (!heroes && mc.gui.screen() instanceof HeroScreen screen) screen.onClose();
		if (++t == 0) plan(mc);
		if (t < next || at >= steps.size()) return;
		var step = steps.get(at++);
		try {
			step.what.run();
		} catch (RuntimeException e) {
			LOG.error("PLAY FAILED: step {}", at, e);
			mc.stop();
		}
		next = t + step.ticks;
	}

	/** One of ours, by the data that makes it that. */
	private static void gear(Minecraft mc, String item, String sort, int quality, int enchant) {
		say(mc, "give @s " + item + "[custom_data={deadcraft_gear:\"" + sort + "\",deadcraft_quality:" + quality + ",deadcraft_enchant:" + enchant + "}" + (enchant > 0 ? ",enchantment_glint_override=true" : "") + "]");
	}

	/** What F1 does. */
	private static void hide(Minecraft mc, boolean hidden) {
		try {
			for (Object o : new Object[] {mc.gui, mc.gui.hud}) for (var f : o.getClass().getDeclaredFields()) if (f.getName().equals("isHidden")) {
				f.setAccessible(true);
				f.setBoolean(o, hidden);
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void look(Minecraft mc, float yaw, float pitch) {
		mc.player.setYRot(yaw);
		mc.player.setXRot(pitch);
	}

	private static void down(KeyMapping key, boolean down) {
		KeyMapping.set(InputConstants.getKey(key.saveString()), down);
	}

	private static void click(KeyMapping key) {
		KeyMapping.click(InputConstants.getKey(key.saveString()));
	}

	/** On whatever screen is open. */
	private static void press(Minecraft mc, int key) {
		if (mc.gui.screen() == null) LOG.error("PLAY FAILED: no screen for key {}", key);
		else mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(key, 0, 0));
	}

	private static void say(Minecraft mc, String command) {
		mc.getConnection().sendCommand(command);
	}
}
