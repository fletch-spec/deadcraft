package dev.deadcraft.server;

import dev.deadcraft.server.match.City;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The city going up, a slice every tick so nobody notices: a million blocks and more, in 460 chunks that mostly have to be made first. Those load by
 * themselves; none is waited for. One at a time, and only one city.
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
	private int asked, looked, chunk, column, ticks;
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
		if (held != arena) release();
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
		return (looked + chunk * 2) * 100 / (chunks.size() * 3);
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
				arena.column(city, states, chunks.get(chunk).getMinBlockX() + (column & 15), chunks.get(chunk).getMinBlockZ() + (column >> 4));
				if (++column < 256) continue;
				column = 0;
				chunk++;
			}
		}
		long took = System.nanoTime() - start;
		longest = Math.max(longest, took);
		spent += took;
		if (looked == chunks.size() && (city == null || chunk == chunks.size())) {
			if (city != null) DhgServer.LOG.info("Deadcraft: the city took {} ms, {} ticks; at most {} ms of one, {} ms in all", (System.nanoTime() - began) / 1_000_000, ticks, longest / 1_000_000, spent / 1_000_000);
			end(null);
		} else if (ticks % 20 == 0) {
			var said = Component.literal(said()).withStyle(ChatFormatting.GRAY);
			for (var player : level.getServer().getPlayerList().getPlayers()) player.sendOverlayMessage(said);
		}
	}

	private void end(String problem) {
		now = null;
		if (problem != null) DhgServer.LOG.warn("Deadcraft: {}", problem);
		done.accept(problem);
	}
}
