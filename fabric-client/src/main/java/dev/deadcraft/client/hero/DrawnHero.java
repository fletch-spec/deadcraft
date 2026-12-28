package dev.deadcraft.client.hero;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** One hero on screen: how they stand, turn and move, and their pose on the graphics card. Render thread only. */
final class DrawnHero implements AutoCloseable {
	/**
	 * Moving, the drawn body's yaw follows the camera's on a critically damped spring: it eases in
	 * instead of jumping to full speed, and settles without a long tail. Settling time, seconds.
	 */
	private static final float BODY_SETTLE_MOVING_S = 0.12f;
	/** Fastest the body turns while moving, degrees/s: a fast mouse swing turns the camera, the body catches up. */
	private static final float BODY_MAX_SPEED_MOVING = 720f;
	/**
	 * Standing still, the body stays put until the camera is this far round (degrees), then steps to
	 * face it, overshooting by STEP_LEAD, in STEP_S seconds.
	 */
	private static final float IDLE_TURN_START = 55f, STEP_LEAD = 10f, STEP_S = 0.3f;
	/** In weapon stance the feet follow sooner, so the body stays square to where she aims (a guess, tune by eye). */
	private static final float COMBAT_TURN_START = 30f;
	/** A joint this far from the pelvis is a broken pose (the body itself spans about 1.5 m; Abrams' arm and the book's chain, held up, 2.35). */
	private static final double SPIKE_METRES = 2.6;

	final HeroAssets assets;
	final HeroAnimator animator;
	private final int pelvis, head, leftHand, rightHand, back;
	/** Whether a bow is being drawn now; known only of one's own hero. */
	boolean draws;
	private HeroGpu.Instance instance;
	/** Made only if needed. Not shared: what it posed is drawn later in the frame. */
	private HeroCpu cpu;
	private HeroAnimator.Input input = new HeroAnimator.Input(0, 0, 0, true, 0, 0, HeroAnimator.Wall.NONE);
	private float bodyYaw = Float.NaN, bodyYawSpeed;
	private float stepTime = -1, stepFrom, stepBy;
	private long lastNanos, lastSpikeReport;
	/** The posed model's frame against the camera at the last draw, and where the camera was then. */
	private final Matrix4f lastModelToCamera = new Matrix4f();
	private Vec3 lastCamera;
	/** Time posing and drawing, and frames drawn, since they were last read. */
	long poseNanos, drawNanos;
	int frames;

	DrawnHero(HeroAssets assets) {
		this.assets = assets;
		animator = new HeroAnimator(assets.model, assets.data);
		pelvis = assets.model.node("pelvis");
		head = assets.model.node("head");
		leftHand = assets.model.node("hand_L");
		rightHand = assets.model.node("hand_R");
		back = assets.model.node("spine_2");
		if (assets.mesh != null && HeroGpu.working()) {
			try {
				instance = new HeroGpu.Instance(assets.mesh);
			} catch (Throwable t) {
				HeroGpu.fail("preparing " + assets.name, t);
			}
		}
	}

	@Override
	public void close() {
		if (instance != null) instance.close();
		instance = null;
	}

	boolean onGpu() {
		return instance != null && HeroGpu.working();
	}

	HeroAnimator.Input input() {
		return input;
	}

	void setInput(HeroAnimator.Input in) {
		input = in;
	}

	/** Drawn within the last half second. */
	boolean drawnRecently() {
		return lastNanos != 0 && System.nanoTime() - lastNanos < 500_000_000L;
	}

	/** How high the head's joint is above the feet as last drawn, in blocks (0 before that). */
	double headHeight() {
		float[] w = animator.lastWorld();
		return head < 0 || lastNanos == 0 ? 0 : w[head * 12 + 7] * HeroRenderer.modelScale();
	}

	/** See {@link HeroRenderer#boneWorld}. */
	Vec3 boneWorld(String bone, float[] offsetUnits) {
		if (lastCamera == null) return null;
		int n = assets.model.node(bone);
		float[] w = animator.lastWorld();
		if (n < 0 || w == null || w.length < (n + 1) * 12) return null;
		float ox = offsetUnits[0] * 0.0254f, oy = offsetUnits[1] * 0.0254f, oz = offsetUnits[2] * 0.0254f;
		int b = n * 12;
		float x = w[b] * ox + w[b + 1] * oy + w[b + 2] * oz + w[b + 3];
		float y = w[b + 4] * ox + w[b + 5] * oy + w[b + 6] * oz + w[b + 7];
		float z = w[b + 8] * ox + w[b + 9] * oy + w[b + 10] * oz + w[b + 11];
		Matrix4f m = lastModelToCamera;
		return lastCamera.add(m.m00() * x + m.m10() * y + m.m20() * z + m.m30(), m.m01() * x + m.m11() * y + m.m21() * z + m.m31(),
			m.m02() * x + m.m12() * y + m.m22() * z + m.m32());
	}

	/** Draws the hero with its feet at the pose's origin, facing {@code yaw} (Minecraft degrees). */
	void submit(LivingEntityRenderState state, float yaw, boolean red, PoseStack poseStack, SubmitNodeCollector collector) {
		long now = System.nanoTime();
		float dt = lastNanos == 0 ? 0 : Math.min(0.1f, (now - lastNanos) / 1e9f);
		lastNanos = now;
		long t0 = now;
		float target = yaw;
		if (Float.isNaN(bodyYaw) || dt <= 0) bodyYaw = target;
		float diff = ((target - bodyYaw) % 360 + 540) % 360 - 180;
		boolean still = Math.hypot(input.forward(), input.right()) < 0.3 && input.grounded();
		if (still && dt > 0) {
			// Standing: the head turns alone until it reaches its limit, then the feet take one quick step
			// round to face the camera (a little past it, in the turn's direction) and stop, as in
			// Deadlock: head, step, head, step. A turn that keeps going takes another step.
			if (stepTime < 0 && Math.abs(diff) > (animator.inCombat() ? COMBAT_TURN_START : IDLE_TURN_START)) {
				stepFrom = bodyYaw;
				stepBy = diff + Math.signum(diff) * STEP_LEAD;
				stepTime = 0;
			}
			float before = bodyYaw;
			if (stepTime >= 0) {
				stepTime = Math.min(STEP_S, stepTime + dt);
				float p = stepTime / STEP_S;
				bodyYaw = stepFrom + stepBy * p * p * (3 - 2 * p);
				if (stepTime >= STEP_S) stepTime = -1;
			}
			bodyYawSpeed = (((bodyYaw - before) % 360 + 540) % 360 - 180) / dt;
		} else if (dt > 0) {
			stepTime = -1;
			float omega = 2f / BODY_SETTLE_MOVING_S * 2.2f;  // ~settled after the settling time
			// Semi-implicit Euler, sub-stepped so long frames stay stable.
			int steps = Math.max(1, (int) Math.ceil(dt / 0.004f));
			float h = dt / steps;
			for (int i = 0; i < steps; i++) {
				float d = ((target - bodyYaw) % 360 + 540) % 360 - 180;
				bodyYawSpeed += (omega * omega * d - 2 * omega * bodyYawSpeed) * h;
				bodyYawSpeed = Math.max(-BODY_MAX_SPEED_MOVING, Math.min(BODY_MAX_SPEED_MOVING, bodyYawSpeed));
				bodyYaw += bodyYawSpeed * h;
			}
		} else {
			bodyYawSpeed = 0;
		}
		animator.setTurnRate(bodyYawSpeed);
		// The upper body turns towards the camera ahead of the feet.
		animator.setLook(((target - bodyYaw) % 360 + 540) % 360 - 180);
		float[] matrices = animator.update(input, dt);
		reportSpikes(now);
		poseNanos += System.nanoTime() - t0;

		poseStack.pushPose();
		// The model faces glTF +Z; Minecraft's yaw 0 faces +Z (south) and turns clockwise seen from above.
		poseStack.rotateDegrees(Axis.YP, -bodyYaw);
		float scale = HeroRenderer.modelScale();
		poseStack.scale(scale, scale, scale);
		lastModelToCamera.set(poseStack.last().pose());
		lastCamera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		long t1 = System.nanoTime();
		// The graphics card path draws in the level's own pass; anything else (the inventory's preview) goes the usual way.
		boolean gpu = onGpu() && RenderSystem.isRenderingLevel;
		if (gpu) {
			try {
				instance.submit(lastModelToCamera, state.lightCoords, red, matrices);
			} catch (Throwable t) {
				HeroGpu.fail("posing", t);
				gpu = false;
			}
		}
		if (!gpu && cpu == null) cpu = new HeroCpu(assets.model);
		if (!gpu) cpu.submit(poseStack, collector, assets.renderTypes, state.lightCoords, red, matrices);
		offHand(state, poseStack, collector);
		drawNanos += System.nanoTime() - t1;
		poseStack.popPose();
		frames++;
	}

	/** How far behind the spine a weapon hangs, metres, by hero: Abrams is broader. */
	private static final java.util.Map<String, Float> BACK = java.util.Map.of("atlas", 0.34f, "gigawatt", 0.27f, "inferno", 0.24f);
	/** A bow stays in the hand this long after a shot, ns. */
	private static final long SHOWN = 700_000_000L;
	private long shotAt;
	/** It was in a blow at the last draw. */
	private boolean struck;

	/** The second weapon: across the back, clear of the gun; while it's used, in the hand that strikes, or a bow in the left one. Deadlock's own melee leaves it there. */
	private void offHand(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		if (leftHand < 0 || back < 0 || !(state instanceof ArmedEntityRenderState armed) || armed.leftHandItemState.isEmpty()) return;
		if (draws || armed.currentSwing != null && armed.currentSwing.hand() == net.minecraft.world.InteractionHand.OFF_HAND) shotAt = lastNanos;
		String strikes = animator.melee();
		boolean bow = lastNanos - shotAt < SHOWN && shotAt != 0;
		// For as long as the blow lasts.
		if (bow && strikes != null) shotAt = lastNanos;
		else if (struck && !draws) bow = false;
		// Over: on the back again, or the next blow with the fists would have it too.
		if (!bow) shotAt = 0;
		struck = bow && strikes != null;
		float[] w = animator.lastWorld();
		float scale = 1 / HeroRenderer.modelScale();
		poseStack.pushPose();
		if (bow) {
			// Every hero strikes with the left hand but for the second of two quick blows, by their clips.
			int b = (strikes != null && strikes.endsWith("quick_2") && rightHand >= 0 ? rightHand : leftHand) * 12;
			poseStack.translate(w[b + 3], w[b + 7], w[b + 11]);
			poseStack.scale(scale, scale, scale);
			// As Minecraft holds it, with the arm hanging down.
			poseStack.rotateDegrees(Axis.XP, 90);
			poseStack.translate(0, 0.125f, 0);
		} else {
			// The spine's own directions: up along it, forward, and to the left.
			int b = back * 12;
			poseStack.mulPose(new Matrix4f(w[b + 2], w[b + 6], w[b + 10], 0, w[b], w[b + 4], w[b + 8], 0, w[b + 1], w[b + 5], w[b + 9], 0, w[b + 3], w[b + 7], w[b + 11], 1));
			poseStack.translate(0, 0, -BACK.getOrDefault(assets.name, 0.2f));
			poseStack.scale(scale, scale, scale);
			poseStack.rotateDegrees(Axis.ZP, 135);
			poseStack.rotateDegrees(Axis.YP, 90);
			poseStack.translate(0, -0.1f, 0.35f);
		}
		armed.leftHandItemState.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		poseStack.popPose();
	}

	/**
	 * Logs (at most once a second) when part of the posed model is far from the pelvis, with the
	 * animator's state and the joint: spikes seen in game that the tests on the same export don't reproduce.
	 */
	private void reportSpikes(long now) {
		if (pelvis < 0 || now - lastSpikeReport < 1_000_000_000L) return;
		float[] world = animator.lastWorld();
		double hx = world[pelvis * 12 + 3], hy = world[pelvis * 12 + 7], hz = world[pelvis * 12 + 11], far = 0;
		int farNode = -1;
		for (int n = 0; n < assets.bodyNodes.length; n++) {
			if (!assets.bodyNodes[n]) continue;
			double dx = world[n * 12 + 3] - hx, dy = world[n * 12 + 7] - hy, dz = world[n * 12 + 11] - hz;
			double d = dx * dx + dy * dy + dz * dz;
			if (d > far) {
				far = d;
				farNode = n;
			}
		}
		far = Math.sqrt(far);
		if (far < SPIKE_METRES) return;
		lastSpikeReport = now;
		HeroRenderer.LOG.warn("Deadcraft: hero spike: joint {} is {} m from the pelvis; {}", assets.model.nodeNames[farNode], String.format("%.2f", far), animator.debugLine());
	}
}
