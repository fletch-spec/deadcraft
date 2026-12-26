package dev.deadcraft.server;

import dev.deadcraft.server.match.Layout;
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
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * The arena as it stands in the overworld: the test arena, where a small file in the world folder says it was built,
 * or the map the world is ({@link Layout#FILE} in its folder). Without either file this mod leaves the world and its
 * players alone.
 */
public final class ArenaWorld {
	private static final String FILE = "deadcraft-arena.properties";

	private final ServerLevel level;
	private final BlockPos origin;
	private final Layout arena;
	private final boolean built;

	private ArenaWorld(ServerLevel level, BlockPos origin, Layout arena, boolean built) {
		this.built = built;
		this.level = level;
		this.origin = origin;
		this.arena = arena;
	}

	public Layout layout() {
		return arena;
	}

	/** Our own test arena, not a map. */
	boolean isTestArena() {
		return built;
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

	/** This world's map, or the arena built in it earlier, or null. */
	static ArenaWorld load(MinecraftServer server) {
		Path map = server.getWorldPath(LevelResource.ROOT).resolve(Layout.FILE);
		if (Files.exists(map)) {
			try {
				return new ArenaWorld(server.overworld(), BlockPos.ZERO, newest(Layout.read(Files.readString(map))), false);
			} catch (IOException | IllegalArgumentException e) {
				DhgServer.LOG.error("Deadcraft: can't use {}: {}", map, e.getMessage());
				return null;
			}
		}
		Path file = file(server);
		if (!Files.exists(file)) return null;
		var p = new Properties();
		try (var in = Files.newBufferedReader(file)) {
			p.load(in);
			var origin = new BlockPos(Integer.parseInt(p.getProperty("x")), Integer.parseInt(p.getProperty("y")), Integer.parseInt(p.getProperty("z")));
			return new ArenaWorld(server.overworld(), origin, new TestArena().layout(), true);
		} catch (IOException | NumberFormatException e) {
			DhgServer.LOG.error("Deadcraft: can't read {}; build the arena again", file, e);
			return null;
		}
	}

	/** Our own file for this map, if there is one: the world's may be from an older version. */
	private static Layout newest(Layout map) throws IOException {
		String name = "/deadcraft-maps/" + map.name().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_") + ".json";
		try (var in = ArenaWorld.class.getResourceAsStream(name)) {
			return in == null ? map : Layout.read(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
		}
	}

	/** Makes the map's lobby say how our game is played. Once each time the world opens; harmless to repeat. */
	void dressLobby() {
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
		for (var pos : arena.extras().clear()) {
			if (level.getBlockEntity(at(pos)) instanceof BaseContainerBlockEntity box) box.clearContent();
			level.setBlock(at(pos), Blocks.AIR.defaultBlockState(), flags);
		}
		for (var sign : arena.extras().signs()) {
			var at = at(sign.at());
			if (sign.turn() >= 0 && level.getBlockState(at).isAir())
				level.setBlock(at, Blocks.OAK_SIGN.defaultBlockState().setValue(net.minecraft.world.level.block.StandingSignBlock.ROTATION, sign.turn()), flags);
			if (!(level.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.SignBlockEntity there)) {
				DhgServer.LOG.warn("Deadcraft: no sign at {}", at.toShortString());
				continue;
			}
			var lines = sign.text().stream().map(t -> (net.minecraft.network.chat.Component) net.minecraft.network.chat.Component.literal(t)).toList();
			there.setText(new net.minecraft.world.level.block.entity.SignText(lines, lines, net.minecraft.world.item.DyeColor.BLACK, false), net.minecraft.world.level.block.entity.SignTextSlot.FRONT);
			there.setWaxed(true);
			there.setChanged();
			level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), Block.UPDATE_CLIENTS);
		}
	}

	Path folder() {
		return level.getServer().getWorldPath(LevelResource.ROOT);
	}

	/** Thrown when the arena can't go there; the message is for the player. */
	static final class CantBuild extends Exception {
		CantBuild(String why) {
			super(why);
		}
	}

	/** Builds the arena round {@code origin}. Won't replace blocks that are already there unless {@code force}. */
	static ArenaWorld build(MinecraftServer server, BlockPos origin, boolean force) throws CantBuild {
		if (Files.exists(server.getWorldPath(LevelResource.ROOT).resolve(Layout.FILE))) throw new CantBuild("This world has a map to play on already.");
		ServerLevel level = server.overworld();
		if (origin.getY() + TestArena.BOTTOM < level.getMinY() || origin.getY() + TestArena.TOP > level.getMaxY())
			throw new CantBuild("The arena doesn't fit at that height.");
		var plan = new TestArena();
		var world = new ArenaWorld(level, origin, plan.layout(), true);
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
				var kind = plan.blocks().get(new TestArena.Pos(x, y, z));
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
		// Maps have their own machinery (Golden Gorge: command blocks that send players about, and monster spawners).
		rules.set(GameRules.COMMAND_BLOCKS_WORK, false, server);
		rules.set(GameRules.SPAWNER_BLOCKS_WORK, false, server);
		// Minecraft heals as fast as fists hurt; MatchRunner heals slowly instead.
		rules.set(GameRules.NATURAL_HEALTH_REGENERATION, false, server);
		rules.set(GameRules.LOCATOR_BAR, false, server);  // it shows everyone where everyone is
		rules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES, false, server);
		setBorder(arena.openSize());
	}

	/** The border round where the match is played, from its start. */
	void matchBorder() {
		setBorder(arena.borderSize());
	}

	private void setBorder(double size) {
		var border = level.getWorldBorder();
		border.setCenter(origin.getX() + arena.borderX(), origin.getZ() + arena.borderZ());
		border.setSize(size);
		border.setWarningBlocks(0);
	}

	/** Closes the border to the last circle over {@code ticks}, hurting whoever it passes. */
	void closeBorder(int ticks) {
		var border = level.getWorldBorder();
		border.setSafeZone(0);
		border.setDamagePerBlock(1);
		border.setWarningBlocks(5);
		border.lerpSizeBetween(arena.borderSize(), arena.lastCircle(), ticks, level.getGameTime());
	}

	/** Fresh loot in every chest, in random slots; what was left is replaced. */
	void fillChests(Random random) {
		for (var chest : arena.chests()) {
			if (!(level.getBlockEntity(at(chest.pos())) instanceof BaseContainerBlockEntity box)) {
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
		for (var chest : arena.chests()) if (level.getBlockEntity(at(chest.pos())) instanceof BaseContainerBlockEntity box) box.clearContent();
	}

	void clearDrops() {
		for (var drop : level.getEntitiesOfClass(ItemEntity.class, bounds())) drop.discard();
	}

	public BlockPos at(TestArena.Pos p) {
		return origin.offset(p.x(), p.y(), p.z());
	}

	private AABB bounds() {
		var from = at(arena.from());
		var to = at(arena.to());
		return new AABB(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ());
	}

	boolean contains(net.minecraft.world.level.Level in, BlockPos pos) {
		return in == level && bounds().contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
	}

	void send(ServerPlayer player, TestArena.Spot spot) {
		player.teleportTo(level, origin.getX() + spot.x() + 0.5, origin.getY() + spot.y(), origin.getZ() + spot.z() + 0.5, Set.of(), spot.yaw(), 0, true);
		player.setDeltaMovement(0, 0, 0);
		player.resetFallDistance();
	}

	/** Whether the player is where the match is played (the lobby may not be). */
	boolean inBorder(ServerPlayer player) {
		double half = arena.borderSize() / 2;
		return player.level() == level && Math.abs(player.getX() - origin.getX() - arena.borderX()) <= half && Math.abs(player.getZ() - origin.getZ() - arena.borderZ()) <= half;
	}

	/** Blocks (flat) between the player and a spot. */
	double strayed(ServerPlayer player, TestArena.Spot spot) {
		return Math.hypot(player.getX() - (origin.getX() + spot.x() + 0.5), player.getZ() - (origin.getZ() + spot.z() + 0.5));
	}
}
