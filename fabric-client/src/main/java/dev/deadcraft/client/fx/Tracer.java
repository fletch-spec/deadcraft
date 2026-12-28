package dev.deadcraft.client.fx;

import net.minecraft.world.phys.Vec3;

/**
 * A bullet as a streak of light, from the gun it's drawn at to where it ends, with a flash at both: for every hero whose own isn't
 * built by hand.
 */
public final class Tracer implements Vfx {
	private static final float LENGTH_S = 0.035f, FLASH_S = 0.06f, HIT_S = 0.16f;
	private static final double LONGEST = 5;
	private final Way way;
	private final Vec3 gun;
	private final boolean flash;
	private final int colour;
	private final float width;
	private float time;

	/** {@code gun}: where to draw it from, if not where it starts; {@code flash}: at the gun. */
	public Tracer(Way way, Vec3 gun, boolean flash, int colour, float width) {
		this.way = way;
		this.gun = gun == null ? way.from() : gun;
		this.flash = flash;
		this.colour = colour;
		this.width = width;
	}

	@Override
	public boolean tick(float dt) {
		time += dt;
		return time < FLASH_S || !way.over(time - LENGTH_S - (way.out() != null ? HIT_S : 0));
	}

	@Override
	public void stop() {
		time = 1e6f;
	}

	private Vec3 at(double t) {
		// From the drawn gun onto the real way within the first few blocks.
		Vec3 p = way.at(t), off = gun.subtract(way.from());
		double left = Math.max(0, 1 - p.distanceTo(way.from()) / 8);
		return p.add(off.scale(left));
	}

	@Override
	public void draw(Vec3 eye, Vec3 right, Vec3 up, Out out) {
		if (flash && time < FLASH_S) dot(gun, eye, right, up, 0.28f * (1 - time / FLASH_S) + 0.1f, 3, out);
		// Drawn from the first frame on: the fastest are through in two.
		if (!way.over(time - LENGTH_S)) {
			Vec3 a = at(time + LENGTH_S / 2), b = at(Math.max(0, time - LENGTH_S / 2));
			double long_ = a.distanceTo(b);
			if (long_ > LONGEST) b = a.lerp(b, LONGEST / long_);
			if (long_ > 0.02) streak(a.subtract(eye), b.subtract(eye), out);
			else dot(a, eye, right, up, width * 1.5f, 2, out);
		}
		if (way.out() != null && way.over(time) && !way.over(time - HIT_S)) {
			float t = (float) ((time - way.total()) / HIT_S);
			dot(way.last(), eye, right, up, 0.08f + 0.22f * t, 3 * (1 - t), out);
		}
	}

	private void streak(Vec3 a, Vec3 b, Out out) {
		Vec3 along = a.subtract(b).normalize(), side = along.cross(a.add(b).scale(0.5));
		if (side.lengthSqr() < 1e-9) return;
		side = side.normalize().scale(width);
		quad(a.add(side), a.subtract(side), b.subtract(side), b.add(side), 2.5f, out);
	}

	private void dot(Vec3 at, Vec3 eye, Vec3 right, Vec3 up, float size, float bright, Out out) {
		Vec3 p = at.subtract(eye), r = right.scale(size), u = up.scale(size);
		quad(p.add(r).add(u), p.subtract(r).add(u), p.subtract(r).subtract(u), p.add(r).subtract(u), bright, out);
	}

	private void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, float bright, Out out) {
		float[] xyz = new float[12];
		Vec3[] p = {a, b, c, d};
		for (int i = 0; i < 4; i++) {
			xyz[i * 3] = (float) p[i].x;
			xyz[i * 3 + 1] = (float) p[i].y;
			xyz[i * 3 + 2] = (float) p[i].z;
		}
		out.quad(Renderers.SOFT_DOT, true, xyz, new float[] {0, 0, 1, 0, 1, 1, 0, 1}, new int[] {colour, colour, colour, colour}, bright);
	}
}
