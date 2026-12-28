package dev.deadcraft.move;

import java.util.Arrays;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/** Minecraft's blocks around a player as boxes, looked up once a tick (blocks change no faster) or when the player has left them. */
public final class LevelSolids implements Solids {
	private static final double B = 64;
	private static final int AROUND = 5, BELOW = 7, ABOVE = 6;
	private double[] boxes = new double[1024];
	private int count;
	private AABB known;
	private long tick;
	private Player player;

	/** Before a step: whose world, and that it may have changed. */
	public LevelSolids look(Player p) {
		if (known == null || p != player || tick != p.level().getGameTime()) {
			player = p;
			read(p.getX(), p.getY(), p.getZ());
		}
		return this;
	}

	private void read(double x, double y, double z) {
		tick = player.level().getGameTime();
		known = new AABB(Math.floor(x) - AROUND, Math.floor(y) - BELOW, Math.floor(z) - AROUND, Math.floor(x) + AROUND + 1, Math.floor(y) + ABOVE, Math.floor(z) + AROUND + 1);
		count = 0;
		// A new one: near() may be going through the last one still.
		boxes = new double[boxes.length];
		for (var shape : player.level().getBlockCollisions(player, known)) shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
			if (count + 6 > boxes.length) boxes = Arrays.copyOf(boxes, boxes.length * 2);
			boxes[count++] = x0 * B;
			boxes[count++] = y0 * B;
			boxes[count++] = z0 * B;
			boxes[count++] = x1 * B;
			boxes[count++] = y1 * B;
			boxes[count++] = z1 * B;
		});
	}

	@Override
	public void near(double x0, double y0, double z0, double x1, double y1, double z1, Each each) {
		if (x0 < known.minX * B || y0 < known.minY * B || z0 < known.minZ * B || x1 > known.maxX * B || y1 > known.maxY * B || z1 > known.maxZ * B)
			read((x0 + x1) / 2 / B, (y0 + y1) / 2 / B, (z0 + z1) / 2 / B);
		double[] b = boxes;
		int n = count;
		for (int i = 0; i < n; i += 6)
			if (b[i] <= x1 && b[i + 3] >= x0 && b[i + 1] <= y1 && b[i + 4] >= y0 && b[i + 2] <= z1 && b[i + 5] >= z0) each.box(b[i], b[i + 1], b[i + 2], b[i + 3], b[i + 4], b[i + 5]);
	}
}
