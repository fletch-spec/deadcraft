package dev.deadcraft.client;

import dev.deadcraft.client.fx.Effects;
import dev.deadcraft.client.hero.HeroRenderer;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.move.Course;
import dev.deadcraft.move.CourseWorld;
import dev.deadcraft.move.Feel;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.LevelSolids;
import dev.deadcraft.move.Predictor;
import dev.deadcraft.net.Payloads;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/**
 * Moves the player as Deadlock would, with {@link HeroMove}, and without Deadlock. On a server with Deadcraft, when it says so
 * ({@link Payloads.Steer}): the keys of every step go to it, it makes the same steps, and where it comes out somewhere else, this goes on
 * from there. In a world of one's own also by oneself, to try out numbers ({@code /deadcraft move}, {@code docs/movement-test.md}).
 */
public final class HeroMovement {
	private static final double B = 64;
	/** The player further than this from where they were put, blocks: something else moved them, and they carry on from there. */
	private static final double MOVED = 0.5;
	/** Stairs lift the camera over about this long, seconds. */
	private static final double STAIRS_S = 0.07;
	/** Punches closer together than this run on in one swing. */
	private static final float PUNCH_GAP_S = 0.4f;
	private static final Path NUMBERS = FabricLoader.getInstance().getConfigDir().resolve("deadcraft-feel.properties");

	private static final Properties changed = new Properties();
	/** Being put somewhere else by the server is eased over this long, seconds; from further away than this, blocks, it's at once. */
	private static final double PUT_S = 0.08, PUT_AT_ONCE = 2;
	/** Steps go to the server this many at a time, if the frames are that quick. */
	private static final int TOGETHER = 2;
	private static final Payloads.Steer NOT = new Payloads.Steer(false, "");

	/** {@code on}: by the player's own wish; {@code steer}: by the server's, which comes first. */
	private static boolean on, moving, bob;
	private static Payloads.Steer steer = NOT;
	/** The hero the player chose for themselves, while the server's is played. */
	private static String chosen;
	private static HeroMove hero;
	private static Predictor steps;
	/** Whether what's being done now goes to the server, and what's still to go. */
	private static boolean sending;
	private static int waiting;
	static int session;
	private static final java.util.List<Press> presses = new java.util.ArrayList<>();
	/** When the picture on the screen was made, and which each of those steps was made from. */
	private static long pictured;
	private static final java.util.List<Long> pictures = new java.util.ArrayList<>();
	/** What was left when Minecraft's movement took over, and when that was. */
	private static double staminaLeft = Double.NaN, stoppedAt;
	/** Where it was shown, less where it is, blocks: the rest of what the server put right. */
	private static Vec3 off = Vec3.ZERO;
	static int timesPut;
	private static float swung, sincePunch;
	private static Boolean info;
	/** The numbers have been changed: from the next frame on. */
	private static boolean tuned;
	/** For the scripted runs. */
	static Predictor.Made watcher;
	private static LocalPlayer player;
	private static final LevelSolids blocks = new LevelSolids();
	private static long last;
	private static double rest, stairs, stairsSeen;
	private static Vec3 put = Vec3.ZERO;
	private static boolean jumpHeld, dashHeld, jumped, dashed;
	private static int happened;
	private static BlockPos course;
	private static long courseBegan, returning;
	private static double courseTook, courseBest;

	// What the last jump and dash came to, to hold against Deadlock's.
	private static double airFrom, airX, airZ, airTop, airFeet, dashFrom, dashX, dashZ;
	private static String lastJump = "", lastDash = "", airKind = "";
	private static double clock;
	private static long stepNanos, frames;

	private HeroMovement() {}

	static {
		try (var in = Files.newBufferedReader(NUMBERS)) {
			changed.load(in);
		} catch (IOException e) {
			// None tried yet.
		}
	}

	public static boolean moving() {
		return moving;
	}

	/** Whether the server moves everyone as heroes. */
	static boolean steered() {
		return steer.on();
	}

	/** How far the camera is still behind the feet on stairs, blocks. */
	public static double stairs() {
		return moving ? stairs : 0;
	}

	/** Whether the hero's hands are the server's game too: the gun, melee and the rest. */
	static boolean fighting() {
		return moving && sending && steps.fighter != null;
	}

	/** The player's own; null when not {@link #fighting}. */
	static Fighter fighter() {
		return fighting() ? steps.fighter : null;
	}

	private static boolean touches(HeroMove h, double x, double z) {
		for (var o : Others.bodies()) if (Shots.touches(h, x, z, o.body())) return true;
		return false;
	}

	static HeroMove hero() {
		return hero;
	}

	/** When the frame now drawn began. */
	static long frameNanos() {
		return last;
	}

	static String turn(boolean to) {
		var mc = Minecraft.getInstance();
		if (to && !mc.hasSingleplayerServer()) return "Deadlock's movement works only in a world of your own for now (singleplayer, or opened to friends by you).";
		if (to && Follow.linked()) return "Deadlock itself is moving you already.";
		if (steer.on()) return "Everyone moves as in Deadlock here already.";
		on = to;
		if (!to) stop(mc);
		return to ? "Deadlock's movement, without Deadlock: dash " + DashKey.name() + ", crouch and slide " + key(mc.options.keyShift) + ". Off again: /deadcraft move off"
			: "Minecraft's movement again.";
	}

	private static String key(net.minecraft.client.KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}

	static void clear() {
		on = false;
		course = null;
		info = null;
		staminaLeft = Double.NaN;
		steer(NOT);
		stop(Minecraft.getInstance());
	}

	/** The server says who moves how. */
	static void steer(Payloads.Steer now) {
		var before = steer;
		steer = now;
		if (now.on()) {
			if (chosen == null) chosen = HeroRenderer.heroName();
			if (!now.hero().equals(HeroRenderer.heroName())) HeroRenderer.play(now.hero());
		} else if (chosen != null) {
			HeroRenderer.play(chosen);
			chosen = null;
		}
		// Another hero, and moving on: the server says in a moment what that one is like.
		if (now.on() != before.on()) stop(Minecraft.getInstance());
	}

	/** The server says where the player's hero really was after one of its steps. */
	static void put(Payloads.Put put) {
		var mc = Minecraft.getInstance();
		if (!moving || !sending || put.session() != session || mc.player == null) return;
		double x = hero.x / B + off.x, y = hero.y / B + off.y, z = hero.z / B + off.z, lifted = stairsSeen - hero.stepped;
		var there = new Vec3(put.state()[0] / B, put.state()[1] / B, put.state()[2] / B);
		boolean here = here(mc, there);
		var fighter = new Fighter(steer.hero(), session);
		fighter.state(put.fight());
		steps.told(put.order(), put.step(), put.state(), Feel.of(steer.hero()), fighter, here ? blocks.look(mc.player) : (x0, y0, z0, x1, y1, z1, each) -> {});
		hero = steps.hero;
		if (!here) {
			// Nothing to stand on yet: it begins again there when there is.
			waiting = 0;
			stop(mc);
			mc.player.setPos(there);
			mc.player.setDeltaMovement(Vec3.ZERO);
			return;
		}
		stairsSeen = hero.stepped + lifted;
		off = new Vec3(x - hero.x / B, y - hero.y / B, z - hero.z / B);
		timesPut++;
		if (off.length() <= PUT_AT_ONCE) return;
		off = Vec3.ZERO;
		stairs = 0;
		HeroMovement.put = new Vec3(hero.x / B, hero.y / B, hero.z / B);
		DeadlockCamera.caughtUp();
	}

	private static void stop(Minecraft mc) {
		if (!moving) return;
		moving = false;
		mc.options.bobView().set(bob);
		DeadlockCamera.onLink(mc, false);
		DeadlockCamera.caughtUp();
		MoveSounds.MINE.stop();
		if (hero != null) {
			staminaLeft = hero.stamina;
			// On at the same speed.
			if (mc.player != null && mc.player == player) mc.player.setDeltaMovement(hero.vx / B / 20, hero.vy / B / 20, hero.vz / B / 20);
		}
		stoppedAt = System.nanoTime() / 1e9;
		if (!sending) return;
		flush(mc);
		sending = false;
		if (mc.getConnection() != null && ClientPlayNetworking.canSend(Payloads.Moving.TYPE)) ClientPlayNetworking.send(new Payloads.Moving(session, false, 0, 0, 0, 0, 0, 0));
	}

	/** Sends the steps made since the last time. */
	private static void flush(Minecraft mc) {
		if (waiting == 0) return;
		int n = waiting;
		waiting = 0;
		var made = java.util.List.copyOf(presses);
		var ages = new double[n];
		for (int i = 0; i < n; i++) ages[i] = (pictured - pictures.get(i)) / 1e9 / HeroMove.STEP;
		presses.clear();
		pictures.clear();
		if (!sending || mc.getConnection() == null || !ClientPlayNetworking.canSend(Payloads.Steps.TYPE)) return;
		var aim = CrosshairPick.aim();
		ClientPlayNetworking.send(new Payloads.Steps(session, steps.step() - n + 1, made, ages, (float) hero.x, (float) hero.y, (float) hero.z,
			steps.heard(), aim.yaw(), aim.pitch(), Others.saw()));
	}

	private static Feel feel() {
		var feel = Feel.of(HeroRenderer.heroName());
		for (String name : changed.stringPropertyNames()) {
			try {
				feel.set(name, Double.parseDouble(changed.getProperty(name)));
			} catch (IllegalArgumentException e) {
				Follow.LOG.warn("Deadcraft: {} says {} = {}, which isn't one", NUMBERS, name, changed.getProperty(name));
			}
		}
		return feel;
	}

	/** Shows or changes one of the numbers, at once and for next time. */
	static String number(String name, Double value) {
		if (!Feel.names().contains(name)) return "There's no number called " + name + ".";
		if (steer.on() && value != null) return "Everyone here moves by the server's numbers. Try others in a world of your own, with /deadcraft move on.";
		var plain = Feel.of(HeroRenderer.heroName());
		if (value == null) return String.format("%s is %s; Deadcraft's own is %s", name, feel().get(name), plain.get(name));
		changed.setProperty(name, value.toString());
		save();
		tuned = true;
		Follow.LOG.info("Deadcraft: movement number {} set to {}", name, value);
		return String.format("%s is now %s (was %s to begin with). All back: /deadcraft move reset", name, value, plain.get(name));
	}

	static String reset() {
		changed.clear();
		save();
		MoveSettings.reset();
		tuned = true;
		return "Every movement number and setting is back to Deadcraft's own.";
	}

	private static void save() {
		try (var out = Files.newBufferedWriter(NUMBERS)) {
			changed.store(out, "Deadcraft: movement numbers tried out with /deadcraft move set");
		} catch (IOException e) {
			Follow.LOG.warn("Deadcraft: couldn't save {}: {}", NUMBERS, e.toString());
		}
	}

	static String status() {
		String s = "Deadlock's movement is " + (moving ? "on" : on || steer.on() ? "waiting (flying, swimming or on a ride)" : "off") + (steer.on() ? ", by the server" : "") + ", for " + HeroRenderer.heroName() + ".";
		if (!changed.isEmpty()) s += " Changed: " + changed + ".";
		if (frames > 0) s += String.format(" It takes %.3f ms a frame.", stepNanos / 1e6 / frames);
		stepNanos = frames = 0;
		return s + " /deadcraft move on, off, course, info, ring, sound, lag, set, reset";
	}

	/** At the start of every frame. */
	public static void beginFrame(Minecraft mc) {
		if (!on && !steer.on()) return;
		long now = System.nanoTime();
		double dt = Math.min(0.1, (now - last) / 1e9);
		pictured = last;
		last = now;
		var p = mc.player;
		if (Follow.linked()) {
			on = false;
			stop(mc);
			return;
		}
		if (moving && p != null && p.getAbilities().flying && !p.isSpectator()) {
			// In creative, a double jump is also Minecraft's way of starting to fly.
			p.getAbilities().flying = false;
			p.onUpdateAbilities();
		}
		// Someone new: they've died, or gone to another dimension.
		if (moving && p != player) stop(mc);
		boolean can = p != null && mc.level != null && p.isAlive() && !p.isSpectator() && !p.getAbilities().flying && !p.isPassenger() && !p.isFallFlying()
			&& !p.isInWater() && !p.isInLava() && here(mc, p.position());
		if (!can) {
			stop(mc);
			return;
		}
		if (mc.isPaused()) return;
		if (!moving) start(mc, p);
		else if (!sending && p.position().distanceTo(put) > MOVED) {
			double stamina = hero.stamina;
			begin(p, Vec3.ZERO);
			hero.stamina = Math.min(stamina, hero.stamina);
		}
		if (!sending && tuned) {
			tuned = false;
			hero.feel.like(feel());
			hero.stamina = Math.min(hero.stamina, hero.feel.get("stamina"));
		}

		int keys = keys(mc, p);
		if (!moving) return;
		float yaw = p.getYRot();
		blocks.look(p);
		rest += dt;
		happened = 0;
		double had = hero.stamina;
		CrosshairPick.Aim aim = null;
		while (rest >= HeroMove.STEP) {
			int hands = fighting() ? FightKeys.now(mc) | steps.fighter.aimedBy() : 0;
			if (aim == null && (hands & Press.AIMED) != 0) aim = GunAim.aim(hero, yaw);
			var press = aim == null ? new Press(yaw, keys | hands, yaw, p.getXRot()) : new Press(yaw, keys | hands, aim.yaw(), aim.pitch());
			steps.press(press, blocks);
			if (sending) {
				FightKeys.taken();
				presses.add(press);
				pictures.add(pictured);
				Fights.mine(hero, steps.fighter, press);
				if (++waiting == Payloads.Steps.MOST) flush(mc);
			}
			clock += HeroMove.STEP;
			happened |= hero.happened;
			note();
			jumped = dashed = false;
			keys &= ~(HeroMove.JUMP_PRESSED | HeroMove.DASH_PRESSED);
			rest -= HeroMove.STEP;
		}
		if (waiting >= TOGETHER) flush(mc);
		StaminaRing.moved(had, hero, (happened & HeroMove.NO_STAMINA) != 0);
		show(mc, p, hero.ahead(rest, HeroMove.keys(yaw, keys), blocks), dt);
		stepNanos += System.nanoTime() - now;
		frames++;
	}

	/** Whether the blocks around there have come from the server yet. (The level itself always says so.) */
	private static boolean here(Minecraft mc, Vec3 at) {
		for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2)
			if (mc.level.getChunkSource().getChunk(SectionPos.blockToSectionCoord(at.x + x), SectionPos.blockToSectionCoord(at.z + z), ChunkStatus.FULL, false) == null) return false;
		return true;
	}

	private static void start(Minecraft mc, LocalPlayer p) {
		moving = true;
		bob = mc.options.bobView().get();
		mc.options.bobView().set(false);
		DeadlockCamera.onLink(mc, true);
		jumpHeld = dashHeld = jumped = dashed = false;
		sending = steer.on();
		if (sending) session++;
		begin(p, p.getDeltaMovement().scale(20 * B));
		if (!Double.isNaN(staminaLeft)) hero.stamina = Math.min(hero.stamina, staminaLeft + (System.nanoTime() / 1e9 - stoppedAt) * hero.feel.get("staminaRegen"));
		if (sending) ClientPlayNetworking.send(new Payloads.Moving(session, true, hero.x, hero.y, hero.z, hero.vx, hero.vy, hero.vz));
	}

	/** A hero where the player is now. */
	private static void begin(LocalPlayer p, Vec3 speed) {
		hero = new HeroMove(steer.on() ? Feel.of(steer.hero()) : feel());
		hero.place(p.getX() * B, p.getY() * B, p.getZ() * B);
		hero.vx = speed.x;
		hero.vy = speed.y;
		hero.vz = speed.z;
		steps = new Predictor(hero);
		if (sending) {
			steps.fighter = new Fighter(steer.hero(), session);
			steps.near = HeroMovement::touches;
		}
		presses.clear();
		pictures.clear();
		if (watcher != null) steps.made = watcher;
		player = p;
		put = p.position();
		off = Vec3.ZERO;
		tuned = false;
		waiting = 0;
		DeadlockCamera.caughtUp();
		rest = stairs = stairsSeen = 0;
	}

	/** The keys as {@link HeroMove}'s bits. */
	private static int keys(Minecraft mc, LocalPlayer p) {
		var o = mc.options;
		boolean jump = o.keyJump.isDown(), dash = DashKey.down();
		boolean jumps = jump && !jumpHeld;
		dashed |= dash && !dashHeld;
		jumpHeld = jump;
		dashHeld = dash;
		if (jumps && !hero.grounded && !hero.held && p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
			// With wings on, jumping in the air opens them, and Minecraft flies.
			flush(mc);
			if (p.tryToStartFallFlying()) {
				p.connection.send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
				stop(mc);
				return 0;
			}
		}
		jumped |= jumps;
		return (o.keyUp.isDown() ? HeroMove.AHEAD : 0) | (o.keyDown.isDown() ? HeroMove.BACK : 0) | (o.keyLeft.isDown() ? HeroMove.LEFT : 0) | (o.keyRight.isDown() ? HeroMove.RIGHT : 0)
			| (jump ? HeroMove.JUMP : 0) | (o.keyShift.isDown() ? HeroMove.CROUCH : 0) | (jumped ? HeroMove.JUMP_PRESSED : 0) | (dashed ? HeroMove.DASH_PRESSED : 0);
	}

	/** Puts the player, the hero and the camera where {@code at} is. */
	private static void show(Minecraft mc, LocalPlayer p, HeroMove at, double dt) {
		stairs -= (at.stepped - stairsSeen) / B;
		stairsSeen = at.stepped;
		stairs = Math.clamp(stairs * Math.exp(-dt / STAIRS_S), -1.5, 1.5);

		off = off.scale(Math.exp(-dt / PUT_S));
		double x = at.x / B + off.x, y = at.y / B + off.y, z = at.z / B + off.z;
		DeadlockCamera.moved((x - put.x) * B, (z - put.z) * B, dt);
		p.setPos(x, y, z);
		// Nothing left for Minecraft to smooth: this is already where they are at this moment.
		p.xo = p.xOld = x;
		p.yo = p.yOld = y;
		p.zo = p.zOld = z;
		put = p.position();
		p.setDeltaMovement(Vec3.ZERO);
		p.setOnGround(at.grounded && !mc.level.noCollision(p, p.getBoundingBox().move(0, -0.06, 0)));
		p.resetFallDistance();
		float yaw = p.getYRot();
		p.setYHeadRot(yaw);
		p.yHeadRotO = p.yBodyRot = p.yBodyRotO = yaw;

		boolean sliding = at.mode == HeroMove.Mode.SLIDE;
		double a = Math.toRadians(yaw), fx = -Math.sin(a), fz = Math.cos(a);
		// Before the new input: a jump from the ground is one the last frame still stood on.
		MoveAnimation.start(happened, at.vx, at.vz, hero.dashX(), hero.dashZ(), hero.climbing(), fx, fz, (ability, way, ledge) -> {
			if (way == null) HeroRenderer.ability(ability, ledge);
			else HeroRenderer.ability(ability, way, ledge);
		});
		if ((happened & (HeroMove.DASHED | HeroMove.AIR_DASHED)) != 0) {
			DeadlockCamera.lag((happened & HeroMove.AIR_DASHED) != 0);
			if ((happened & HeroMove.AIR_DASHED) != 0) DeadlockCamera.airDash();
		}
		// Minecraft's own punch, with something of its in hand.
		float swing = p.isSwinging() ? p.getSwingAnimation(1) : 0;
		sincePunch += (float) dt;
		if (swing > 0 && (swung <= 0 || swing < swung) && sincePunch >= PUNCH_GAP_S) {
			sincePunch = 0;
			HeroRenderer.ability("melee", Double.NaN);
		}
		swung = swing;
		sounds(mc, p, at, dt);

		Vec3 v = new Vec3(at.vx / B, at.vy / B, at.vz / B);
		DeadlockCamera.setEyeHeight(MoveAnimation.eye(at.crouched, sliding), sliding, System.nanoTime() / 1e9);
		Effects.movement(at.grounded, sliding, v);
		var in = MoveAnimation.input(v.x, v.y, v.z, yaw, p.getXRot(), at.grounded, at.crouched, sliding, Follow.wallBeside(mc, p, fx, fz));
		HeroRenderer.setInput(steps.fighter == null ? in : MoveAnimation.input(in, steps.fighter.doing(), steps.fighter.reload()));
	}

	private static void sounds(Minecraft mc, LocalPlayer p, HeroMove at, double dt) {
		if ((happened & HeroMove.NO_STAMINA) != 0) p.playSound(SoundEvents.DISPENSER_FAIL, 0.3f, 1.4f);
		var under = mc.level.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ()));
		MoveSounds.MINE.of(HeroRenderer.heroName(), HeroRenderer.playing(), null);
		MoveSounds.MINE.frame(happened, at.mode, at.grounded, at.crouched, at.speed(), under.isAir() ? null : under.getSoundType(), dt);
	}

	/** After each step: how long and far jumps and dashes went. */
	private static void note() {
		int h = hero.happened;
		if ((h & (HeroMove.JUMPED | HeroMove.AIR_JUMPED | HeroMove.WALL_JUMPED)) != 0) {
			if ((h & HeroMove.JUMPED) != 0 || airKind.isEmpty()) {
				airKind = (h & HeroMove.DASH_JUMPED) != 0 ? "dash jump" : (h & HeroMove.JUMPED) != 0 ? "jump" : "";
				airFrom = clock;
				airX = hero.x;
				airZ = hero.z;
				airTop = airFeet = hero.y;
			}
			if ((h & HeroMove.AIR_JUMPED) != 0) airKind += (airKind.isEmpty() ? "" : " + ") + "air jump";
			if ((h & HeroMove.WALL_JUMPED) != 0) airKind += (airKind.isEmpty() ? "" : " + ") + "wall jump";
		}
		if ((h & (HeroMove.DASHED | HeroMove.AIR_DASHED)) != 0) {
			dashFrom = clock;
			dashX = hero.x;
			dashZ = hero.z;
		}
		airTop = Math.max(airTop, hero.y);
		if (dashFrom > 0 && hero.mode != HeroMove.Mode.DASH && hero.mode != HeroMove.Mode.AIR_DASH) {
			lastDash = String.format("dash: %.1f blocks in %.2f s", Math.hypot(hero.x - dashX, hero.z - dashZ) / B, clock - dashFrom);
			Follow.LOG.info("Deadcraft: movement: {}", lastDash);
			dashFrom = 0;
		}
		if (!airKind.isEmpty() && (hero.grounded || hero.mode == HeroMove.Mode.CLIMB)) {
			lastJump = String.format("%s: %.1f blocks in %.2f s, %.1f up", airKind, Math.hypot(hero.x - airX, hero.z - airZ) / B, clock - airFrom, (airTop - airFeet) / B);
			Follow.LOG.info("Deadcraft: movement: {}", lastJump);
			airKind = "";
		}
	}

	// ---- the course --------------------------------------------------------------------------

	/** Every client tick: the walk of a player with no hero files, and the course's clock and falls. */
	static void tick(Minecraft mc) {
		if (!moving || mc.player == null || hero == null) return;
		mc.player.walkAnimation.update((float) Math.min(hero.speed() / B / 20 * 4, 1), 0.4f, 1);
		if (course == null || mc.isPaused()) return;
		double x = mc.player.getX() - course.getX(), y = mc.player.getY() - course.getY();
		if (x < 2.5) courseBegan = 0;
		else if (courseBegan == 0 && x < 8) courseBegan = System.nanoTime();
		if (courseBegan > 0 && Course.finished(x, y)) {
			courseTook = (System.nanoTime() - courseBegan) / 1e9;
			if (courseBest == 0 || courseTook < courseBest) courseBest = courseTook;
			Follow.LOG.info("Deadcraft: movement course done in {} s", String.format("%.2f", courseTook));
			courseBegan = -1;
		}
		if (y < Course.FALLEN && System.nanoTime() > returning) {
			returning = System.nanoTime() + 1_000_000_000L;
			toStart(mc);
		}
	}

	private static void toStart(Minecraft mc) {
		var server = mc.getSingleplayerServer();
		var id = mc.player.getUUID();
		var to = course;
		if (server != null) server.execute(() -> {
			var p = server.getPlayerList().getPlayer(id);
			if (p != null) CourseWorld.toStart(p, to);
		});
	}

	/** Builds the course high above the player the first time, in air only, and takes them to its start. */
	static String course() {
		var mc = Minecraft.getInstance();
		if (!on && ClientPlayNetworking.canSend(Payloads.Moving.TYPE)) {
			// The server's: for everyone, with its own clock.
			if (info == null) info = true;
			mc.player.connection.sendCommand("dhg course");
			return "The course: run east over the blocks and gaps, down the stairs (slide!), under the slot and up between the two walls. Falling puts you back; so does this command.";
		}
		if (!on) {
			String said = turn(true);
			if (!on) return said;
		}
		var server = mc.getSingleplayerServer();
		var id = mc.player.getUUID();
		server.execute(() -> {
			var p = server.getPlayerList().getPlayer(id);
			if (p == null) return;
			BlockPos at = null;
			String problem = "";
			try {
				at = CourseWorld.at(p.level(), p.blockPosition());
				if (at == null) problem = "There's no empty place for the course above you. Try somewhere with more open sky.";
			} catch (IOException e) {
				problem = "Couldn't write down where the course is: " + e.getMessage();
			}
			var found = at;
			String say = problem;
			mc.execute(() -> {
				if (mc.player == null) return;
				if (found == null) {
					mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(say));
					return;
				}
				course = found;
				mc.player.getAbilities().flying = false;
				mc.player.onUpdateAbilities();
				toStart(mc);
			});
		});
		return "The course: run east over the blocks and gaps, down the stairs (slide!), under the slot and up between the two walls. Falling puts you back; so does this command.";
	}

	// ---- on screen ---------------------------------------------------------------------------

	/** Speed, the last jump and dash, and the course's clock; on by themselves in a world of one's own. */
	static String info() {
		info = info == null ? steer.on() : !info;
		return info ? "Speed, jumps and dashes are on screen." : "Only the stamina ring is on screen.";
	}

	/** Whether those lines are in the top left corner. */
	static boolean talks() {
		return moving && hero != null && (info == null ? !steer.on() : info);
	}

	static void draw(GuiGraphicsExtractor g) {
		var mc = Minecraft.getInstance();
		if (!moving || hero == null) return;
		StaminaRing.draw(g, hero);
		if (!talks()) return;
		String clock = course == null ? "" : courseBegan > 0 ? String.format("course: %.1f s", (System.nanoTime() - courseBegan) / 1e9)
			: courseTook > 0 ? String.format("course: %.2f s, best %.2f", courseTook, courseBest) : "";
		String[] lines = {
			String.format("%.1f blocks/s  %s", hero.speed() / B, hero.mode == HeroMove.Mode.MOVE ? hero.grounded ? hero.crouched ? "crouched" : "" : "in the air" : hero.mode.name().toLowerCase().replace('_', ' ')),
			lastJump, lastDash, clock, mc.getFps() + " fps"
		};
		int row = 4;
		for (String line : lines) {
			if (line.isBlank()) continue;
			g.fill(2, row - 2, 8 + mc.font.width(line), row + 9, 0x90000000);
			g.text(mc.font, line, 5, row, 0xFFFFFFFF, false);
			row += 11;
		}
	}
}
