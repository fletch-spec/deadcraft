package dev.deadcraft.server;

import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.Match.Phase;
import dev.deadcraft.server.match.TestArena.Pos;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A match's four stages: which boss comes when, what killing it gives, one that nobody kills, its followers, the urns, and how the match ends after the last. */
final class StagesGameTest {
	/** Back after a second or two; once the last boss is dead the border closes in 100 ticks, and altogether from 120 to 160. */
	private static final Match.Rules RULES = new Match.Rules(2, 0, 90_000, 0, 100, 5, 27 * 60 * 20, 20, 10, 120, 160, 30, true);
	private static final BlockPos ORIGIN = new BlockPos(3000, 100, 3000);
	/** Far from the Captain's square, with two walls for his followers to come from between; and near it. */
	private static final Vec3 AWAY = new Vec3(-6, 0, 48), NEAR = new Vec3(0, 0, 0);

	private final GameTestHelper test;
	private final MinecraftServer server;
	private MatchRunner runner;
	private final ServerPlayer[] p = new ServerPlayer[3];
	private BlockState[] before;
	private int ticks, began, mark, hurt;
	private double had;
	private Vec3 urn;
	private String bad;

	StagesGameTest(GameTestHelper test) {
		this.test = test;
		server = test.getLevel().getServer();
	}

	private void check(boolean ok, String what) {
		test.assertTrue(ok, what);
	}

	private MapLife life() {
		return runner.life();
	}

	private Bosses.Boss boss(int i) {
		return life().bosses().all().get(i);
	}

	private Vec3 at(Vec3 v) {
		return new Vec3(ORIGIN.getX() + 0.5 + v.x, ORIGIN.getY() + v.y, ORIGIN.getZ() + 0.5 + v.z);
	}

	private void stand(ServerPlayer who, Vec3 there) {
		HeroMoves.change(who, h -> h.vx = h.vy = h.vz = 0);
		who.connection.teleport(there.x, there.y, there.z, 0, 0);
	}

	/** To the square of that boss, a few blocks from its middle. */
	private void visit(Bosses.Boss boss, ServerPlayer... who) {
		for (int i = 0; i < who.length; i++) stand(who[i], boss.middle.add(3 * i - 3, 0, 9));
	}

	/** That share of all of its health. */
	private void hurt(Bosses.Boss boss, ServerPlayer by, double share) {
		Combat.damage(boss.body(), new Combat.Blow(by, boss.toGo() / boss.left * share, Combat.Kind.BULLET, false, boss.middle, by.position()));
	}

	private void fall(ServerPlayer who, ServerPlayer by) {
		check(Combat.damage(who, new Combat.Blow(by, 99_999, Combat.Kind.BULLET, false, who.position(), by.position())) > 0, "down");
	}

	private GameTestSequence until(GameTestSequence play, int most, String what, BooleanSupplier so) {
		return play.thenExecute(() -> began = ticks).thenWaitUntil(() -> {
			if (ticks - began > most && !so.getAsBoolean() && bad == null) bad = "not within " + most + " ticks: " + what;
			check(so.getAsBoolean(), what);
		});
	}

	private BlockState[] blocks() {
		int r = CreaturePlan.HALF + 8, low = CreaturePlan.BOTTOM - 4, high = CreaturePlan.TOP + 8, n = 0;
		var all = new BlockState[(2 * r + 1) * (2 * r + 1) * (high - low + 1)];
		var at = new BlockPos.MutableBlockPos();
		for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = low; y <= high; y++) all[n++] = server.overworld().getBlockState(at.setWithOffset(ORIGIN, x, y, z));
		return all;
	}

	private void unchanged() {
		var now = blocks();
		int changed = 0;
		for (int i = 0; i < now.length; i++) if (now[i] != before[i]) changed++;
		check(changed == 0, changed + " blocks changed");
	}

	private void force(boolean to) {
		int r = CreaturePlan.HALF + 16;
		for (int x = ORIGIN.getX() - r; x <= ORIGIN.getX() + r; x += 16) for (int z = ORIGIN.getZ() - r; z <= ORIGIN.getZ() + r; z += 16) server.overworld().setChunkForced(x >> 4, z >> 4, to);
	}

	/** Every tick: nobody dies by accident, and what always holds. */
	private void tick() {
		ticks++;
		if (bad != null) test.fail(bad);
		if (runner == null || runner.match().phase() != Phase.RUNNING || life().followers() == null) return;
		if (Combat.health(p[0]) < Combat.most(p[0]) - 1) hurt++;
		if (runner.match().comingBack()) for (var one : p) if (runner.match().isAlive(one.getUUID())) Combat.heal(one, 1e6);
		var followers = life().followers().bodies();
		if (followers.size() > Followers.EACH) test.fail(followers.size() + " followers for one");
		if (!followers.isEmpty() && life().stages().boss() == null) test.fail("followers without a boss");
		long there = life().bosses().all().stream().limit(4).filter(b -> b.here()).count();
		if (there > 1) test.fail(there + " bosses at once");
	}

	void stages(GameTestSequence play) {
		play.thenExecute(() -> {
			HeroMoves.clock = () -> ticks / 20.0;
			EachTick.run(this::tick);
			Bots.paused = true;
			force(true);
			var arena = ArenaWorld.built(server, ORIGIN, new CreaturePlan(true, 0, 0));
			for (int x = -10; x <= 10; x++) for (int y = -1; y < 5; y++) for (int z : new int[] {21, 37}) server.overworld().setBlock(ORIGIN.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
			runner = DhgServer.use(server, arena, RULES);
			check(Bots.set(server, 3) == null, "three");
			for (int i = 0; i < 3; i++) p[i] = server.getPlayerList().getPlayerByName("Bot" + (i + 1));
			check(runner.pick(p[0], Hero.HAZE) == null && runner.pick(p[1], Hero.ABRAMS) == null && runner.pick(p[2], Hero.SEVEN) == null && runner.start() == null, "a match");
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.RUNNING && HeroMoves.moves(p[0]), "begun")).thenIdle(5).thenExecute(() -> {
			before = blocks();
			for (int i = 0; i < 4; i++) check(boss(i).key.equals(Bosses.NAMES.get(i)) && !boss(i).out, "four, and none is there yet");
			check(runner.lastCircle() == null && runner.inside(at(NEAR).x, at(NEAR).z, 3600) > 40, "nobody knows yet when the border closes");
			for (var one : p) Combat.souls(one, 1000);
			stand(p[0], at(AWAY));
			stand(p[1], at(NEAR));
			stand(p[2], at(NEAR).add(2, 0, 0));
		});
		captain(play);
		warden(play);
		last(play);
		play.thenExecute(() -> {
			Bots.set(server, 0);
			Bots.paused = false;
			HeroMoves.clock = () -> System.nanoTime() / 1e9;
			runner = null;
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dhg map own");
			force(false);
		}).thenIdle(2);
	}

	private void captain(GameTestSequence play) {
		until(play, Stages.FIRST + 5, "the first boss", () -> boss(0).out);
		play.thenExecute(() -> {
			check(life().now >= Stages.FIRST && life().now < Stages.FIRST + 3, "at minute 3: " + life().now);
			check(life().stages().says().equals("Stage 1 of 4: the Illager Captain"), life().stages().says());
			check(life().urn().lies() == null, "no urn yet");
			check(life().followers().bodies().isEmpty(), "nor followers");
			life().followers().hurry();
		});
		until(play, 400, "followers for whoever is far away", () -> !life().followers().bodies().isEmpty());
		play.thenExecute(() -> {
			for (var b : life().followers().bodies()) {
				double far = b.distanceTo(p[0]);
				check(far > 12 && far < 27, "neither beside them nor far off: " + far);
				check(b.distanceTo(p[1]) > 20, "none for those near the boss");
				check(!runner.dangerous(b.position()) && !b.shouldBeSaved(), "not in a camp or a square: " + b.position());
				check(b.getMaxHealth() * 10 / BotGoals.dps(p[0], HeroMoves.fighter(p[0])) < 7, "soon dead: " + b.getMaxHealth() + " at " + BotGoals.dps(p[0], HeroMoves.fighter(p[0])));
			}
			hurt = 0;
		});
		until(play, 600, "they come up to them and hurt them", () -> hurt > 0 && life().followers().nearest(p[0], 13) != null);
		play.thenExecute(() -> {
			int souls = Combat.souls(p[0]), n = life().followers().bodies().size();
			var one = life().followers().nearest(p[0], 13);
			Combat.damage(one, new Combat.Blow(p[0], 9999, Combat.Kind.BULLET, false, one.position(), p[0].position()));
			check(!one.isAlive() && life().followers().bodies().size() == n - 1, "one less");
			check(Combat.souls(p[0]) - souls == Math.round(Followers.souls(life().now)), "souls for it: " + (Combat.souls(p[0]) - souls));
			life().followers().hurry();
		});
		until(play, 1500, "more of them", () -> !life().followers().bodies().isEmpty());
		// Whoever they came for falls, and they go too.
		play.thenExecute(() -> fall(p[0], p[1])).thenIdle(2).thenExecute(() -> check(life().followers().bodies().isEmpty(), "gone with whom they came for"));
		until(play, 60, "back again", () -> runner.match().isAlive(p[0].getUUID()));
		until(play, Urn.AFTER, "an urn in the first stage", () -> life().urn().lies() != null);
		play.thenExecute(() -> {
			check(life().now - boss(0).came >= Urn.AFTER, "and not before its time");
			urn = life().urn().lies();
			stand(p[0], at(AWAY));
			life().followers().hurry();
		});
		until(play, 1500, "followers once more", () -> !life().followers().bodies().isEmpty());
		play.thenExecute(() -> {
			mark = Combat.souls(p[2]);
			visit(boss(0), p);
		}).thenIdle(3).thenExecute(() -> {
			for (var one : p) runner.rolls().clear(List.of(one));
			hurt(boss(0), p[2], 0.05);
			hurt(boss(0), p[0], 0.25);
			check(!boss(0).fallen, "still there: " + boss(0).left);
			hurt(boss(0), p[1], 1);
			check(boss(0).fallen && boss(0).by == p[1], "down");
			for (var one : p) stand(one, at(NEAR));
		}).thenIdle(2).thenExecute(() -> {
			check(life().followers().bodies().isEmpty(), "its followers go with it");
			check(Combat.souls(p[2]) - mark == boss(0).souls(), "souls for everyone who hurt it");
			check(runner.rolls().open(p[1].getUUID()) == 2, "an item for the last blow, and a choice");
			check(runner.rolls().open(p[0].getUUID()) == 1 && runner.rolls().open(p[2].getUUID()) == 0, "a choice for whoever did a fair part, and for nobody else");
			check(runner.rolls().choices(p[0]).stream().map(Prize::name).toList().equals(List.of("More health", "More spirit", "More gun damage")), "one of three: " + runner.rolls().choices(p[0]));
			had = Combat.most(p[0]);
			check(runner.take(p[0], 0, 0) == null && runner.take(p[1], 0, 0) == null && runner.take(p[1], 0, 1) == null, "taken");
		}).thenIdle(3).thenExecute(() -> {
			check(Combat.most(p[0]) == had + Spoils.HEALTH, "more health: " + Combat.most(p[0]) + " after " + had);
			check(Lasting.sum(p[1], dev.deadcraft.fight.Boost.SPIRIT) == Spoils.SPIRIT, "more spirit");
			check(life().stages().boss() == null && life().stages().says().startsWith("the Warden in "), life().stages().says());
			fall(p[0], p[1]);
		}).thenIdle(3);
		until(play, 60, "back again", () -> runner.match().isAlive(p[0].getUUID()));
		play.thenIdle(3).thenExecute(() -> check(Combat.most(p[0]) == had + Spoils.HEALTH, "for good: also after a fall"));
	}

	/** Nobody kills this one. */
	private void warden(GameTestSequence play) {
		play.thenExecute(() -> mark = life().now);
		until(play, Stages.BETWEEN + 5, "the second boss", () -> boss(1).out);
		play.thenExecute(() -> {
			check(boss(1).came - mark > Stages.BETWEEN - 100 && boss(1).from == boss(1).came, "a minute after the first has fallen: " + (boss(1).came - mark));
			check(!boss(2).out && !boss(3).out, "and no other");
			for (var one : p) stand(one, at(NEAR));
		});
		until(play, Urn.AFTER + 5, "the second urn", () -> life().urn().lies() != null && !life().urn().lies().equals(urn));
		play.thenExecute(() -> urn = life().urn().lies());
		until(play, Bosses.Boss.STAYS, "it loses its strength", () -> boss(1).fading());
		play.thenExecute(() -> {
			check(life().now - boss(1).came == Bosses.Boss.STAYS, "after four minutes: " + (life().now - boss(1).came));
			visit(boss(1), p[0], p[2]);
		}).thenIdle(3).thenExecute(() -> {
			for (var one : p) runner.rolls().clear(List.of(one));
			hurt(boss(1), p[0], 0.1);
			hurt(boss(1), p[2], 0.01);
			had = boss(1).left;
			for (var one : p) stand(one, at(NEAR));
		}).thenIdle(300).thenExecute(() -> check(boss(1).left < had - 0.25, "with nobody there it doesn't heal any more: " + had + ", " + boss(1).left));
		play.thenExecute(() -> mark = Combat.souls(p[2]));
		until(play, Bosses.Boss.FADES, "gone by itself", () -> boss(1).fallen);
		play.thenExecute(() -> {
			check(life().now - boss(1).came <= Bosses.Boss.STAYS + Bosses.Boss.FADES + 2, "in time: " + (life().now - boss(1).came));
			check(boss(1).body() == null || !boss(1).body().isAlive(), "and its body too");
		}).thenIdle(2).thenExecute(() -> {
			check(runner.rolls().open(p[0].getUUID()) == 1, "whoever did their part of it chooses");
			check(runner.rolls().open(p[1].getUUID()) == 0 && runner.rolls().open(p[2].getUUID()) == 0 && Combat.souls(p[2]) == mark, "the others get nothing");
			had = Combat.most(p[0]);
			check(runner.take(p[0], 0, 0) == null, "taken");
		}).thenIdle(3).thenExecute(() -> check(Combat.most(p[0]) == had + Spoils.HEALTH && Lasting.sum(p[0], dev.deadcraft.fight.Boost.MORE_HEALTH) == 2 * Spoils.HEALTH, "they add up"));
		// The other three go by themselves too, on two bodies or in the air.
		for (var name : List.of("captain", "wither", "dragon")) {
			play.thenExecute(() -> life().bosses().add(new Place("boss", new Pos(0, 0, 0), 0, Map.of("name", name, "half", "12", "high", "20")))).thenWaitUntil(() -> check(life().bosses().last().body() != null, "there"))
				.thenExecute(() -> {
					life().bosses().last().came = life().now - Bosses.Boss.STAYS;
					// Not all of this again.
					life().bosses().last().left = 0.1;
				});
			until(play, Bosses.Boss.FADES + 5, name + " gone by itself", () -> life().bosses().last().fallen);
			play.thenIdle(2).thenExecute(() -> check(life().bosses().last().body() == null || !life().bosses().last().body().isAlive(), name + "'s body too"));
		}
	}

	private void last(GameTestSequence play) {
		for (int i = 2; i < 4; i++) {
			int which = i;
			until(play, Stages.BETWEEN + 5, "the next boss", () -> boss(which).out);
			play.thenIdle(Urn.AFTER + 3).thenExecute(() -> {
				check(life().urn().lies().equals(urn) == (which == 3), "an urn in the third stage, and none in the last");
				urn = life().urn().lies();
				check(runner.match().comingBack() && runner.match().closing() < 0, "still coming back");
				visit(boss(which), p[1]);
			}).thenIdle(3).thenExecute(() -> {
				hurt(boss(which), p[1], 1);
				check(boss(which).fallen, "down: " + which);
				for (var one : p) stand(one, at(NEAR));
			}).thenIdle(3);
		}
		play.thenExecute(() -> {
			unchanged();
			var last = runner.lastCircle();
			check(!runner.match().comingBack() && runner.match().shrinking(), "the last one has fallen: no more lives");
			check(last != null && last.name().equals("the Ender Dragon") && Math.abs(last.x() - boss(3).middle.x) < 0.1 && Math.abs(last.z() - boss(3).middle.z) < 0.1, "the border closes on its square: " + last);
			check(runner.inside(last.x(), last.z(), 5) > 5 && runner.inside(at(new Vec3(-50, 0, -50)).x, at(new Vec3(-50, 0, -50)).z, 5) < 0, "and everyone can know where it will be");
			fall(p[2], p[1]);
		}).thenIdle(2).thenExecute(() -> {
			check(!runner.match().alive().contains(p[2].getUUID()) && runner.match().alive().size() == 2, "final");
			var border = server.overworld().getWorldBorder();
			check(border.getSize() < 2 * CreaturePlan.HALF, "it's closing");
		}).thenWaitUntil(() -> check(runner.match().closed(), "closed")).thenExecute(() -> {
			var border = server.overworld().getWorldBorder();
			check(Math.abs(border.getCenterX() - boss(3).middle.x) < 1.5 && Math.abs(border.getCenterZ() - boss(3).middle.z) < 1.5, "round there: " + border.getCenterX() + ", " + border.getCenterZ());
			stand(p[0], boss(3).middle);
			stand(p[1], boss(3).middle);
		});
		until(play, 2000, "it ends by itself", () -> runner.match().phase() == Phase.LOBBY);
		play.thenExecute(() -> {
			for (var one : p) check(Lasting.sum(one, dev.deadcraft.fight.Boost.MORE_HEALTH) == 0, "and nothing of it is left");
			unchanged();
		});
	}
}
