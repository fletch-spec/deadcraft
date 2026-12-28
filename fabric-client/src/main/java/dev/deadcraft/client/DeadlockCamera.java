package dev.deadcraft.client;

import dev.deadcraft.protocol.Proto;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/**
 * Settings for the Deadlock-style third-person camera ({@code CameraMixin}). Distances are Source
 * units, converted with the protocol's units per block. Deadlock's defaults per Deadworks'
 * CameraSetting: distance 150, FOV 90 (see {@link #vertical}). The shoulder offsets are starting values to tune by
 * eye with {@code /deadcraft camera}, until Minecraft's crosshair sits where Deadlock's would.
 */
public final class DeadlockCamera {
	private static boolean enabled = true;
	private static float distance = 180f, right = 40f, up = 15f;  // tuned by eye with the hero model at scale 1.2, 2026-10-10
	/** Deadlock's eye height above the feet, from the hero state (86 units for Celeste). */
	private static float eyeHeight = 86f;
	private static CameraType savedType;
	private static int savedFov = -1;

	private DeadlockCamera() {}

	/**
	 * Degrees added to the camera's pitch (negative: up). None: Deadlock launches shots 2 deg above its
	 * crosshair so their drop brings them back onto it at range (Celeste's at about 26 blocks); tilting the
	 * camera to the launch angle put every hit below the crosshair.
	 */
	private static final float AIM_PITCH_OFFSET = 0f;

	public static float aimPitchOffset() {
		return AIM_PITCH_OFFSET;
	}

	/**
	 * Learned from the hero's shots: how far right and up of the camera's ray the shots' line runs, blocks.
	 * The camera moves by it so its ray (the crosshair) lies on that line and shots land on the crosshair
	 * at every distance. Deadlock's shots leave from the weapon, below where this camera sits.
	 */
	private static float aimRight, aimUp;
	private static final float AIM_SHIFT_MAX = 0.75f;
	private static int aimShots;
	/** The learned shift is kept between runs (it took about ten shots to settle each time Minecraft started). */
	private static final java.nio.file.Path AIM_FILE = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("deadcraft-camera.properties");

	static {
		try (var in = java.nio.file.Files.newBufferedReader(AIM_FILE)) {
			var p = new java.util.Properties();
			p.load(in);
			aimRight = Float.parseFloat(p.getProperty("aimRightBlocks", "0"));
			aimUp = Float.parseFloat(p.getProperty("aimUpBlocks", "0"));
		} catch (java.io.IOException | NumberFormatException e) {
			// none saved yet
		}
	}

	private static void saveAim() {
		var p = new java.util.Properties();
		p.setProperty("aimRightBlocks", Float.toString(aimRight));
		p.setProperty("aimUpBlocks", Float.toString(aimUp));
		try (var out = java.nio.file.Files.newBufferedWriter(AIM_FILE)) {
			p.store(out, "Deadcraft: where the hero's shots run relative to the camera, learned from shots");
		} catch (java.io.IOException e) {
			Follow.LOG.warn("Deadcraft: couldn't save {}: {}", AIM_FILE, e.toString());
		}
	}

	static void learnShotLine(double rightBlocks, double upBlocks) {
		// Each shot's line is measured from the camera as already shifted: move a quarter of the remaining way.
		aimRight = Math.max(-AIM_SHIFT_MAX, Math.min(AIM_SHIFT_MAX, aimRight + (float) rightBlocks * 0.25f));
		aimUp = Math.max(-AIM_SHIFT_MAX, Math.min(AIM_SHIFT_MAX, aimUp + (float) upBlocks * 0.25f));
		if (++aimShots % 10 == 0 || aimShots <= 3) {
			saveAim();
			Follow.LOG.info("Deadcraft: camera moved onto the shots' line: {} right, {} up (Source units); last shot's line {} right, {} up of the ray",
				String.format("%.1f", aimRight * 64), String.format("%.1f", aimUp * 64), String.format("%.2f", rightBlocks * 64), String.format("%.2f", upBlocks * 64));
		}
	}

	public static boolean enabled() {
		return enabled;
	}

	public static float distanceBlocks() {
		return distance / Proto.UNITS_PER_BLOCK;
	}

	public static float aimRightBlocks() {
		return aimRight;
	}

	public static float aimUpBlocks() {
		return aimUp;
	}

	public static float rightBlocks() {
		return right / Proto.UNITS_PER_BLOCK;
	}

	public static float upBlocks() {
		return up / Proto.UNITS_PER_BLOCK;
	}

	public static float eyeHeightBlocks() {
		return eyeHeight / Proto.UNITS_PER_BLOCK;
	}

	/** Deadlock eases its camera when the eye height changes (crouch); so do we. */
	private static final double EYE_EASE_S = 0.1;
	private static float standingEye = 86f;
	private static double lastEyeTime;

	/**
	 * Every linked frame: Deadlock's eye height for the hero (snaps on crouch), and whether the hero is
	 * sliding (Deadlock keeps the eye up but its camera drops to crouch height for a slide).
	 */
	static void setEyeHeight(float units, boolean sliding, double now) {
		if (units <= 10f || units >= 400f) return;
		standingEye = Math.max(standingEye, units);
		float target = sliding ? Math.min(units, standingEye * 0.64f) : units;  // crouch is 55 of 86 for Celeste
		double dt = lastEyeTime == 0 ? 1 : Math.min(1, now - lastEyeTime);
		lastEyeTime = now;
		slideFov(sliding, dt);
		eyeHeight += (float) ((target - eyeHeight) * (1 - Math.exp(-dt / EYE_EASE_S)));
	}

	/** On link: third person (so the body is drawn) and Deadlock's field of view. Undone on unlink. */
	static void onLink(Minecraft mc, boolean linked) {
		if (linked && enabled) {
			savedType = mc.options.getCameraType();
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			savedFov = mc.options.fov().get();
			mc.options.fov().set(matchDeadlockFov());
		} else if (savedType != null) {
			mc.options.setCameraType(savedType);
			savedType = null;
			if (savedFov > 0) mc.options.fov().set(savedFov);
			savedFov = -1;
		}
	}

	/**
	 * Minecraft's field of view is vertical, Deadlock's 90 is across a 4:3 picture whatever the window's shape (as its own code
	 * for cinematic cameras turns one into the other; that the player's camera does the same is likely, not proven): 74 up and
	 * down, 106 across a 16:9 screen.
	 */
	private static double vertical(double deadlock) {
		return Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(deadlock) / 2) * 3 / 4));
	}

	private static final double FOV = 90;

	private static int matchDeadlockFov() {
		return (int) Math.round(vertical(FOV));
	}

	// ---- how the camera answers a slide and a dash: Deadlock's own numbers (abilities.vdata) ----
	/** A slide widens the view by this many degrees, at up to so many a second; afterwards it springs back. */
	private static final double SLIDE_FOV = 5, SLIDE_FOV_SPEED = 50, SLIDE_FOV_ACCEL = 100, SLIDE_FOV_BACK = 6;
	/** An air dash narrows it, and lets go again. */
	private static final double AIR_DASH_FOV = -5, AIR_DASH_IN_S = 0.4, AIR_DASH_OUT_S = 0.5;
	private static double slideFov, slideFovSpeed;
	private static long airDashAt = Long.MIN_VALUE;

	static void airDash() {
		airDashAt = System.nanoTime();
	}

	private static void slideFov(boolean sliding, double dt) {
		if (sliding) {
			slideFovSpeed = Math.min(SLIDE_FOV_SPEED, slideFovSpeed + SLIDE_FOV_ACCEL * dt);
			slideFov = Math.min(SLIDE_FOV, slideFov + slideFovSpeed * dt);
		} else {
			slideFovSpeed = 0;
			slideFov *= Math.exp(-SLIDE_FOV_BACK * dt);
		}
	}

	/** The factor to apply to Minecraft's field of view this frame. */
	public static float fovScale() {
		if (!enabled) return 1f;
		double more = slideFov, t = airDashAt == Long.MIN_VALUE ? 99 : (System.nanoTime() - airDashAt) / 1e9;
		if (t < AIR_DASH_IN_S) more += AIR_DASH_FOV * smooth(t / AIR_DASH_IN_S);
		else if (t < AIR_DASH_IN_S + AIR_DASH_OUT_S) more += AIR_DASH_FOV * (1 - smooth((t - AIR_DASH_IN_S) / AIR_DASH_OUT_S));
		return (float) (vertical(FOV + more) / vertical(FOV));
	}

	private static double smooth(double x) {
		return x * x * (3 - 2 * x);
	}

	/** While the hero dashes away, the camera keeps up only so fast for a moment, then springs after it. Units, seconds. */
	private static double lagFor, lagSpeed, lagSpring = 10, lagX, lagZ;

	static void lag(boolean air) {
		lagFor = air ? 0.1 : 0.2;
		lagSpeed = air ? 50 : 150;
		lagSpring = air ? 5 : 10;
	}

	/** Every frame of Deadcraft's own movement: how far the hero has moved since the last, units. */
	static void moved(double x, double z, double dt) {
		double far = Math.hypot(x, z), held = Math.min(lagFor, dt);
		lagFor -= held;
		double keep = Math.exp(-lagSpring * (dt - held));
		lagX *= keep;
		lagZ *= keep;
		if (held <= 0 || far == 0) return;
		double behind = Math.max(0, far * held / dt - lagSpeed * held) / far;
		lagX -= x * behind;
		lagZ -= z * behind;
	}

	static void caughtUp() {
		lagFor = lagX = lagZ = 0;
	}

	public static double lagXBlocks() {
		return lagX * MoveSettings.LAG.share() / Proto.UNITS_PER_BLOCK;
	}

	public static double lagZBlocks() {
		return lagZ * MoveSettings.LAG.share() / Proto.UNITS_PER_BLOCK;
	}

	static String set(float newDistance, float newRight, float newUp) {
		distance = newDistance;
		right = newRight;
		up = newUp;
		return describe();
	}

	static String setEnabled(Minecraft mc, boolean on, boolean linked) {
		if (on == enabled) return describe();
		if (linked) onLink(mc, false);
		enabled = on;
		if (linked) onLink(mc, true);
		return describe();
	}

	static String describe() {
		return enabled
			? String.format("Deadlock camera: distance %.0f, right %.0f, up %.0f units (eye %.0f). /deadcraft camera <distance> <right> <up>", distance, right, up, eyeHeight)
			: "Deadlock camera off: Minecraft's own camera.";
	}
}
