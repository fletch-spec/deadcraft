package dev.deadcraft.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.TestArena.Pos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * What there is to do on a map besides fighting one another, from "Go!" to the end of the match: {@link Camps}, {@link Bosses} in their
 * {@link Stages} with their {@link Followers}, the {@link Urn}, {@link Crates}, {@link Pickups} and {@link Animals}, wherever the map's {@link dev.deadcraft.server.match.Layout} says. A map without such places has none.
 *
 * <p>All of it is entities that are never saved, and no block is ever changed: when the match ends, however it ends, the world is as it was.
 */
final class MapLife {
	/** Everyone hears again where the marks are after this many ticks, and this often while something of them moves. */
	private static final int TELL_AGAIN = 40, TELL = 3;

	final MatchRunner runner;
	final ArenaWorld arena;
	final ServerLevel level;
	final Random random;
	/** Who's in the match and alive, this tick. Always the same list. */
	final List<ServerPlayer> heroes = new ArrayList<>();
	/** Ticks since "Go!". */
	int now;
	private boolean on;
	private final List<Entity> put = new ArrayList<>();
	private List<Payloads.Mark> told = List.of();

	private Camps camps;
	private Bosses bosses;
	private Stages stages;
	private Followers followers;
	private Urn urn;
	private Crates crates;
	private Pickups pickups;
	private Animals animals;

	MapLife(MatchRunner runner, ArenaWorld arena, Random random) {
		this.runner = runner;
		this.arena = arena;
		this.level = arena.level();
		this.random = random;
		Combat.steady = e -> e instanceof Beast b && b.steady || e instanceof Drake;
	}

	void start() {
		clear();
		on = true;
		var map = arena.layout();
		camps = new Camps(this, map.places("camp"));
		bosses = new Bosses(this, map.places("boss"));
		stages = new Stages(this, bosses.all());
		followers = new Followers(this);
		urn = new Urn(this, map.places("urn"), map.places("dropoff"));
		crates = new Crates(this, map.places("crate"));
		pickups = new Pickups(this, map.places("pickup"));
		animals = new Animals(this, map.places("animal"), map.places("frog"));
	}

	/** Everything gone, and nothing left on anyone. */
	void clear() {
		if (!on) return;
		on = false;
		urn.clear();
		bosses.clear();
		pickups.clear();
		put.forEach(Entity::discard);
		put.clear();
		heroes.clear();
		tell(List.of());
	}

	void tick(int sinceGo) {
		if (!on || sinceGo < 0) return;
		now = sinceGo;
		heroes.clear();
		for (var p : level.players()) if (runner.match().isAlive(p.getUUID()) && p.isAlive() && !p.isSpectator()) heroes.add(p);
		camps.tick();
		bosses.tick();
		stages.tick();
		followers.tick();
		urn.tick();
		crates.tick();
		pickups.tick();
		animals.tick();
		if (now % 100 == 0) put.removeIf(Entity::isRemoved);
		if (now % TELL != 0) return;
		var marks = new ArrayList<Payloads.Mark>();
		bosses.marks(marks);
		urn.marks(marks);
		var last = runner.lastCircle();
		if (last != null && last.name() != null && !runner.match().closed()) {
			int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(last.x()), (int) Math.floor(last.z()));
			marks.add(new Payloads.Mark("last", -1, (float) last.x(), y + 1, (float) last.z(), "Last circle"));
		}
		if (!marks.equals(told) || now % TELL_AGAIN < TELL && !marks.isEmpty()) tell(marks);
	}

	private void tell(List<Payloads.Mark> marks) {
		told = marks;
		var news = new Payloads.Marks(marks);
		for (var p : level.getServer().getPlayerList().getPlayers()) HeroNews.send(p, news);
	}

	Urn urn() {
		return on ? urn : null;
	}

	Bosses bosses() {
		return on ? bosses : null;
	}

	Stages stages() {
		return on ? stages : null;
	}

	Followers followers() {
		return on ? followers : null;
	}

	Camps camps() {
		return on ? camps : null;
	}

	Crates crates() {
		return on ? crates : null;
	}

	Pickups pickups() {
		return on ? pickups : null;
	}

	Animals animals() {
		return on ? animals : null;
	}

	// ---- for all of them ---------------------------------------------------------------------

	/** Into the world, until the match is over at the latest. */
	<T extends Entity> T add(T e) {
		put.add(e);
		level.addFreshEntity(e);
		return e;
	}

	/** On the ground there, in the middle of the block. */
	Vec3 at(Place p) {
		return Vec3.atBottomCenterOf(arena.at(p.at()));
	}

	/** Whether any hero is that near, blocks, and the world there is running. */
	boolean near(Vec3 at, double blocks) {
		for (var p : heroes) if (p.distanceToSqr(at) < blocks * blocks) return level.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(at));
		return false;
	}

	/** Whoever stands on it or in it: that near along the ground, and with their feet about there. */
	ServerPlayer touching(Vec3 at, double blocks) {
		for (var p : heroes) if (Math.hypot(p.getX() - at.x, p.getZ() - at.z) < blocks && p.getY() > at.y - 1.6 && p.getY() < at.y + 1.6) return p;
		return null;
	}

	/** A creature's blow on a hero. Theirs to parry if it's a melee one. Whether it did anything. */
	static boolean hurt(ServerPlayer hero, double amount, Combat.Kind kind, Vec3 from, Vec3 push) {
		var f = HeroMoves.fighter(hero);
		if (kind == Combat.Kind.MELEE && f != null && f.parrying()) {
			f.parryWon();
			HeroMoves.changed(hero);
			return false;
		}
		if (Combat.damage(hero, new Combat.Blow(null, amount, kind, false, Spells.middle(hero), from)) <= 0) return false;
		if (push != null && hero.isAlive()) Spells.push(hero, push);
		return true;
	}

	/** Away from there along the ground and up, blocks a second. */
	static Vec3 away(Vec3 from, Vec3 to, double along, double up) {
		double x = to.x - from.x, z = to.z - from.z, d = Math.max(0.01, Math.hypot(x, z));
		return new Vec3(x / d * along, up, z / d * along);
	}

	void sound(Vec3 at, SoundEvent sound, double volume, double pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, (float) volume, (float) pitch);
	}

	/** To everyone, wherever they are. */
	void announce(String text, ChatFormatting colour, SoundEvent sound, float pitch) {
		runner.say(Component.literal(text).withStyle(colour));
		runner.sound(sound, pitch);
	}

	// ---- trying it ---------------------------------------------------------------------------

	/** Puts one more down, for this match. Returns why not, or null. */
	private String put(Vec3 where, float yaw, String kind, String which) {
		if (!on) return "Start a match first: this is only there while one is on.";
		var block = net.minecraft.core.BlockPos.containing(where.x, where.y + 0.2, where.z).subtract(arena.origin());
		var at = new Pos(block.getX(), block.getY(), block.getZ());
		switch (kind) {
			case "camp" -> {
				if (!which.isEmpty() && !which.matches("[123]")) return "A camp is 1, 2 or 3.";
				camps.add(new Place(kind, at, yaw, Map.of("strength", which.isEmpty() ? "1" : which)));
			}
			case "boss" -> {
				if (!Bosses.NAMES.contains(which)) return "Which one? " + String.join(", ", Bosses.NAMES) + ".";
				bosses.add(new Place(kind, at, yaw, Map.of("name", which)));
			}
			case "urn" -> urn.appear(new Place(kind, at, yaw, Map.of()));
			case "dropoff" -> urn.dropoff(new Place(kind, at, yaw, which.isEmpty() ? Map.of() : Map.of("name", which.substring(0, Math.min(which.length(), 32)))));
			case "crate" -> crates.add(new Place(kind, at, yaw, Map.of()));
			case "pickup" -> {
				if (!which.isEmpty() && Pickups.Kind.of(which) == null) return "A pickup is one of " + String.join(", ", Pickups.Kind.names()) + ".";
				pickups.add(new Place(kind, at, yaw, which.isEmpty() ? Map.of() : Map.of("what", which)));
			}
			case "animal" -> {
				if (Animals.Kind.of(which) == null) return "Which one? " + String.join(", ", Animals.Kind.names()) + ".";
				animals.add(new Place(kind, at, yaw, Map.of("what", which)));
			}
			case "frog" -> animals.frog(new Place(kind, at, yaw, Map.of()));
			default -> {
				return "There's camp, boss, urn, dropoff, crate, pickup, animal and frog.";
			}
		}
		return null;
	}

	/** {@code /dhg put boss warden}: to try things on a map that has none. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("put").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.argument("kind", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("camp", "boss", "urn", "dropoff", "crate", "pickup", "animal", "frog"), b))
				.executes(c -> put(c.getSource(), StringArgumentType.getString(c, "kind"), ""))
				.then(Commands.argument("which", StringArgumentType.word()).executes(c -> put(c.getSource(), StringArgumentType.getString(c, "kind"), StringArgumentType.getString(c, "which")))));
	}

	private static int put(CommandSourceStack source, String kind, String which) {
		var runner = DhgServer.runner();
		String problem = runner == null ? "No arena in this world. /dhg arena build makes one." : runner.life().put(source.getPosition(), source.getRotation().y, kind, which);
		if (problem != null) source.sendFailure(Component.literal(problem));
		else source.sendSuccess(() -> Component.literal("There."), false);
		return problem == null ? 1 : 0;
	}

	/** Ticks of that many minutes. */
	static int minutes(double n) {
		return (int) Math.round(n * 60 * Match.SECOND);
	}
}
