package dev.deadcraft.server;

import dev.deadcraft.server.match.Loot;
import dev.deadcraft.server.match.TestArena;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Properties;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * The arena as it stands in the overworld. A small file in the world folder says it was built here and where;
 * without that file this mod leaves the world and its players alone.
 */
public final class ArenaWorld {
	private static final String FILE = "deadcraft-arena.properties";

	private final ServerLevel level;
	private final BlockPos origin;
	private final TestArena arena;

	private ArenaWorld(ServerLevel level, BlockPos origin, TestArena arena) {
		this.level = level;
		this.origin = origin;
		this.arena = arena;
	}

	public TestArena layout() {
		return arena;
	}

	public ServerLevel level() {
		return level;
	}

	public BlockPos origin() {
		return origin;
	}

	private static Path file(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(FILE);
	}

	/** The arena built in this world earlier, or null. */
	static ArenaWorld load(MinecraftServer server) {
		Path file = file(server);
		if (!Files.exists(file)) return null;
		var p = new Properties();
		try (var in = Files.newBufferedReader(file)) {
			p.load(in);
			var origin = new BlockPos(Integer.parseInt(p.getProperty("x")), Integer.parseInt(p.getProperty("y")), Integer.parseInt(p.getProperty("z")));
			return new ArenaWorld(server.overworld(), origin, new TestArena());
		} catch (IOException | NumberFormatException e) {
			DhgServer.LOG.error("Deadcraft: can't read {}; build the arena again", file, e);
			return null;
		}
	}

	/** Thrown when the arena can't go there; the message is for the player. */
	static final class CantBuild extends Exception {
		CantBuild(String why) {
			super(why);
		}
	}

	/** Builds the arena round {@code origin}. Won't replace blocks that are already there unless {@code force}. */
	static ArenaWorld build(MinecraftServer server, BlockPos origin, boolean force) throws CantBuild {
		ServerLevel level = server.overworld();
		if (origin.getY() + TestArena.BOTTOM < level.getMinY() || origin.getY() + TestArena.TOP > level.getMaxY())
			throw new CantBuild("The arena doesn't fit at that height.");
		var world = new ArenaWorld(level, origin, new TestArena());
		var at = new BlockPos.MutableBlockPos();
		if (!force) {
			for (int x = -TestArena.HALF; x < TestArena.HALF; x++) for (int z = -TestArena.HALF; z < TestArena.HALF; z++)
				for (int y = TestArena.BOTTOM; y < TestArena.TOP; y++)
					if (!level.getBlockState(at.setWithOffset(origin, x, y, z)).isAir())
						throw new CantBuild("There are already blocks there, such as at " + at.toShortString() + ". Pick an empty spot, or add 'force' to replace them.");
		}
		var air = Blocks.AIR.defaultBlockState();
		for (int x = -TestArena.HALF; x < TestArena.HALF; x++) for (int z = -TestArena.HALF; z < TestArena.HALF; z++)
			for (int y = TestArena.BOTTOM; y < TestArena.TOP; y++) {
				var kind = world.arena.blocks().get(new TestArena.Pos(x, y, z));
				var state = kind == null ? air : state(kind);
				at.setWithOffset(origin, x, y, z);
				if (level.getBlockState(at) != state) level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		var p = new Properties();
		p.setProperty("x", "" + origin.getX());
		p.setProperty("y", "" + origin.getY());
		p.setProperty("z", "" + origin.getZ());
		try (var out = Files.newBufferedWriter(file(server))) {
			p.store(out, "Deadcraft Hunger Games: the arena in this world");
		} catch (IOException e) {
			DhgServer.LOG.error("Deadcraft: couldn't save where the arena is; it will be forgotten on restart", e);
		}
		return world;
	}

	private static BlockState state(TestArena.Kind kind) {
		return switch (kind) {
			case GRASS -> Blocks.GRASS_BLOCK.defaultBlockState();
			case STONE -> Blocks.STONE.defaultBlockState();
			case PATH -> Blocks.COARSE_DIRT.defaultBlockState();
			case BRICK -> Blocks.BRICKS.defaultBlockState();
			case SLAB -> Blocks.STONE_BRICK_SLAB.defaultBlockState();
			case LOG -> Blocks.OAK_LOG.defaultBlockState();
			case LEAVES -> Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
			case GOLD -> Blocks.GOLD_BLOCK.defaultBlockState();
			case PEDESTAL -> Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState();
			case GLASS -> Blocks.GLASS.defaultBlockState();
			case LIGHT -> Blocks.SEA_LANTERN.defaultBlockState();
			case BARRIER -> Blocks.BARRIER.defaultBlockState();
			case CHEST -> Blocks.CHEST.defaultBlockState();
		};
	}

	/** World rules the match needs, and the border out of the way. Whenever the world opens, and after each match. */
	void settle() {
		var server = level.getServer();
		var rules = level.getGameRules();
		rules.set(GameRules.SPAWN_MOBS, false, server);
		rules.set(GameRules.ADVANCE_TIME, false, server);
		rules.set(GameRules.ADVANCE_WEATHER, false, server);  // rain costs the overlay a lot of frames
		openBorder();
	}

	private void openBorder() {
		var border = level.getWorldBorder();
		border.setCenter(origin.getX(), origin.getZ());
		border.setSize(TestArena.HALF * 2 + 16);
		border.setWarningBlocks(0);
	}

	/** Closes the border to {@code size} blocks across over {@code ticks}, hurting whoever it passes. */
	void closeBorder(double size, int ticks) {
		var border = level.getWorldBorder();
		border.setSafeZone(0);
		border.setDamagePerBlock(1);
		border.setWarningBlocks(5);
		border.lerpSizeBetween(TestArena.HALF * 2, size, ticks, level.getGameTime());
	}

	/** Fresh loot in every chest, in random slots; what was left is replaced. */
	void fillChests(Random random) {
		for (var chest : arena.chests()) {
			if (!(level.getBlockEntity(at(chest.pos())) instanceof ChestBlockEntity box)) {
				DhgServer.LOG.warn("Deadcraft: no chest at {}", at(chest.pos()).toShortString());
				continue;
			}
			box.clearContent();
			var slots = new ArrayList<Integer>();
			for (int i = 0; i < box.getContainerSize(); i++) slots.add(i);
			Collections.shuffle(slots, random);
			for (var item : Loot.roll(chest.kind(), random)) box.setItem(slots.removeLast(), DeadlockItems.stack(item));
			box.setChanged();
		}
	}

	void emptyChests() {
		for (var chest : arena.chests()) if (level.getBlockEntity(at(chest.pos())) instanceof ChestBlockEntity box) box.clearContent();
	}

	void clearDrops() {
		for (var drop : level.getEntitiesOfClass(ItemEntity.class, bounds())) drop.discard();
	}

	public BlockPos at(TestArena.Pos p) {
		return origin.offset(p.x(), p.y(), p.z());
	}

	private AABB bounds() {
		return new AABB(origin.getX() - TestArena.HALF, origin.getY() + TestArena.BOTTOM, origin.getZ() - TestArena.HALF,
			origin.getX() + TestArena.HALF, origin.getY() + TestArena.TOP, origin.getZ() + TestArena.HALF);
	}

	boolean contains(net.minecraft.world.level.Level in, BlockPos pos) {
		return in == level && bounds().contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
	}

	void send(ServerPlayer player, TestArena.Spot spot) {
		player.teleportTo(level, origin.getX() + spot.x() + 0.5, origin.getY() + spot.y(), origin.getZ() + spot.z() + 0.5, Set.of(), spot.yaw(), 0, true);
		player.setDeltaMovement(0, 0, 0);
		player.resetFallDistance();
	}

	/** Blocks (flat) between the player and a spot. */
	double strayed(ServerPlayer player, TestArena.Spot spot) {
		return Math.hypot(player.getX() - (origin.getX() + spot.x() + 0.5), player.getZ() - (origin.getZ() + spot.z() + 0.5));
	}
}
