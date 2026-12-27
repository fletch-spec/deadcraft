package dev.deadcraft.client;

import dev.deadcraft.client.fx.Effects;
import dev.deadcraft.client.hero.HeroAnimator;
import dev.deadcraft.client.hero.HeroRenderer;
import dev.deadcraft.move.Course;
import dev.deadcraft.move.Feel;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.Solids;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The movement test ({@code docs/movement-test.md}): moves the player as Deadlock would, with {@link HeroMove}, and without Deadlock.
 * Only in a world this game runs itself, for now: a server would have to agree to it. {@code /deadcraft move course} to try it.
 */
public final class HeroMovement {
	private static final double B = 64;
	/** The player further than this from where they were put, blocks: something else moved them, and they carry on from there. */
	private static final double MOVED = 0.5;
	/** Stairs lift the camera over about this long, seconds. */
	private static final double STAIRS_S = 0.07;
	private static final Path NUMBERS = FabricLoader.getInstance().getConfigDir().resolve("deadcraft-feel.properties");

	private static final Properties changed = new Properties();
	private static boolean on, moving, bob;
	private static HeroMove hero;
	private static LocalPlayer player;
	private static final Blocky blocks = new Blocky();
	private static long last;
	private static double rest, stairs, stairsSeen, sinceStep;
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

	/** How far the camera is still behind the feet on stairs, blocks. */
	public static double stairs() {
		return moving ? stairs : 0;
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
		if (to && Moves.allowed()) return "Not in a match world: it would be unfair, and hasn't been tried there.";
		on = to;
		if (to) hero = null;
		else stop(mc);
		return to ? "Deadlock's movement, without Deadlock: dash " + Moves.key() + ", crouch and slide " + key(mc.options.keyShift) + ". Off again: /deadcraft move off"
			: "Minecraft's movement again.";
	}

	private static String key(net.minecraft.client.KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}

	static void clear() {
		on = false;
		course = null;
		stop(Minecraft.getInstance());
	}

	private static void stop(Minecraft mc) {
		if (!moving) return;
		moving = false;
		mc.options.bobView().set(bob);
		DeadlockCamera.onLink(mc, false);
		DeadlockCamera.caughtUp();
		MoveSounds.stop();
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
		var plain = Feel.of(HeroRenderer.heroName());
		if (value == null) return String.format("%s is %s; Deadcraft's own is %s", name, feel().get(name), plain.get(name));
		changed.setProperty(name, value.toString());
		save();
		if (hero != null) hero.feel.set(name, value);
		Follow.LOG.info("Deadcraft: movement number {} set to {}", name, value);
		return String.format("%s is now %s (was %s to begin with). All back: /deadcraft move reset", name, value, plain.get(name));
	}

	static String reset() {
		changed.clear();
		save();
		MoveSettings.reset();
		hero = null;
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
		String s = "Deadlock's movement is " + (moving ? "on" : on ? "waiting (flying, swimming or on a ride)" : "off") + ", for " + HeroRenderer.heroName() + ".";
		if (!changed.isEmpty()) s += " Changed: " + changed + ".";
		if (frames > 0) s += String.format(" It takes %.3f ms a frame.", stepNanos / 1e6 / frames);
		stepNanos = frames = 0;
		return s + " /deadcraft move on, off, course, ring, sound, lag, set, reset";
	}

	/** At the start of every frame. */
	public static void beginFrame(Minecraft mc) {
		if (!on) return;
		long now = System.nanoTime();
		double dt = Math.min(0.1, (now - last) / 1e9);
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
		boolean can = p != null && mc.level != null && p.isAlive() && !p.isSpectator() && !p.getAbilities().flying && !p.isPassenger() && !p.isFallFlying()
			&& !p.isInWater() && !p.isInLava() && mc.level.hasChunkAt(p.blockPosition());
		if (!can) {
			stop(mc);
			return;
		}
		if (mc.isPaused()) return;
		if (!moving) start(mc, p);
		if (hero == null || p != player || p.position().distanceTo(put) > MOVED) {
			var v = hero == null ? p.getDeltaMovement().scale(20 * B) : Vec3.ZERO;
			double stamina = hero == null ? 99 : hero.stamina;
			hero = new HeroMove(feel());
			hero.stamina = Math.min(stamina, hero.stamina);
			hero.place(p.getX() * B, p.getY() * B, p.getZ() * B);
			hero.vx = v.x;
			hero.vz = v.z;
			player = p;
			put = p.position();
			DeadlockCamera.caughtUp();
			rest = stairs = stairsSeen = 0;
		}

		var keys = keys(mc, p);
		blocks.look(mc, p);
		rest += dt;
		happened = 0;
		double had = hero.stamina;
		while (rest >= HeroMove.STEP) {
			hero.step(HeroMove.STEP, keys, blocks);
			clock += HeroMove.STEP;
			happened |= hero.happened;
			note();
			if (jumped || dashed) {
				jumped = dashed = false;
				keys = keys(mc, p);
			}
			rest -= HeroMove.STEP;
		}
		StaminaRing.moved(had, hero, (happened & HeroMove.NO_STAMINA) != 0);
		show(mc, p, hero.ahead(rest, keys, blocks), dt);
		stepNanos += System.nanoTime() - now;
		frames++;
	}

	private static void start(Minecraft mc, LocalPlayer p) {
		moving = true;
		bob = mc.options.bobView().get();
		mc.options.bobView().set(false);
		DeadlockCamera.onLink(mc, true);
		put = p.position();
		jumpHeld = dashHeld = jumped = dashed = false;
		if (hero != null) hero.place(p.getX() * B, p.getY() * B, p.getZ() * B);
	}

	private static HeroMove.Keys keys(Minecraft mc, LocalPlayer p) {
		var o = mc.options;
		boolean jump = o.keyJump.isDown(), dash = Moves.dashDown();
		jumped |= jump && !jumpHeld;
		dashed |= dash && !dashHeld;
		jumpHeld = jump;
		dashHeld = dash;
		double ahead = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0), left = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
		double yaw = Math.toRadians(p.getYRot()), fx = -Math.sin(yaw), fz = Math.cos(yaw), l = Math.max(1, Math.hypot(ahead, left));
		return new HeroMove.Keys((fx * ahead + fz * left) / l, (fz * ahead - fx * left) / l, fx, fz, jump, o.keyShift.isDown(), jumped, dashed);
	}

	/** Puts the player, the hero and the camera where {@code at} is. */
	private static void show(Minecraft mc, LocalPlayer p, HeroMove at, double dt) {
		stairs -= (at.stepped - stairsSeen) / B;
		stairsSeen = at.stepped;
		stairs = Math.clamp(stairs * Math.exp(-dt / STAIRS_S), -1.5, 1.5);

		double x = at.x / B, y = at.y / B, z = at.z / B;
		DeadlockCamera.moved(at.x - put.x * B, at.z - put.z * B, dt);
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
		if ((happened & HeroMove.WALL_JUMPED) != 0) HeroRenderer.ability("wall_jump", way(at.vx, at.vz, fx, fz, false), Double.NaN);
		else if ((happened & HeroMove.AIR_JUMPED) != 0) HeroRenderer.ability("air_jump", Double.NaN);
		else if ((happened & HeroMove.JUMPED) != 0) HeroRenderer.ability("citadel_ability_jump", Double.NaN);
		if ((happened & (HeroMove.DASHED | HeroMove.AIR_DASHED)) != 0) {
			HeroRenderer.ability("citadel_ability_dash", way(hero.dashX(), hero.dashZ(), fx, fz, (happened & HeroMove.DASHED) != 0), Double.NaN);
			DeadlockCamera.lag((happened & HeroMove.AIR_DASHED) != 0);
			if ((happened & HeroMove.AIR_DASHED) != 0) DeadlockCamera.airDash();
		}
		if ((happened & HeroMove.CLIMBED) != 0) HeroRenderer.ability("citadel_ability_mantle", hero.climbing());
		sounds(mc, p, at, dt);

		Vec3 v = new Vec3(at.vx / B, at.vy / B, at.vz / B);
		float eye = at.crouched && !sliding ? 55 : 86;
		DeadlockCamera.setEyeHeight(eye, sliding, System.nanoTime() / 1e9);
		Effects.movement(at.grounded, sliding, v);
		HeroRenderer.setInput(new HeroAnimator.Input(v.x * fx + v.z * fz, v.z * fx - v.x * fz, v.y, at.grounded, eye, at.crouched ? 64 : 112,
			Follow.wallBeside(mc, p, fx, fz), p.getXRot(), 0, false));
	}

	/** For the animator: going that way, as seen by someone looking along (fx, fz). */
	private static HeroAnimator.Input way(double x, double z, double fx, double fz, boolean grounded) {
		return new HeroAnimator.Input(x * fx + z * fz, z * fx - x * fz, 0, grounded, 86, 112, HeroAnimator.Wall.NONE);
	}

	private static void sounds(Minecraft mc, LocalPlayer p, HeroMove at, double dt) {
		if ((happened & HeroMove.NO_STAMINA) != 0) p.playSound(SoundEvents.DISPENSER_FAIL, 0.3f, 1.4f);
		var under = mc.level.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ()));
		MoveSounds.frame(happened, at, under.isAir() ? null : under.getSoundType(), dt);
		if (!MoveSounds.shared()) {
			// Without Deadlock's: Minecraft's nearest.
			if ((happened & (HeroMove.DASHED | HeroMove.AIR_DASHED)) != 0) p.playSound(SoundEvents.BREEZE_SLIDE, 0.5f, 1.5f);
			if ((happened & (HeroMove.AIR_JUMPED | HeroMove.WALL_JUMPED | HeroMove.DASH_JUMPED)) != 0) p.playSound(SoundEvents.BREEZE_JUMP, 0.5f, 1.3f);
		}
		if (MoveSounds.own()) return;
		sinceStep += at.grounded && at.mode == HeroMove.Mode.MOVE ? at.speed() / B * dt : 0;
		if (sinceStep < 1.7 && (happened & HeroMove.LANDED) == 0) return;
		sinceStep = 0;
		if (!under.isAir()) p.playSound(under.getSoundType().getStepSound(), under.getSoundType().getVolume() * 0.12f * MoveSettings.SOUND.share(), under.getSoundType().getPitch());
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
			if (p != null) p.teleportTo(p.level(), to.getX() + 0.5, to.getY(), to.getZ() + 0.5, java.util.Set.of(), -90, 5, true);
		});
	}

	/** Builds the course high above the player the first time, in air only, and takes them to its start. */
	static String course() {
		var mc = Minecraft.getInstance();
		if (!moving && !on) {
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
				at = built(p.level(), server.getWorldPath(LevelResource.ROOT).resolve("deadcraft-course.txt"), p.blockPosition());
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

	private static BlockPos built(ServerLevel level, Path note, BlockPos near) throws IOException {
		if (Files.exists(note)) {
			String[] was = Files.readString(note).trim().split(" ");
			if (was.length == 4 && was[3].equals(level.dimension().identifier().toString())) {
				var at = new BlockPos(Integer.parseInt(was[0]), Integer.parseInt(was[1]), Integer.parseInt(was[2]));
				if (level.getBlockState(at.below()).is(state(Course.Kind.LINE).getBlock())) return at;
			}
		}
		for (int y = Math.max(near.getY() + 40, 160); y + Course.HIGHEST < level.getMaxY(); y += 25) {
			var at = new BlockPos(near.getX(), y, near.getZ());
			if (!empty(level, at)) continue;
			for (var part : Course.parts())
				for (var pos : BlockPos.betweenClosed(at.offset(part.x0(), part.y0(), part.z0()), at.offset(part.x1(), part.y1(), part.z1())))
					level.setBlock(pos, state(part.kind()), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			Files.writeString(note, at.getX() + " " + at.getY() + " " + at.getZ() + " " + level.dimension().identifier());
			Follow.LOG.info("Deadcraft: built the movement course at {}", at);
			return at;
		}
		return null;
	}

	private static boolean empty(ServerLevel level, BlockPos at) {
		for (var pos : BlockPos.betweenClosed(at.offset(-6, Course.LOWEST, -Course.SIDE), at.offset(Course.LENGTH, Course.HIGHEST, Course.SIDE)))
			if (!level.getBlockState(pos).isAir()) return false;
		return true;
	}

	private static BlockState state(Course.Kind kind) {
		return switch (kind) {
			case FLOOR -> Blocks.SMOOTH_STONE.defaultBlockState();
			case LINE -> Blocks.CONCRETE.yellow().defaultBlockState();
			case WALL -> Blocks.DEEPSLATE_TILES.defaultBlockState();
			case LEDGE -> Blocks.CONCRETE.orange().defaultBlockState();
			case STAIRS -> Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
			case GOAL -> Blocks.GOLD_BLOCK.defaultBlockState();
		};
	}

	// ---- on screen ---------------------------------------------------------------------------

	static void draw(GuiGraphicsExtractor g) {
		var mc = Minecraft.getInstance();
		if (!moving || hero == null) return;
		StaminaRing.draw(g, hero);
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

	// ---- Minecraft's blocks as boxes ---------------------------------------------------------

	/** The solid boxes around the player, looked up once a tick (blocks change no faster) or when they've left them. */
	private static final class Blocky implements Solids {
		private static final int AROUND = 5, BELOW = 7, ABOVE = 6;
		private double[] boxes = new double[1024];
		private int count;
		private AABB known;
		private long tick;
		private Minecraft mc;
		private LocalPlayer p;

		void look(Minecraft mc, LocalPlayer p) {
			this.mc = mc;
			this.p = p;
			if (known == null || tick != mc.level.getGameTime()) read(p.getX(), p.getY(), p.getZ());
		}

		private void read(double x, double y, double z) {
			tick = mc.level.getGameTime();
			known = new AABB(Math.floor(x) - AROUND, Math.floor(y) - BELOW, Math.floor(z) - AROUND, Math.floor(x) + AROUND + 1, Math.floor(y) + ABOVE, Math.floor(z) + AROUND + 1);
			count = 0;
			// A new one: near() may be going through the last one still.
			boxes = new double[boxes.length];
			for (var shape : mc.level.getBlockCollisions(p, known)) shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
				if (count + 6 > boxes.length) boxes = java.util.Arrays.copyOf(boxes, boxes.length * 2);
				boxes[count++] = x0 * B;
				boxes[count++] = y0 * B;
				boxes[count++] = z0 * B;
				boxes[count++] = x1 * B;
				boxes[count++] = y1 * B;
				boxes[count++] = z1 * B;
			});
		}

		@Override
		public void near(double x0, double y0, double z0, double x1, double y1, double z1, Each each) {
			if (x0 < known.minX * B || y0 < known.minY * B || z0 < known.minZ * B || x1 > known.maxX * B || y1 > known.maxY * B || z1 > known.maxZ * B)
				read((x0 + x1) / 2 / B, (y0 + y1) / 2 / B, (z0 + z1) / 2 / B);
			double[] b = boxes;
			int n = count;
			for (int i = 0; i < n; i += 6)
				if (b[i] <= x1 && b[i + 3] >= x0 && b[i + 1] <= y1 && b[i + 4] >= y0 && b[i + 2] <= z1 && b[i + 5] >= z0) each.box(b[i], b[i + 1], b[i + 2], b[i + 3], b[i + 4], b[i + 5]);
		}
	}
}
