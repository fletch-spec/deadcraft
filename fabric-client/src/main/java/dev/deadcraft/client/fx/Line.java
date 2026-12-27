package dev.deadcraft.client.fx;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.world.phys.Vec3;

/**
 * A soft glowing line, for what Deadlock draws with ropes and decals that don't come out here: from one to another, round a place on the
 * ground, or a flash of lightning.
 */
public final class Line implements Vfx {
	private static final int ROUND = 48, BENDS = 9;
	private static final float FADE_S = 0.12f;
	private static final float[] UV = {0, 0.5f, 1, 0.5f, 1, 0.5f, 0, 0.5f};
	private final Supplier<Vec3[]> points;
	private final BooleanSupplier still;
	private final float width, brightness;
	private final float[] color;
	private Vec3[] at;
	private float over;
	private boolean stopped;
	private final float[] xyz = new float[12];
	private final int[] argb = new int[4];

	private Line(Supplier<Vec3[]> points, float width, float[] color, float brightness, BooleanSupplier still) {
		this.points = points;
		this.width = width;
		this.color = color;
		this.brightness = brightness;
		this.still = still;
	}

	/** For that many seconds. */
	public static BooleanSupplier still(double seconds) {
		long until = System.nanoTime() + (long) (seconds * 1e9);
		return () -> System.nanoTime() < until;
	}

	/** From one to the other, as long as that's so. {@code width}: blocks, to either side. */
	public static void between(Supplier<Vec3> from, Supplier<Vec3> to, double width, float[] color, double brightness, BooleanSupplier still) {
		Effects.play(new Line(() -> new Vec3[] {from.get(), to.get()}, (float) width, color, (float) brightness, still));
	}

	/** Round a place, flat, just above it: how far something reaches. */
	public static void round(Supplier<Vec3> middle, Supplier<Double> radius, double width, float[] color, double brightness, BooleanSupplier still) {
		Effects.play(new Line(() -> {
			var all = new Vec3[ROUND + 1];
			var m = middle.get();
			double r = radius.get();
			for (int i = 0; i <= ROUND; i++) all[i] = m.add(Math.cos(i * 2 * Math.PI / ROUND) * r, 0.08, Math.sin(i * 2 * Math.PI / ROUND) * r);
			return all;
		}, (float) width, color, (float) brightness, still));
	}

	/** Lightning, for a moment; it jumps about, by that share of its length. */
	public static void bolt(Supplier<Vec3> from, Supplier<Vec3> to, double width, float[] color, double brightness, double bends, double seconds) {
		var random = new java.util.Random();
		var off = new Vec3[BENDS + 1];
		Effects.play(new Line(() -> {
			var a = from.get();
			var way = to.get().subtract(a);
			var all = new Vec3[BENDS + 1];
			for (int i = 0; i <= BENDS; i++) {
				double most = i == 0 || i == BENDS ? 0 : way.length() * bends;
				if (off[i] == null || random.nextInt(12) == 0) off[i] = new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5).scale(most * 2);
				all[i] = a.add(way.scale((double) i / BENDS)).add(off[i]);
			}
			return all;
		}, (float) width, color, (float) brightness, still(seconds)));
	}

	@Override
	public boolean tick(float dt) {
		if (!stopped && still.getAsBoolean()) at = points.get();
		else over += dt;
		return over < FADE_S;
	}

	@Override
	public void draw(Vec3 eye, Vec3 right, Vec3 up, Out out) {
		if (at == null) return;
		java.util.Arrays.fill(argb, Vfx.argb(color[0], color[1], color[2], Math.max(0, 1 - over / FADE_S)));
		Vec3 before = null;
		for (int i = 0; i < at.length; i++) {
			// Every point's own side, so the pieces meet.
			var along = at[Math.min(i + 1, at.length - 1)].subtract(at[Math.max(i - 1, 0)]);
			var side = along.cross(at[i].subtract(eye));
			if (side.lengthSqr() < 1e-10) side = up;
			side = side.normalize().scale(width);
			if (i > 0) {
				put(0, at[i - 1].subtract(before), eye);
				put(1, at[i - 1].add(before), eye);
				put(2, at[i].add(side), eye);
				put(3, at[i].subtract(side), eye);
				out.quad(Renderers.SOFT_DOT, true, xyz, UV, argb, brightness);
			}
			before = side;
		}
	}

	private void put(int k, Vec3 p, Vec3 eye) {
		xyz[k * 3] = (float) (p.x - eye.x);
		xyz[k * 3 + 1] = (float) (p.y - eye.y);
		xyz[k * 3 + 2] = (float) (p.z - eye.z);
	}

	@Override
	public void stop() {
		stopped = true;
	}
}
