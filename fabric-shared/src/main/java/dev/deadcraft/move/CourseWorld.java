package dev.deadcraft.move;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

/** {@link Course} in a Minecraft world, of Minecraft's own blocks. */
public final class CourseWorld {
	private CourseWorld() {}

	/** Where the course is, built high above there the first time, in air only. Null if there's no empty place for it. */
	public static BlockPos at(ServerLevel level, BlockPos near) throws IOException {
		Path note = level.getServer().getWorldPath(LevelResource.ROOT).resolve("deadcraft-course.txt");
		if (Files.exists(note)) {
			String[] was = Files.readString(note).trim().split(" ");
			if (was.length == 4 && was[3].equals(level.dimension().identifier().toString())) {
				var at = new BlockPos(Integer.parseInt(was[0]), Integer.parseInt(was[1]), Integer.parseInt(was[2]));
				if (level.getBlockState(at.below()).is(state(Course.Kind.LINE).getBlock())) return at;
			}
		}
		for (int y = Math.max(near.getY() + 40, 160); y + Course.HIGHEST < level.getMaxY(); y += 25) {
			var at = new BlockPos(near.getX(), y, near.getZ());
			if (!empty(level, at)) continue;
			for (var part : Course.parts())
				for (var pos : BlockPos.betweenClosed(at.offset(part.x0(), part.y0(), part.z0()), at.offset(part.x1(), part.y1(), part.z1())))
					level.setBlock(pos, state(part.kind()), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			Files.writeString(note, at.getX() + " " + at.getY() + " " + at.getZ() + " " + level.dimension().identifier());
			return at;
		}
		return null;
	}

	public static void toStart(ServerPlayer p, BlockPos course) {
		p.teleportTo(p.level(), course.getX() + 0.5, course.getY(), course.getZ() + 0.5, java.util.Set.of(), -90, 5, true);
	}

	private static boolean empty(ServerLevel level, BlockPos at) {
		for (var pos : BlockPos.betweenClosed(at.offset(-6, Course.LOWEST, -Course.SIDE), at.offset(Course.LENGTH, Course.HIGHEST, Course.SIDE)))
			if (!level.getBlockState(pos).isAir()) return false;
		return true;
	}

	private static BlockState state(Course.Kind kind) {
		return switch (kind) {
			case FLOOR -> Blocks.SMOOTH_STONE.defaultBlockState();
			case LINE -> Blocks.CONCRETE.yellow().defaultBlockState();
			case WALL -> Blocks.DEEPSLATE_TILES.defaultBlockState();
			case LEDGE -> Blocks.CONCRETE.orange().defaultBlockState();
			case STAIRS -> Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
			case GOAL -> Blocks.GOLD_BLOCK.defaultBlockState();
		};
	}
}
