package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.Match.Phase;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Fighting on a real server, after {@link MatchGameTest}'s matches: damage by distance, whom shots meet, and bots left to themselves. */
final class FightGameTest {
	private static final Match.Rules ENDLESS = new Match.Rules(2, 0, 90_000, 90_000, 91_000, 5), FULL = new Match.Rules(20, 0, 90_000, 2400, 7200, 5);
	private static final double B = 64;

	private final GameTestHelper test;
	private MatchRunner runner;
	private int ticks, began;
	/** Somebody hit somebody. */
	private boolean killed;
	private ServerPlayer a, b;
	private BlockPos strip;
	/** Blows since the last {@link #place}, each as what it did and what it should have, by its distance. */
	private final List<double[]> blows = new ArrayList<>();

	FightGameTest(GameTestHelper test) {
		this.test = test;
	}

	private void check(boolean ok, String what) {
		test.assertTrue(ok, what);
	}

	private static boolean near(double x, double y, double by) {
		return Math.abs(x - y) <= by;
	}

	private ServerPlayer bot(int i) {
		return test.getLevel().getServer().getPlayerList().getPlayerByName("Bot" + i);
	}

	void fights(GameTestSequence play) {
		var server = test.getLevel().getServer();
		play.thenExecute(() -> {
			// A server's tick here takes as long as it takes: for fighting, a twentieth of a second.
			HeroMoves.clock = () -> ticks / 20.0;
			EachTick.run(() -> ticks++);
			var arena = ArenaWorld.own(server) == null ? ArenaWorld.load(server) : ArenaWorld.own(server);
			try {
				// Asked for by itself, it comes before any arena.
				if (arena == null) arena = ArenaWorld.build(server, new net.minecraft.core.BlockPos(0, 100, 0), true);
			} catch (ArenaWorld.CantBuild e) {
				throw new IllegalStateException(e);
			}
			runner = DhgServer.use(server, arena, ENDLESS);
			Bots.paused = true;
			Combat.watch = (blow, did) -> blows.add(new double[] {did, Arms.of(HeroMoves.hero(blow.from()).fileName()).gun().damage(blow.at().distanceTo(blow.origin()) * B, 1) * (blow.head() ? Arms.headShot(Arms.of(HeroMoves.hero(blow.from()).fileName()), Arms.of("gigawatt")) : 1)});
			check(Bots.set(server, 2) == null, "two bots");
			a = bot(1);
			b = bot(2);
			strip = runner.arena().origin().offset(-20, 24, 0);
			for (int x = 0; x < 42; x++) for (int z = -4; z <= 4; z++) test.getLevel().setBlock(strip.offset(x, 0, z), Blocks.GLASS.defaultBlockState(), 2);
		}).thenIdle(3);
		for (Hero hero : Hero.values()) {
			play.thenExecute(() -> {
				check(runner.pick(a, hero) == null && runner.pick(b, Hero.SEVEN) == null, "picked");
				check(runner.start() == null, "a match of bots");
			}).thenWaitUntil(() -> check(runner.match().phase() == Phase.RUNNING && HeroMoves.moves(a) && HeroMoves.moves(b), "begun")).thenIdle(2);
			for (int far : new int[] {5, 15, 30}) play.thenExecute(() -> place(far)).thenIdle(5).thenExecute(() -> shoot(hero, far)).thenIdle(45).thenExecute(() -> hurt(hero, far));
			play.thenExecute(() -> runner.match().stop()).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "over")).thenIdle(2);
		}
		play.thenExecute(() -> {
			runner.pick(a, Hero.HAZE);
			runner.pick(b, Hero.ABRAMS);
			runner.start();
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.RUNNING && HeroMoves.moves(a) && HeroMoves.moves(b), "begun")).thenIdle(2)
			.thenExecute(() -> place(1.8)).thenIdle(20).thenExecute(this::melee).thenIdle(20).thenExecute(this::parry).thenIdle(60)
			.thenExecute(() -> place(15)).thenIdle(20).thenExecute(this::rewinds).thenIdle(20).thenExecute(this::late).thenIdle(2)
			.thenExecute(this::doors)
			.thenExecute(() -> runner.match().stop()).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "over")).thenExecute(() -> {
				for (int x = 0; x < 42; x++) for (int z = -4; z <= 4; z++) test.getLevel().setBlock(strip.offset(x, 0, z), Blocks.AIR.defaultBlockState(), 2);
				Bots.set(server, 0);
				Bots.paused = false;
			});
		toTheDeath(play, "own", false);
		toTheDeath(play, "islands", true);
		play.thenExecute(() -> {
			Bots.set(server, 0);
			check(server.getPlayerList().getPlayerCount() == 0, "bots leave when told to");
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg map own");
			HeroMoves.clock = () -> System.nanoTime() / 1e9;
			Combat.watch = (blow, did) -> {};
		});
	}

	/** On the strip, that many blocks apart, looking at one another. */
	private void place(double far) {
		blows.clear();
		Combat.fresh(a);
		Combat.fresh(b);
		a.connection.teleport(strip.getX() + 2.5, strip.getY() + 1, strip.getZ() + 0.5, -90, 0);
		b.connection.teleport(strip.getX() + 2.5 + far, strip.getY() + 1, strip.getZ() + 0.5, 90, 0);
		wait(a, 8);
		wait(b, 8);
	}

	private void wait(ServerPlayer p, int steps) {
		HeroMoves.drive(p, steps, List.of(), r -> new Press(p == a ? -90 : 90, 0));
	}

	private List<Payloads.Saw> now(ServerPlayer p) {
		var s = HeroMoves.latest(p);
		return List.of(s);
	}

	/** One shot at the middle of the other, from the gun. */
	private void shoot(Hero hero, int far) {
		var gun = Arms.of(hero.fileName()).gun();
		HeroMoves.drive(a, 1, now(b), r -> {
			var from = Shots.from(r.hero, -90, (x0, y0, z0, x1, y1, z1, each) -> {});
			var to = HeroMoves.body(b, -1, 0).middle(Arms.of("gigawatt")).minus(from);
			double across = Math.hypot(to.x(), to.z());
			return new Press(-90, Press.FIRE, (float) Math.toDegrees(Math.atan2(-to.x(), to.z())), (float) -Shots.drop(gun, across, to.y()));
		});
	}

	private void hurt(Hero hero, int far) {
		var arms = Arms.of(hero.fileName());
		var gun = arms.gun();
		// From the gun, which is half a block ahead of them, to the near side of the other.
		double at = far * B - 31 - 17, one = gun.damage(at, 1);
		int hits = blows.size();
		double first = hits == 0 ? 0 : blows.getFirst()[0];
		String what = hero + " at " + far + " blocks: " + hits + " of " + gun.pellets() + " hit, " + String.format("%.3f and should be %.3f", first, one);
		DhgServer.LOG.info("Deadcraft: {}", what);
		check(hits >= (gun.pellets() == 1 ? 1 : far == 5 ? 7 : far == 15 ? 2 : 1) && hits <= gun.pellets(), what);
		// A body is round, and the gun beside it: the bullet's own way there may be a little longer.
		check(near(first, one, one * 0.03 + 0.01), what);
		for (var blow : blows) check(near(blow[0], blow[1], 0.01), what + ", " + blow[0] + " for " + blow[1]);
	}

	private void melee() {
		HeroMoves.drive(a, 4, now(b), r -> new Press(-90, r.step() % 2 == 0 ? Press.MELEE : 0));
		HeroMoves.drive(a, 8, now(b), r -> new Press(-90, 0));
		check(near(Combat.most(b) - Combat.health(b), Arms.LIGHT, 0.5), "a light melee: " + (Combat.most(b) - Combat.health(b)));
	}

	private void parry() {
		var mine = HeroMoves.fighter(a);
		HeroMoves.drive(a, 40, now(b), r -> new Press(-90, 0));
		double before = Combat.health(b);
		wait(b, 2);
		HeroMoves.drive(b, 3, List.of(), r -> new Press(90, Press.PARRY));
		check(HeroMoves.fighter(b).parrying(), "parrying");
		HeroMoves.drive(a, 10, now(b), r -> new Press(-90, !mine.has(Effect.STUN) && r.step() % 4 < 2 ? Press.MELEE : 0));
		check(Combat.health(b) >= before && mine.has(Effect.STUN), "it's the other who's stunned: " + before + " to " + Combat.health(b));
		check(!HeroMoves.fighter(b).parrying() && HeroMoves.fighter(b).parryIn() == 0, "and the parry is there again");
	}

	private Payloads.Saw then;
	private Shots.Body there;

	/** A shot counts where the target was on the shooter's screen, and not where they've got to since; and only so far back. */
	private void rewinds() {
		then = HeroMoves.latest(b);
		there = HeroMoves.body(b, then.session(), then.step());
		HeroMoves.drive(b, 24, List.of(), r -> new Press(90, HeroMove.LEFT));
		double moved = Math.abs(HeroMoves.body(b, -1, 0).z() - there.z());
		check(moved > 48, "out of the way by " + moved);
		check(shot(0) > 3, "seen there");
		check(shot(24) == 0, "seen here, where it doesn't go");
	}

	private void late() {
		HeroMoves.drive(b, 30, List.of(), r -> new Press(90, 0));
		check(shot(0) == 0, "nobody's screen is that far behind");
	}

	/** At where they were then, with them seen that many steps later. What it did. */
	private double shot(int seen) {
		double before = Combat.health(b);
		HeroMoves.drive(a, 1, List.of(new Payloads.Saw(b.getId(), then.session(), then.step() + seen)), r -> {
				var from = Shots.from(r.hero, -90, (x0, y0, z0, x1, y1, z1, each) -> {});
				var to = there.middle(Arms.of("atlas")).minus(from);
				return new Press(-90, Press.FIRE, (float) Math.toDegrees(Math.atan2(-to.x(), to.z())), (float) -Shots.drop(r.fighter.arms.gun(), Math.hypot(to.x(), to.z()), to.y()));
			});
			HeroMoves.drive(a, 10, List.of(), r -> new Press(-90, 0));
			return before - Combat.health(b);
	}

	private void doors() {
		Combat.fresh(b);
		double most = Combat.most(b);
		check(most == 760, "Abrams' health: " + most);
		b.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 5);
		check(near(Combat.health(b), most * 0.75, 1), "what Minecraft does counts by its share: " + Combat.health(b));
		Combat.heal(b, 100);
		check(near(Combat.health(b), most * 0.75 + 100, 1), "healed: " + Combat.health(b));
		check(b.getHealth() < b.getMaxHealth() && b.getHealth() > 15, "and Minecraft sees it: " + b.getHealth());
		Combat.souls(b, 600);
		check(Combat.level(b) == 3 && Combat.most(b) == 760 + 2 * 51, "levels: " + Combat.level(b) + ", " + Combat.most(b));
		Combat.effect(b, Effect.WEAK, 0.5, 5);
		double before = Combat.health(b), did = Combat.damage(b, new Combat.Blow(a, 100, Combat.Kind.ABILITY, false, b.position(), a.position()));
		check(did == 150 && near(before - Combat.health(b), 150, 0.01), "weaker: " + did);
		Combat.item(b, dev.deadcraft.server.match.Loot.ITEMS.getFirst());
		check(java.util.stream.IntStream.range(0, 36).anyMatch(i -> DeadlockItems.idOf(b.getInventory().getItem(i)).equals("upgrade_clip_size")), "given an item");
		check(Combat.damage(b, new Combat.Blow(a, 5000, Combat.Kind.BULLET, true, b.position(), a.position())) > 0 && b.isSpectator(), "and that's the end of them");
		check(near(Combat.most(b), 760, 0), "souls are gone with them");
	}

	/** Two bots, left to themselves from their pedestals. */
	private void toTheDeath(GameTestSequence play, String map, boolean islands) {
		var server = test.getLevel().getServer();
		play.thenExecute(() -> {
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), islands ? "dhg map islands" : "dhg map own");
			runner = DhgServer.use(server, DhgServer.runner().arena(), FULL);
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg bots 2");
			check(Bots.count() == 2, "/dhg bots");
			a = bot(1);
			b = bot(2);
		}).thenIdle(3).thenExecute(() -> {
			check(runner.start() == null, "a match of bots on " + map);
			began = ticks;
			killed = false;
			Combat.watch = (blow, did) -> killed |= !HeroMoves.hero(blow.from()).fileName().isEmpty() && blow.from() != null && runner.match().phase() == Phase.RUNNING;
		}).thenWaitUntil(() -> {
			if (ticks % 100 == 0) DhgServer.LOG.info("Deadcraft: {} s: {} {} / {} {}", (ticks - began) / 20, at(a), String.format("%.0f", Combat.health(a)), at(b), String.format("%.0f", Combat.health(b)));
			check(runner.match().phase() == Phase.ENDED, "one of them wins on " + map);
		}).thenExecute(() -> {
			var last = runner.match().alive();
			DhgServer.LOG.info("Deadcraft: bots on {}: over in {} s, {} left with {}", map, (ticks - began) / 20, last.size(), last.contains(a.getUUID()) ? Combat.health(a) : Combat.health(b));
			check(last.size() == 1, "and doesn't fall with the other");
			check(killed, "by the other's hand");
			var status = com.google.gson.JsonParser.parseString(Status.json(server, runner)).getAsJsonObject();
			String winner = (last.contains(a.getUUID()) ? a : b).getScoreboardName();
			check(status.get("phase").getAsString().equals("ENDED") && status.get("last_winner").getAsString().equals(winner) && status.getAsJsonArray("players").size() == 2, "the control panel's file: " + status);
			try {
				var file = java.nio.file.Files.createTempDirectory("deadcraft").resolve(Status.FILE);
				Status.write(file, "{}");
				Status.write(file, status.toString());
				check(java.nio.file.Files.readString(file).equals(status.toString()), "written over the last one");
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
			// On the islands one can also fall by oneself, long after the last blow: nobody's kill.
			for (var e : status.getAsJsonArray("players")) {
				var one = e.getAsJsonObject();
				boolean won = one.get("name").getAsString().equals(winner);
				check(one.get("alive").getAsBoolean() == won && (one.get("kills").getAsInt() == (won ? 1 : 0) || map.contains("islands") && one.get("kills").getAsInt() == 0) && one.has("hero"), "the control panel's file: " + status);
			}
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "back")).thenExecute(() -> Bots.set(server, 0)).thenIdle(2);
	}

	private String at(ServerPlayer p) {
		var o = runner.arena().origin();
		return p.getScoreboardName() + (p.isSpectator() ? " out" : String.format(" %.1f %.1f %.1f", p.getX() - o.getX(), p.getY() - o.getY(), p.getZ() - o.getZ()));
	}
}
