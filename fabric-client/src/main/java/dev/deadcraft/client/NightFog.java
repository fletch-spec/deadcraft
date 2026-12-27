package dev.deadcraft.client;

import dev.deadcraft.net.Payloads;
import net.minecraft.client.renderer.fog.FogData;

/** Night's fog: the same view for everyone, whatever their render distance. The server doesn't send the players beyond it. Render thread only. */
public final class NightFog {
	/** Clear up to this share of the way, then thickening. */
	private static final float CLEAR = 0.25f, RED = 0.03f, GREEN = 0.04f, BLUE = 0.085f;
	private static float from, to;
	private static long start, length;

	private NightFog() {}

	static void set(Payloads.Fog fog) {
		// Out of the clear: at once.
		from = on() && fog.blocks() > 0 ? blocks() : fog.blocks();
		to = fog.blocks();
		start = System.nanoTime();
		length = fog.ticks() * 50_000_000L;
	}

	static void clear() {
		from = to = 0;
	}

	public static boolean on() {
		return to > 0;
	}

	static float blocks() {
		float t = length == 0 ? 1 : Math.clamp((System.nanoTime() - start) / (float) length, 0f, 1f);
		return from + (to - from) * t;
	}

	/** Only ever closer than Minecraft's own, such as under water. */
	public static void apply(FogData fog) {
		if (!on()) return;
		float end = blocks();
		if (fog.environmentalEnd > end) {
			fog.environmentalStart = end * CLEAR;
			fog.environmentalEnd = end;
			fog.color.set(RED, GREEN, BLUE, 1);
		}
		fog.renderDistanceStart = Math.min(fog.renderDistanceStart, end * 0.9f);
		fog.renderDistanceEnd = Math.min(fog.renderDistanceEnd, end);
		fog.skyEnd = Math.min(fog.skyEnd, end);
		fog.cloudEnd = Math.min(fog.cloudEnd, end);
	}
}
