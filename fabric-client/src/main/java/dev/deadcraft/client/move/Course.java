package dev.deadcraft.client.move;

import java.util.ArrayList;
import java.util.List;

/**
 * A course to try the movement on, going east from (0, 0, 0) with the ground's top at 0: a run with a line every 5 blocks, things to
 * jump and climb, two gaps, stairs to slide down, a slot to slide under and a shaft to wall jump up. Blocks; each part has a reason
 * in {@code HeroMoveTest}.
 */
public final class Course {
	public enum Kind { FLOOR, LINE, WALL, LEDGE, STAIRS, GOAL }

	/** Filled from one corner to the other, both in it. */
	public record Part(Kind kind, int x0, int y0, int z0, int x1, int y1, int z1) {}

	public static final int LENGTH = 162, LOWEST = -14, HIGHEST = 6, SIDE = 5;
	/** Falling below this puts you back at the start. */
	public static final int FALLEN = -26;
	/** Where the gaps begin, how wide they are, and where the stairs begin and what's under them. */
	static final int GAP = 58, GAP_WIDE = 3, FAR_GAP = 70, FAR_GAP_WIDE = 10, STAIRS = 100, DOWN = 12, SLOT = 126, SHAFT = 142, SHAFT_END = 150, SHAFT_HIGH = 6;

	private Course() {}

	public static List<Part> parts() {
		var p = new ArrayList<Part>();
		int w = 4, bottom = -DOWN;
		p.add(new Part(Kind.FLOOR, -5, -1, -w, GAP - 1, -1, w));
		for (int x = 0; x <= 40; x += 5) p.add(new Part(Kind.LINE, x, -1, -w, x, -1, w));
		// A block to jump on, then two to climb.
		p.add(new Part(Kind.LEDGE, 45, 0, -w, 46, 0, w));
		p.add(new Part(Kind.LEDGE, 51, 0, -w, 53, 1, w));
		p.add(new Part(Kind.FLOOR, GAP + GAP_WIDE, -1, -w, FAR_GAP - 1, -1, w));
		p.add(new Part(Kind.LINE, FAR_GAP - 1, -1, -w, FAR_GAP - 1, -1, w));
		p.add(new Part(Kind.FLOOR, FAR_GAP + FAR_GAP_WIDE, -1, -w, STAIRS - 1, -1, w));
		// Down twelve; each stair's low half to the east.
		for (int i = 0; i < DOWN; i++) p.add(new Part(Kind.STAIRS, STAIRS + i, -1 - i, -w, STAIRS + i, -1 - i, w));
		p.add(new Part(Kind.FLOOR, STAIRS + DOWN, bottom - 1, -w, SHAFT_END, bottom - 1, w));
		// Under this one, sliding.
		p.add(new Part(Kind.WALL, SLOT, bottom + 1, -w, SLOT, bottom + 4, w));
		// Up between these.
		p.add(new Part(Kind.WALL, SHAFT, bottom, -3, SHAFT_END, bottom + SHAFT_HIGH + 3, -3));
		p.add(new Part(Kind.WALL, SHAFT, bottom, 2, SHAFT_END, bottom + SHAFT_HIGH + 3, 2));
		p.add(new Part(Kind.WALL, SHAFT_END + 1, bottom - 1, -w, SHAFT_END + 1, bottom + SHAFT_HIGH - 1, w));
		p.add(new Part(Kind.GOAL, SHAFT_END + 2, bottom + SHAFT_HIGH - 1, -w, SHAFT_END + 9, bottom + SHAFT_HIGH - 1, w));
		return p;
	}

	/** At the end of it. */
	public static boolean finished(double x, double y) {
		return x > SHAFT_END + 3 && y > -DOWN + SHAFT_HIGH - 1;
	}

	/** The course as boxes, with no Minecraft. */
	static Solids solids() {
		var boxes = new ArrayList<double[]>();
		for (Part p : parts()) {
			if (p.kind == Kind.STAIRS) {
				boxes.add(new double[] {p.x0, p.y0, p.z0, p.x1 + 1, p.y1 + 0.5, p.z1 + 1});
				boxes.add(new double[] {p.x0, p.y0, p.z0, p.x0 + 0.5, p.y1 + 1, p.z1 + 1});
			} else boxes.add(new double[] {p.x0, p.y0, p.z0, p.x1 + 1, p.y1 + 1, p.z1 + 1});
		}
		return (x0, y0, z0, x1, y1, z1, each) -> {
			for (double[] b : boxes) if (b[0] * 64 <= x1 && b[3] * 64 >= x0 && b[1] * 64 <= y1 && b[4] * 64 >= y0 && b[2] * 64 <= z1 && b[5] * 64 >= z0)
				each.box(b[0] * 64, b[1] * 64, b[2] * 64, b[3] * 64, b[4] * 64, b[5] * 64);
		};
	}
}
