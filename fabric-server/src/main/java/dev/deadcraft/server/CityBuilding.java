package dev.deadcraft.server;

import dev.deadcraft.server.match.City;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The city going up, a slice every tick so nobody notices: a million blocks and more, in 460 chunks that mostly have to be made first. Those load by
 * themselves; none is waited for. Its light comes last and all at once: Minecraft's own way, a check for every block, takes many minutes for so much.
 * One at a time, and only one city.
 */
final class CityBuilding {
	/** Of each tick, nanoseconds: a tick has 50 ms, and the rest of the server wants some. */
	private static final long SLICE = 22_000_000;
	/** Chunks asked for ahead of the one being filled. */
	private static final int AHEAD = 40;
	/** Holds chunks in memory without anything in them moving, and isn't saved. */
	private static final TicketType HOLD = new TicketType(0, TicketType.FLAG_LOADING);

	private static CityBuilding now;
	/** The city's plan is being drawn: about a second, on another thread. */
	private static boolean drawing;
	/** The city whose chunks are held. */
	private static ArenaWorld held;

	private final ArenaWorld arena;
	/** Null when it stands already, and only has to be loaded. */
	private final City city;
	private final Consumer<String> done;
	private final List<ChunkPos> chunks;
	private final ArenaWorld.States states = new ArenaWorld.States();
	private final long began = System.nanoTime();
	private int asked, looked, chunk, column, darkened, lit, shown, ticks;
	private CompletableFuture<?> dark, light;
	private long longest, spent;

	private CityBuilding(ArenaWorld arena, City city, Consumer<String> done) {
		this.arena = arena;
		this.city = city;
		this.done = done;
		chunks = chunks(arena);
	}

	/** Draws the city's plan and hands it over, unless another map has been chosen by then. */
	static void draw(MinecraftServer server, Consumer<City> then) {
		drawing = true;
		CompletableFuture.supplyAsync(City::new).thenAcceptAsync(city -> {
			if (drawing) then.accept(city);
			drawing = false;
		}, server).exceptionally(e -> {
			drawing = false;
			DhgServer.LOG.error("Deadcraft: the city's plan failed", e);
			return null;
		});
	}

	/** Starts, or starts again. {@code done} hears what went wrong, or null, when it's over. */
	static void begin(ArenaWorld arena, City city, Consumer<String> done) {
		if (held != null && !held.origin().equals(arena.origin())) release();
		held = arena;
		now = new CityBuilding(arena, city, done);
	}

	static boolean on() {
		return drawing || now != null;
	}

	/** How far it is, for whoever wants to play; null when it's done. */
	static String progress() {
		return now != null ? now.said() : drawing ? "The city is being drawn." : null;
	}

	private String said() {
		return city == null ? "The city is being loaded." : "The city is still being built: " + percent() + "%.";
	}

	private int percent() {
		// Looking whether there's room is quick once a chunk is there, so making the chunks counts for a third.
		return Math.min(99, (looked + chunk * 2) * 100 / (chunks.size() * 3));
	}

	static void clear() {
		now = null;
		held = null;
		drawing = false;
	}

	/** Lets go of its chunks, when another map is played on. */
	static void release() {
		drawing = false;
		if (held == null) return;
		var source = held.level().getChunkSource();
		for (var c : chunks(held)) source.removeTicketWithRadius(HOLD, c, 0);
		clear();
	}

	private static List<ChunkPos> chunks(ArenaWorld arena) {
		BlockPos from = arena.at(arena.layout().from()), to = arena.at(arena.layout().to());
		var all = new ArrayList<ChunkPos>();
		for (int z = from.getZ() >> 4; z <= to.getZ() - 1 >> 4; z++) for (int x = from.getX() >> 4; x <= to.getX() - 1 >> 4; x++) all.add(new ChunkPos(x, z));
		return all;
	}

	static void tick() {
		if (now != null) now.step();
	}

	private void step() {
		long start = System.nanoTime();
		ticks++;
		var level = arena.level();
		var source = level.getChunkSource();
		for (; asked < chunks.size() && asked < looked + AHEAD; asked++) source.addTicketWithRadius(HOLD, chunks.get(asked), 0);
		// First all of it is looked at: nothing goes up where something stands.
		for (; looked < asked && System.nanoTime() - start < SLICE; looked++) {
			var c = source.getChunkNow(chunks.get(looked).x(), chunks.get(looked).z());
			if (c == null) break;
			if (city == null || arena.standsHere()) continue;
			for (int x = 0; x < 16; x += 3) for (int z = 0; z < 16; z += 3) if (c.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) >= arena.at(arena.layout().from()).getY()) {
				var at = c.getPos().getBlockAt(x, c.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
				end("Something stands where the city would go, at " + at.toShortString() + ". Pick another map with /dhg map.");
				return;
			}
		}
		if (looked == chunks.size() && city != null) {
			if (chunk == 0 && column == 0) arena.startedCity();
			while (chunk < chunks.size() && System.nanoTime() - start < SLICE) {
				fill(source.getChunkNow(chunks.get(chunk).x(), chunks.get(chunk).z()), column & 15, column >> 4);
				if (++column < 256) continue;
				column = 0;
				chunk++;
			}
			if (chunk == chunks.size()) shine(level, start);
			if (light != null && light.isDone()) show(level, start);
		}
		long took = System.nanoTime() - start;
		longest = Math.max(longest, took);
		spent += took;
		if (looked == chunks.size() && (city == null || shown == chunks.size())) {
			if (city != null) DhgServer.LOG.info("Deadcraft: the city took {} ms, {} ticks; at most {} ms of one, {} ms in all", (System.nanoTime() - began) / 1_000_000, ticks, longest / 1_000_000, spent / 1_000_000);
			end(null);
		} else if (ticks % 20 == 0) {
			var said = Component.literal(said()).withStyle(ChatFormatting.GRAY);
			for (var player : level.getServer().getPlayerList().getPlayers()) player.sendOverlayMessage(said);
		}
	}

	/** One column of a chunk, into its sections as they are: nobody has to hear of each block, and nothing next to it changes. */
	private void fill(LevelChunk to, int cx, int cz) {
		var from = arena.layout().from();
		var end = arena.layout().to();
		int wx = to.getPos().getBlockX(cx), wz = to.getPos().getBlockZ(cz), x = wx - arena.origin().getX(), z = wz - arena.origin().getZ();
		if (x < from.x() || x >= end.x() || z < from.z() || z >= end.z()) return;
		for (int y = from.y(); y < end.y(); y++) {
			int wy = arena.origin().getY() + y;
			var section = to.getSection(to.getSectionIndex(wy));
			var now = section.getBlockState(cx, wy & 15, cz);
			var next = states.of(city.block(x, y, z));
			if (now == next) continue;
			if (more(now) || more(next)) arena.level().setBlock(new BlockPos(wx, wy, wz), next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			else section.setBlockState(cx, wy & 15, cz, next, false);
		}
	}

	/** Whether Minecraft keeps more about it than the block. */
	private static boolean more(BlockState state) {
		return state.hasBlockEntity() || PoiTypes.hasPoi(state);
	}

	/** All its light, made afresh as for a new chunk: first every chunk goes dark, then each one's sky and lamps shine, so none shines into one that isn't there yet. */
	private void shine(ServerLevel level, long start) {
		var engine = level.getChunkSource().getLightEngine();
		int low = SectionPos.blockToSectionCoord(arena.at(arena.layout().from()).getY()) - 1, high = SectionPos.blockToSectionCoord(arena.at(arena.layout().to()).getY()) + 1;
		for (; darkened < chunks.size() && System.nanoTime() - start < SLICE; darkened++) {
			var pos = chunks.get(darkened);
			var c = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			Heightmap.primeHeightmaps(c, EnumSet.of(Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES));
			c.initializeLightSources();
			c.markUnsaved();
			for (int y = low; y <= high; y++) {
				var at = SectionPos.of(pos, y);
				if (y >= level.getMinSectionY() && y <= level.getMaxSectionY()) engine.updateSectionStatus(at, c.getSection(c.getSectionIndexFromSectionY(y)).hasOnlyAir());
				for (var layer : LightLayer.values()) engine.queueSectionData(layer, at, new DataLayer());
			}
		}
		if (darkened < chunks.size()) return;
		// Darkness only comes over a chunk at the end of a round of the light's own thread: whatever shone in the same round would be gone again.
		if (dark == null) dark = settled(engine);
		if (!dark.isDone()) return;
		for (; lit < chunks.size() && System.nanoTime() - start < SLICE; lit++) engine.propagateLightSources(chunks.get(lit));
		if (lit == chunks.size() && light == null) light = settled(engine);
	}

	/** Done when all that's been asked of the light so far is. */
	private CompletableFuture<?> settled(ThreadedLevelLightEngine engine) {
		return CompletableFuture.allOf(chunks.stream().map(c -> engine.waitForPendingTasks(c.x(), c.z())).toArray(CompletableFuture[]::new));
	}

	/** Whoever was near while it went up gets it whole. */
	private void show(ServerLevel level, long start) {
		var source = level.getChunkSource();
		for (; shown < chunks.size() && System.nanoTime() - start < SLICE; shown++) {
			var pos = chunks.get(shown);
			for (var player : source.chunkMap.getPlayers(pos, false))
				player.connection.send(new ClientboundLevelChunkWithLightPacket(source.getChunkNow(pos.x(), pos.z()), source.getLightEngine(), null, null));
		}
	}

	private void end(String problem) {
		now = null;
		if (problem != null) {
			DhgServer.LOG.warn("Deadcraft: {}", problem);
			release();
		}
		done.accept(problem);
	}
}
