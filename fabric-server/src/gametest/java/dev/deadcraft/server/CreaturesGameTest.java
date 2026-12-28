package dev.deadcraft.server;

import static dev.deadcraft.server.CreaturePlan.SQUARE;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.HazeSkills.SmokeBomb;
import dev.deadcraft.fight.Press;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.move.BlockSolids;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.Match.Phase;
import dev.deadcraft.server.match.TestArena.Pos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** What there is to do on a map: every rule of it, each boss against one and three, a whole round, and what it costs. */
final class CreaturesGameTest {
	private static final Match.Rules ENDLESS = new Match.Rules(2, 0, 90_000, 90_000, 91_000, 5);
	private static final BlockPos ORIGIN = new BlockPos(3000, 100, 3000);
	/** Level a hero that kept busy has when that boss comes. */
	private static final Map<String, Integer> EXPECTED = Map.of("captain", 5, "warden", 7, "wither", 10, "dragon", 11);

	/** Somebody who walks and shoots by themselves, about as well as anyone would the first time. */
	private static final class Pilot {
		final ServerPlayer player;
		final Random random;
		LivingEntity foe;
		Vec3 go;
		/** They fight no further than that from there. */
		Vec3 round;
		double within;
		int keys;
		double rest, offYaw, offPitch;
		int stuck, side = 1;
		Vec3 before = Vec3.ZERO;
		/** Health lost, and shots that hit something, and what they did. */
		double lost, did, had;
		int hits;

		Pilot(ServerPlayer player) {
			this.player = player;
			random = new Random(player.getScoreboardName().hashCode());
		}

		void still() {
			foe = null;
			go = round = null;
			keys = 0;
		}

		void count() {
			double now = Combat.health(player);
			lost += Math.max(0, had - now);
			had = now;
		}

		void tick(int ticks) {
			if (!HeroMoves.moves(player)) return;
			count();
			rest += 3.2;
			int steps = (int) rest;
			rest -= steps;
			if (random.nextInt(25) == 0) side = -side;
			offYaw = offYaw * 0.9 + random.nextGaussian() * 0.7;
			offPitch = offPitch * 0.9 + random.nextGaussian() * 0.4;
			stuck = player.position().distanceTo(before) < 0.05 ? stuck + 1 : 0;
			before = player.position();
			boolean fires = ticks % 40 < 32;
			HeroMoves.drive(player, steps, List.of(), r -> press(r.hero, fires));
		}

		private Press press(HeroMove h, boolean fires) {
			int press = keys;
			Vec3 to = foe != null && foe.isAlive() ? aim(foe) : null;
			if (go != null) {
				float yaw = yaw(go.x - player.getX(), go.z - player.getZ());
				if (Math.hypot(go.x - player.getX(), go.z - player.getZ()) > 0.3) press |= HeroMove.AHEAD;
				if (stuck > 5) press |= random.nextInt(8) == 0 ? HeroMove.JUMP | HeroMove.JUMP_PRESSED : side > 0 ? HeroMove.LEFT : HeroMove.RIGHT;
				if (to == null) return new Press(yaw, press);
			}
			if (to == null) return new Press(player.getYRot(), press);
			var from = Shots.from(h, yaw(to.x - h.x / 64, to.z - h.z / 64), new BlockSolids(player.level()));
			var way = Spells.units(to).minus(from);
			double far = Math.hypot(to.x - player.getX(), to.z - player.getZ());
			var gun = Arms.of(HeroMoves.hero(player).fileName()).gun();
			double want = Math.min(9, gun.near() / 64 * 0.8);
			if (go == null) {
				if (round != null && Math.hypot(round.x - player.getX(), round.z - player.getZ()) > within) {
					// Back in, still looking at them.
					double turn = Math.toRadians(yaw(round.x - player.getX(), round.z - player.getZ()) - yaw(to.x - player.getX(), to.z - player.getZ()));
					if (Math.cos(turn) > 0.4) press |= HeroMove.AHEAD;
					if (Math.cos(turn) < -0.4) press |= HeroMove.BACK;
					if (Math.sin(turn) > 0.4) press |= HeroMove.RIGHT;
					if (Math.sin(turn) < -0.4) press |= HeroMove.LEFT;
				} else {
					if (far > want + 2) press |= HeroMove.AHEAD;
					else if (far < want - 2) press |= HeroMove.BACK;
					press |= side > 0 ? HeroMove.LEFT : HeroMove.RIGHT;
				}
				if (stuck > 10) press |= HeroMove.JUMP | HeroMove.JUMP_PRESSED;
			}
			if (fires && from.minus(Spells.units(to)).length() < gun.far() * 1.3) press |= Press.FIRE;
			return new Press(yaw(to.x - h.x / 64, to.z - h.z / 64), press, (float) (Math.toDegrees(Math.atan2(-way.x(), way.z())) + offYaw), (float) (-Math.toDegrees(Math.atan2(way.y(), Math.hypot(way.x(), way.z()))) + offPitch));
		}

		private static float yaw(double x, double z) {
			return (float) Math.toDegrees(Math.atan2(-x, z));
		}

		private static Vec3 aim(LivingEntity e) {
			return e instanceof Drake d ? d.getSubEntities()[2].getBoundingBox().getCenter() : Spells.middle(e);
		}
	}

	private final GameTestHelper test;
	private MinecraftServer server;
	private ArenaWorld arena;
	private MatchRunner runner;
	private BlockState[] before;
	private final List<Pilot> pilots = new ArrayList<>();
	private int ticks;
	private boolean on;
	private String bad;
	/** Of the tick, ms: what our part of it took. */
	private double worst;
	private int began;

	CreaturesGameTest(GameTestHelper test) {
		this.test = test;
	}

	private void check(boolean ok, String what) {
		test.assertTrue(ok, what);
	}

	private void log(String what, Object... with) {
		DhgServer.LOG.info("Deadcraft: " + what, with);
	}

	private MapLife life() {
		return runner.life();
	}

	private ServerPlayer p(int i) {
		return pilots.get(i).player;
	}

	// ---- the map -----------------------------------------------------------------------------

	private void build(CreaturePlan plan) {
		arena = ArenaWorld.built(server, ORIGIN, plan);
		runner = DhgServer.use(server, arena, ENDLESS);
		runner.play(true);
		before = blocks();
	}

	private void force(boolean to) {
		var level = server.overworld();
		int r = CreaturePlan.HALF + 16;
		for (int x = ORIGIN.getX() - r; x <= ORIGIN.getX() + r; x += 16) for (int z = ORIGIN.getZ() - r; z <= ORIGIN.getZ() + r; z += 16) level.setChunkForced(x >> 4, z >> 4, to);
	}

	/** The whole box and a bit round it. */
	private BlockState[] blocks() {
		int r = CreaturePlan.HALF + 8, low = CreaturePlan.BOTTOM - 4, high = CreaturePlan.TOP + 8, n = 0;
		var all = new BlockState[(2 * r + 1) * (2 * r + 1) * (high - low + 1)];
		var at = new BlockPos.MutableBlockPos();
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = low; y <= high; y++) all[n++] = server.overworld().getBlockState(at.setWithOffset(ORIGIN, x, y, z));
		return all;
	}

	private void unchanged(String when) {
		var now = blocks();
		int changed = 0;
		for (int i = 0; i < now.length; i++) if (now[i] != before[i]) changed++;
		log("creatures: {}: {} of {} blocks changed", when, changed, now.length);
		check(changed == 0, when + ": " + changed + " blocks changed");
	}

	private List<Entity> ours() {
		var all = new ArrayList<Entity>();
		for (var e : server.overworld().getAllEntities()) if (e instanceof Beast || e instanceof Drake || e instanceof Bolt || e instanceof Floating || Crates.is(e)) all.add(e);
		return all;
	}

	/** Fails the test for good: while it waits for something, a check that fails is only made again. */
	private void wrong(String what) {
		if (bad == null) bad = what;
	}

	private void tick() {
		if (bad != null) test.fail(bad);
		ticks++;
		if (!on || runner.match().phase() != Phase.RUNNING) return;
		for (var p : pilots) p.tick(ticks);
		for (var e : ours()) {
			var at = e.position();
			if (e instanceof Beast b && !b.ground.inflate(0.01).setMinY(-999).contains(at)) test.fail(b + " has left its place: " + at);
			if (e instanceof Drake d && !d.air.inflate(0.01).contains(at)) test.fail("the dragon has left its square: " + at);
		}
	}

	private Vec3 at(double x, double y, double z) {
		return new Vec3(ORIGIN.getX() + 0.5 + x, ORIGIN.getY() + y, ORIGIN.getZ() + 0.5 + z);
	}

	private void stand(ServerPlayer p, Vec3 at) {
		HeroMoves.change(p, h -> h.vx = h.vy = h.vz = 0);
		p.connection.teleport(at.x, at.y, at.z, p.getYRot(), 0);
	}

	private void fresh(int i, int level) {
		pilots.get(i).still();
		pilots.get(i).lost = pilots.get(i).did = pilots.get(i).hits = 0;
		// Bosses are measured against heroes with nothing: no items, nor a roll that would still bring one.
		DhgServer.runner().rolls().clear(List.of(p(i)));
		Combat.fresh(p(i));
		p(i).getInventory().clearContent();
		Combat.souls(p(i), Arms.souls(level));
		pilots.get(i).had = Combat.health(p(i));
	}

	/** All but the first, further from any camp than they notice. */
	private void aside() {
		for (int i = 1; i < pilots.size(); i++) stand(p(i), at(4 * i, 0, 34));
	}

	private int souls(int i) {
		return Combat.souls(p(i));
	}

	// ---- steps -------------------------------------------------------------------------------

	private void match(GameTestSequence play, Hero... heroes) {
		play.thenExecute(() -> {
			check(Bots.set(server, heroes.length) == null, "stand-ins");
			pilots.clear();
			for (int i = 0; i < heroes.length; i++) {
				var p = server.getPlayerList().getPlayerByName("Bot" + (i + 1));
				check(runner.pick(p, heroes[i]) == null, "picked");
				pilots.add(new Pilot(p));
			}
			check(runner.start() == null, "a match");
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.RUNNING && pilots.stream().allMatch(p -> HeroMoves.moves(p.player)), "begun")).thenExecute(() -> on = true).thenIdle(3);
	}

	private void over(GameTestSequence play, String what) {
		play.thenExecute(() -> {
			on = false;
			unchanged(what);
			check(!ours().isEmpty() && ours().stream().noneMatch(Entity::shouldBeSaved), "something is there before the end, and wouldn't be saved");
			runner.match().stop();
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "over")).thenExecute(() -> {
			check(ours().isEmpty(), "everything is gone: " + ours());
			for (var p : pilots) for (var e : new Effect[] {Effect.LADEN, Effect.FRENZY, Effect.HASTE, Effect.MENDING, Effect.READY}) check(HeroMoves.fighter(p.player) == null || !HeroMoves.fighter(p.player).has(e), "nothing left on anyone: " + e);
			unchanged(what + ", over");
		}).thenIdle(2);
	}

	private GameTestSequence until(GameTestSequence play, int most, String what, BooleanSupplier so) {
		return play.thenExecute(() -> began = ticks).thenWaitUntil(() -> {
			if (ticks - began > most && !so.getAsBoolean()) wrong("not within " + most + " ticks: " + what);
			check(so.getAsBoolean(), what);
		});
	}

	void fights(GameTestSequence play) {
		start(play);
		match(play, Hero.HAZE, Hero.WRAITH, Hero.SEVEN);
		animals(play);
		over(play, "animals");
		match(play, Hero.HAZE, Hero.WRAITH, Hero.SEVEN);
		crates(play);
		urn(play);
		over(play, "the rules");
		match(play, Hero.HAZE, Hero.WRAITH);
		pickups(play);
		camps(play);
		over(play, "the rules");
		end(play);
	}

	/** Each boss against heroes alone and against three, all by themselves and with no items. */
	void bosses(GameTestSequence play) {
		start(play);
		for (var hero : new Hero[] {Hero.HAZE, Hero.INFERNUS}) {
			match(play, hero);
			if (hero == Hero.HAZE) for (String name : Bosses.NAMES) rules(play, name);
			for (String name : Bosses.NAMES) boss(play, name);
			over(play, "bosses against " + hero);
		}
		match(play, Hero.HAZE, Hero.ABRAMS, Hero.SEVEN);
		for (String name : Bosses.NAMES) boss(play, name);
		over(play, "bosses against three");
		end(play);
	}

	/** What every boss holds to, whichever it is. */
	private void rules(GameTestSequence play, String name) {
		var middle = at(SQUARE, 0, SQUARE);
		var share = new double[1];
		play.thenExecute(() -> {
			life().bosses().add(new Place("boss", new Pos(SQUARE, 0, SQUARE), 0, Map.of("name", name, "half", "16", "high", "22")));
			fresh(0, 16);
			stand(p(0), middle.add(-40, 0, 0));
		}).thenWaitUntil(() -> check(life().bosses().last().body() != null, "it's there: " + name)).thenIdle(140).thenExecute(() -> {
			var boss = life().bosses().last();
			check(boss.bar.getPlayers().contains(p(0)), name + ": its bar is seen from near");
			check(boss.target == null && pilots.get(0).lost == 0, name + " leaves someone outside alone");
			Combat.damage(boss.body(), new Combat.Blow(p(0), 500, Combat.Kind.BULLET, false, middle, p(0).position()));
			check(boss.left == 1, name + " can't be shot from far outside");
			stand(p(0), middle.add(0, 0, -15));
		}).thenIdle(12).thenExecute(() -> {
			var boss = life().bosses().last();
			check(boss.target == p(0), name + " goes for whoever is there");
			Combat.damage(boss.body(), new Combat.Blow(p(0), 1000, Combat.Kind.BULLET, false, middle, p(0).position()));
			check(boss.left < 0.9 && Math.abs(boss.body().getHealth() - boss.left * Bosses.Boss.WHOLE) < 1, name + " is hurt: " + boss.left + ", " + boss.body().getHealth());
			for (var e : new Effect[] {Effect.STUN, Effect.SLOW, Effect.SLEEP, Effect.LIFTED}) Combat.effect(boss.body(), e, 0.5, 5);
			check(boss.body().getActiveEffects().isEmpty(), name + " can't be stunned or slowed");
			for (int i = 0; i < 20; i++) Spells.push(boss.body(), new Vec3(60, 0, 60));
			boss.body().igniteForSeconds(5);
			share[0] = boss.left;
		});
		// Round its edge and out: it stays in, which is looked at every tick.
		for (var to : new Vec3[] {new Vec3(19, 0, -19), new Vec3(19, 0, 19), new Vec3(-19, 0, 19), new Vec3(-19, 0, -19)}) play.thenExecute(() -> {
			Combat.heal(p(0), 1e6);
			stand(p(0), middle.add(to));
		}).thenIdle(70);
		play.thenExecute(() -> stand(p(0), middle.add(-45, 0, 0))).thenIdle(20 * 14).thenExecute(() -> {
			var boss = life().bosses().last();
			check(!boss.body().isOnFire(), name + " doesn't burn");
			check(boss.left > share[0], name + " heals when nobody is there: " + share[0] + " to " + boss.left);
			stand(p(0), middle.add(0, 0, -10));
		}).thenIdle(12).thenExecute(() -> {
			runner.rolls().clear(List.of(p(0)));
			Combat.damage(life().bosses().last().body(), new Combat.Blow(p(0), 1e5, Combat.Kind.BULLET, false, middle, p(0).position()));
			check(life().bosses().last().fallen, name + " falls");
			check(runner.rolls().open(p(0).getUUID()) == 1, "and there's a roll for the last hit");
			stand(p(0), at(0, 0, 0));
		}).thenIdle(110).thenExecute(() -> check(life().bosses().last().body() == null || !life().bosses().last().body().isAlive(), "and stays down"));
	}

	private void boss(GameTestSequence play, String name) {
		int[] had = new int[3], fell = new int[3];
		var middle = at(-SQUARE, 0, SQUARE);
		play.thenExecute(() -> {
			life().bosses().add(new Place("boss", new Pos(-SQUARE, 0, SQUARE), 0, Map.of("name", name, "half", "16", "high", "22")));
			for (int i = 0; i < pilots.size(); i++) {
				fresh(i, EXPECTED.get(name));
				had[i] = souls(i);
				pilots.get(i).round = middle;
				pilots.get(i).within = 14;
				stand(p(i), middle.add(6 + 2 * i, 0, 10));
			}
		}).thenWaitUntil(() -> check(life().bosses().last().body() != null, "it's there: " + name)).thenIdle(name.equals("warden") ? 134 : 60);
		until(play, 20 * 240, name + " falls", () -> {
			var boss = life().bosses().last();
			for (int i = 0; i < pilots.size(); i++) {
				var p = pilots.get(i);
				p.foe = boss.body();
				// A dash to the side when it winds up, and now and then anyway.
				p.keys = (boss.busy - life().now > 8 ? ticks % 12 : ticks % 60) == 0 ? HeroMove.DASH_PRESSED : 0;
				// Whoever would have died goes on: how often says how hard it was.
				if (Combat.health(p.player) < Combat.most(p.player) * 0.12) {
					Combat.heal(p.player, 1e6);
					fell[i]++;
				}
			}
			return boss.fallen;
		});
		play.thenExecute(() -> {
			var them = new StringBuilder();
			for (int i = 0; i < pilots.size(); i++) {
				var p = pilots.get(i);
				them.append(String.format("  %s lost %.2f of their health, down %d times, %d souls, with %s;", HeroMoves.hero(p.player), p.lost / Combat.most(p.player), fell[i], souls(i) - had[i], Carried.of(p.player)));
				check(souls(i) - had[i] >= 450, "souls for everyone who fought it");
				check(p.lost > 0.15 * Combat.most(p.player) || pilots.size() > 1, name + " hurt them: " + p.lost);
				p.still();
			}
			log("creatures: {} against {} of level {}: {} s;{}", name, pilots.size(), EXPECTED.get(name), (ticks - began) / 20, them);
			check(fell[0] == 0 || HeroMoves.hero(p(0)) != Hero.HAZE || pilots.size() > 1, name + " can be beaten alone, with no items and no ability used");
			check(ticks - began < 20 * 180, name + " takes too long");
		}).thenIdle(25);
	}

	/** The same in the real city: every camp and every boss fought where it stands there, an urn brought home, and no block changed round any of it. */
	void inCity(GameTestSequence play) {
		start(play);
		play.thenExecute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg map city")).thenWaitUntil(() -> check(!CityBuilding.on(), "built")).thenExecute(() -> {
			arena = DhgServer.runner().arena();
			check(arena.isCity(), "the city");
			// As on a server that's played on: this one runs only the very chunk a player stands in.
			server.getPlayerList().setViewDistance(8);
			server.getPlayerList().setSimulationDistance(8);
			runner = DhgServer.use(server, arena, ENDLESS);
			runner.play(true);
		});
		match(play, Hero.HAZE, Hero.ABRAMS, Hero.SEVEN);
		var states = new java.util.HashMap<BlockPos, BlockState>();
		int[] at = {-1, -1, -1}, next = {0}, since = new int[3];
		var bosses = new java.util.ArrayList<Bosses.Boss>();
		play.thenExecute(() -> {
			bosses.addAll(life().bosses().all());
			// Not while they're at the camps.
			for (var b : bosses) b.from = Integer.MAX_VALUE;
			for (int i = 0; i < 3; i++) fresh(i, 12);
			var level = server.overworld();
			for (var kind : List.of("camp", "boss", "animal", "frog")) for (var place : arena.layout().places(kind)) {
				var c = arena.at(place.at());
				int r = kind.equals("boss") ? (int) place.number("half", 16) + 4 : 16;
				level.getChunk(c);
				for (var b : BlockPos.betweenClosed(c.offset(-r, -4, -r), c.offset(r, 14, r))) {
					var is = level.getBlockState(b);
					// These open and close with the night by themselves.
					if (!is.is(Blocks.OPEN_EYEBLOSSOM) && !is.is(Blocks.CLOSED_EYEBLOSSOM)) states.put(b.immutable(), is);
				}
			}
		});
		int camps = new dev.deadcraft.server.match.City().layout().places("camp").size();
		until(play, 20 * 60 * 12, "every camp can be found and beaten", () -> {
			boolean busy = false;
			for (int i = 0; i < 3; i++) {
				Combat.heal(p(i), 1e6);
				if (at[i] < 0 || ticks - since[i] > 30 && life().camps().bodies(at[i]).isEmpty()) {
					if (next[0] >= camps) {
						pilots.get(i).still();
						continue;
					}
					if (at[i] >= 0) log("creatures: camp {} beaten by {} in {} s", at[i], HeroMoves.hero(p(i)).fileName(), (ticks - since[i]) / 20);
					at[i] = next[0]++;
					since[i] = ticks;
					stand(p(i), life().camps().middle(at[i]).add(2, 0, 0));
				}
				busy = true;
				// This server's ticks take no time, and the ground there takes some to be loaded.
				if (ticks - since[i] < 5 && !server.overworld().isPositionEntityTicking(BlockPos.containing(life().camps().middle(at[i])))) since[i] = ticks;
				if (ticks - since[i] < 25) continue;
				var bodies = life().camps().bodies(at[i]);
				if (ticks - since[i] == 25) {
					if (bodies.isEmpty()) wrong("nobody is at camp " + at[i] + " at " + life().camps().middle(at[i]) + ", " + p(i).position());
					for (var b : bodies) if (!server.overworld().noBlockCollision(b, b.getBoundingBox().deflate(0.05))) wrong("camp " + at[i] + " stands in something: " + b.position());
				}
				if (ticks - since[i] > 20 * 100) wrong("camp " + at[i] + " at " + life().camps().middle(at[i]) + " isn't beaten, left: " + bodies);
				var one = pilots.get(i);
				one.still();
				if (bodies.isEmpty()) continue;
				one.foe = bodies.stream().min(java.util.Comparator.comparingDouble(b -> b.distanceTo(one.player))).get();
				one.round = life().camps().middle(at[i]);
				one.within = 8;
			}
			return !busy;
		});
		// The sheep, the cow and the pig, and a frog in every water there is: each has room to run, and stays where it belongs.
		int beasts = 3 + new dev.deadcraft.server.match.City().layout().places("frog").size();
		var home = new Vec3[1];
		var animal = new Animals.Seen[1];
		double[] ran = new double[1];
		play.thenExecute(() -> {
			for (var p : pilots) p.still();
			for (var place : arena.layout().places("frog")) life().animals().frog(place);
		});
		for (int k = 0; k < beasts; k++) {
			int which = Animals.FROGS + k;
			play.thenExecute(() -> {
				home[0] = life().animals().seen(which).at();
				ran[0] = 0;
				Combat.heal(p(0), 1e6);
				stand(p(0), home[0]);
			});
			until(play, 200, "an animal is there", () -> (animal[0] = life().animals().seen(which)).body() != null);
			play.thenExecute(() -> Combat.damage(animal[0].body(), new Combat.Blow(p(0), 1, Combat.Kind.BULLET, false, home[0], p(0).position())));
			until(play, 140, "it runs", () -> {
				var b = animal[0].body();
				ran[0] = Math.max(ran[0], b.position().distanceTo(home[0]));
				if (b.getY() < home[0].y - 2 || b.isUnderWater()) wrong("a " + animal[0].kind() + " has fallen: " + b.position() + " from " + home[0]);
				return ran[0] > 2.5;
			});
			play.thenExecute(() -> kill(p(0), animal[0].body())).thenIdle(2);
		}
		play.thenExecute(() -> log("creatures: {} animals ran", beasts));
		play.thenExecute(() -> {
			log("creatures: {} camps beaten in the city by minute {}", camps, life().now / MapLife.minutes(1));
			check(bosses.size() == 4, "four bosses");
		});
		for (int k = 0; k < 4; k++) {
			int which = k;
			play.thenExecute(() -> {
				var b = bosses.get(which);
				for (int i = 0; i < 3; i++) {
					fresh(i, 12);
					stand(p(i), b.middle.add(3 * i - 3, 0, 5));
				}
				began = ticks;
			});
			until(play, 20 * 150, "a boss is beaten in its square", () -> {
				var b = bosses.get(which);
				b.from = Math.min(b.from, life().now);
				for (int i = 0; i < 3; i++) {
					var one = pilots.get(i);
					one.count();
					Combat.heal(p(i), 1e6);
					one.had = Combat.health(p(i));
					one.still();
					if (Math.hypot(p(i).getX() - b.middle.x, p(i).getZ() - b.middle.z) > 20) stand(p(i), b.middle);
					one.foe = b.body();
					one.round = b.middle;
					one.within = 11;
				}
				if (b.fallen) log("creatures: {} beaten in the city in {} s; it cost {}", b.name, (ticks - began) / 20, pilots.stream().map(o -> "" + Math.round(o.lost)).toList());
				return b.fallen;
			});
			play.thenExecute(() -> check(pilots.stream().mapToDouble(o -> o.lost).sum() > 100, "and it could hurt them there"));
		}
		play.thenExecute(() -> {
			int all = Payloads.Todo.CAPTAIN | Payloads.Todo.WARDEN | Payloads.Todo.WITHER | Payloads.Todo.DRAGON;
			for (var p : pilots) check((Todo.of(p.player) & all) == all, "every boss is ticked off for all who fought it: " + Todo.of(p.player));
		});
		int[] had = new int[1];
		until(play, MapLife.minutes(13), "an urn is there", () -> {
			pilots.forEach(Pilot::still);
			return life().urn().lies() != null;
		});
		play.thenExecute(() -> {
			had[0] = souls(0);
			stand(p(0), life().urn().lies());
		});
		until(play, 100, "it's carried", () -> life().urn().carrier() == p(0));
		play.thenExecute(() -> stand(p(0), life().urn().dropoff()));
		until(play, 100, "and brought home", () -> life().urn().carrier() == null && souls(0) >= had[0] + 500);
		play.thenExecute(() -> {
			on = false;
			int changed = 0;
			for (var e : states.entrySet()) if (server.overworld().getBlockState(e.getKey()) != e.getValue()) {
				if (changed++ < 5) log("creatures: {} is {} and was {}", e.getKey(), server.overworld().getBlockState(e.getKey()), e.getValue());
			}
			log("creatures: in the city: {} of {} blocks changed", changed, states.size());
			check(changed == 0, changed + " blocks changed in the city");
			runner.match().stop();
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "over")).thenExecute(() -> check(ours().isEmpty(), "everything is gone: " + ours()));
		play.thenExecute(() -> {
			server.getPlayerList().setViewDistance(0);
			server.getPlayerList().setSimulationDistance(0);
		});
		end(play);
	}

	/** Everything a map has, one stage after another, for as long as it takes until the last boss has fallen, with three who do all of it by themselves. */
	void round(GameTestSequence play) {
		start(play);
		play.thenExecute(() -> build(new CreaturePlan(true, 0, 0)));
		match(play, Hero.HAZE, Hero.WRAITH, Hero.SEVEN);
		int[] next = {0, 1, 2}, urns = new int[1];
		boolean[] carried = new boolean[1];
		play.thenExecute(() -> {
			for (int i = 0; i < 3; i++) fresh(i, 1);
		});
		until(play, MapLife.minutes(20), "every boss has come and gone", () -> {
			int now = life().now;
			if (now % MapLife.minutes(2) == 0) log("creatures: minute {}: levels {}, {}, {}", now / MapLife.minutes(1), Combat.level(p(0)), Combat.level(p(1)), Combat.level(p(2)));
			for (int i = 0; i < 3; i++) plan(i, next);
			// One that's neither carried nor lying about has been brought in.
			if (life().urn().carrier() != null) carried[0] = true;
			else if (carried[0]) {
				carried[0] = false;
				if (life().urn().lies() == null) urns[0]++;
			}
			for (var b : life().bosses().all()) if (now == b.from - 5) check(b.body() == null, "not before its time");
			return life().bosses().all().stream().allMatch(b -> b.fallen) && urns[0] == 3;
		});
		play.thenExecute(() -> {
			log("creatures: after {} minutes: {}, {} and {} souls", life().now / MapLife.minutes(1), souls(0), souls(1), souls(2));
			check(life().bosses().all().stream().noneMatch(Bosses.Boss::fading), "none of them had to go by itself");
			for (int i = 0; i < 3; i++) check(Combat.level(p(i)) >= 6, "levels to be had: " + Combat.level(p(i)));
		});
		over(play, "a whole round");
		end(play);
	}

	/** What one of them does now: a boss, the urn, or the next camp on their way round. */
	private void plan(int i, int[] next) {
		var p = pilots.get(i);
		var me = p.player.position();
		if (Combat.health(p.player) < Combat.most(p.player) * 0.2) Combat.heal(p.player, 1e6);
		p.still();
		var urn = life().urn();
		if (urn.carrier() == p.player) {
			p.go = urn.dropoff();
			return;
		}
		if (i == 0 && urn.lies() != null) {
			p.go = urn.lies();
			return;
		}
		for (var b : life().bosses().all()) if (b.out && !b.fallen) {
			if (b.body() != null && Math.hypot(me.x - b.middle.x, me.z - b.middle.z) < 14) {
				p.foe = b.body();
				p.round = b.middle;
				p.within = 13;
			} else p.go = b.middle;
			return;
		}
		int c = next[i] % 3;
		var middle = life().camps().middle(c);
		double far = me.distanceTo(middle);
		var left = life().camps().bodies(c);
		if (far > 9) p.go = middle;
		else if (left.isEmpty()) next[i]++;
		else {
			p.foe = left.stream().min(java.util.Comparator.comparingDouble(b -> b.distanceTo(p.player))).get();
			p.round = middle;
			p.within = 8;
		}
	}

	/** How fast someone levels who goes from camp to camp and does nothing else. */
	void pace(GameTestSequence play) {
		start(play);
		play.thenExecute(() -> build(new CreaturePlan(false, 21, 0)));
		for (var hero : new Hero[] {Hero.HAZE, Hero.INFERNUS}) {
			match(play, hero);
			int[] at = {-1}, been = new int[24];
			play.thenExecute(() -> {
				fresh(0, 1);
				at[0] = -1;
				java.util.Arrays.fill(been, -99999);
			});
			until(play, MapLife.minutes(17), "20 minutes nearly", () -> {
				int now = life().now, level = Combat.level(p(0));
				if (now % MapLife.minutes(4) == 0) log("creatures: {} from camp to camp, minute {}: level {}, {} souls", hero, now / MapLife.minutes(1), level, souls(0));
				var p = pilots.get(0);
				p.still();
				if (Combat.health(p.player) < Combat.most(p.player) * 0.2) Combat.heal(p.player, 1e6);
				if (at[0] < 0) {
					// The nearest not cleared lately, of a strength for them.
					double least = 1e9;
					for (int c = 0; c < 24; c++) {
						double far = life().camps().middle(c).distanceTo(p.player.position());
						if (now - been[c] < Camps.BACK || c % 3 > (level - 1) / 3 || far > least) continue;
						least = far;
						at[0] = c;
					}
					if (at[0] < 0) return now > MapLife.minutes(16);
				}
				int c = at[0];
				var middle = life().camps().middle(c);
				var left = life().camps().bodies(c);
				if (p.player.position().distanceTo(middle) > 9) p.go = middle;
				else if (left.isEmpty()) {
					been[c] = now;
					at[0] = -1;
				} else {
					p.foe = left.stream().min(java.util.Comparator.comparingDouble(b -> b.distanceTo(p.player))).get();
					p.round = middle;
					p.within = 8;
				}
				return now > MapLife.minutes(16);
			});
			play.thenExecute(() -> check(Combat.level(p(0)) >= 9 && Combat.level(p(0)) <= 16, "level after 16 minutes: " + Combat.level(p(0))));
			over(play, "camp to camp");
		}
		end(play);
	}

	/** Six heroes on a map with 24 camps, 250 crates and all the rest, fighting, against the same without all that. */
	void cost(GameTestSequence play) {
		start(play);
		play.thenExecute(() -> build(new CreaturePlan(false, 21, 244)));
		match(play, Hero.HAZE, Hero.WRAITH, Hero.SEVEN, Hero.CELESTE, Hero.INFERNUS, Hero.ABRAMS);
		long[] took = new long[2];
		int over = 600;
		play.thenExecute(() -> {
			for (int i = 0; i < 6; i++) {
				fresh(i, 16);
				stand(p(i), life().camps().middle(3 + 3 * i).add(3, 0, 3));
			}
			life().bosses().add(new Place("boss", new Pos(0, 0, 0), 0, Map.of("name", "dragon", "half", "16", "high", "22")));
			life().bosses().add(new Place("boss", new Pos(0, 0, 0), 0, Map.of("name", "captain", "half", "16", "high", "22")));
		}).thenIdle(100).thenExecute(() -> {
			log("creatures: {} of ours in the world", ours().size());
			check(ours().size() > 250, "all of it is there: " + ours().size());
			took[0] = System.nanoTime();
		});
		for (int t = 0; t < over; t += 5) play.thenIdle(5).thenExecute(() -> {
			for (var p : pilots) {
				if (Combat.health(p.player) < Combat.most(p.player) * 0.4) Combat.heal(p.player, 1e6);
				p.foe = server.overworld().getNearestEntity(Beast.class, net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat().ignoreLineOfSight(), null, p.player.getX(), p.player.getY(), p.player.getZ(), p.player.getBoundingBox().inflate(24));
			}
		});
		play.thenExecute(() -> took[0] = System.nanoTime() - took[0]);
		over(play, "a full map");
		play.thenExecute(() -> build(new CreaturePlan(false, 21, 244)));
		match(play, Hero.HAZE, Hero.WRAITH, Hero.SEVEN, Hero.CELESTE, Hero.INFERNUS, Hero.ABRAMS);
		play.thenExecute(() -> {
			for (int i = 0; i < 6; i++) {
				fresh(i, 16);
				stand(p(i), life().camps().middle(3 + 3 * i).add(3, 0, 3));
				pilots.get(i).keys = HeroMove.LEFT;
			}
			life().clear();
		}).thenIdle(100).thenExecute(() -> took[1] = System.nanoTime()).thenIdle(over).thenExecute(() -> {
			took[1] = System.nanoTime() - took[1];
			double with = took[0] / 1e6 / over, without = took[1] / 1e6 / over;
			log("creatures: a tick takes {} ms, {} without them", String.format("%.2f", with), String.format("%.2f", without));
			check(with - without < 10, "too dear: " + (with - without) + " ms a tick");
			on = false;
			runner.match().stop();
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "over"));
		end(play);
	}

	private void start(GameTestSequence play) {
		server = test.getLevel().getServer();
		play.thenExecute(() -> {
			HeroMoves.clock = () -> ticks / 20.0;
			EachTick.run(this::tick);
			Bots.paused = true;
			Combat.watch = (blow, amount) -> {
				if (blow.from() != null) for (var p : pilots) if (p.player == blow.from()) {
					p.hits++;
					p.did += amount;
				}
			};
			force(true);
			build(new CreaturePlan(false, 0, 0));
		}).thenIdle(20);
	}

	private void end(GameTestSequence play) {
		play.thenExecute(() -> {
			Bots.set(server, 0);
			Bots.paused = false;
			Combat.watch = (blow, amount) -> {};
			HeroMoves.clock = () -> System.nanoTime() / 1e9;
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg map own");
			force(false);
		}).thenIdle(2);
	}

	// ---- the rules ---------------------------------------------------------------------------

	private void camps(GameTestSequence play) {
		int[] had = new int[2];
		play.thenExecute(() -> {
			fresh(0, 3);
			fresh(1, 3);
			stand(p(0), at(0, 0, -36 + Camps.NOTICES + 3));
			stand(p(1), at(0, 0, 40));
		});
		play.thenIdle(30).thenExecute(() -> {
			var camp = life().camps().bodies(0);
			check(camp.size() == 3, "three in a weak camp: " + camp.size());
			check(Combat.health(p(0)) == Combat.most(p(0)), "they leave someone further off alone");
			for (var b : camp) check(b.position().distanceTo(life().camps().middle(0)) < 3, "and wait at their place");
			stand(p(0), at(0, 0, -36 + Camps.NOTICES - 3));
		});
		until(play, 80, "they notice whoever they see from afar, and go for them", () -> life().camps().bodies(0).stream().anyMatch(b -> b.position().distanceTo(life().camps().middle(0)) > 6));
		play.thenExecute(() -> had[0] = ticks);
		until(play, Camps.GIVES_UP + 60, "give up when nobody is hurt for a while", () -> life().camps().bodies(0).stream().allMatch(b -> b.position().distanceTo(life().camps().middle(0)) < 3.5));
		play.thenExecute(() -> check(ticks - had[0] > Camps.GIVES_UP / 2, "but not at once: " + (ticks - had[0]))).thenIdle(60).thenExecute(() -> {
			check(life().camps().bodies(0).stream().allMatch(b -> b.position().distanceTo(life().camps().middle(0)) < 3.5), "and leave that one alone for a while");
			stand(p(0), at(0, 0, -30));
		});
		until(play, 80, "unless they come into their place", () -> pilots.get(0).lost > 0);
		play.thenExecute(() -> {
			life().camps().bodies(0).forEach(b -> b.setHealth(5));
			stand(p(0), at(0, 0, 10));
		});
		until(play, Camps.GIVES_UP + 140, "and go back and heal when they run", () -> life().camps().bodies(0).stream().allMatch(b -> b.getHealth() == b.getMaxHealth() && b.position().distanceTo(life().camps().middle(0)) < 3.5));
		// An invisible one isn't seen from afar.
		play.thenExecute(() -> {
			Combat.effect(p(0), Effect.INVISIBLE, 1, 30);
		}).thenIdle((int) (SmokeBomb.FADE * 20) + 5).thenExecute(() -> {
			pilots.get(0).lost = 0;
			stand(p(0), at(0, 0, -36 + 9.5));
		}).thenIdle(40).thenExecute(() -> check(pilots.get(0).lost == 0 && life().camps().bodies(0).stream().allMatch(b -> b.getTarget() == null && b.position().distanceTo(life().camps().middle(0)) < 3.5), "nobody goes for someone invisible"))
			.thenExecute(() -> HeroMoves.fighter(p(0)).take(Effect.INVISIBLE));
		for (int i = 0; i < 3; i++) {
			int n = i;
			double[] taken = new double[1];
			play.thenExecute(() -> {
				fresh(0, 3 + n);
				check(n > 0 || (Todo.of(p(0)) & Payloads.Todo.CAMP) == 0, "no camp beaten yet");
				had[0] = souls(0);
				had[1] = HeroMoves.fighter(p(0)).shots;
				stand(p(0), life().camps().middle(n).add(0, 0, 8));
				pilots.get(0).round = life().camps().middle(n);
				pilots.get(0).within = 8;
			}).thenIdle(12);
			until(play, 2400, "a camp of strength " + (n + 1) + " falls", () -> {
				var left = life().camps().bodies(n);
				pilots.get(0).foe = left.stream().min(java.util.Comparator.comparingDouble(b -> b.distanceTo(p(0)))).orElse(null);
				taken[0] = pilots.get(0).lost / Combat.most(p(0));
				return left.isEmpty();
			});
			play.thenExecute(() -> {
				log("creatures: camp {} against one Haze of level {}: {} s, {} of her health, {} souls, {} of {} shots hit for {}", n + 1, 3 + n, String.format("%.1f", (ticks - began) / 20.0), String.format("%.2f", taken[0]), souls(0) - had[0], pilots.get(0).hits, HeroMoves.fighter(p(0)).shots - had[1], Math.round(pilots.get(0).did));
				check(souls(0) - had[0] >= (int) (Camps.MORE_SOULS * new int[] {129, 255, 378}[n]), "souls for it: " + (souls(0) - had[0]));
				check(taken[0] > 0.02, "it hurt");
				if (n == 0) check(life().camps().piece(0) == null && pieces() == 1, "one of them leaves the camp's own piece: " + pieces());
				check((Todo.of(p(0)) & Payloads.Todo.CAMP) != 0 && (Todo.of(p(1)) & Payloads.Todo.CAMP) == 0, "ticked off for whoever did it: " + Todo.of(p(0)) + ", " + Todo.of(p(1)));
			});
		}
		play.thenExecute(() -> {
			pilots.get(0).still();
			stand(p(0), at(0, 0, 0));
		}).thenIdle(20).thenExecute(() -> check(life().camps().bodies(0).isEmpty(), "it isn't back at once"));
		until(play, Camps.BACK + 20, "all three are back after some minutes", () -> life().camps().bodies(0).size() == 3 && life().camps().bodies(1).size() == 3 && life().camps().bodies(2).size() == 2);
		play.thenExecute(() -> {
			check(life().camps().have(0) == 2, "two have the camp's piece now: " + life().camps().have(0));
			for (var body : life().camps().bodies(0)) Combat.damage(body, new Combat.Blow(p(0), 99_999, Combat.Kind.BULLET, false, body.position(), p(0).position()));
			check(life().camps().bodies(0).isEmpty() && pieces() == 1, "but leave nothing: " + pieces());
		});
	}

	/** How many of the first camp's own piece there are, on the ground or in someone's hand. */
	private int pieces() {
		int n = 0;
		for (var e : server.overworld().getAllEntities()) if (e instanceof net.minecraft.world.entity.item.ItemEntity i && Gears.of(i.getItem()) != null) n++;
		for (var p : pilots) if (Gears.worn(p.player, dev.deadcraft.server.match.Gear.Place.HAND) != null) n++;
		return n;
	}

	private void crates(GameTestSequence play) {
		int[] had = new int[1];
		play.thenExecute(() -> {
			fresh(0, 1);
			stand(p(0), at(-10, 0, 8));
			aside();
		});
		until(play, 40, "six crates", () -> life().crates().standing().size() == 6);
		play.thenExecute(() -> {
			had[0] = souls(0);
			var to = life().crates().standing().getFirst();
			HeroMoves.drive(p(0), 1, List.of(), r -> aimed(r.hero, to.add(0, 0.45, 0), Press.FIRE));
		}).thenIdle(8).thenExecute(() -> {
			check(life().crates().standing().size() == 5 && souls(0) == had[0] + Crates.SOULS, "one shot breaks it, for souls: " + life().crates().standing().size() + ", " + (souls(0) - had[0]));
			stand(p(0), at(-6, 0, 12.6));
		}).thenIdle(3).thenExecute(() -> {
			HeroMoves.drive(p(0), 2, List.of(), r -> new Press(0, Press.MELEE));
			HeroMoves.drive(p(0), 8, List.of(), r -> new Press(0, 0));
		}).thenIdle(3).thenExecute(() -> check(life().crates().standing().size() == 4 && souls(0) == had[0] + 2 * Crates.SOULS, "and so does a fist: " + life().crates().standing().size()));
		play.thenIdle(Crates.BACK + 12).thenExecute(() -> check(life().crates().standing().size() == 6, "both are back"));
	}

	private Press aimed(HeroMove h, Vec3 to, int keys) {
		var from = Shots.from(h, Pilot.yaw(to.x - h.x / 64, to.z - h.z / 64), new BlockSolids(server.overworld()));
		var way = Spells.units(to).minus(from);
		return new Press(Pilot.yaw(to.x - h.x / 64, to.z - h.z / 64), keys, (float) Math.toDegrees(Math.atan2(-way.x(), way.z())), (float) -Math.toDegrees(Math.atan2(way.y(), Math.hypot(way.x(), way.z()))));
	}

	private void pickups(GameTestSequence play) {
		for (var kind : Pickups.Kind.values()) {
			double[] cooldown = new double[1];
			play.thenExecute(() -> {
			aside();
				fresh(0, 9);
				stand(p(0), at(0, 0, 18));
			});
			until(play, 40, "a pickup lies there: " + kind, () -> life().pickups().lying(kind) != null);
			play.thenExecute(() -> {
				Combat.damage(p(0), new Combat.Blow(null, 400, Combat.Kind.ABILITY, false, Vec3.ZERO, Vec3.ZERO));
				cooldown[0] = HeroMoves.fighter(p(0)).boost(dev.deadcraft.fight.Boost.COOLDOWN);
				began = (int) Combat.health(p(0));
				pilots.get(0).go = life().pickups().lying(kind);
			}).thenWaitUntil(() -> check(HeroMoves.fighter(p(0)).has(kind.effect), "walked over: " + kind)).thenIdle(2).thenExecute(() -> {
				var f = HeroMoves.fighter(p(0));
				check(life().pickups().lying(kind) == null, "gone");
				check(Math.abs(f.left(kind.effect) - Pickups.LASTS) < 1, "two minutes: " + f.left(kind.effect));
				if (kind == Pickups.Kind.HEALTH) check(Combat.health(p(0)) > began + 150, "healed: " + (Combat.health(p(0)) - began));
				if (kind == Pickups.Kind.COOLDOWN) check(f.boost(dev.deadcraft.fight.Boost.COOLDOWN) == cooldown[0] + 0.25, "shorter cooldowns");
				if (kind == Pickups.Kind.SPEED) check(HeroMoves.move(p(0)).pace > 1.1, "faster: " + HeroMoves.move(p(0)).pace);
			});
		}
		play.thenExecute(() -> {
			pilots.get(0).still();
			stand(p(0), at(0, 0, 18));
		}).thenIdle((int) (Pickups.LASTS * 20) + 5).thenExecute(() -> {
			for (var kind : Pickups.Kind.values()) check(!HeroMoves.fighter(p(0)).has(kind.effect), "over: " + kind);
		});
		until(play, Pickups.BACK, "they come back", () -> java.util.Arrays.stream(Pickups.Kind.values()).allMatch(k -> life().pickups().lying(k) != null));
	}

	/** That animal, if it's there now. */
	private Animals.Seen animal(Animals.Kind kind) {
		return life().animals().all().stream().filter(a -> a.kind() == kind).findFirst().orElse(null);
	}

	private long frogs() {
		return life().animals().all().stream().filter(a -> a.kind() == Animals.Kind.FROG).count();
	}

	private double boost(int i, Animals.Kind kind) {
		return HeroMoves.fighter(p(i)).boost(kind.boost);
	}

	private void kill(ServerPlayer by, LivingEntity what) {
		Combat.damage(what, new Combat.Blow(by, 9999, Combat.Kind.BULLET, false, what.position(), by.position()));
	}

	private void animals(GameTestSequence play) {
		var gone = new int[1];
		var was = new Vec3[1];
		double[] most = new double[1], ran = new double[1];
		play.thenExecute(() -> {
			for (int i = 0; i < 2; i++) fresh(i, 2);
			aside();
			check(Todo.of(p(0)) == 0, "nothing done yet: " + Todo.of(p(0)));
			fresh(2, 5);
			check(Todo.of(p(2)) == Payloads.Todo.LEVEL_5, "level 5: " + Todo.of(p(2)));
			fresh(2, 10);
			check(Todo.of(p(2)) == (Payloads.Todo.LEVEL_5 | Payloads.Todo.LEVEL_10), "and 10: " + Todo.of(p(2)));
			check(frogs() == 0 && life().now < Animals.FIRST, "no frogs in the first minute");
			check(life().animals().all().size() == 3, "but a sheep, a cow and a pig: " + life().animals().all());
		});
		for (var kind : new Animals.Kind[] {Animals.Kind.SHEEP, Animals.Kind.COW, Animals.Kind.PIG}) {
			play.thenExecute(() -> {
				fresh(0, 2);
				stand(p(0), animal(kind).at().add(8, 0, 0));
			});
			until(play, 40, "it's there: " + kind, () -> animal(kind).body() != null);
			play.thenExecute(() -> {
				var body = animal(kind).body();
				gone[0] = souls(0);
				most[0] = Combat.most(p(0));
				was[0] = body.position();
				ran[0] = 0;
				// Whoever deals the last blow has it.
				Combat.damage(body, new Combat.Blow(p(1), 20, Combat.Kind.BULLET, false, body.position(), p(0).position()));
				pilots.get(0).foe = body;
			});
			until(play, 400, "shot by someone of level 2: " + kind, () -> {
				var seen = animal(kind);
				if (seen != null) ran[0] = Math.max(ran[0], seen.at().distanceTo(was[0]));
				return seen == null;
			});
			play.thenExecute(() -> {
				log("creatures: a {} takes a Haze of level 2 {} s, {} of {} shots", kind, String.format("%.1f", (ticks - began) / 20.0), pilots.get(0).hits, HeroMoves.fighter(p(0)).shots);
				check(ticks - began > 20, "not in a blink: " + (ticks - began));
				check(ran[0] > 2, "it runs: " + ran[0]);
				pilots.get(0).still();
				// Out of any camp's sight.
				stand(p(0), at(0, 0, 20));
			}).thenIdle(2).thenExecute(() -> {
				check(Math.abs(boost(0, kind) - kind.amount) < 1e-9 && boost(1, kind) == 0, kind + " makes whoever killed it stronger, and nobody else: " + boost(0, kind) + ", " + boost(1, kind));
				if (kind == Animals.Kind.COW) check(Math.abs(Combat.most(p(0)) - most[0] - 120) < 0.01, "120 more health: " + Combat.most(p(0)) + " after " + most[0]);
				check(souls(0) == gone[0], "but gives no souls");
				gone[0] = life().now;
			}).thenIdle(Animals.BACK - 20).thenExecute(() -> check(animal(kind) == null, "not back yet: " + kind)).thenIdle(35).thenExecute(() -> check(animal(kind) != null && animal(kind).body() != null, "back after a minute: " + kind))
				.thenExecute(() -> kill(p(0), animal(kind).body())).thenIdle(3).thenExecute(() -> check(Math.abs(boost(0, kind) - kind.amount) < 1e-9, "another adds nothing: " + boost(0, kind)));
		}
		play.thenExecute(() -> check(life().now > Animals.FIRST_BY, "three minutes: " + life().now));
		until(play, 100, "three frogs by now", () -> frogs() == Animals.FROGS);
		play.thenExecute(() -> {
			var all = life().animals().all().stream().filter(a -> a.kind() == Animals.Kind.FROG).toList();
			for (var a : all) for (var b : all) check(a == b || a.at().distanceTo(b.at()) > 20, "each somewhere else: " + a + " " + b);
			fresh(0, 2);
		});
		for (int i = 1; i <= Animals.MOST + 1; i++) {
			int n = i;
			until(play, 2200, "a frog", () -> animal(Animals.Kind.FROG) != null);
			play.thenExecute(() -> {
				was[0] = animal(Animals.Kind.FROG).at();
				gone[0] = animal(Animals.Kind.FROG).which();
				stand(p(0), was[0].add(was[0].x > ORIGIN.getX() ? -7 : 7, 0, 0));
			});
			until(play, 40, "it's in the world", () -> life().animals().seen(gone[0]).body() != null);
			play.thenExecute(() -> {
				if (n == 1) pilots.get(0).foe = life().animals().seen(gone[0]).body();
				else kill(p(0), life().animals().seen(gone[0]).body());
			});
			until(play, 400, "a frog falls", () -> life().animals().seen(gone[0]) == null);
			play.thenExecute(() -> {
				if (n == 1) log("creatures: a frog takes a Haze of level 2 {} s, {} hits", String.format("%.1f", (ticks - began) / 20.0), pilots.get(0).hits);
				pilots.get(0).still();
				Combat.heal(p(0), 1e6);
				stand(p(0), at(0, 0, 20));
			}).thenIdle(25).thenExecute(() -> {
				double fast = 0.05 * Math.min(n, Animals.MOST);
				check(Math.abs(boost(0, Animals.Kind.FROG) - fast) < 1e-9 && Math.abs(HeroMoves.move(p(0)).pace - 1 - fast) < 1e-6, n + " frogs: " + boost(0, Animals.Kind.FROG) + ", pace " + HeroMoves.move(p(0)).pace);
				check(frogs() <= Animals.FROGS, "never more than three: " + frogs());
			});
		}
		play.thenExecute(() -> {
			for (var kind : new Animals.Kind[] {Animals.Kind.SHEEP, Animals.Kind.COW, Animals.Kind.PIG}) Lasting.set(p(0), kind.key(), kind.boost, kind.amount, true);
		}).thenIdle(2).thenExecute(() -> {
			Combat.damage(p(0), new Combat.Blow(p(1), 9999, Combat.Kind.BULLET, false, Vec3.ZERO, Vec3.ZERO));
			for (var kind : Animals.Kind.values()) check(!Lasting.has(p(0), kind.key()), "gone with a fall: " + kind);
		}).thenIdle(2);
	}

	private Payloads.Mark mark(String kind) {
		var marks = new ArrayList<Payloads.Mark>();
		if (life().urn() != null) life().urn().marks(marks);
		return marks.stream().filter(m -> m.kind().equals(kind)).findFirst().orElse(null);
	}

	private void urn(GameTestSequence play) {
		int[] had = new int[2];
		play.thenExecute(() -> {
			fresh(0, 6);
			fresh(1, 6);
			stand(p(0), at(0, 0, 40));
			stand(p(1), at(0, 0, 30));
			life().urn().appear(new Place("urn", new Pos(0, 0, 48), 0, Map.of()));
			check(life().urn().dropoff().distanceTo(at(0, 0, -52)) < 0.6, "the farther drop-off");
			check(mark("urn") != null && mark("urn").entity() == -1 && mark("dropoff") != null, "marked for all");
		}).thenIdle(3).thenExecute(() -> stand(p(0), at(0, 0, 48))).thenIdle(4).thenExecute(() -> {
			check(life().urn().carrier() == p(0) && HeroMoves.fighter(p(0)).has(Effect.LADEN), "touched, it's carried");
			check(mark("urn").entity() == p(0).getId(), "and everyone sees by whom");
			var f = HeroMoves.fighter(p(0));
			int shots = f.shots;
			var from = p(0).position();
			HeroMoves.drive(p(0), 40, List.of(), r -> new Press(180, Press.FIRE | Press.ABILITY * 15 | HeroMove.AHEAD | (r.step() % 8 == 0 ? HeroMove.DASH_PRESSED : 0)));
			check(f.shots == shots && (f.doing() & ~dev.deadcraft.fight.Fighter.RELOADING) == 0, "no shots, no abilities");
			double far = p(0).position().distanceTo(from);
			check(far > 1.5 && far < 40 / 64.0 * 9, "they run, but don't dash: " + far);
			HeroMoves.drive(p(0), 2, List.of(), r -> new Press(180, Press.MELEE));
			check(life().urn().carrier() == null && !HeroMoves.fighter(p(0)).has(Effect.LADEN), "melee lets go of it");
		}).thenIdle(5).thenExecute(() -> {
			check(life().urn().carrier() == null, "and it isn't picked up again at once");
			stand(p(0), at(12, 0, 30));
		}).thenIdle(Urn.LIES + 5).thenExecute(() -> {
			check(life().urn().lies().distanceTo(at(0, 0, 48)) < 0.6, "left lying it goes back: " + life().urn().lies());
			stand(p(1), at(0, 0, 48));
		}).thenIdle(4).thenExecute(() -> {
			check(life().urn().carrier() == p(1), "anyone can have it");
			had[0] = souls(0);
			had[1] = souls(1);
			pilots.get(1).go = at(0, 0, 30);
		}).thenIdle(20).thenExecute(() -> pilots.get(1).go = at(12, 0, -10)).thenIdle(140).thenExecute(() -> pilots.get(1).go = at(14, 0, -52)).thenIdle(140).thenExecute(() -> pilots.get(1).go = at(0, 0, -52));
		until(play, 400, "brought in", () -> life().urn().carrier() == null);
		play.thenExecute(() -> {
			check(souls(1) - had[1] >= 500 && souls(0) == had[0], "souls for whoever brought it: " + (souls(1) - had[1]));
			check(life().urn().lies() == null && mark("urn") == null, "and that was it");
			check(!HeroMoves.fighter(p(1)).has(Effect.LADEN), "both hands free");
			pilots.get(1).still();
			// Killed, they drop it.
			life().urn().appear(new Place("urn", new Pos(0, 0, 48), 0, Map.of()));
			stand(p(1), at(0, 0, 48));
		}).thenIdle(4).thenExecute(() -> {
			check(life().urn().carrier() == p(1), "carried once more");
			stand(p(1), at(10, 0, 38));
		}).thenIdle(4).thenExecute(() -> Combat.damage(p(1), new Combat.Blow(p(0), 9999, Combat.Kind.BULLET, false, Vec3.ZERO, Vec3.ZERO))).thenIdle(3).thenExecute(() -> {
			check(life().urn().lies() != null && life().urn().lies().distanceTo(at(10, 0, 38)) < 1.5, "it lies where they fell: " + life().urn().lies());
		});
	}
}
