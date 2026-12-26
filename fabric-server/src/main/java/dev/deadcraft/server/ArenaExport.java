package dev.deadcraft.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.deadcraft.server.match.TestArena;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.AABB;

/**
 * Writes the solid shape of a box of the world to a file, for {@code tools/arena-map} to turn into a Deadlock map.
 * The shapes are Minecraft's own collision shapes, so any block works. JSON:
 *
 * <pre>
 * version 1, name
 * from, size      the box's lowest corner and its size, in blocks
 * anchor          the block corner that sits at the Deadlock map's origin
 * spawns          [x, y, z, yaw] where heroes may appear, Minecraft's coordinates
 * shapes          each distinct shape: boxes [x0, y0, z0, x1, y1, z1] in sixteenths of a block (a fence's reach above
 *                 its block), and for straight stairs the way they climb (north, east, south, west)
 * blocks          runs of [shape, count], x fastest, then z, then y; shape 0 is empty
 * </pre>
 */
public final class ArenaExport {
	public static final int VERSION = 1;
	/** Most blocks in one export (512 square and 128 high): each is read on the server's thread. */
	static final long MAX_BLOCKS = 512L * 512 * 128;
	/** A Deadlock map can reach 16384 units, 256 blocks, from its origin. */
	static final int MAX_ACROSS = 500;

	/** What was written, for the reply. */
	public record Result(Path file, int solid, int shapes) {}

	/** One place a hero may appear. */
	public record Spawn(double x, double y, double z, float yaw) {}

	private ArenaExport() {
	}

	/** Where exports go: {@code DEADCRAFT_HOME} if set, else {@code %USERPROFILE%\Deadcraft}, then {@code maps}. */
	static Path directory() {
		String home = System.getenv("DEADCRAFT_HOME");
		return (home == null || home.isBlank() ? Path.of(System.getProperty("user.home"), "Deadcraft") : Path.of(home)).resolve("maps");
	}

	/** The arena built in this world. */
	public static Result write(ArenaWorld arena, Path file) throws IOException {
		BlockPos o = arena.origin();
		var spawns = new ArrayList<Spawn>();
		spawns.add(spawn(o, arena.layout().lobbySpot()));
		for (var s : arena.layout().pedestals()) spawns.add(spawn(o, s));
		return write(arena.level(), o.offset(-TestArena.HALF, TestArena.BOTTOM, -TestArena.HALF),
			o.offset(TestArena.HALF - 1, TestArena.TOP - 1, TestArena.HALF - 1), o, spawns, file);
	}

	private static Spawn spawn(BlockPos origin, TestArena.Spot s) {
		return new Spawn(origin.getX() + s.x() + 0.5, origin.getY() + s.y(), origin.getZ() + s.z() + 0.5, s.yaw());
	}

	/** Why the box between two corners can't be exported, or null. */
	static String problem(BlockPos a, BlockPos b) {
		long x = Math.abs(a.getX() - b.getX()) + 1L, y = Math.abs(a.getY() - b.getY()) + 1L, z = Math.abs(a.getZ() - b.getZ()) + 1L;
		if (x > MAX_ACROSS || y > MAX_ACROSS || z > MAX_ACROSS) return "Too big: a Deadlock map holds at most " + MAX_ACROSS + " blocks each way.";
		if (x * y * z > MAX_BLOCKS) return "Too big: " + x * y * z + " blocks, at most " + MAX_BLOCKS + ". Leave out empty sky or deep ground.";
		return null;
	}

	/** The blocks between two corners (both included). {@code anchor}: the block corner to put at the Deadlock map's origin. */
	public static Result write(ServerLevel level, BlockPos cornerA, BlockPos cornerB, BlockPos anchor, List<Spawn> spawns, Path file) throws IOException {
		BlockPos from = BlockPos.min(cornerA, cornerB), to = BlockPos.max(cornerA, cornerB);
		var shapes = new JsonArray();
		shapes.add(new JsonObject());  // empty
		Map<String, Integer> ids = new HashMap<>();
		var blocks = new JsonArray();
		int run = 0, runShape = -1, solid = 0;
		var at = new BlockPos.MutableBlockPos();
		for (int y = from.getY(); y <= to.getY(); y++) for (int z = from.getZ(); z <= to.getZ(); z++) for (int x = from.getX(); x <= to.getX(); x++) {
			BlockState state = level.getBlockState(at.set(x, y, z));
			int id = 0;
			List<AABB> boxes = state.isAir() ? List.of() : state.getCollisionShape(level, at).toAabbs();
			if (!boxes.isEmpty()) {
				JsonObject shape = shape(state, boxes);
				Integer known = ids.get(shape.toString());
				if (known == null) {
					known = shapes.size();
					ids.put(shape.toString(), known);
					shapes.add(shape);
				}
				id = known;
				solid++;
			}
			if (id != runShape) {
				if (run > 0) {
					blocks.add(runShape);
					blocks.add(run);
				}
				runShape = id;
				run = 0;
			}
			run++;
		}
		blocks.add(runShape);
		blocks.add(run);

		var root = new JsonObject();
		root.addProperty("version", VERSION);
		String name = file.getFileName().toString();
		root.addProperty("name", name.endsWith(".json") ? name.substring(0, name.length() - 5) : name);
		root.add("from", numbers(from.getX(), from.getY(), from.getZ()));
		root.add("size", numbers(to.getX() - from.getX() + 1, to.getY() - from.getY() + 1, to.getZ() - from.getZ() + 1));
		root.add("anchor", numbers(anchor.getX(), anchor.getY(), anchor.getZ()));
		var places = new JsonArray();
		for (var s : spawns) places.add(numbers(s.x(), s.y(), s.z(), s.yaw()));
		root.add("spawns", places);
		root.add("shapes", shapes);
		root.add("blocks", blocks);
		if (file.getParent() != null) Files.createDirectories(file.getParent());
		Files.writeString(file, root.toString());
		return new Result(file, solid, shapes.size() - 1);
	}

	private static JsonObject shape(BlockState state, List<AABB> boxes) {
		var shape = new JsonObject();
		var list = new JsonArray();
		for (AABB b : boxes) list.add(numbers(px(b.minX), px(b.minY), px(b.minZ), px(b.maxX), px(b.maxY), px(b.maxZ)));
		shape.add("boxes", list);
		if (state.getBlock() instanceof StairBlock && state.getValue(StairBlock.HALF) == Half.BOTTOM && state.getValue(StairBlock.SHAPE) == StairsShape.STRAIGHT)
			shape.addProperty("stairs", state.getValue(StairBlock.FACING).getSerializedName());
		return shape;
	}

	/** Sixteenths of a block. */
	private static long px(double blocks) {
		return Math.round(blocks * 16);
	}

	private static JsonArray numbers(Number... values) {
		var a = new JsonArray();
		for (Number v : values) a.add(v);
		return a;
	}
}
