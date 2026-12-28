package dev.deadcraft.client.hero;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.deadcraft.protocol.Proto;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Draws the linked player as their Deadlock hero instead of Minecraft's player model: the packed
 * mesh from {@code tools/hero-export} ({@link HeroAssets}), posed every frame by {@link HeroAnimator} and skinned on
 * the graphics card ({@link HeroGpu}; {@link HeroCpu} where that can't draw), one draw per material. The pack lives
 * outside the mod (exported from the player's own Deadlock install, never distributed); without it the vanilla model
 * stays. Players who aren't linked to Deadlock are drawn by {@link PlayerHeroes}.
 */
public final class HeroRenderer {
	static final Logger LOG = LoggerFactory.getLogger("deadcraft");
	/** glTF metres to Minecraft blocks: the export is Source units * 0.0254. */
	static final float BLOCKS_PER_METRE = 1f / 0.0254f / Proto.UNITS_PER_BLOCK;
	/** Extra size on top of Deadlock's scale (1 = the hero's true size against Minecraft's blocks). */
	private static float scale = 1.2f;  // chosen by eye 2026-10-10

	private static String hero = "unicorn";
	private static boolean enabled = true;
	private static DrawnHero drawn;

	private HeroRenderer() {}

	/** Blocks per unit of the model, as drawn. */
	static float modelScale() {
		return BLOCKS_PER_METRE * scale;
	}

	/** The hero was drawn within the last half second. */
	public static boolean drawnRecently() {
		return drawn != null && drawn.drawnRecently();
	}

	public static boolean hasBone(String name) {
		return drawn != null && drawn.assets.model.node(name) >= 0;
	}

	static HeroModel model() {
		return drawn == null ? null : drawn.assets.model;
	}

	/** The hero's gun and abilities (Celeste's until another hero's are loaded). */
	public static HeroData data() {
		return drawn == null ? HeroData.CELESTE : drawn.assets.data;
	}

	public static String heroName() {
		return hero;
	}

	/** Plays and is drawn as this one from the next frame on. */
	public static void play(String name) {
		hero = name;
	}

	/**
	 * Where a point on the drawn hero is in the world: a bone ({@code name} as the export names it) and an
	 * offset in its frame in Deadlock units (a model attachment, such as the wand's muzzle). Null before the
	 * hero has been drawn. As of the last frame drawn.
	 */
	public static net.minecraft.world.phys.Vec3 boneWorld(String bone, float[] offsetUnits) {
		return drawn == null ? null : drawn.boneWorld(bone, offsetUnits);
	}

	/**
	 * Where hero-export writes each hero's files: {@code DEADCRAFT_HOME} if set, else {@code %USERPROFILE%\Deadcraft},
	 * then {@code heroes}. Not AppData: a packaged app (the Claude desktop app, say) that runs the exporter has its
	 * AppData writes redirected into its own package folder, which a Minecraft started elsewhere never sees.
	 */
	public static Path heroDirectory() {
		String home = System.getenv("DEADCRAFT_HOME");
		return (home == null || home.isBlank() ? Path.of(System.getProperty("user.home"), "Deadcraft") : Path.of(home)).resolve("heroes");
	}

	/** A hero file: in {@link #heroDirectory()}, or where exports used to go ({@code %LOCALAPPDATA%\Deadcraft\heroes}). */
	public static Path heroFile(String name) {
		Path file = heroDirectory().resolve(name);
		String local = System.getenv("LOCALAPPDATA");
		if (Files.exists(file) || local == null) return file;
		Path old = Path.of(local, "Deadcraft", "heroes", name);
		return Files.exists(old) ? old : file;
	}

	/** How many heroes this computer has files for. */
	public static int exported() {
		try (var files = Files.list(heroFile(""))) {
			return (int) files.filter(f -> f.toString().endsWith(".dchero")).count();
		} catch (java.io.IOException e) {
			return 0;
		}
	}

	/** Called by Follow every frame while linked. Speeds in blocks per second, relative to facing. */
	public static void setInput(HeroAnimator.Input in) {
		input = in;
		if (drawn != null) {
			drawn.setInput(in);
			drawn.draws = dev.deadcraft.client.FightKeys.drawing();
		}
	}

	private static HeroAnimator.Input input = new HeroAnimator.Input(0, 0, 0, true, 0, 0, HeroAnimator.Wall.NONE);

	public static boolean sliding() {
		return drawn != null && drawn.animator.sliding();
	}

	/** What the drawn hero's movement plays; null if there's no hero to draw. */
	public static HeroAnimator.Playing playing() {
		return drawn == null || !enabled ? null : drawn.animator.playing();
	}

	/** The server fired one of the hero's shots. */
	public static void shot() {
		if (drawn != null) drawn.animator.shot();
	}

	/** A Deadlock ability was used: movement abilities start animation moves. */
	public static void ability(String name, double ledgeBlocks) {
		ability(name, input, ledgeBlocks);
	}

	/** The same, with the way it goes: a dash or a kick off a wall begins before the hero's speed says so. */
	public static void ability(String name, HeroAnimator.Input way, double ledgeBlocks) {
		if (drawn != null) drawn.animator.ability(name, way, ledgeBlocks);
	}

	/** True when this player should be drawn as the hero (the pack loaded). */
	public static boolean ready() {
		if (!enabled) return false;
		if (drawn == null || !drawn.assets.name.equals(hero)) {
			if (drawn != null) drawn.close();
			var assets = HeroAssets.get(hero);
			drawn = assets == null ? null : new DrawnHero(assets);
			if (drawn != null) drawn.setInput(input);
		}
		return drawn != null;
	}

	/** Instead of the player model: pose at the entity's feet, facing its body yaw. */
	public static void submit(net.minecraft.client.renderer.entity.state.AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		long pose = drawn.poseNanos, draw = drawn.drawNanos;
		poseStack.pushPose();
		PlayerHeroes.stand(state, poseStack);
		drawn.submit(state, state.bodyRot, false, poseStack, collector);
		poseStack.popPose();
		drawn.drawNanos += HeroGpu.takeDrawNanos();
		hudPoseNanos += drawn.poseNanos - pose;
		hudDrawNanos += drawn.drawNanos - draw;
		hudFrames++;
	}

	// ---- stats (Follow logs them every 10 s; the HUD every second) ----
	private static long hudPoseNanos, hudDrawNanos;
	private static int hudFrames;

	private static String problem() {
		String p = HeroAssets.problem(hero);
		return p.isEmpty() ? "off" : p;
	}

	public static String hudLine() {
		if (drawn == null) return "hero: " + problem();
		String s = drawn.animator.hudLine() + String.format("  |  hero %.2f ms pose + %.2f ms draw",
			hudFrames == 0 ? 0 : hudPoseNanos / 1e6 / hudFrames, hudFrames == 0 ? 0 : hudDrawNanos / 1e6 / hudFrames);
		hudPoseNanos = hudDrawNanos = 0;
		hudFrames = 0;
		return s;
	}

	public static String setScale(float s) {
		scale = s;
		return String.format("Hero scale %.2f (1 = true size against the blocks).", s);
	}

	public static String stats() {
		if (drawn == null) return "hero model: " + problem();
		int frames = Math.max(1, drawn.frames);
		String s = String.format("hero %s (%s): %s; pose %.2f ms, draw %.2f ms per frame", hero, drawn.onGpu() ? "GPU" : "CPU", drawn.animator.describe(),
			drawn.poseNanos / 1e6 / frames, drawn.drawNanos / 1e6 / frames);
		drawn.poseNanos = drawn.drawNanos = 0;
		drawn.frames = 0;
		return s;
	}

	public static String command(String name) {
		if (name == null) return ready() ? "Hero model: " + hero + " (" + drawn.animator.describe() + ")" : "Hero model off: " + problem();
		if (name.equals("off")) {
			enabled = false;
			return "Hero model off: Minecraft's player model.";
		}
		enabled = true;
		if (!name.equals("on")) hero = name;
		if (drawn != null) drawn.close();
		drawn = null;
		// Read its files again: they may have been exported again since.
		PlayerHeroes.forget(hero);
		HeroAssets.forget(hero);
		return ready() ? "Hero model: " + hero : "Hero model unavailable: " + problem();
	}
}
