package dev.deadcraft.client.hero;

import com.mojang.math.Axis;
import dev.deadcraft.net.Payloads;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * Draws a match's Sinner's Sacrifice machines and golden statues, from the player's own Deadlock, where the server says
 * they stand. Each sends up sparks to be found by, gold or blue; machines glow through night's fog. Render thread only.
 */
public final class ArenaProps {
	private static final double FAR = 144, SPARKS = 160, GLOW = 100, GLOW_FROM = 7;
	private static final int GLOW_SIDES = 20;
	/** A disc lying on the ground. */
	private static final org.joml.Quaternionf FLAT = new org.joml.Quaternionf().rotationX((float) (-Math.PI / 2));
	/** How long a broken machine's last clip shows. */
	private static final float DEATH_S = 2.5f;
	/** Until machines have something of their own inside: what they can pay out, one after the other. */
	private static final net.minecraft.world.item.Item[] INSIDE = {Items.IRON_SWORD, Items.GOLDEN_APPLE, Items.DIAMOND_HELMET, Items.CROSSBOW, Items.DIAMOND_BOOTS, Items.IRON_AXE};
	private static final long INSIDE_NANOS = 2_500_000_000L;
	private static final double INSIDE_FAR = 40, SHADOW_FAR = 32;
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
		/** Where most of the light here comes from, looked up now and then; and what a machine shows. */
		final org.joml.Vector3f lamp = new org.joml.Vector3f();
		long lampLooked;
		final net.minecraft.client.renderer.item.ItemStackRenderState shown = new net.minecraft.client.renderer.item.ItemStackRenderState();
		int showing = -1;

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
			var spark = mc.particleEngine.createParticle(d.prop.machine() ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.END_ROD,
				at.x + random.nextDouble() * 0.4 - 0.2, at.y + 2.4 + random.nextDouble() * 5, at.z + random.nextDouble() * 0.4 - 0.2, 0, 0.06, 0);
			// White ones say nothing about what's below them.
			if (!d.prop.machine() && spark instanceof net.minecraft.client.particle.SimpleAnimatedParticle gold) {
				gold.setColor(0xFFC53A);
				gold.setFadeColor(0xFF9A2A);
			}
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
				if (!d.prop.broken() && d.prop.machine() && !practice(d.prop)) glow(ctx, d.prop, x, y, z, Math.sqrt(far));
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

	/** At night, a soft light round each that the fog doesn't swallow; none close by, where the thing itself is seen. */
	private static void glow(LevelRenderContext ctx, Payloads.Prop prop, double x, double y, double z, double far) {
		if (!dev.deadcraft.client.NightFog.on() || far < GLOW_FROM || far > GLOW) return;
		float strength = (float) (Math.min(1, (far - GLOW_FROM) / GLOW_FROM) * Math.min(1, (GLOW - far) / 20));
		float radius = 1.6f + (float) far * 0.02f;
		int colour = 0x35D6E8;
		disc(ctx, x, y + 1.2, z, radius, Minecraft.getInstance().gameRenderer.mainCamera().rotation(), (int) (150 * strength) << 24 | colour, colour);
	}

	/** Full in the middle, nothing at the edge. */
	private static void disc(LevelRenderContext ctx, double x, double y, double z, float radius, org.joml.Quaternionfc turn, int middle, int edge) {
		var poseStack = ctx.poseStack();
		poseStack.pushPose();
		poseStack.translate(x, y, z);
		ctx.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, out) -> {
			// A fan, two of its slices to a quad.
			for (int i = 0; i < GLOW_SIDES; i += 2) {
				out.addVertex(pose, 0, 0, 0).setColor(middle);
				for (int k = 0; k <= 2; k++) {
					double a = Math.PI * 2 * (i + k) / GLOW_SIDES;
					var at = turn.transform(new org.joml.Vector3f((float) Math.cos(a) * radius, (float) Math.sin(a) * radius, 0));
					out.addVertex(pose, at.x, at.y, at.z).setColor(edge);
				}
			}
		});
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
		// The machine's idle is two frames that a loop would shake it between: held still.
		if (clip != null) d.pose.add(clip, clip.frames() <= 2 ? 0 : seconds(d), 1);
		d.pose.finish();
		model.skin(d.pose, d.world, new HeroModel.Rig(), d.matrices);

		var level = Minecraft.getInstance().level;
		int light = LightCoordsUtil.getLightCoords(level, d.prop.at().above());
		double far = Math.sqrt(x * x + y * y + z * z);
		if (far < SHADOW_FAR && !d.prop.broken())
			disc(ctx, x, y + 0.03, z, d.prop.machine() ? 1.5f : 1.1f, FLAT, (int) (150 * Math.min(1, (SHADOW_FAR - far) / 8)) << 24, 0);
		var poseStack = ctx.poseStack();
		poseStack.pushPose();
		poseStack.translate(x, y, z);
		poseStack.rotateDegrees(Axis.YP, -d.prop.yaw());
		float scale = HeroRenderer.BLOCKS_PER_METRE;
		poseStack.scale(scale, scale, scale);
		if (assets.mesh != null && HeroGpu.working()) {
			if (d.instance == null) d.instance = new HeroGpu.Instance(assets.mesh);
			lookForLamp(level, d);
			d.instance.submit(poseStack.last().pose(), light, false, d.matrices, d.lamp.x, d.lamp.y, d.lamp.z, d.prop.machine() && !d.prop.broken() ? 2 : 1);
		} else {
			if (d.cpu == null) d.cpu = new HeroCpu(model);
			d.cpu.submit(poseStack, ctx.submitNodeCollector(), assets.renderTypes, light, false, d.matrices);
		}
		if (d.prop.machine() && !d.prop.broken() && far < INSIDE_FAR) inside(ctx, d);
		poseStack.popPose();
	}

	/** Something turning slowly in the machine's cabinet. */
	private static void inside(LevelRenderContext ctx, Drawn d) {
		var mc = Minecraft.getInstance();
		long now = System.nanoTime();
		int which = (int) Math.floorMod(now / INSIDE_NANOS + d.prop.id(), (long) INSIDE.length);
		if (which != d.showing) {
			d.showing = which;
			mc.getItemModelResolver().updateForTopItem(d.shown, INSIDE[which].getDefaultInstance(), ItemDisplayContext.FIXED, mc.level, null, 0);
		}
		var poseStack = ctx.poseStack();
		poseStack.pushPose();
		poseStack.translate(0, 1.95 + 0.04 * Math.sin(now / 1e9), 0.05);
		poseStack.rotateDegrees(Axis.YP, (float) (now / 1e9 * 50 % 360));
		poseStack.scale(0.75f, 0.75f, 0.75f);
		d.shown.submit(poseStack, ctx.submitNodeCollector(), LightCoordsUtil.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 0);
		poseStack.popPose();
	}

	/** Compares the lanterns' light on either side. */
	private static void lookForLamp(net.minecraft.client.multiplayer.ClientLevel level, Drawn d) {
		long now = System.nanoTime();
		if (d.lampLooked != 0 && now - d.lampLooked < 2_000_000_000L) return;
		d.lampLooked = now;
		BlockPos at = d.prop.at().above();
		d.lamp.set(level.getBrightness(LightLayer.BLOCK, at.east(2)) - level.getBrightness(LightLayer.BLOCK, at.west(2)),
			level.getBrightness(LightLayer.BLOCK, at.above(2)) - level.getBrightness(LightLayer.BLOCK, at),
			level.getBrightness(LightLayer.BLOCK, at.south(2)) - level.getBrightness(LightLayer.BLOCK, at.north(2))).div(4);
		if (d.lamp.length() > 1) d.lamp.normalize();
	}

	/** Whether a statue stands there. */
	public static boolean statue(net.minecraft.core.BlockPos at) {
		for (var d : drawn.values()) if (!d.prop.machine() && !d.prop.broken() && d.prop.at().equals(at)) return true;
		return false;
	}

	/** For tests: all that stand in the match. */
	public static List<Payloads.Prop> standing() {
		return drawn.values().stream().map(d -> d.prop).filter(p -> !p.broken() && !practice(p)).toList();
	}

	/** For tests: the one there, if it still stands. */
	public static java.util.Optional<Payloads.Prop> standing(BlockPos at) {
		return standing().stream().filter(p -> p.at().equals(at)).findFirst();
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
