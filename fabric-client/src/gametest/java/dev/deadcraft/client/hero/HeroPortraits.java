package dev.deadcraft.client.hero;

import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.LightCoordsUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code gradlew runClientGameTest -Pportraits=all} (or names, with commas): pictures of heroes from your export as the
 * game draws them, close up and from all round, to judge the models by eye. Pictures: build/portraits.
 */
public final class HeroPortraits implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("deadcraft-gametest");
	private static final List<String> ALL = List.of("atlas", "haze", "gigawatt", "inferno", "unicorn", "wraith");

	/** {@code yaw} turns the hero (0 faces the camera); {@code up}: blocks from the head's joint to the picture's middle, or from the feet. */
	private record Shot(String name, float yaw, double distance, boolean fromHead, double up, int skyLight) {}

	private static final List<Shot> SHOTS = List.of(
		new Shot("front", 0, 2.1, false, 0.95, 15), new Shot("back", 180, 2.1, false, 0.95, 15), new Shot("side", 80, 2.1, false, 0.95, 15),
		new Shot("face", 0, 0.55, true, 0.08, 15), new Shot("face-side", 45, 0.55, true, 0.08, 15), new Shot("dark", 20, 1.5, true, -0.25, 3));

	private volatile Shot shot;
	private DrawnHero drawn;

	/** Whether pictures were asked for, instead of the usual test. */
	static boolean wanted() {
		return System.getProperty("deadcraft.portraits") != null;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!wanted()) return;
		String names = System.getProperty("deadcraft.portraits");
		Path out = Path.of(System.getProperty("deadcraft.pictures")).resolveSibling("portraits");
		LevelRenderEvents.COLLECT_SUBMITS.register(this::collect);
		try (var world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("execute as @a at @s run tp @s ~ ~2 ~ 0 0");
			context.runOnClient(mc -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
			context.waitTicks(20);
			for (String hero : names.equals("all") ? ALL : List.of(names.split(","))) {
				context.runOnClient(mc -> {
					var assets = HeroAssets.get(hero);
					if (assets == null) throw new AssertionError(HeroAssets.problem(hero));
					drawn = new DrawnHero(assets);
				});
				for (Shot s : SHOTS) {
					shot = s;
					context.waitTicks(s == SHOTS.getFirst() ? 20 : 3);
					context.takeScreenshot(TestScreenshotOptions.of(hero + "-" + s.name).disableCounterPrefix().withSize(720, 720).withDeltaTicks(1).withDestinationDir(out));
				}
				shot = null;
				context.runOnClient(mc -> {
					if (!HeroGpu.working()) throw new AssertionError("the graphics card path failed: see the log");
					drawn.close();
					drawn = null;
				});
				LOG.info("RESULT portraits of {}", hero);
			}
		}
	}

	private void collect(LevelRenderContext ctx) {
		Shot s = shot;
		if (s == null || drawn == null) return;
		var state = new AvatarRenderState();
		state.lightCoords = LightCoordsUtil.pack(0, s.skyLight);
		var stack = ctx.poseStack();
		stack.pushPose();
		stack.translate(0, -(s.fromHead ? drawn.headHeight() : 0) - s.up, s.distance);
		drawn.setInput(new HeroAnimator.Input(0, 0, 0, true, 86, 112, HeroAnimator.Wall.NONE));
		drawn.submit(state, 180 + s.yaw, false, stack, ctx.submitNodeCollector());
		stack.popPose();
	}
}
