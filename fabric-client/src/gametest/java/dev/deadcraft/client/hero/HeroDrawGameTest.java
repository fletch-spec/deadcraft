package dev.deadcraft.client.hero;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code gradlew runClientGameTest}: opens Minecraft, draws a hero from your own export in the same pose on the CPU
 * and on the graphics card, checks the pictures match, and times six heroes. Pictures: build/hero-draw.
 */
public final class HeroDrawGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-gametest");
	private static final int HEROES = 6, W = 854, H = 480;
	private static final float SCALE = 1.2f / 0.0254f / 64;

	private enum Mode { NONE, CPU, GPU, IN_GAME, SIX_CPU, SIX_GPU }

	private volatile Mode mode = Mode.NONE;
	private String hero;
	private RenderType[] types;
	private Identifier[] textures;
	private float[] posed;
	private final List<HeroAnimator> animators = new ArrayList<>();
	private final List<HeroGpu.Instance> instances = new ArrayList<>();
	private final List<HeroCpu> cpus = new ArrayList<>();
	private long poseNanos, submitNanos, drawNanos;
	private int frames;

	@Override
	public void runTest(ClientGameTestContext context) {
		hero = System.getProperty("deadcraft.hero", "unicorn");
		if (!Files.exists(HeroRenderer.heroFile(hero + ".dchero"))) {
			LOG.warn("No export of {} here: nothing to draw", hero);
			return;
		}
		Path out = Path.of(System.getProperty("deadcraft.pictures"));
		LevelRenderEvents.COLLECT_SUBMITS.register(this::collect);
		try (var world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 0");
			context.waitTicks(20);
			context.runOnClient(mc -> {
				load();
			});
			BufferedImage none = shoot(context, out, Mode.NONE), cpu = shoot(context, out, Mode.CPU), gpu = shoot(context, out, Mode.GPU);
			context.runOnClient(mc -> check(HeroGpu.working(), "the graphics card path failed: see the log"));

			int drawn = 0, off = 0;
			long total = 0;
			for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
				boolean hero = far(none, cpu, x, y) > 12 || far(none, gpu, x, y) > 12;
				if (!hero) continue;
				drawn++;
				int d = far(cpu, gpu, x, y);
				total += d;
				if (d > 24) off++;
			}
			LOG.info("RESULT {}: {} pixels of hero, {} differ clearly, mean difference {}/255", hero, drawn, off, String.format("%.2f", total / (double) Math.max(1, drawn)));
			check(drawn > 5000, "the hero is on screen");
			check(off < drawn / 200, "both paths draw the same hero");

			// As the game draws the player's own hero, through HeroRenderer.
			context.runOnClient(mc -> HeroRenderer.stats());
			BufferedImage inGame = shoot(context, out, Mode.IN_GAME);
			int seen = 0;
			for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) if (far(none, inGame, x, y) > 12) seen++;
			check(seen > 5000, "the hero is on screen in game, not " + seen + " pixels of it");
			String stats = context.computeOnClient(mc -> HeroRenderer.stats());
			LOG.info("RESULT in game: {}", stats);
			check(stats.contains("(GPU)"), "drawn on the graphics card in game");

			time(context, out, Mode.SIX_CPU);
			time(context, out, Mode.SIX_GPU);
			mode = Mode.NONE;
			context.waitTicks(2);
			context.runOnClient(mc -> check(HeroGpu.working(), "the graphics card path failed: see the log"));
		}
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static int far(BufferedImage a, BufferedImage b, int x, int y) {
		int p = a.getRGB(x, y), q = b.getRGB(x, y), d = 0;
		for (int s = 0; s <= 16; s += 8) d = Math.max(d, Math.abs((p >> s & 255) - (q >> s & 255)));
		return d;
	}

	private void load() {
		HeroRenderer.command(hero);
		check(HeroRenderer.ready(), "the hero loads");
		HeroModel model = HeroRenderer.model();
		int n = model.materials.size();
		types = new RenderType[n];
		textures = new Identifier[n];
		for (int i = 0; i < n; i++) {
			textures[i] = Identifier.fromNamespaceAndPath("deadcraft", "hero/" + hero + "/" + i);
			types[i] = RenderTypes.entityCutout(textures[i]);
		}
		var mesh = new HeroGpu.Mesh(model, textures);
		for (int i = 0; i < HEROES; i++) {
			animators.add(new HeroAnimator(model, HeroRenderer.data()));
			instances.add(new HeroGpu.Instance(mesh));
			cpus.add(new HeroCpu(model));
			for (int f = 0; f < 30 + i * 7; f++) pose(i);
		}
		posed = pose(0).clone();
	}

	/**
	 * Six different moments, so the picture of six shows what the hero can do: running and looking up a little (every
	 * part of the body off its rest pose), standing, shooting, crouched, reloading, and the ultimate's start.
	 */
	private float[] pose(int i) {
		HeroAnimator anim = animators.get(i);
		if (i == 2) anim.shot();
		var in = new HeroAnimator.Input(i == 0 ? 5 : 0, i == 0 ? 1 : 0, 0, true, i == 3 ? 55 : 86, i == 3 ? 64 : 112, HeroAnimator.Wall.NONE, i == 0 ? -15 : 0,
			0, false, 0, i == 4 ? 0.4f : -1);
		if (i == 5 && anim.actionWeight() == 0) anim.ability(HeroRenderer.data().abilities().get(3).name(), in, Double.NaN);
		return anim.update(in, 1 / 60f);
	}

	private BufferedImage shoot(ClientGameTestContext context, Path out, Mode what) {
		mode = what;
		context.waitTicks(3);
		return picture(context, out, what);
	}

	private static BufferedImage picture(ClientGameTestContext context, Path out, Mode what) {
		Path file = context.takeScreenshot(TestScreenshotOptions.of(what.name().toLowerCase(java.util.Locale.ROOT)).disableCounterPrefix().withSize(W, H).withDeltaTicks(1).withDestinationDir(out));
		try {
			return ImageIO.read(file.toFile());
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private void time(ClientGameTestContext context, Path out, Mode what) {
		mode = what;
		context.waitTicks(60);  // warm up
		context.runOnClient(mc -> {
			HeroGpu.takeDrawNanos();
			poseNanos = submitNanos = drawNanos = 0;
			frames = 0;
		});
		context.waitTicks(100);
		context.runOnClient(mc -> LOG.info("RESULT {} {} heroes, per frame over {} frames: pose {} ms, submit {} ms, draw calls {} ms", what, HEROES, frames,
			ms(poseNanos), ms(submitNanos), ms(drawNanos)));
		picture(context, out, what);
	}

	private String ms(long nanos) {
		return String.format("%.3f", nanos / 1e6 / Math.max(1, frames));
	}

	private void collect(LevelRenderContext ctx) {
		if (mode == Mode.NONE || posed == null) return;
		if (mode == Mode.IN_GAME) {
			check(RenderSystem.isRenderingLevel, "the level is drawing");
			var state = new AvatarRenderState();
			state.lightCoords = LightCoordsUtil.pack(0, 15);
			state.bodyRot = 180;
			ctx.poseStack().pushPose();
			ctx.poseStack().translate(0, -1.62, 2.6);
			HeroRenderer.submit(state, ctx.poseStack(), ctx.submitNodeCollector());
			ctx.poseStack().popPose();
			return;
		}
		frames++;
		drawNanos += HeroGpu.takeDrawNanos();
		boolean six = mode == Mode.SIX_CPU || mode == Mode.SIX_GPU, gpu = mode == Mode.GPU || mode == Mode.SIX_GPU;
		var stack = ctx.poseStack();
		for (int i = 0; i < (six ? HEROES : 1); i++) {
			long t0 = System.nanoTime();
			float[] joints = six ? pose(i) : posed;
			long t1 = System.nanoTime();
			stack.pushPose();
			stack.translate(six ? (i - 2.5) * 1.6 : 0, -1.62, six ? 5 : 2.6);  // in front of the player's eyes, looking south
			stack.rotateDegrees(Axis.YP, 150);
			stack.scale(SCALE, SCALE, SCALE);
			int light = LightCoordsUtil.pack(0, 15);
			if (gpu) instances.get(i).submit(stack.last().pose(), light, false, joints);
			else cpus.get(i).submit(stack, ctx.submitNodeCollector(), types, light, false, joints);
			stack.popPose();
			poseNanos += t1 - t0;
			submitNanos += System.nanoTime() - t1;
		}
	}
}
