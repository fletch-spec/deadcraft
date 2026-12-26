package dev.deadcraft.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Places under the open sky, where machines and statues can be seen from the air: maps hide their chests under roofs.
 * Looks at a chunk now and then while nobody is playing, so a match starts without a pause.
 */
final class OpenGround {
	private static final int EVERY_TICKS = 1, TRIES = 8, OFF_STARTS = 5;

	private final ArenaWorld arena;
	private final Random random;
	private final List<long[]> chunks = new ArrayList<>();
	private final List<BlockPos> found = new ArrayList<>();

	OpenGround(ArenaWorld arena, Random random) {
		this.arena = arena;
		this.random = random;
		if (arena.isTestArena()) return;
		var from = arena.at(arena.layout().from());
		var to = arena.at(arena.layout().to());
		for (int x = from.getX() >> 4; x <= to.getX() >> 4; x++) for (int z = from.getZ() >> 4; z <= to.getZ() >> 4; z++) chunks.add(new long[] {x, z});
		Collections.shuffle(chunks, random);
	}

	List<BlockPos> found() {
		return found;
	}

	void tick(int now) {
		if (chunks.isEmpty() || now % EVERY_TICKS != 0) return;
		var chunk = chunks.removeLast();
		if (chunks.isEmpty()) DhgServer.LOG.info("Deadcraft: {} places in the open", found.size());
		int cx = (int) chunk[0], cz = (int) chunk[1];
		arena.level().getChunk(cx, cz);
		for (int i = 0; i < TRIES; i++) {
			// Not the outer two, so the neighbours are in this chunk too.
			var at = ground((cx << 4) + 2 + random.nextInt(12), (cz << 4) + 2 + random.nextInt(12));
			if (at == null) continue;
			found.add(at);
			return;
		}
	}

	/** The top of this column if something can stand there with level ground on most sides; or null. */
	private BlockPos ground(int x, int z) {
		var level = arena.level();
		var at = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
		if (at.getY() <= arena.at(arena.layout().from()).getY() + 1 || !arena.contains(level, at) || !level.getBlockState(at).isAir()) return null;
		// Nobody should start behind one.
		for (var spot : arena.layout().pedestals()) if (Math.max(Math.abs(spot.x() - x + arena.origin().getX()), Math.abs(spot.z() - z + arena.origin().getZ())) < OFF_STARTS) return null;
		var under = level.getBlockState(at.below());
		if (!under.isFaceSturdy(level, at.below(), Direction.UP) || !under.getFluidState().isEmpty() || under.is(net.minecraft.tags.BlockTags.LEAVES)) return null;
		int even = 0;
		for (var side : Direction.Plane.HORIZONTAL) if (Math.abs(level.getHeight(Heightmap.Types.WORLD_SURFACE, x + 2 * side.getStepX(), z + 2 * side.getStepZ()) - at.getY()) <= 1) even++;
		return even >= 3 ? at : null;
	}
}
