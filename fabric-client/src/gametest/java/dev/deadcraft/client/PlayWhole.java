package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deadcraft.client.hero.ArenaProps;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.net.Payloads;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One real client plays a whole match in the city against bots, from "I'm ready" to its end, with nothing but the keys a player has: it breaks statues and
 * machines, chooses items, fights creatures and heroes, casts, comes back ({@code tools/play-together.ps1 -Alone -Minutes 28 -Jvm '-Ddeadcraft.play=whole'}).
 * Only the way through the streets is the bots' own, asked of the server in the same game. {@code -Ddeadcraft.playHero}: who; {@code -Ddeadcraft.bots}: how many others.
 */
public final class PlayWhole implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-play");
	private static final int BOTS = Integer.getInteger("deadcraft.bots", 5), PATIENCE = 20 * 25, SHOOTS = 22;

	private int t = -1, waited, began = -1, goalSince, downs, picks, casts, rolls, lost, slow = 999, ended = -1, melee, dash;
	private boolean down, again;
	private double worst;
	private String minute = "";
	private Vec3 goal;
	private Payloads.Prop prop;
	private final Set<BlockPos> left = new HashSet<>();
	/** Written on the server's thread: the keys for the way, and the place it goes to next. */
	private volatile int keys = -1;
	private volatile double[] next;
	private Object walk;
	private volatile String how = "";

	@Override
	public void onInitializeClient() {
		if (System.getProperty("deadcraft.play", "").equals("whole")) ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			try {
				tick(mc);
			} catch (ReflectiveOperationException e) {
				LOG.error("PLAY FAILED: the server isn't as this script knows it", e);
				mc.stop();
			}
		});
	}

	// ---- the server in the same game ---------------------------------------------------------

	private static <T extends AccessibleObject> T open(T it) {
		it.setAccessible(true);
		return it;
	}

	private static Object call(Object on, Class<?> in, String name, Object... with) throws ReflectiveOperationException {
		for (Method m : in.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == with.length) return open(m).invoke(on, with);
		throw new NoSuchMethodException(in + "." + name);
	}

	private static Class<?> server(String name) throws ClassNotFoundException {
		return Class.forName("dev.deadcraft.server." + name);
	}

	private static String phase() throws ReflectiveOperationException {
		var runner = call(null, server("DhgServer"), "runner");
		if (runner == null) return "none";
		var match = call(runner, runner.getClass(), "match");
		return call(match, match.getClass(), "phase").toString();
	}

	/** On the server's thread: a way to there. */
	private void way(HeroMove h, Vec3 to) throws ReflectiveOperationException {
		var paths = call(null, server("Bots"), "paths");
		if (paths == null) {
			LOG.info("PLAY no paths");
			return;
		}
		var from = call(paths, paths.getClass(), "spot", h.x / 64, h.y / 64, h.z / 64);
		var end = call(paths, paths.getClass(), "spot", to.x, to.y, to.z);
		if (from == null || end == null) {
			LOG.info("PLAY no way: from {} at {} {} {}, to {} at {}", from, h.x / 64, h.y / 64, h.z / 64, end, to);
			return;
		}
		if (walk == null) walk = open(server("BotWalk").getDeclaredConstructor(server("BotPaths"))).newInstance(paths);
		call(walk, walk.getClass(), "go", from, end);
	}

	/** On the server's thread: a client's tick is three steps, and a bit. */
	private void step(HeroMove h) throws ReflectiveOperationException {
		if (walk == null) return;
		var c = walk.getClass();
		how = (String) call(walk, c, "doing");
		if ((boolean) call(walk, c, "search", 4000, 10_000_000L)) return;
		int all = 0;
		for (int i = 0; i < 3; i++) {
			int one = (int) call(walk, c, "keys", h);
			if (one < 0) {
				keys = -1;
				next = null;
				return;
			}
			all = all & (HeroMove.JUMP_PRESSED | HeroMove.DASH_PRESSED) | one;
		}
		var to = call(walk, c, "to");
		next = to == null ? null : new double[] {(double) call(to, to.getClass(), "ux"), (double) call(to, to.getClass(), "uz")};
		keys = all;
	}

	private void ask(Minecraft mc, java.util.concurrent.Callable<Void> what) {
		mc.getSingleplayerServer().execute(() -> {
			try {
				what.call();
			} catch (Exception e) {
				if (lost++ == 0) LOG.error("PLAY FAILED: no way could be asked for", e);
			}
		});
	}

	// ---- playing -----------------------------------------------------------------------------

	private void tick(Minecraft mc) throws ReflectiveOperationException {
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
		if (t == 30) say(mc, "dhg hero " + System.getProperty("deadcraft.playHero", "haze"));
		if (t == 40) say(mc, "dhg bots " + BOTS);
		if (t == 100) shot(mc, "0-lobby");
		String phase = phase();
		if (began < 0) {
			// Until the city stands, asking changes nothing.
			if (t > 100 && t % 100 == 0 && phase.equals("LOBBY")) say(mc, "dhg ready");
			if (t > 20 * 240) fail(mc, "no match ever began");
			if (phase.equals("RUNNING")) {
				began = t;
				LOG.info("PLAY the match begins after {} s, with {} bots", t / 20, BOTS);
			}
			return;
		}
		int in = t - began;
		worst = Math.max(worst, mc.getSingleplayerServer().getAverageTickTimeNanos() / 1e6);
		if (in > 200) slow = Math.min(slow, mc.getFps());
		if (!phase.equals("RUNNING")) {
			if (ended < 0) {
				ended = t;
				let(mc);
				LOG.info("PLAY the match is over after {}:{}", in / 1200, String.format("%02d", in / 20 % 60));
				LOG.info("PLAY down {} times, {} items chosen from {} rolls, {} abilities cast, {} shots, {} hits for {}, hurt {} times; at least {} fps, a tick at most {} ms on average",
					downs, picks, rolls, casts, Fights.shotsDrawn, Fights.struck, Math.round(Fights.dealt), Fights.harmed, slow, String.format("%.1f", worst));
				if (picks == 0) LOG.error("PLAY FAILED: never chose an item");
				if (casts == 0) LOG.error("PLAY FAILED: never cast");
				if (Fights.struck == 0) LOG.error("PLAY FAILED: never hit anything");
			}
			if (t == ended + 30) shot(mc, "9-over");
			if (t == ended + 60) {
				LOG.info("PLAY done");
				mc.stop();
			}
			return;
		}
		if (in > 20 * 60 * 26) {
			fail(mc, "the match doesn't end");
			return;
		}
		boolean out = mc.player.isSpectator() || !HeroMovement.fighting();
		if (out && !down) {
			downs++;
			LOG.info("PLAY down at {}:{}", in / 1200, String.format("%02d", in / 20 % 60));
		}
		if (out != down) goal = null;
		down = out;
		var v = Fights.vitals(mc.player.getId());
		if (in % 1200 == 0) {
			shot(mc, String.format("3-minute%02d", in / 1200));
			LOG.info("PLAY minute {}: {}, level {} with {} souls, {} items, {} fps, a tick {} ms, put back {} times", in / 1200, out ? "out" : "in", v == null ? 0 : v.level(), v == null ? 0 : v.souls(), items(mc), mc.getFps(),
				String.format("%.1f", mc.getSingleplayerServer().getAverageTickTimeNanos() / 1e6), HeroMovement.timesPut);
		}
		if (RollHud.picking()) {
			if (rolls == picks) {
				rolls++;
				waited = t;
			}
			if (t == waited + 38 && rolls <= 4) shot(mc, "2-roll" + rolls);
			if (t == waited + 40) KeyMapping.click(mc.options.keyHotbarSlots[rolls % 3].getDefaultKey());
			if (t > waited + 60) picks = rolls;
		} else if (rolls > picks) picks = rolls;
		if (out) {
			let(mc);
			return;
		}
		play(mc, in);
	}

	private void play(Minecraft mc, int in) {
		var h = HeroMovement.hero();
		var f = HeroMovement.fighter();
		if (h == null || f == null) return;
		var eyes = mc.player.getEyePosition();
		// As it is now: what was chosen is as it was then.
		if (prop != null && ArenaProps.standing(prop.at()).isEmpty()) {
			prop = null;
			goal = null;
		}
		// Whoever can be shot, heroes first.
		Vec3 at = null;
		double far = SHOOTS;
		boolean hero = false;
		for (var one : Others.bodies()) {
			var mid = GunAim.blocks(one.body().middle(one.arms()));
			double d = mid.distanceTo(eyes);
			if (d < far && clear(mc, eyes, mid)) {
				far = d;
				at = mid;
				hero = true;
			}
		}
		if (at == null) for (var e : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(16), e -> e.isAlive() && !(e instanceof Player) && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand))) {
			var mid = e.getBoundingBox().getCenter();
			double d = mid.distanceTo(eyes);
			// Not a whole camp on the way to something to break.
			if (d < far && (d < 7 || prop == null) && clear(mc, eyes, mid)) {
				far = d;
				at = mid;
			}
		}
		boolean enemy = at != null, blow = false;
		if (at == null && prop != null && !prop.broken()) {
			var mid = Vec3.atCenterOf(prop.at()).add(0, 0.3, 0);
			double d = mid.distanceTo(eyes);
			if (prop.machine() ? d < 2.8 : d < 12 && clear(mc, eyes, mid)) {
				at = mid;
				far = d;
				if (prop.machine()) {
					var needle = ArenaProps.needle();
					blow = needle == null ? in % 16 < 3 : needle.at() > needle.from() && needle.at() < needle.to();
				}
			}
		}
		mc.options.keyAttack.setDown(at != null && !(prop != null && !enemy && prop.machine()) && in % 30 < 25);
		if (enemy && far < 2.6 && in % 40 < 3) blow = true;
		key("melee").setDown(blow);
		for (int i = 0; i < 4; i++) {
			var k = key("ability" + (i + 1));
			boolean now = enemy && far < 14 && in % 48 == i * 12 && f.castIn(i) <= 0 && f.chargesLeft(i) > 0 && !RollHud.picking() && (hero || i < 3);
			if (now) casts++;
			k.setDown(now || k.isDown() && in % 12 < 3);
		}
		if (at != null) {
			PlayAlone.aim(mc, at);
			var o = mc.options;
			o.keyJump.setDown(false);
			boolean left = in % 60 < 30;
			o.keyUp.setDown(enemy && far > 9);
			o.keyDown.setDown(false);
			o.keyLeft.setDown(enemy && far <= 9 && left);
			o.keyRight.setDown(enemy && far <= 9 && !left);
			goalSince++;
			return;
		}
		walk(mc, h, in);
	}

	private void walk(Minecraft mc, HeroMove h, int in) {
		if (in % 300 == 0) LOG.info("PLAY goes to {} from {}, keys {}, {}", goal, mc.player.position(), keys, how);
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
		boolean gone = prop != null && ArenaProps.standing(prop.at()).isEmpty();
		if (goal == null || gone || t - goalSince > PATIENCE || keys < 0 && t - goalSince > 60) {
			if (prop != null && !gone && goal != null) left.add(prop.at());
			goal = choose(mc);
			goalSince = t;
			keys = 0;
			next = null;
			var to = goal;
			ask(mc, () -> {
				way(h, to);
				return null;
			});
		}
		ask(mc, () -> {
			step(h);
			return null;
		});
		int now = keys;
		var to = next;
		if (to != null) mc.player.setYRot((float) Math.toDegrees(Math.atan2(-(to[0] - h.x), to[1] - h.z)));
		mc.player.setXRot(5);
		var o = mc.options;
		o.keyUp.setDown(now > 0 && (now & HeroMove.AHEAD) != 0);
		o.keyDown.setDown(now > 0 && (now & HeroMove.BACK) != 0);
		boolean jump = now > 0 && (now & HeroMove.JUMP) != 0;
		// Pressed anew: up for a tick first.
		if (again) {
			again = false;
			jump = true;
		} else if (now > 0 && (now & HeroMove.JUMP_PRESSED) != 0 && o.keyJump.isDown()) {
			jump = false;
			again = true;
		}
		o.keyJump.setDown(jump);
		var k = key("dash");
		k.setDown(now > 0 && (now & HeroMove.DASH_PRESSED) != 0);
	}

	/** Inside the border first; then something to break, a camp, or the middle of what's left. */
	private Vec3 choose(Minecraft mc) {
		prop = null;
		var border = mc.level.getWorldBorder();
		var middle = new Vec3(border.getCenterX(), mc.player.getY(), border.getCenterZ());
		if (border.getDistanceToBorder(mc.player) < 12) return middle;
		double best = 1e9;
		if (items(mc) < 9) for (var p : ArenaProps.standing()) {
			double d = Vec3.atCenterOf(p.at()).distanceTo(mc.player.position());
			if (left.contains(p.at()) || d >= best || !border.isWithinBounds(p.at())) continue;
			best = d;
			prop = p;
		}
		if (prop != null) return Vec3.atBottomCenterOf(prop.at());
		var mobs = mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(70), e -> e.isAlive() && !(e instanceof Player) && border.isWithinBounds(e.blockPosition()));
		left.clear();
		return mobs.isEmpty() ? middle.add(Math.sin(t) * 20, 0, Math.cos(t) * 20) : mobs.get(t % mobs.size()).position();
	}

	private static int items(Minecraft mc) {
		int n = 0;
		for (int i = 0; i < 9; i++) if (dev.deadcraft.client.hero.RollArt.isItem(mc.player.getInventory().getItem(i))) n++;
		return n;
	}

	private static boolean clear(Minecraft mc, Vec3 from, Vec3 to) {
		return mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
	}

	private static KeyMapping key(String name) {
		return KeyMapping.get("key.deadcraft." + name);
	}

	private static void let(Minecraft mc) {
		for (var k : new KeyMapping[] {mc.options.keyAttack, mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keyJump, key("melee"), key("ability1"), key("ability2"), key("ability3"), key("ability4")}) k.setDown(false);
	}

	private static void fail(Minecraft mc, String why) {
		LOG.error("PLAY FAILED: {}", why);
		mc.stop();
	}

	private static void say(Minecraft mc, String command) {
		mc.getConnection().sendCommand(command);
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, text -> {});
	}
}
