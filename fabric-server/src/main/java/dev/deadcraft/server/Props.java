package dev.deadcraft.server;

import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Clusters;
import dev.deadcraft.server.match.Loot;
import dev.deadcraft.server.match.Machine;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.TestArena.Chest;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Sinner's Sacrifice machines and golden statues, where the map has chests and barrels, and in the open. Nothing new for the world to hold: while
 * a match is on, each is an invisible barrier, with one of Minecraft's own interaction boxes round it to punch,
 * and our client draws the rest. Afterwards the chests are put back.
 */
final class Props {
	private static final double SAME_PLACE = 7;
	/** Of every so many places, one is a machine and the rest are statues. */
	private static final int MACHINE_EVERY = 2;
	/** The share of broken ones that come back halfway through. */
	private static final double COME_BACK = 0.3;
	/** More of them go in the open, up to so many, this far from any other. */
	private static final int IN_THE_OPEN = 40;
	/** In the city: so many, and more for each player. */
	private static final int SOME = 10, EACH = 6;
	private static final double APART = 16;
	private static final int PRACTICE_BACK = 5 * Match.SECOND;
	/** In the world's folder: the blocks to put back if the server is killed. */
	private static final String SWAPPED = "deadcraft-swapped.json";
	/** Boxes to hit exist only this near a player: as far as a bow is any use. */
	private static final double NEAR = 128;
	private static final int BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
	private static final float FULL_STRENGTH = 0.9f;

	/** Minecraft's interaction box, but never saved: a server that stops mid-match leaves none behind. */
	private static final class Box extends Interaction {
		final Prop prop;

		Box(Level level, Prop prop) {
			super(EntityTypes.INTERACTION, level);
			this.prop = prop;
			setWidth(prop.machine ? 1.5f : 1.2f);
			setHeight(prop.machine ? 2.3f : 1.8f);
			setPos(prop.at.getX() + 0.5, prop.at.getY(), prop.at.getZ() + 0.5);
		}

		/** Statues are for shooting at; machines want fists. */
		@Override
		public boolean canBeHitByProjectile() {
			return !prop.machine && !prop.broken;
		}

		@Override
		public boolean shouldBeSaved() {
			return false;
		}
	}

	private static final class Prop {
		final int id;
		final BlockPos at;
		final float yaw;
		final boolean machine;
		boolean broken;
		int brokenAt;
		Machine state = new Machine();
		Box box;

		Prop(int id, BlockPos at, float yaw, boolean machine) {
			this.id = id;
			this.at = at;
			this.yaw = yaw;
			this.machine = machine;
		}

		boolean practice() {
			return id >= Payloads.PRACTICE;
		}
	}

	/** {@code well}: the last hit was timed. {@code at}: its foot. */
	record Broken(boolean machine, boolean well, net.minecraft.world.phys.Vec3 at) {}

	private final ArenaWorld arena;
	private final Random random;
	private final List<Prop> props = new ArrayList<>();
	private final OpenGround openGround;
	/** What stood where our things are, while a match is on; and all the time, for those in the lobby. */
	private final Map<BlockPos, BlockState> chests = new LinkedHashMap<>(), practiceBlocks = new LinkedHashMap<>();
	private boolean changed;

	Props(ArenaWorld arena, Random random) {
		this.arena = arena;
		this.random = random;
		openGround = new OpenGround(arena, random);
	}

	/** Puts out the ones in the lobby, to try. */
	void practice() {
		int id = Payloads.PRACTICE;
		for (var p : arena.layout().extras().practice()) {
			var at = arena.at(p.at());
			practiceBlocks.put(at, arena.level().getBlockState(at));
			props.add(new Prop(id++, at, p.yaw(), p.machine()));
		}
		remember();
		practiceBlocks.keySet().forEach(at -> arena.level().setBlock(at, Blocks.BARRIER.defaultBlockState(), BLOCK_FLAGS));
		changed = true;
	}

	/** Swaps the chests for machines and statues: all of them, or no more than so many on a map with more to do, or everyone would have all they can carry in minutes. */
	void place(int players) {
		clear();
		int most = arena.layout().places("camp").isEmpty() ? Integer.MAX_VALUE : most(players);
		var level = arena.level();
		var groups = Clusters.of(arena.layout().chests(), SAME_PLACE);
		for (var group : groups) for (Chest chest : group) {
			var at = arena.at(chest.pos());
			var state = level.getBlockState(at);
			if (level.getBlockEntity(at) instanceof BaseContainerBlockEntity) chests.put(at, state);
		}
		remember();
		// Contents first, so nothing spills.
		arena.emptyChests();
		chests.keySet().forEach(at -> level.setBlock(at, Blocks.AIR.defaultBlockState(), BLOCK_FLAGS));
		Collections.shuffle(groups, random);
		int n = 0, machines = 0;
		for (var group : groups) {
			if (n >= most) break;
			var spots = group.stream().filter(c -> chests.containsKey(arena.at(c.pos()))).filter(c -> front(arena.at(c.pos())) != null).toList();
			if (spots.isEmpty()) continue;
			var spot = spots.stream().filter(c -> open(arena.at(c.pos()).above(2))).findFirst().orElse(spots.getFirst());
			var at = arena.at(spot.pos());
			// A machine is too tall for some places; the next one that fits makes up for it.
			boolean machine = open(at.above(2)) && (spot.kind() == Loot.ChestKind.CENTRE || machines * MACHINE_EVERY <= n);
			if (machine) machines++;
			props.add(new Prop(++n, at, front(at).toYRot(), machine));
			level.setBlock(at, Blocks.BARRIER.defaultBlockState(), BLOCK_FLAGS);
		}
		int inside = n;
		Collections.shuffle(openGround.found(), random);
		for (var at : openGround.found()) {
			if (n - inside >= IN_THE_OPEN || n >= most) break;
			if (!level.getBlockState(at).isAir() || props.stream().anyMatch(p -> p.at.distSqr(at) < APART * APART)) continue;
			var side = front(at);
			if (side == null) continue;
			boolean machine = open(at.above(2)) && machines * MACHINE_EVERY <= n;
			if (machine) machines++;
			chests.put(at, level.getBlockState(at));
			props.add(new Prop(++n, at, side.toYRot(), machine));
			level.setBlock(at, Blocks.BARRIER.defaultBlockState(), BLOCK_FLAGS);
		}
		remember();
		changed = true;
		DhgServer.LOG.info("Deadcraft: {} machines, {} statues, {} of them in the open", machines, n - machines, n - inside);
	}

	static int most(int players) {
		return SOME + EACH * players;
	}

	/** The side to face: one a player can stand at, the chest's own if possible. Null if it doesn't fit here. */
	private Direction front(BlockPos at) {
		if (!floor(at) || !open(at.above())) return null;
		var own = facing(chests.get(at));
		for (var side : List.of(own, own.getClockWise(), own.getCounterClockWise(), own.getOpposite())) {
			var stand = at.relative(side);
			if (floor(stand) && open(stand) && open(stand.above())) return side;
		}
		return null;
	}

	/** The way a chest or barrel faces, if that's to a side; else any way. */
	private Direction facing(BlockState state) {
		if (state != null) for (var property : state.getProperties())
			if (state.getValue(property) instanceof Direction way && way.getAxis().isHorizontal()) return way;
		return Direction.Plane.HORIZONTAL.getRandomDirection(arena.level().getRandom());
	}

	private boolean floor(BlockPos at) {
		return arena.level().getBlockState(at.below()).isFaceSturdy(arena.level(), at.below(), Direction.UP);
	}

	private boolean open(BlockPos at) {
		return arena.level().getBlockState(at).getCollisionShape(arena.level(), at).isEmpty();
	}

	/** Puts the chests back; those in the lobby stay. */
	void clear() {
		props.removeIf(p -> {
			if (!p.practice()) unbox(p);
			return !p.practice();
		});
		chests.forEach((at, state) -> arena.level().setBlock(at, state, BLOCK_FLAGS));
		chests.clear();
		remember();
		changed = true;
	}

	/** Everything back as it was. */
	void close() {
		clear();
		props.forEach(Props::unbox);
		props.clear();
		practiceBlocks.forEach((at, state) -> arena.level().setBlock(at, state, BLOCK_FLAGS));
		practiceBlocks.clear();
		remember();
	}

	/** Notes the blocks to put back, before they're swapped. */
	private void remember() {
		var file = arena.folder().resolve(SWAPPED);
		var list = new JsonArray();
		for (var blocks : List.of(chests, practiceBlocks)) blocks.forEach((at, state) -> {
			var o = new JsonObject();
			o.addProperty("at", at.asLong());
			o.add("block", BlockState.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow());
			list.add(o);
		});
		try {
			if (list.isEmpty()) Files.deleteIfExists(file);
			else Files.writeString(file, list.toString());
		} catch (IOException e) {
			DhgServer.LOG.warn("Deadcraft: can't write {}: {}", file, e.getMessage());
		}
	}

	/** A server that was killed mid-match left barriers where chests were. */
	static void repair(ArenaWorld arena) {
		Path file = arena.folder().resolve(SWAPPED);
		if (Files.exists(file)) {
			try {
				for (var e : JsonParser.parseString(Files.readString(file)).getAsJsonArray()) {
					var at = BlockPos.of(e.getAsJsonObject().get("at").getAsLong());
					var now = arena.level().getBlockState(at);
					if (now.is(Blocks.BARRIER) || now.isAir())
						arena.level().setBlock(at, BlockState.CODEC.parse(JsonOps.INSTANCE, e.getAsJsonObject().get("block")).getOrThrow(), BLOCK_FLAGS);
				}
				Files.delete(file);
			} catch (IOException | RuntimeException e) {
				DhgServer.LOG.warn("Deadcraft: can't put back the blocks in {}", file, e);
			}
		}
		if (arena.isCity() && CityBuilding.on()) return;
		for (Chest chest : arena.layout().chests()) {
			var at = arena.at(chest.pos());
			if (arena.level().getBlockState(at).is(Blocks.BARRIER)) arena.level().setBlock(at, Blocks.CHEST.defaultBlockState(), BLOCK_FLAGS);
		}
	}

	/** Some of the broken ones come back; how many. */
	int comeBack() {
		var broken = new ArrayList<>(props.stream().filter(p -> p.broken && !p.practice()).toList());
		Collections.shuffle(broken, random);
		int n = (int) Math.ceil(broken.size() * COME_BACK);
		broken.subList(0, n).forEach(this::mend);
		return n;
	}

	private void mend(Prop prop) {
		prop.broken = false;
		prop.state = new Machine();
		arena.level().setBlock(prop.at, Blocks.BARRIER.defaultBlockState(), BLOCK_FLAGS);
		changed = true;
	}

	private static void unbox(Prop prop) {
		if (prop.box != null) prop.box.discard();
		prop.box = null;
	}

	/** {@code idle}: no match is on. */
	void tick(List<ServerPlayer> players, int now, boolean idle) {
		var level = arena.level();
		if (idle) openGround.tick(now);
		for (Prop prop : props) if (prop.practice() && prop.broken && now - prop.brokenAt >= PRACTICE_BACK) mend(prop);
		if (now % 10 == 0) {
			for (Prop prop : props) {
				boolean near = !prop.broken && players.stream().anyMatch(p -> !p.isSpectator() && p.distanceToSqr(prop.at.getX(), prop.at.getY(), prop.at.getZ()) < NEAR * NEAR);
				if (!near) unbox(prop);
				else if (prop.box == null || prop.box.isRemoved()) {
					prop.box = new Box(level, prop);
					level.addFreshEntity(prop.box);
				}
			}
		}
		if (changed) {
			changed = false;
			var news = news(now);
			for (var player : players) if (HeroNews.listening(player)) ServerPlayNetworking.send(player, news);
		}
	}

	void tell(ServerPlayer player, int now) {
		if (HeroNews.listening(player)) ServerPlayNetworking.send(player, news(now));
	}

	private Payloads.Props news(int now) {
		return new Payloads.Props(props.stream().map(p -> new Payloads.Prop(p.id, p.machine, p.at, p.yaw, p.broken, p.state.hits(),
			p.state.sweeping() ? now - p.state.sweepStart() : -1, p.state.sweep(), p.state.windowStart(), p.state.window())).toList());
	}

	static boolean isProp(Entity entity) {
		return entity instanceof Box;
	}

	static boolean isPractice(Entity entity) {
		return ((Box) entity).prop.practice();
	}

	static boolean isMachine(Entity entity) {
		return ((Box) entity).prop.machine;
	}

	/** Someone punched a machine or a statue. Returns what broke, or null. */
	Broken hit(ServerPlayer player, Entity entity, int now) {
		var prop = ((Box) entity).prop;
		boolean strong = player.getAttackStrengthScale(0.5f) >= FULL_STRENGTH;
		player.resetAttackStrengthTicker();
		if (prop.broken || !props.contains(prop)) return null;
		if (!prop.machine) return broken(prop, false, now);
		if (!strong) {
			sound(prop, SoundEvents.ANVIL_LAND, 0.15f, 1.9f);
			return null;
		}
		int late = Math.clamp(player.connection.latency(), 0, 250) / 50;
		boolean timed = prop.state.sweeping();
		var result = prop.state.hit(now, late, random);
		if (result == Machine.Result.TOO_SOON) return null;
		changed = true;
		if (result == Machine.Result.HIT) {
			sound(prop, SoundEvents.ANVIL_LAND, 0.5f, 0.8f + 0.2f * prop.state.hits());
			return null;
		}
		boolean well = result == Machine.Result.BROKEN_WELL;
		if (timed && !prop.practice()) MatchLog.add("machine", "player", player.getScoreboardName(), "timed_well", well, "fast", prop.state.sweep() < 3 * Match.SECOND, "ping", player.connection.latency());
		return broken(prop, well, now);
	}

	/** Something shot or thrown hit a statue. Returns what broke, or null. */
	Broken shot(Entity entity, int now) {
		var prop = ((Box) entity).prop;
		return prop.machine || prop.broken || !props.contains(prop) ? null : broken(prop, false, now);
	}

	private Broken broken(Prop prop, boolean well, int now) {
		changed = true;
		prop.broken = true;
		prop.brokenAt = now;
		unbox(prop);
		var level = arena.level();
		level.setBlock(prop.at, Blocks.AIR.defaultBlockState(), BLOCK_FLAGS);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, (prop.machine ? Blocks.OAK_PLANKS : Blocks.GOLD_BLOCK).defaultBlockState()),
			prop.at.getX() + 0.5, prop.at.getY() + 1, prop.at.getZ() + 0.5, 60, 0.4, 0.7, 0.4, 0.1);
		sound(prop, prop.machine ? SoundEvents.TOTEM_USE : SoundEvents.DECORATED_POT_SHATTER, 0.8f, 1);
		if (well) sound(prop, SoundEvents.PLAYER_LEVELUP, 1, 1.2f);
		return new Broken(prop.machine, well, net.minecraft.world.phys.Vec3.atBottomCenterOf(prop.at));
	}

	private void sound(Prop prop, SoundEvent sound, float volume, float pitch) {
		arena.level().playSound(null, prop.at.getX() + 0.5, prop.at.getY() + 1, prop.at.getZ() + 0.5, sound, SoundSource.BLOCKS, volume, pitch);
	}

	/** For tests: the box round the nearest unbroken one of a kind, or null. */
	Entity box(boolean machine) {
		return props.stream().filter(p -> p.machine == machine && !p.practice() && p.box != null).map(p -> (Entity) p.box).findFirst().orElse(null);
	}

	/** One that isn't broken: where its foot is, and where to stand to be in front of it. */
	record Stands(int id, Vec3 at, Vec3 front, boolean machine, Machine state) {}

	/** All those a match has now. */
	List<Stands> all() {
		var all = new ArrayList<Stands>();
		for (var p : props) if (!p.broken && !p.practice()) {
			var at = Vec3.atBottomCenterOf(p.at);
			double a = Math.toRadians(p.yaw);
			all.add(new Stands(p.id, at, at.add(Math.round(-Math.sin(a)), 0, Math.round(Math.cos(a))), p.machine, p.state));
		}
		return all;
	}

	int standing() {
		return (int) props.stream().filter(p -> !p.broken && !p.practice()).count();
	}
}
