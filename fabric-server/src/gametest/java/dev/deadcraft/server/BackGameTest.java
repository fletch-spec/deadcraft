package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Loot;
import dev.deadcraft.server.match.Loot.Had;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.Match.Phase;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Falling and coming back, what items do to whoever carries them, and a match that ends though nobody does anything. */
final class BackGameTest {
	/** Back after 20 ticks, then 40, until 200 after the start; the border closes until 260, and altogether from 300 to 340. */
	private static final Match.Rules LIVES = new Match.Rules(2, 0, 90_000, 200, 260, 5, 200, 20, 20, 300, 340);

	private final GameTestHelper test;
	private final MinecraftServer server;
	private MatchRunner runner;
	private ServerPlayer a, b;
	private int ticks, had, souls;

	BackGameTest(GameTestHelper test) {
		this.test = test;
		server = test.getLevel().getServer();
	}

	private void check(boolean ok, String what) {
		test.assertTrue(ok, what);
	}

	private static Had item(String id, boolean enhanced) {
		return new Had(Loot.of("upgrade_" + id), enhanced);
	}

	private double hurt(double amount) {
		return Combat.damage(b, new Combat.Blow(a, amount, Combat.Kind.BULLET, false, b.position(), a.position()));
	}

	void back(GameTestSequence play) {
		play.thenExecute(() -> {
			HeroMoves.clock = () -> ticks / 20.0;
			EachTick.run(() -> ticks++);
			var arena = ArenaWorld.own(server) == null ? ArenaWorld.load(server) : ArenaWorld.own(server);
			try {
				if (arena == null) arena = ArenaWorld.build(server, new net.minecraft.core.BlockPos(0, 100, 0), true);
			} catch (ArenaWorld.CantBuild e) {
				throw new IllegalStateException(e);
			}
			runner = DhgServer.use(server, arena, LIVES);
			Bots.paused = true;
			check(Bots.set(server, 2) == null, "two bots");
			a = server.getPlayerList().getPlayerByName("Bot1");
			b = server.getPlayerList().getPlayerByName("Bot2");
		}).thenIdle(3).thenExecute(() -> {
			check(runner.pick(a, Hero.HAZE) == null && runner.pick(b, Hero.ABRAMS) == null && runner.start() == null, "begins");
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.RUNNING && HeroMoves.moves(a) && HeroMoves.moves(b), "begun")).thenIdle(2).thenExecute(() -> {
			Combat.souls(a, 200);
			Combat.souls(b, 1000);
			Carried.give(b, item("health", false));
			Carried.give(b, item("improved_stamina", true));
			Carried.give(b, item("clip_size", false));
			Carried.give(b, item("improved_bullet_armor", false));
		}).thenIdle(2).thenExecute(() -> {
			var arms = Arms.of("atlas");
			check(Combat.most(b) == arms.health(4) + 210, "more health: " + Combat.most(b));
			HeroMoves.drive(b, 1, java.util.List.of(), r -> new dev.deadcraft.fight.Press(0, 0));
			check(HeroMoves.move(b).mostStamina() == HeroMoves.move(a).mostStamina() + 2, "more stamina: " + HeroMoves.move(b).mostStamina());
			check(HeroMoves.fighter(b).magazine() == Math.round(arms.gun().magazine() * 1.3), "a bigger magazine: " + HeroMoves.fighter(b).magazine());
			check(Math.abs(hurt(100) - 65) < 1e-6, "a third less from bullets");
			Carried.give(b, item("health", true));
			check(Carried.of(b).size() == 4 && Carried.of(b).contains(item("health", true)), "a better one takes the plain one's place");
			for (var i : Loot.ITEMS) if (i.tier() == 2 && Carried.of(b).size() < Carried.MOST) Carried.give(b, new Had(i, false));
			Carried.give(b, item("chonky", false));
			check(Carried.of(b).size() == Carried.MOST && Carried.of(b).contains(item("chonky", false)) && !Carried.of(b).contains(item("clip_size", false)), "with full hands it's for the worst of them: " + Carried.of(b));
			had = Carried.of(b).size();
			// Three frogs, and something that lasts.
			Lasting.set(b, Animals.Kind.FROG.key(), Animals.Kind.FROG.boost, 0.15, true);
			Lasting.set(b, "boss:warden", Animals.Kind.FROG.boost, 0.02, false);
			Carried.count(b);
			check(Math.abs(HeroMoves.fighter(b).boost(Animals.Kind.FROG.boost) - 0.17) < 1e-9 && Animals.frogs(b) == 3, "faster: " + HeroMoves.fighter(b).boost(Animals.Kind.FROG.boost));
			check(hurt(9000) > 0, "down");
			check(b.gameMode() == GameType.SPECTATOR && !runner.match().isAlive(b.getUUID()) && runner.match().alive().size() == 2, "watching, but still in the match");
			check(Combat.souls(b) == 850, "some souls lost: " + Combat.souls(b));
			check(Combat.souls(a) == 200 + 150 + MatchRunner.KILL_SOULS, "and the other's: " + Combat.souls(a));
			check(runner.rolls().open(a.getUUID()) == 1 && Carried.of(b).size() == had, "who chooses one of the items");
			var before = Carried.of(b);
			check(runner.take(a, 0, 0) == null && Loot.has(before, Carried.of(a).getFirst()), "one of theirs: " + Carried.of(a));
			had--;
			check(Carried.of(b).size() == had && !Loot.has(Carried.of(b), Carried.of(a).getFirst()), "which they have no longer");
			// What's tested from here on is there again.
			if (!Carried.of(b).contains(item("health", true))) Carried.give(b, item("health", true));
			had = Carried.of(b).size();
		}).thenIdle(18).thenExecute(() -> check(b.isSpectator(), "not yet")).thenIdle(4).thenExecute(() -> {
			check(b.gameMode() == GameType.ADVENTURE && runner.match().isAlive(b.getUUID()), "back");
			check(Combat.health(b) == Combat.most(b) && Combat.most(b) > 1200, "with all their health: " + Combat.health(b) + " of " + Combat.most(b));
			check(Carried.of(b).size() == had && Combat.souls(b) == 850, "their items and the rest of their souls");
			Carried.count(b);
			check(Math.abs(HeroMoves.fighter(b).boost(Animals.Kind.FROG.boost) - 0.02) < 1e-9 && Animals.frogs(b) == 0, "what an animal gave is gone with the fall, and only that: " + HeroMoves.fighter(b).boost(Animals.Kind.FROG.boost));
			// Out and back in again heals nobody.
			b.hurtServer(b.level(), b.level().damageSources().generic(), 1);
			b.setHealth(b.getMaxHealth() * 0.4f);
			double share = Combat.health(b) / Combat.most(b), most = Combat.most(b);
			var bag = b.getInventory();
			int at = 0;
			while (!item("health", true).equals(DeadlockItems.of(bag.getItem(at)))) at++;
			var held = bag.removeItemNoUpdate(at);
			for (int i = 0; i < 2; i++) {
				Carried.count(b);
				Combat.souls(b, 0);
				if (i == 0) check(Combat.most(b) < most, "it doesn't count while it's out: " + Combat.most(b));
				check(Math.abs(Combat.health(b) / Combat.most(b) - share) < 0.02, "as hurt as before: " + Combat.health(b) / Combat.most(b) + " and " + share);
				if (i == 0) bag.setItem(at, held);
			}
			// On the cursor it's theirs still.
			b.containerMenu.setCarried(bag.removeItemNoUpdate(at));
			Carried.give(b, item("health", false));
			check(Carried.of(b).size() == had && Carried.of(b).contains(item("health", true)) && b.containerMenu.getCarried().isEmpty(), "not one more, nor a worse one: " + Carried.of(b));
			Combat.heal(b, Combat.most(b));
			check(hurt(100) == 0, "nobody can hurt them yet");
			check(runner.arena().inBorder(b) && !test.getLevel().getBlockState(b.blockPosition().below()).isAir(), "on the ground: " + b.position());
			ticks += 0;
		}).thenIdle(62).thenExecute(() -> {
			check(hurt(9000) > 0 && b.isSpectator(), "but soon");
			check(runner.match().backIn(b.getUUID()) >= 38 || runner.match().backIn(b.getUUID()) == 0, "it takes longer now: " + runner.match().backIn(b.getUUID()));
		}).thenIdle(3).thenExecute(() -> check(runner.match().backIn(b.getUUID()) > 30, "waiting: " + runner.match().backIn(b.getUUID())))
			.thenWaitUntil(() -> check(!runner.match().comingBack(), "the last lives")).thenExecute(() -> {
				check(runner.match().isAlive(b.getUUID()), "back before that");
				check(Combat.damage(a, new Combat.Blow(b, 9000, Combat.Kind.MELEE, false, a.position(), b.position())) > 0, "down for good");
			}).thenIdle(2).thenExecute(() -> check(runner.match().phase() == Phase.ENDED && runner.lastWinner().equals("Bot2") && Todo.of(b) == Payloads.Todo.WIN && Todo.of(a) == 0, "so that's the match, won: " + Todo.of(b) + ", " + Todo.of(a)))
			.thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "over")).thenIdle(2).thenExecute(() -> {
				check(Carried.of(b).isEmpty() && Combat.most(b) == Combat.most(b), "nothing carried over");
				check((Todo.of(b) & Payloads.Todo.WIN) != 0, "what they've done stays until the next");
				check(runner.start() == null, "another");
				check(Todo.of(b) == 0, "which begins with nothing done");
			}).thenIdle(3).thenExecute(() -> {
				check(Combat.most(b) == Arms.of("atlas").health(1), "and nothing of it counts: " + Combat.most(b));
				souls = 0;
			}).thenWaitUntil(() -> check(runner.match().going(), "the last circle closes")).thenExecute(() -> {
				// Both in its very middle, where the border never comes.
				var border = test.getLevel().getWorldBorder();
				var from = runner.arena().origin();
				for (var p : new net.minecraft.server.level.ServerPlayer[] {a, b}) runner.arena().send(p, new dev.deadcraft.server.match.TestArena.Spot((int) Math.floor(border.getCenterX()) - from.getX(), p.blockPosition().getY() - from.getY(), (int) Math.floor(border.getCenterZ()) - from.getZ(), 0));
			}).thenWaitUntil(() -> {
				check(++souls < 1200, "it ends by itself");
				check(runner.match().phase() == Phase.LOBBY, "over");
			}).thenExecute(() -> {
				check(souls > 20, "not at once");
				Bots.set(server, 0);
				Bots.paused = false;
				HeroMoves.clock = () -> System.nanoTime() / 1e9;
			});
	}
}
