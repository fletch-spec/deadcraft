package dev.deadcraft.move;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;

/** Minecraft's blocks as boxes, each looked up when asked for: for what flies past few of them. Around a player, {@link LevelSolids}. */
public record BlockSolids(BlockGetter level) implements Solids {
	private static final double B = 64;

	@Override
	public void near(double x0, double y0, double z0, double x1, double y1, double z1, Each each) {
		var at = new BlockPos.MutableBlockPos();
		int ax = Mth.floor(x0 / B), az = Mth.floor(z0 / B), bx = Mth.floor(x1 / B), by = Mth.floor(y1 / B), bz = Mth.floor(z1 / B);
		// From one below: a fence is higher than its block.
		for (int y = Mth.floor(y0 / B) - 1; y <= by; y++) for (int x = ax; x <= bx; x++) for (int z = az; z <= bz; z++) {
			var state = level.getBlockState(at.set(x, y, z));
			if (state.isAir()) continue;
			int px = x, py = y, pz = z;
			state.getCollisionShape(level, at).forAllBoxes((p, q, r, s, t, u) -> each.box((px + p) * B, (py + q) * B, (pz + r) * B, (px + s) * B, (py + t) * B, (pz + u) * B));
		}
	}
}
