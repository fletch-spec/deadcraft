package dev.deadcraft.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.deadcraft.server.match.Match;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Whole matches in the city with six bots, one after another and as fast as they go: how long they last, who wins, and how souls come in.
 * Asked for by name (tune); DEADCRAFT_MATCHES says how many, DEADCRAFT_STRENGTH how good the bots are. A line for each goes into
 * tune.jsonl where the server runs, for tools/tune.py to add up.
 */
final class TuneGameTest {
	private static final Path LINES = Path.of("tune.jsonl");
	private static final int BOTS = 6;
	/** What a match may take before it's called stuck: past the end of the last circle. */
	private static final int MOST = 36 * 60 * 20;

	private final GameTestHelper test;
	private final MinecraftServer server;
	private int ticks, went, quiet, quietest, hurt;
	private long began;
	private final Map<UUID, Integer> souls = new HashMap<>();
	private final Map<String, Integer> doing = new TreeMap<>();
	private JsonArray minutes;
	/** When which boss fell, and by whom. */
	private JsonArray bosses;
	private final java.util.Set<Bosses.Boss> down = new java.util.HashSet<>();
	/** What each hero did to others, by kind. */
	private final Map<String, Double> damage = new TreeMap<>();
	/** Where each stands, and for how long they've hardly moved. */
	private final Map<UUID, double[]> stands = new HashMap<>();
	private int stuck, stuckest, followers;

	TuneGameTest(GameTestHelper test) {
		this.test = test;
		server = test.getLevel().getServer();
	}

	private void check(boolean ok, String what) {
		test.assertTrue(ok, what);
	}

	private void command(String text) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), text);
	}

	void matches(GameTestSequence play) {
		int n = Integer.parseInt(System.getenv().getOrDefault("DEADCRAFT_MATCHES", "1"));
		String strength = System.getenv().getOrDefault("DEADCRAFT_STRENGTH", "normal");
		play.thenExecute(() -> command("dhg map city")).thenIdle(2).thenWaitUntil(() -> check(!CityBuilding.on(), "built")).thenExecute(() -> {
			HeroMoves.clock = () -> ticks / 20.0;
			Combat.watch = (blow, did) -> {
				if (blow.from() == null) return;
				hurt++;
				if (Combat.struck instanceof ServerPlayer) damage.merge(DhgServer.runner().hero(blow.from()).name() + " " + blow.kind(), did, Double::sum);
			};
			command("dhg bots " + BOTS + " " + strength);
		}).thenIdle(3).thenWaitUntil(() -> check(Bots.learnt(), "the map is known"));
		for (int i = 0; i < n; i++) one(play);
		play.thenExecute(() -> {
			Bots.set(server, 0);
			HeroMoves.clock = () -> System.nanoTime() / 1e9;
			Combat.watch = (blow, did) -> {};
			command("dhg map own");
		});
	}

	private void one(GameTestSequence play) {
		play.thenExecute(() -> {
			went = quiet = quietest = stuck = stuckest = 0;
			doing.clear();
			damage.clear();
			stands.clear();
			minutes = new JsonArray();
			bosses = new JsonArray();
			down.clear();
			began = System.nanoTime();
			check(DhgServer.runner().start() == null, "a match starts");
		}).thenWaitUntil(() -> {
			ticks++;
			var runner = DhgServer.runner();
			if (runner.match().phase() == Match.Phase.RUNNING) tick(runner);
			check(runner.match().phase() == Match.Phase.ENDED, "over");
		}).thenExecute(() -> done(DhgServer.runner())).thenWaitUntil(() -> {
			ticks++;
			check(DhgServer.runner().match().phase() == Match.Phase.LOBBY, "back in the lobby");
		});
	}

	private void tick(MatchRunner runner) {
		went++;
		// How long nobody's blow lands on anything.
		quiet = hurt > 0 ? 0 : quiet + 1;
		hurt = 0;
		quietest = Math.max(quietest, quiet);
		if (runner.life().followers() != null) followers = runner.life().followers().came();
		if (runner.life().bosses() != null) for (var b : runner.life().bosses().all()) if (b.fallen && down.add(b)) {
			var one = new JsonObject();
			one.addProperty("name", b.key);
			one.addProperty("came", b.came / 20);
			one.addProperty("fell", went / 20);
			one.addProperty("by", b.by == null ? "" : runner.hero(b.by).name());
			one.addProperty("fading", b.fading());
			bosses.add(one);
		}
		for (var p : server.getPlayerList().getPlayers()) {
			if (!runner.match().isAlive(p.getUUID())) {
				stands.remove(p.getUUID());
				continue;
			}
			souls.put(p.getUUID(), Combat.souls(p));
			if (went % 20 == 0) doing.merge(Bots.doing(p), 1, Integer::sum);
			var at = stands.computeIfAbsent(p.getUUID(), k -> new double[] {p.getX(), p.getZ(), 0});
			if (Math.hypot(p.getX() - at[0], p.getZ() - at[1]) > 3) {
				at[0] = p.getX();
				at[1] = p.getZ();
				at[2] = 0;
			} else if (++at[2] > 0 && at[2] % (40 * 20) == 0) {
				DhgServer.LOG.info("Deadcraft: tune: {} still stands after {} s at {} doing {}", p.getScoreboardName(), (int) at[2] / 20, p.blockPosition().subtract(runner.arena().origin()).toShortString(), Bots.why(p));
			} else if (at[2] == 20 * 20) {
				stuck++;
				DhgServer.LOG.info("Deadcraft: tune: {} ({}) has stood 20 s at {} doing {}", p.getScoreboardName(), runner.hero(p), p.blockPosition().subtract(runner.arena().origin()).toShortString(), Bots.why(p));
			}
			stuckest = Math.max(stuckest, (int) at[2]);
		}
		if (went % (60 * 20) == 0) minutes.add(minute(runner));
		if (went > MOST) test.fail("a match that doesn't end");
	}

	private JsonObject minute(MatchRunner runner) {
		var o = new JsonObject();
		for (var p : server.getPlayerList().getPlayers()) {
			var one = new JsonObject();
			one.addProperty("souls", Combat.souls(p));
			one.addProperty("items", Carried.of(p).size());
			one.addProperty("worn", Gears.worn(p).size());
			one.addProperty("frogs", Animals.frogs(p));
			one.addProperty("falls", runner.match().falls(p.getUUID()));
			one.addProperty("kills", runner.kills(p.getUUID()));
			one.addProperty("in", runner.match().alive().contains(p.getUUID()));
			o.add(runner.hero(p).name(), one);
		}
		return o;
	}

	private void done(MatchRunner runner) {
		var o = new JsonObject();
		String winner = "";
		var kills = new JsonObject();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			String hero = runner.hero(p).name();
			if (runner.match().alive().contains(p.getUUID())) winner = hero;
			kills.addProperty(hero, runner.kills(p.getUUID()));
		}
		o.addProperty("winner", winner);
		o.addProperty("seconds", went / 20);
		o.add("kills", kills);
		o.addProperty("quietest", quietest / 20);
		o.addProperty("stuck", stuck);
		o.addProperty("stuckest", stuckest / 20);
		var did = new JsonObject();
		doing.forEach(did::addProperty);
		o.add("doing", did);
		var hits = new JsonObject();
		damage.forEach((k, v) -> hits.addProperty(k, Math.round(v)));
		o.add("damage", hits);
		o.add("minutes", minutes);
		o.add("bosses", bosses);
		o.addProperty("followers", followers);
		double took = (System.nanoTime() - began) / 1e9;
		o.addProperty("took", Math.round(took));
		try {
			Files.writeString(LINES, o + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		DhgServer.LOG.info("Deadcraft: tune: {} wins after {}:{}, played in {} s", winner, went / 1200, String.format("%02d", went / 20 % 60), Math.round(took));
	}
}
