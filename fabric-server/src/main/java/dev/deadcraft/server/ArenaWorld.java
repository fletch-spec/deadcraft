package dev.deadcraft.server;

import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.City;
import dev.deadcraft.server.match.Islands;
import dev.deadcraft.server.match.Layout;
import dev.deadcraft.server.match.Loot;
import dev.deadcraft.server.match.MapPicture;
import dev.deadcraft.server.match.Plan;
import dev.deadcraft.server.match.TestArena;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * The arena as it stands in the overworld: the test arena, where a small file in the world folder says it was built,
 * or a match world, with {@link Layout#FILE} in its folder: the city, the islands, or the map it came with. Without either file this mod leaves the world and its
 * players alone.
 */
public final class ArenaWorld {
	private static final String FILE = "deadcraft-arena.properties", ISLANDS_FILE = "deadcraft-islands.properties", CITY_FILE = "deadcraft-city.properties";
	/** Clouds are at 192: these hang just above them. */
	private static final int ISLANDS_AWAY = 4096, ISLANDS_Y = 214, ISLANDS_TRIES = 4;
	/** As far away again as the islands are from everything. */
	private static final BlockPos CITY = new BlockPos(ISLANDS_AWAY, ISLANDS_Y, ISLANDS_AWAY);

	private final ServerLevel level;
	private final BlockPos origin;
	private final Layout arena;
	private final boolean built;
	/** What it was built from, until its picture is asked for; null for a map someone else built. */
	private Plan plan;
	private CompletableFuture<Payloads.Ground> ground;
	/** The city, when some of it is there already: what stands where it goes is its own. */
	private boolean stands;

	private ArenaWorld(ServerLevel level, BlockPos origin, Layout arena, Plan plan) {
		this.plan = plan;
		built = plan != null;
		this.level = level;
		this.origin = origin;
		this.arena = arena;
	}

	public Layout layout() {
		return arena;
	}

	/** Built by us from code, not a map: chests stand wherever something should. */
	boolean isBuilt() {
		return built;
	}

	boolean isTestArena() {
		return arena.name().equals(TestArena.NAME);
	}

	/** Whether they've fallen off the map. */
	boolean fallenOff(ServerPlayer player) {
		var below = arena.extras().fallBelow();
		return below != null && player.level() == level && player.getY() < origin.getY() + below;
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

	/** The map chosen last. With none chosen: the city in a match world, the test arena where that was built, and otherwise null. */
	static ArenaWorld load(MinecraftServer server) {
		var islands = read(server.getWorldPath(LevelResource.ROOT).resolve(ISLANDS_FILE));
		var city = read(server.getWorldPath(LevelResource.ROOT).resolve(CITY_FILE));
		if (chosen(city) || city == null && islands == null && isMatchWorld(server)) {
			var world = city(server);
			if (world != null) return world;
		}
		return chosen(islands) ? islands(server, islands) : own(server);
	}

	private static boolean chosen(Properties p) {
		return p != null && "true".equals(p.getProperty("chosen"));
	}

	/**
	 * The city, to wait in at once while the rest goes up ({@link CityBuilding}): its lobby is finished when this returns. For when the world opens;
	 * that takes a second or two. Null if it isn't there yet and something else is.
	 */
	private static ArenaWorld city(MinecraftServer server) {
		var city = new City();
		var world = cityAt(server, city);
		boolean finished = world.standing();
		if (!world.stands && !world.untouched() && world.highest() >= world.at(world.arena.from()).getY()) {
			DhgServer.LOG.warn("Deadcraft: something stands where the city would go, at {}: this world keeps its own map", world.origin.toShortString());
			return null;
		}
		if (!finished) {
			var states = new States();
			// The lobby is all there is north of the border.
			int edge = (int) (world.arena.borderZ() - world.arena.borderSize() / 2);
			TestArena.Pos from = world.arena.from();
			world.stands = true;
			world.startedCity();
			for (int x = -16; x < 16; x++) for (int z = from.z(); z < edge; z++) world.column(city, states, world.origin.getX() + x, world.origin.getZ() + z);
		}
		CityBuilding.begin(world, finished ? null : city, problem -> {
			if (!finished && problem == null) world.finishedCity();
		});
		return world;
	}

	/**
	 * Builds the city if it isn't there, or loads it, while the game goes on where it is; {@code done} gets it, or why not. It's the map from then on.
	 */
	static void city(MinecraftServer server, java.util.function.BiConsumer<ArenaWorld, String> done) {
		CityBuilding.draw(server, city -> {
			var world = cityAt(server, city);
			CityBuilding.begin(world, world.standing() ? null : city, problem -> {
				if (problem == null) world.finishedCity();
				done.accept(world, problem);
			});
		});
	}

	private static ArenaWorld cityAt(MinecraftServer server, City city) {
		var p = read(server.getWorldPath(LevelResource.ROOT).resolve(CITY_FILE));
		var world = new ArenaWorld(server.overworld(), p == null ? CITY : origin(p), city.layout(), city);
		world.stands = p != null;
		return world;
	}

	/** Whether this version of it is all there. */
	private boolean standing() {
		var file = folder().resolve(CITY_FILE);
		var p = read(file);
		return p != null && (file.equals(unsaved) || ("" + City.VERSION).equals(p.getProperty("version")));
	}

	/** Whether nobody has ever been where it goes: Minecraft has no file of its own for any of it. */
	private boolean untouched() {
		var regions = net.minecraft.world.level.dimension.DimensionType.getStorageFolder(level.dimension(), folder()).resolve("region");
		BlockPos from = at(arena.from()), to = at(arena.to());
		for (int x = from.getX() >> 9; x <= to.getX() >> 9; x++) for (int z = from.getZ() >> 9; z <= to.getZ() >> 9; z++)
			if (Files.exists(regions.resolve("r." + x + "." + z + ".mca"))) return false;
		return true;
	}

	boolean standsHere() {
		return stands;
	}

	/** Notes where it is before the first block, so a server that stops halfway goes on with it. */
	void startedCity() {
		var p = read(folder().resolve(CITY_FILE));
		write(folder().resolve(CITY_FILE), origin, Map.of("version", "0", "chosen", p == null ? "" + isMatchWorld(level.getServer()) : p.getProperty("chosen", "false")));
	}

	/** The file of a city that stands, but only in memory: Minecraft hasn't saved it yet. */
	private static Path unsaved;

	/** It's the map now, and counts as standing from the next time the world is saved: a server that crashes before that builds it again. */
	private void finishedCity() {
		var file = folder().resolve(CITY_FILE);
		boolean stood = standing() && !file.equals(unsaved);
		write(file, origin, Map.of("version", stood ? "" + City.VERSION : "0", "chosen", "true"));
		if (!stood) unsaved = file;
	}

	/** The world has just been saved, all of it. */
	static void saved() {
		var p = unsaved == null ? null : read(unsaved);
		if (p != null) write(unsaved, origin(p), Map.of("version", "" + City.VERSION, "chosen", p.getProperty("chosen", "false")));
		unsaved = null;
	}

	static void stopped() {
		unsaved = null;
	}

	boolean isCity() {
		return arena.name().equals(City.NAME);
	}

	/** Made for matches by Setup. */
	static boolean isMatchWorld(MinecraftServer server) {
		return Files.exists(server.getWorldPath(LevelResource.ROOT).resolve(Layout.FILE));
	}

	/** The map this world came with, or its test arena, or null. */
	static ArenaWorld own(MinecraftServer server) {
		Path map = server.getWorldPath(LevelResource.ROOT).resolve(Layout.FILE);
		if (Files.exists(map)) {
			try {
				return new ArenaWorld(server.overworld(), BlockPos.ZERO, newest(Layout.read(Files.readString(map))), null);
			} catch (IOException | IllegalArgumentException e) {
				DhgServer.LOG.error("Deadcraft: can't use {}: {}", map, e.getMessage());
				return null;
			}
		}
		var p = read(file(server));
		if (p == null) return null;
		var plan = new TestArena();
		return new ArenaWorld(server.overworld(), origin(p), plan.layout(), plan);
	}

	/** An arena's file, with a place in it; or null. */
	private static Properties read(Path file) {
		if (!Files.exists(file)) return null;
		var p = new Properties();
		try (var in = Files.newBufferedReader(file)) {
			p.load(in);
			origin(p);
			return p;
		} catch (IOException | NumberFormatException e) {
			DhgServer.LOG.error("Deadcraft: can't read {}; build the arena again", file, e);
			return null;
		}
	}

	private static BlockPos origin(Properties p) {
		return new BlockPos(Integer.parseInt(p.getProperty("x")), Integer.parseInt(p.getProperty("y")), Integer.parseInt(p.getProperty("z")));
	}

	private static void write(Path file, BlockPos origin, Map<String, String> more) {
		var p = new Properties();
		p.setProperty("x", "" + origin.getX());
		p.setProperty("y", "" + origin.getY());
		p.setProperty("z", "" + origin.getZ());
		p.putAll(more);
		try (var out = Files.newBufferedWriter(file)) {
			p.store(out, "Deadcraft Hunger Games: the arena in this world");
		} catch (IOException e) {
			DhgServer.LOG.error("Deadcraft: couldn't save where the arena is; it will be forgotten on restart", e);
		}
	}

	private static ArenaWorld islands(MinecraftServer server, Properties p) {
		var origin = origin(p);
		var plan = new Islands();
		var world = new ArenaWorld(server.overworld(), origin, plan.layout(), plan);
		// A newer version of them, in the same place.
		if (!("" + Islands.VERSION).equals(p.getProperty("version"))) {
			world.put(plan);
			write(server.getWorldPath(LevelResource.ROOT).resolve(ISLANDS_FILE), origin, Map.of("version", "" + Islands.VERSION, "chosen", p.getProperty("chosen", "false")));
		}
		return world;
	}

	/** The islands: those built here before, or new ones, far from everything and above the clouds. They're the map from now on. */
	static ArenaWorld islands(MinecraftServer server) throws CantBuild {
		Path file = server.getWorldPath(LevelResource.ROOT).resolve(ISLANDS_FILE);
		var p = read(file);
		ArenaWorld world = p == null ? null : islands(server, p);
		if (world == null) {
			var plan = new Islands();
			for (int i = 1; i <= ISLANDS_TRIES && world == null; i++) {
				var there = new ArenaWorld(server.overworld(), new BlockPos(ISLANDS_AWAY * i, ISLANDS_Y, 0), plan.layout(), plan);
				if (there.highest() < there.at(there.arena.from()).getY()) world = there;
			}
			if (world == null) throw new CantBuild("There's no room for the islands in this world.");
			world.put(plan);
		}
		write(file, world.origin, Map.of("version", "" + Islands.VERSION, "chosen", "true"));
		forget(server, CITY_FILE);
		return world;
	}

	/** Any plan of ours, built there at once and not remembered: for tests. */
	static ArenaWorld built(MinecraftServer server, BlockPos origin, Plan plan) {
		var world = new ArenaWorld(server.overworld(), origin, plan.layout(), plan);
		world.put(plan);
		return world;
	}

	/** Goes back to {@link #own} from the next time the world opens. */
	static void chooseOwn(MinecraftServer server) {
		forget(server, ISLANDS_FILE);
		forget(server, CITY_FILE);
	}

	private static void forget(MinecraftServer server, String map) {
		Path file = server.getWorldPath(LevelResource.ROOT).resolve(map);
		var p = read(file);
		if (p != null) write(file, origin(p), Map.of("version", p.getProperty("version", "0"), "chosen", "false"));
	}

	/** The highest ground in its box. */
	private int highest() {
		var from = at(arena.from());
		var to = at(arena.to());
		int top = level.getMinY();
		for (int cx = from.getX() >> 4; cx <= to.getX() >> 4; cx++) for (int cz = from.getZ() >> 4; cz <= to.getZ() >> 4; cz++) {
			level.getChunk(cx, cz);
			for (int x = 0; x < 16; x += 3) for (int z = 0; z < 16; z += 3)
				top = Math.max(top, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, (cx << 4) + x, (cz << 4) + z));
		}
		return top;
	}

	/** Its blocks, and air wherever it has none. */
	private void put(Plan plan) {
		var states = new States();
		TestArena.Pos from = arena.from(), to = arena.to();
		for (int x = from.x(); x < to.x(); x++) for (int z = from.z(); z < to.z(); z++) column(plan, states, origin.getX() + x, origin.getZ() + z);
	}

	/** It from above, for players' small map: drawn once, on another thread. An empty one if we don't know its blocks. */
	CompletableFuture<Payloads.Ground> ground() {
		if (ground != null) return ground;
		if (plan == null) return ground = CompletableFuture.completedFuture(Payloads.Ground.NONE);
		var from = plan;
		plan = null;
		return ground = CompletableFuture.supplyAsync(() -> {
			var states = new States();
			var colours = new HashMap<String, Integer>();
			var picture = new MapPicture(from, block -> colours.computeIfAbsent(block, b -> states.of(b).getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col));
			// Animals' places are small: their name is there only for whoever stands in one.
			var names = java.util.stream.Stream.concat(arena.places("district").stream(), arena.places("animal").stream().filter(p -> p.more().containsKey("name"))).map(p -> new Payloads.Named(p.more().get("name"), origin.getX() + p.at().x(), origin.getY() + p.at().y(), origin.getZ() + p.at().z(), (int) p.number("radius", p.kind().equals("animal") ? 10 : 40))).toList();
			return new Payloads.Ground(origin.getX() + picture.x0, origin.getZ() + picture.z0, picture.wide, picture.deep, picture.colours, names);
		}).exceptionally(e -> {
			DhgServer.LOG.error("Deadcraft: no small map", e);
			return Payloads.Ground.NONE;
		});
	}

	/** One column of it, at that place in the world; nothing if it's outside its box. */
	void column(Plan plan, States states, int wx, int wz) {
		TestArena.Pos from = arena.from(), to = arena.to();
		int x = wx - origin.getX(), z = wz - origin.getZ();
		if (x < from.x() || x >= to.x() || z < from.z() || z >= to.z()) return;
		var at = new BlockPos.MutableBlockPos();
		for (int y = from.y(); y < to.y(); y++) {
			var state = states.of(plan.block(x, y, z));
			at.setWithOffset(origin, x, y, z);
			if (level.getBlockState(at) == state) continue;
			level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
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
		var world = new ArenaWorld(level, origin, plan.layout(), plan);
		if (!force) {
			var at = new BlockPos.MutableBlockPos();
			for (int x = -TestArena.HALF; x < TestArena.HALF; x++) for (int z = -TestArena.HALF; z < TestArena.HALF; z++)
				for (int y = TestArena.BOTTOM; y < TestArena.TOP; y++)
					if (!level.getBlockState(at.setWithOffset(origin, x, y, z)).isAir())
						throw new CantBuild("There are already blocks there, such as at " + at.toShortString() + ". Pick an empty spot, or add 'force' to replace them.");
		}
		world.put(plan);
		write(file(server), origin, Map.of());
		return world;
	}

	/** One of the lobby's buttons to get ready with. */
	boolean isReadyButton(ServerLevel in, BlockPos at) {
		return built && in == level && level.getBlockState(at).is(Blocks.STONE_BUTTON);
	}

	/** What a plan's words mean, each read once. */
	static final class States {
		private final Map<String, BlockState> known = new HashMap<>();

		BlockState of(String block) {
			return block == null ? Blocks.AIR.defaultBlockState() : known.computeIfAbsent(block, b -> {
				try {
					return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, b, false).blockState();
				} catch (CommandSyntaxException e) {
					throw new IllegalArgumentException("no such block: " + b, e);
				}
			});
		}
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
		level.getWorldBorder().setWarningBlocks(5);
	}

	private void setBorder(double size) {
		var border = level.getWorldBorder();
		closing = null;
		border.setCenter(origin.getX() + arena.borderX(), origin.getZ() + arena.borderZ());
		border.setSize(size);
		border.setWarningBlocks(0);
		// A heart a second, however far outside: Minecraft's own grows with every block, and kills at once 20 blocks out.
		border.setSafeZone(0);
		border.setDamagePerBlock(0.02);
	}

	/** From where it is to there, both ends of the way: the middle and the size. */
	private record Closing(long from, int ticks, double x, double z, double toX, double toZ) {}

	private Closing closing;

	/** Closes the border from where it is to a square round there over {@code ticks}, hurting whoever it passes. Never back out over where it has been. */
	void closeBorder(double x, double z, double size, int ticks) {
		var border = level.getWorldBorder();
		double now = border.getSize(), room = Math.max(0, (now - size) / 2);
		closing = new Closing(level.getGameTime(), ticks, border.getCenterX(), border.getCenterZ(),
			Math.clamp(x, border.getCenterX() - room, border.getCenterX() + room), Math.clamp(z, border.getCenterZ() - room, border.getCenterZ() + room));
		border.lerpSizeBetween(now, Math.max(1, size), ticks, level.getGameTime());
	}

	/** Minecraft moves the border's sides, but not its middle. */
	void moveBorder() {
		if (closing == null || level.getGameTime() % 2 != 0) return;
		double t = Math.clamp((level.getGameTime() - closing.from) / (double) closing.ticks, 0, 1);
		level.getWorldBorder().setCenter(closing.x + (closing.toX - closing.x) * t, closing.z + (closing.toZ - closing.z) * t);
		if (t >= 1) closing = null;
	}

	/** Stops it where it is. */
	void stopBorder() {
		var border = level.getWorldBorder();
		closing = null;
		border.setSize(border.getSize());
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
		// Those of a city that's being built are new, and most of its chunks aren't there yet.
		if (isCity() && CityBuilding.on()) return;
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
