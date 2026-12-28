package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.Match.Phase;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * For testing a hero's abilities on a real server: three stand-ins on a wide glass floor in the sky, in a match that doesn't end. The first
 * casts; the others stand there. Every tick each makes a twentieth of a second's steps, by {@link #keys}, {@link #theirs} and nothing. A hero's
 * test is a class of its own that adds its steps to the sequence in {@link #tests}.
 */
abstract class SpellGameTest {
	private static final Match.Rules ENDLESS = new Match.Rules(2, 0, 90_000, 90_000, 91_000, 5);
	protected static final double B = 64;
	/** Half the floor's length and width, blocks. The caster stands at its middle. */
	protected static final int LONG = 30, WIDE = 14;

	/** One blow that counted: when, seconds since {@link #place}, and how much it did. */
	protected record Did(double at, Combat.Blow blow, double amount) {}

	protected final GameTestHelper test;
	private final Hero hero;
	protected MatchRunner runner;
	/** The caster, and whom they aim at, and one more. */
	protected ServerPlayer a, b, c;
	protected BlockPos middle;
	/** What the caster and the one they aim at press now, as {@link Press}'s bits. */
	protected IntSupplier keys = () -> 0, theirs = () -> 0;
	/** Whom or what the caster looks at; the middle of {@link #b} when null. */
	protected Vec3 lookAt;
	protected final List<Did> did = new ArrayList<>();
	private static int ticks;
	private int placed, tapped;
	/** Ticks the caster's steps don't arrive for; then they come all at once. */
	protected int late;
	private int waiting;
	private double rest;
	private boolean on;

	SpellGameTest(GameTestHelper test, Hero hero) {
		this.test = test;
		this.hero = hero;
	}

	/** Adds this hero's steps. */
	protected abstract void tests(GameTestSequence play);

	protected void check(boolean ok, String what) {
		test.assertTrue(ok, hero + ": " + what);
	}

	/** Within that share of it. */
	protected void about(double is, double should, double share, String what) {
		DhgServer.LOG.info("Deadcraft: {}: {}: {}, should be {}", hero, what, String.format("%.2f", is), String.format("%.2f", should));
		check(Math.abs(is - should) <= Math.abs(should) * share + 1e-6, what + ": " + is + ", should be " + should);
	}

	protected Fighter fighter(ServerPlayer p) {
		return HeroMoves.fighter(p);
	}

	/** Seconds since {@link #place}. */
	protected double time() {
		return (ticks - placed) / 20.0;
	}

	protected double lost(ServerPlayer p) {
		return Combat.most(p) - Combat.health(p);
	}

	/** Of the caster's blows, of that kind, what they came to. */
	protected double dealt(Combat.Kind kind) {
		return did.stream().filter(d -> d.blow.from() == a && d.blow.kind() == kind).mapToDouble(Did::amount).sum();
	}

	/** Presses the ability's key for a moment. */
	protected void cast(int slot) {
		tapped |= Press.ABILITY << slot;
	}

	private void drive() {
		if (!on || runner.match().phase() != Phase.RUNNING) return;
		rest += 64 / 20.0;
		int steps = (int) rest;
		rest -= steps;
		var saw = new ArrayList<dev.deadcraft.net.Payloads.Saw>();
		for (var p : new ServerPlayer[] {b, c}) if (HeroMoves.latest(p) != null) saw.add(HeroMoves.latest(p));
		int tap = tapped;
		tapped = 0;
		if (late > 0) {
			late--;
			waiting += steps;
		}
		int arrive = late > 0 ? 0 : late == 0 && waiting > 0 ? waiting : steps;
		if (late == 0) waiting = 0;
		HeroMoves.drive(a, arrive, saw, r -> {
			var to = lookAt != null ? Spells.units(lookAt) : HeroMoves.body(b, -1, 0).middle(Arms.of(HeroMoves.hero(b).fileName()));
			var from = Shots.from(r.hero, a.getYRot(), new dev.deadcraft.move.BlockSolids(a.level()));
			var way = to.minus(from);
			float yaw = (float) Math.toDegrees(Math.atan2(-(to.x() - r.hero.x), to.z() - r.hero.z));
			return new Press(yaw, keys.getAsInt() | tap | r.fighter.aimedBy(), (float) Math.toDegrees(Math.atan2(-way.x(), way.z())), (float) -Math.toDegrees(Math.atan2(way.y(), Math.hypot(way.x(), way.z()))));
		});
		HeroMoves.drive(b, steps, List.of(), r -> new Press(90, theirs.getAsInt()));
		HeroMoves.drive(c, steps, List.of(), r -> new Press(90, 0));
	}

	/** Everyone new, the caster with that many souls, the first other that many blocks east of them, and the second that many. */
	protected void place(int souls, double far, double second) {
		// Nothing in the air from before.
		Hits.clear();
		for (var p : new ServerPlayer[] {a, b, c}) Combat.fresh(p);
		if (souls > 0) Combat.souls(a, souls);
		keys = theirs = () -> 0;
		tapped = 0;
		lookAt = null;
		stand(a, 0, 0);
		stand(b, far, 0);
		stand(c, second, 0);
		did.clear();
		placed = ticks;
	}

	/** Puts them there, blocks east and south of the middle. */
	protected void stand(ServerPlayer p, double east, double south) {
		HeroMoves.change(p, h -> h.vx = h.vy = h.vz = 0);
		p.connection.teleport(middle.getX() + 0.5 + east, middle.getY() + 1, middle.getZ() + 0.5 + south, p == a ? -90 : 90, 0);
	}

	/** A wall across the floor that many blocks east of the caster, four high, or none there any more. */
	protected void wall(int east, boolean there) {
		var of = (there ? Blocks.STONE : Blocks.AIR).defaultBlockState();
		for (int y = 1; y <= 4; y++) for (int z = -WIDE; z <= WIDE; z++) test.getLevel().setBlock(middle.offset(east, y, z), of, 2);
	}

	/** Souls enough for that ability with that many upgrades. */
	protected int souls(int slot, int upgrades) {
		return Arms.souls(new Fighter(hero.fileName(), 0).levelFor(slot, upgrades));
	}

	void fights(GameTestSequence play) {
		var server = test.getLevel().getServer();
		play.thenExecute(() -> {
			HeroMoves.clock = () -> ticks / 20.0;
			var arena = ArenaWorld.own(server) != null ? ArenaWorld.own(server) : ArenaWorld.load(server);
			try {
				if (arena == null) arena = ArenaWorld.build(server, new BlockPos(0, 150, 0), true);
			} catch (ArenaWorld.CantBuild e) {
				throw new IllegalStateException(e);
			}
			runner = DhgServer.use(server, arena, ENDLESS);
			Bots.paused = true;
			Combat.watch = (blow, amount) -> did.add(new Did(time(), blow, amount));
			check(Bots.set(server, 3) == null, "three stand-ins");
			a = server.getPlayerList().getPlayerByName("Bot1");
			b = server.getPlayerList().getPlayerByName("Bot2");
			c = server.getPlayerList().getPlayerByName("Bot3");
			middle = runner.arena().origin().offset(0, 30, 0);
			floor(Blocks.GLASS.defaultBlockState());
		}).thenIdle(3).thenWaitUntil(() -> check(!CityBuilding.on(), "the map is there")).thenExecute(() -> {
			check(runner.pick(a, hero) == null && runner.pick(b, Hero.ABRAMS) == null && runner.pick(c, Hero.WRAITH) == null, "picked");
			String no = runner.start();
			check(no == null, "a match of stand-ins: " + no);
			on = true;
			EachTick.run(this::drive);
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.RUNNING && HeroMoves.moves(a) && HeroMoves.moves(b) && HeroMoves.moves(c), "begun")).thenIdle(2)
			// Minecraft lets nothing hurt whoever has just joined, for three seconds.
			.thenWaitUntil(() -> { for (var p : new ServerPlayer[] {a, b, c}) check(p.tickCount > 64, "new here"); });
		tests(play);
		play.thenExecute(() -> {
			on = false;
			runner.match().stop();
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "over")).thenExecute(() -> {
			floor(Blocks.AIR.defaultBlockState());
			Bots.set(server, 0);
			Bots.paused = false;
			HeroMoves.clock = () -> System.nanoTime() / 1e9;
			Combat.watch = (blow, amount) -> {};
		}).thenIdle(2);
	}

	private void floor(net.minecraft.world.level.block.state.BlockState of) {
		for (int x = -LONG; x <= LONG; x++) for (int z = -WIDE; z <= WIDE; z++) test.getLevel().setBlock(middle.offset(x, 0, z), of, 2);
	}

	/** Once for all heroes' tests, before the first. */
	static void clock(GameTestHelper test) {
		EachTick.run(() -> ticks++);
	}
}
