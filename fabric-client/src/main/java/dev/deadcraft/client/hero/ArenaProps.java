package dev.deadcraft.client.hero;

import com.mojang.math.Axis;
import dev.deadcraft.net.Payloads;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Draws a match's Sinner's Sacrifice machines and golden statues, from the player's own Deadlock, where the server says
 * they stand. Each sends up sparks, and those under the open sky a beam of light, to be found by from the air. Render thread only.
 */
public final class ArenaProps {
	private static final double FAR = 144, SPARKS = 160, BEAM = 320, NO_BEAM = 10;
	private static final int BEAM_FROM = 3, BEAM_HEIGHT = 26;
	/** How long a broken machine's last clip shows. */
	private static final float DEATH_S = 2.5f;
	private static final String[] HITS = {"big_hit_left", "big_hit_right", "big_hit_back"};

	private static final class Drawn {
		Payloads.Prop prop;
		HeroGpu.Instance instance;
		HeroCpu cpu;
		HeroModel.Pose pose;
		float[] world, matrices;
		String clip = "idle";
		long clipStart = System.nanoTime();
		/** When the needle set off, or 0. */
		long sweepStart;

		void play(String name) {
			clip = name;
			clipStart = System.nanoTime();
		}

		void free() {
			if (instance != null) instance.close();
			instance = null;
			cpu = null;
		}
	}

	/** The needle of the machine in front of the player: where it is, and the window, all from 0 to 1. */
	public record Needle(float at, float from, float to) {}

	private static final Map<Integer, Drawn> drawn = new HashMap<>();
	private static boolean told, failed;

	private ArenaProps() {}

	public static void set(List<Payloads.Prop> now) {
		var ids = new java.util.HashSet<Integer>();
		for (var prop : now) {
			ids.add(prop.id());
			var d = drawn.get(prop.id());
			// The same number in a new match can be another kind of thing elsewhere.
			if (d == null || !d.prop.at().equals(prop.at()) || d.prop.machine() != prop.machine()) {
				if (d != null) d.free();
				drawn.put(prop.id(), d = new Drawn());
				d.prop = prop;
				if (prop.broken()) d.clipStart = 0;
			}
			var before = d.prop;
			d.prop = prop;
			if (prop.broken() && !before.broken()) d.play("vault_death_broken");
			else if (!prop.broken() && before.broken()) d.play("idle");
			else if (prop.hits() > before.hits()) d.play(HITS[prop.hits() % HITS.length]);
			if (prop.sweepAge() < 0) d.sweepStart = 0;
			else if (d.sweepStart == 0) d.sweepStart = System.nanoTime() - prop.sweepAge() * 50_000_000L;
		}
		drawn.entrySet().removeIf(e -> {
			boolean gone = !ids.contains(e.getKey());
			if (gone) e.getValue().free();
			return gone;
		});
	}

	/** Whether a match has put any out. */
	public static boolean any() {
		return drawn.values().stream().anyMatch(d -> !practice(d.prop));
	}

	private static boolean practice(Payloads.Prop prop) {
		return prop.id() >= Payloads.PRACTICE;
	}

	/** On leaving a server. */
	public static void clear() {
		set(List.of());
		told = false;
	}

	/** The nearest machine waiting for its last hit, within reach; or null. */
	public static Needle needle() {
		var player = Minecraft.getInstance().player;
		if (player == null || drawn.isEmpty()) return null;
		Drawn best = null;
		double near = 5 * 5;
		for (var d : drawn.values()) {
			if (d.sweepStart == 0 || d.prop.broken()) continue;
			double far = player.distanceToSqr(Vec3.atBottomCenterOf(d.prop.at()));
			if (far < near) {
				near = far;
				best = d;
			}
		}
		if (best == null) return null;
		float sweep = best.prop.sweep(), at = (System.nanoTime() - best.sweepStart) / 50_000_000f % sweep;
		return new Needle(at / sweep, best.prop.windowStart() / sweep, (best.prop.windowStart() + best.prop.window()) / sweep);
	}

	/** Every client tick. */
	public static void tick(Minecraft mc) {
		if (drawn.isEmpty() || mc.level == null || mc.player == null || mc.isPaused()) return;
		if (!told && (HeroAssets.get("prop_statue") == null || HeroAssets.get("prop_sacrifice") == null)) {
			told = true;
			mc.player.sendSystemMessage(Component.literal("Deadcraft: can't draw the machines and statues; look for their sparks. Run Deadcraft Setup again to make their files.").withStyle(ChatFormatting.YELLOW));
		}
		var random = mc.level.getRandom();
		for (var d : drawn.values()) {
			if (d.prop.broken() || random.nextInt(3) != 0) continue;
			var at = Vec3.atBottomCenterOf(d.prop.at());
			if (mc.player.distanceToSqr(at) > SPARKS * SPARKS) continue;
			mc.level.addAlwaysVisibleParticle(d.prop.machine() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.END_ROD, true,
				at.x + random.nextDouble() * 0.4 - 0.2, at.y + 2.4 + random.nextDouble() * 5, at.z + random.nextDouble() * 0.4 - 0.2, 0, 0.06, 0);
		}
	}

	/** While the level collects what to draw. */
	public static void render(LevelRenderContext ctx) {
		if (drawn.isEmpty() || failed) return;
		try {
			var mc = Minecraft.getInstance();
			var camera = mc.gameRenderer.mainCamera();
			Vec3 eye = camera.position();
			var ahead = camera.forwardVector();
			for (var d : drawn.values()) {
				var at = Vec3.atBottomCenterOf(d.prop.at());
				double x = at.x - eye.x, y = at.y - eye.y, z = at.z - eye.z, far = x * x + y * y + z * z;
				if (!d.prop.broken() && !practice(d.prop)) beam(ctx, d.prop, x, y, z);
				boolean show = far < FAR * FAR && (!d.prop.broken() || d.prop.machine() && seconds(d) < DEATH_S);
				if (!show) d.free();
				// Behind the camera: kept, not drawn.
				else if (far < 16 || x * ahead.x() + y * ahead.y() + z * ahead.z() > 0) submit(ctx, d, x, y, z);
			}
		} catch (Throwable t) {
			failed = true;
			HeroRenderer.LOG.error("Deadcraft: machines and statues switched off, drawing failed", t);
		}
	}

	/** Wider with distance, so it's still seen; none close by, nor through a roof, where it would point at nothing. */
	private static void beam(LevelRenderContext ctx, Payloads.Prop prop, double x, double y, double z) {
		double flat = Math.sqrt(x * x + z * z);
		if (flat < NO_BEAM || flat > BEAM) return;
		var level = Minecraft.getInstance().level;
		var at = prop.at();
		if (!level.hasChunk(at.getX() >> 4, at.getZ() >> 4) || level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) > at.getY() + 2) return;
		float radius = 0.08f + (float) flat * 0.0025f;
		var poseStack = ctx.poseStack();
		poseStack.pushPose();
		poseStack.translate(x - 0.5, y, z - 0.5);
		BeaconRenderer.submitBeaconBeam(poseStack, ctx.submitNodeCollector(), BeaconRenderer.BEAM_LOCATION, 1, level.getGameTime() % 40, BEAM_FROM, BEAM_HEIGHT,
			prop.machine() ? 0xFF35D6E8 : 0xFFFFC53A, radius, radius * 1.6f);
		poseStack.popPose();
	}

	private static float seconds(Drawn d) {
		return (System.nanoTime() - d.clipStart) / 1e9f;
	}

	private static void submit(LevelRenderContext ctx, Drawn d, double x, double y, double z) {
		var assets = HeroAssets.get(d.prop.machine() ? "prop_sacrifice" : "prop_statue");
		if (assets == null) return;
		var model = assets.model;
		if (d.pose == null) {
			d.pose = model.newPose();
			d.world = new float[model.nodeCount() * 12];
			d.matrices = new float[model.skinnedJointCount() * 12];
		}
		var clip = model.clips.get(d.clip);
		if (clip != null && !clip.loop() && seconds(d) > clip.duration() && !d.prop.broken()) {
			d.play("idle");
			clip = model.clips.get(d.clip);
		}
		d.pose.clear();
		if (clip != null) d.pose.add(clip, seconds(d), 1);
		d.pose.finish();
		model.skin(d.pose, d.world, new HeroModel.Rig(), d.matrices);

		var level = Minecraft.getInstance().level;
		int light = LightCoordsUtil.getLightCoords(level, d.prop.at().above());
		var poseStack = ctx.poseStack();
		poseStack.pushPose();
		poseStack.translate(x, y, z);
		poseStack.rotateDegrees(Axis.YP, -d.prop.yaw());
		float scale = HeroRenderer.BLOCKS_PER_METRE;
		poseStack.scale(scale, scale, scale);
		if (assets.mesh != null && HeroGpu.working()) {
			if (d.instance == null) d.instance = new HeroGpu.Instance(assets.mesh);
			d.instance.submit(poseStack.last().pose(), light, false, d.matrices);
		} else {
			if (d.cpu == null) d.cpu = new HeroCpu(model);
			d.cpu.submit(poseStack, ctx.submitNodeCollector(), assets.renderTypes, light, false, d.matrices);
		}
		poseStack.popPose();
	}

	/** For tests: one in the lobby. */
	public static java.util.Optional<Payloads.Prop> practice(boolean machine) {
		return drawn.values().stream().map(d -> d.prop).filter(p -> practice(p) && !p.broken() && p.machine() == machine).findFirst();
	}

	/** For tests: the nearest standing one of a kind with nobody in the way. */
	public static java.util.Optional<Payloads.Prop> nearest(boolean machine) {
		var player = Minecraft.getInstance().player;
		return drawn.values().stream().map(d -> d.prop).filter(p -> !p.broken() && !practice(p) && p.machine() == machine
				&& Minecraft.getInstance().level.getEntitiesOfClass(net.minecraft.world.entity.npc.villager.AbstractVillager.class, new net.minecraft.world.phys.AABB(p.at()).inflate(4)).isEmpty())
			.min(java.util.Comparator.comparingDouble(p -> player.distanceToSqr(Vec3.atBottomCenterOf(p.at()))));
	}
}
