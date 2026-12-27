package dev.deadcraft.server.match;

import java.util.function.ToIntFunction;

/** A map from above, for the small one on screen: a colour for each block, streets light, roofs dark and their edges darker. */
public final class MapPicture {
	/** How far from a place its street is looked for, blocks. */
	private static final int NEAR = 13;
	private static final int NONE = Integer.MIN_VALUE;

	public final int x0, z0, wide, deep;
	/** RGB, row by row from the north-west; 0 where there's nothing. */
	public final int[] colours;

	/** {@code colour}: a block's own, RGB. */
	public MapPicture(Plan plan, ToIntFunction<String> colour) {
		var l = plan.layout();
		int half = (int) Math.ceil(l.borderSize() / 2);
		x0 = Math.max(l.from().x(), (int) Math.floor(l.borderX()) - half);
		z0 = Math.max(l.from().z(), (int) Math.floor(l.borderZ()) - half);
		wide = Math.min(l.to().x(), (int) Math.ceil(l.borderX()) + half) - x0;
		deep = Math.min(l.to().z(), (int) Math.ceil(l.borderZ()) + half) - z0;
		int[] top = new int[wide * deep], own = new int[wide * deep];
		var water = new boolean[wide * deep];
		for (int i = 0; i < top.length; i++) {
			int x = x0 + i % wide, z = z0 + i / wide, y = l.to().y() - 1;
			String block = null;
			while (y >= l.from().y() && ((block = plan.block(x, y, z)) == null || CityLight.is(block))) y--;
			top[i] = block == null ? NONE : y;
			water[i] = block != null && block.contains("waterlogged=true") && block.contains("barrier");
			own[i] = block == null ? 0 : colour.applyAsInt(block);
		}
		// Lamps, chimneys and railings go: what's narrower than three blocks isn't seen from up here.
		int[] high = spread(spread(top, 1, false), 1, true);
		int[] street = spread(high, NEAR, false);
		colours = new int[wide * deep];
		for (int i = 0; i < colours.length; i++) {
			if (top[i] == NONE) continue;
			int h = high[i] == NONE ? top[i] : high[i], ground = street[i] == NONE ? h : street[i];
			boolean edge = false;
			for (int n : new int[] {i % wide > 0 ? i - 1 : i, i % wide < wide - 1 ? i + 1 : i, i >= wide ? i - wide : i, i < colours.length - wide ? i + wide : i}) edge |= high[n] < h - 2;
			colours[i] = water[i] ? 0x1E3A5C : paint(own[i], h - ground, edge);
		}
	}

	private static int paint(int own, int above, boolean edge) {
		int r = own >> 16 & 255, g = own >> 8 & 255, b = own & 255;
		boolean green = g > r + 12 && g > b + 12;
		// The street's own colour says little at night; what's up on something is darker, and lighter again the higher it is.
		double light = above < 3 ? 1 : 0.42 + Math.min(above, 30) * 0.009, keep = above < 3 ? 0.35 : 0.55;
		if (edge) light *= 0.6;
		int[] base = green ? new int[] {70, 104, 66} : above < 3 ? new int[] {158, 148, 128} : new int[] {128, 128, 140};
		int out = 0;
		for (int[] c : new int[][] {{base[0], r}, {base[1], g}, {base[2], b}}) out = out << 8 | (int) Math.clamp((c[0] * (1 - keep) + c[1] * keep) * light, 1, 255);
		return out;
	}

	/** Each place's highest or lowest within {@code by} blocks, first along rows and then along columns; nothing counts as nothing. */
	private int[] spread(int[] from, int by, boolean highest) {
		int[] rows = new int[from.length], all = new int[from.length];
		for (int i = 0; i < from.length; i++) rows[i] = extreme(from, i, 1, Math.max(0, i % wide - by) - i % wide, Math.min(wide - 1, i % wide + by) - i % wide, highest);
		for (int i = 0; i < from.length; i++) all[i] = extreme(rows, i, wide, Math.max(0, i / wide - by) - i / wide, Math.min(deep - 1, i / wide + by) - i / wide, highest);
		return all;
	}

	private static int extreme(int[] of, int at, int step, int from, int to, boolean highest) {
		int found = NONE;
		for (int n = from; n <= to; n++) {
			int v = of[at + n * step];
			if (v != NONE && (found == NONE || (highest ? v > found : v < found))) found = v;
		}
		return found;
	}
}
