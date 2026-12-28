package dev.deadcraft.client.fx;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A bullet's way, points {@code step} seconds apart: known to its end, or growing while it flies. */
public final class Way {
	final double step;
	private final List<Vec3> points;
	private boolean over;
	private Vec3 out;

	/** One that's still flying. */
	public Way(Vec3 from, double step) {
		points = new ArrayList<>(List.of(from));
		this.step = step;
	}

	/** The whole of it. {@code out}: out of what it ends on, null for nothing. */
	Way(List<Vec3> points, double step, Vec3 out) {
		this.points = points;
		this.step = step;
		end(out);
	}

	public void add(Vec3 next) {
		points.add(next);
	}

	/** It ends at the last point. */
	public void end(Vec3 out) {
		over = true;
		this.out = out;
	}

	Vec3 from() {
		return points.getFirst();
	}

	Vec3 last() {
		return points.getLast();
	}

	/** Out of what it ended on; null while it flies, or if that's nothing. */
	Vec3 out() {
		return out;
	}

	/** Whether it has ended by then. */
	boolean over(double t) {
		return over && t >= total();
	}

	/** Seconds, as far as is known. */
	double total() {
		return step * (points.size() - 1);
	}

	/** Where it is then, or as near to it as is known. */
	Vec3 at(double t) {
		if (points.size() < 2) return from();
		double f = Math.clamp(t, 0, total()) / step;
		int i = Math.min(points.size() - 2, (int) f);
		return points.get(i).lerp(points.get(i + 1), f - i);
	}

	Vec3 direction() {
		return points.get(1).subtract(points.get(0)).normalize();
	}
}
