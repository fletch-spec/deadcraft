package dev.deadcraft.server;

import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.Combat.Kind;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Match;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Four bosses of Minecraft's, each at home in a square of the map, one after another ({@link Stages}) and each only once. They go for whoever is
 * in the square or just outside it, turn back at its edge, and heal when nobody is there. One that nobody kills loses its strength in the end.
 * How each fights is a {@link Boss} of its own, and what's to be had for it is here and in {@link Spoils}.
 */
final class Bosses {
	static final List<String> NAMES = List.of("captain", "warden", "wither", "dragon");
	/** What everyone who hurt it in the last so many seconds gets when it falls. */
	static final int LATELY = 30;

	private final MapLife life;
	private final List<Boss> bosses = new ArrayList<>();
	private final Spoils spoils = new Spoils();

	Bosses(MapLife life, List<Place> places) {
		this.life = life;
		for (var p : places) {
			var boss = make(p);
			if (boss != null) bosses.add(boss);
		}
	}

	/** What everyone calls whoever's square that is. */
	static String called(Place p) {
		return switch (p.more().getOrDefault("name", "")) {
			case "captain" -> "the Illager Captain";
			case "warden" -> "the Warden";
			case "wither" -> "the Wither";
			default -> "the Ender Dragon";
		};
	}

	/** The boss of Minecraft's that is, by the order they come in; behind the others if it's none. */
	static int turn(Place p) {
		int i = NAMES.indexOf(p.more().getOrDefault("name", ""));
		return i < 0 ? NAMES.size() : i;
	}

	private Boss make(Place p) {
		return switch (p.more().getOrDefault("name", "")) {
			case "captain" -> new Captain(life, p);
			case "warden" -> new Gaoler(life, p);
			case "wither" -> new Withered(life, p);
			case "dragon" -> new Wyrm(life, p);
			default -> {
				DhgServer.LOG.warn("Deadcraft: no boss is called {}", p.more().get("name"));
				yield null;
			}
		};
	}

	/** At once, and in no stage. */
	void add(Place p) {
		var boss = make(p);
		if (boss == null) return;
		boss.from = life.now;
		bosses.add(boss);
	}

	void tick() {
		for (var b : bosses) b.tick();
		spoils.tick(life);
	}

	void clear() {
		for (var b : bosses) b.bar.removeAllPlayers();
	}

	void marks(List<Payloads.Mark> marks) {
		for (var b : bosses) if (b.out && !b.fallen) {
			var at = b.body() == null ? b.middle.add(0, 2, 0) : b.body().position().add(0, b.body().getBbHeight() / 2, 0);
			marks.add(new Payloads.Mark("boss", b.body() == null ? -1 : b.body().getId(), (float) at.x, (float) at.y, (float) at.z, b.name));
		}
	}

	/** The last one put there; for tests. */
	Boss last() {
		return bosses.getLast();
	}

	List<Boss> all() {
		return bosses;
	}

	/** One of them; its bodies are made while someone is near, and its health is kept here. */
	abstract static class Boss {
		/** What its body's health is counted in, whatever it stands for: Minecraft allows no more than 1024. */
		static final double WHOLE = 1000;
		/** Each player more in the match makes it this much tougher. */
		private static final double EACH = 0.7;
		private static final double THERE = 96, GONE = 112, BAR = 48;
		/** It goes for those this far outside its square, and only they can hurt it. */
		static final double OUTSIDE = 10;
		private static final double HEALS = 0.04;
		private static final int FORGETS = 8 * Match.SECOND;
		/** So long after it came it loses strength by itself, and is gone so long after that: nobody has to kill it for the match to go on. */
		static final int STAYS = 4 * 60 * Match.SECOND, FADES = 45 * Match.SECOND;
		/** Whoever did this share of what all of them did to it did their part; and at least that much of the whole, if it wasn't they alone who brought it down. */
		private static final double FAIR = 0.15, LEAST = 0.05;
		private static final int NEVER = Integer.MAX_VALUE;

		final MapLife life;
		final String name;
		final Vec3 middle;
		final double half, high;
		final ServerBossEvent bar;
		private final int souls;
		private final double alone;
		/** What its place calls it: "warden". */
		final String key;
		/** When it comes, which {@link Stages} says, and when it did. */
		int from = NEVER, came;
		boolean out, fallen;
		/** Whose blow was the last; null for nobody's. */
		ServerPlayer by;
		/** The share it loses each tick, once it does. */
		private double fades;
		/** Heroes' damage it takes altogether, and the share it has left. */
		private double most;
		double left = 1;
		private final Map<UUID, Integer> hurtBy = new HashMap<>();
		/** The share of it that each has taken since it was last whole. */
		private final Map<UUID, Double> did = new HashMap<>();
		ServerPlayer target;
		private int chosen, lonely;
		/** Doing something that has to end first, until then. */
		int busy;
		private final List<Later> later = new ArrayList<>();

		private record Later(int at, Runnable what) {}

		/** {@code health}: against one player, in heroes' damage; {@code souls}: for each who fought it. */
		Boss(MapLife life, Place p, String name, double health, int souls, BossEvent.BossBarColor colour) {
			this.life = life;
			this.name = name;
			key = p.more().getOrDefault("name", "");
			this.souls = souls;
			alone = health;
			middle = life.at(p);
			half = p.number("half", 16);
			high = p.number("high", 20);
			bar = new ServerBossEvent(UUID.randomUUID(), Component.literal(name), colour, BossEvent.BossBarOverlay.NOTCHED_10);
		}

		/** Here, and to be fought. */
		boolean here() {
			return out && !fallen;
		}

		/** Heroes' damage until it falls. */
		double toGo() {
			return left * most;
		}

		int souls() {
			return souls;
		}

		/** Its bodies, into the world. */
		abstract void make();

		/** The one that counts; null while it's not in the world. */
		abstract LivingEntity body();

		abstract void unmake();

		/** With {@link #target}, every tick, unless it's {@link #busy}. */
		abstract void fight();

		/** Nobody's there. */
		abstract void rest();

		abstract SoundEvent cry();

		/** Where its feet may be, for a body that wide. */
		AABB square(double wide) {
			double r = Math.max(1, half - wide / 2);
			return new AABB(middle, middle).inflate(r, 0, r).setMaxY(middle.y + high);
		}

		void after(int ticks, Runnable what) {
			later.add(new Later(life.now + ticks, what));
		}

		private void tick() {
			if (fallen) {
				bar.removeAllPlayers();
				return;
			}
			if (!out) {
				if (life.now < from) return;
				out = true;
				came = life.now;
				// Those waiting to be back will be there too.
				most = alone * (1 + EACH * (Math.max(1, life.runner.match().alive().size()) - 1));
				life.announce(name + " is here.", ChatFormatting.DARK_PURPLE, cry(), 0.8f);
			}
			if (life.now % 10 == 0) {
				boolean near = life.near(middle, body() == null ? THERE : GONE);
				if (near && body() == null) make();
				else if (!near && body() != null) {
					unmake();
					later.clear();
				}
				for (var p : life.level.players()) if (p.distanceToSqr(middle) < (half + BAR) * (half + BAR)) bar.addPlayer(p); else bar.removePlayer(p);
				bar.setProgress((float) Math.clamp(left, 0, 1));
				choose();
			}
			if (life.now - came >= STAYS) fade();
			if (fallen || body() == null) return;
			for (var l : List.copyOf(later)) if (l.at <= life.now) {
				later.remove(l);
				l.what.run();
				if (fallen) return;
			}
		}

		/** Bodies call it, once a tick. */
		final void act() {
			if (fallen || body() == null || life.now < busy) return;
			if (target != null && target.isAlive() && within(target)) {
				lonely = 0;
				fight();
				return;
			}
			target = null;
			if (++lonely < FORGETS) return;
			heal();
			rest();
		}

		private void heal() {
			if (left >= 1 || fading()) return;
			left = Math.min(1, left + HEALS / Match.SECOND);
			if (left >= 1) did.clear();
			shows((float) (left * WHOLE));
		}

		/** Its body's health, of all of its bodies. */
		void shows(float health) {
			body().setHealth(health);
		}

		boolean fading() {
			return fades > 0;
		}

		/** Weaker with every tick, whether or not anyone is there, until it's gone. */
		private void fade() {
			if (!fading()) {
				fades = left / FADES;
				life.announce(name + " is losing its strength.", ChatFormatting.DARK_PURPLE, cry(), 0.6f);
			}
			left = Math.max(0, left - fades);
			if (left > 1e-9) {
				if (body() != null) shows(Math.max(0.5f, (float) (left * WHOLE)));
				return;
			}
			if (body() != null) body().kill(life.level);
			died(null);
		}

		boolean within(ServerPlayer p) {
			double far = half + OUTSIDE;
			return Math.abs(p.getX() - middle.x) <= far && Math.abs(p.getZ() - middle.z) <= far && p.getY() > middle.y - OUTSIDE && p.getY() < middle.y + high + OUTSIDE;
		}

		/** The nearest, but not another one every moment. */
		private void choose() {
			if (body() == null) {
				target = null;
				return;
			}
			if (target != null && life.now - chosen < 3 * Match.SECOND && life.heroes.contains(target) && within(target) && Stealth.seen(target, body().position())) return;
			target = null;
			for (var p : life.heroes)
				if (within(p) && Stealth.seen(p, body().position()) && (target == null || body().distanceToSqr(p) < body().distanceToSqr(target))) target = p;
			chosen = life.now;
		}

		/** What a hero's blow costs its body. From too far off it's nothing, or nobody would ever go in. */
		public float takes(ServerPlayer by, float amount) {
			if (fallen || !life.heroes.contains(by)) return 0;
			if (!within(by)) {
				by.sendOverlayMessage(Component.literal(name + " doesn't feel it from that far.").withStyle(ChatFormatting.GRAY));
				return 0;
			}
			hurtBy.put(by.getUUID(), life.now);
			double share = amount * 10 / most;
			did.merge(by.getUUID(), Math.min(share, left), Double::sum);
			left = Math.max(0, left - share);
			return (float) (share * WHOLE);
		}

		public void died(ServerPlayer by) {
			if (fallen) return;
			fallen = true;
			this.by = by;
			left = 0;
			later.clear();
			bar.removeAllPlayers();
			life.announce(by == null ? name + " has fallen." : by.getScoreboardName() + " has brought down " + the() + ".", ChatFormatting.GOLD, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1);
			var theirs = fair();
			MatchLog.add("boss", "name", key, "by", by == null ? "" : by.getScoreboardName(), "fading", fading(), "parts", theirs.size(), "seconds", life.now / Match.SECOND, "lasted", (life.now - came) / Match.SECOND);
			// What it lost by itself earns nobody anything: then it's for those who did their part, and not for whoever came for the end.
			for (var p : life.heroes) if (fading() ? theirs.contains(p.getUUID()) : life.now - hurtBy.getOrDefault(p.getUUID(), -LATELY * Match.SECOND - 1) <= LATELY * Match.SECOND) {
				Combat.souls(p, souls);
				Todo.boss(p, this);
			}
			for (var id : theirs) life.bosses().spoils.owe(id, key, the());
			if (by != null && life.heroes.contains(by) && (!fading() || theirs.contains(by.getUUID()))) life.runner.rolls().offer(by, "From " + the(), "boss", () -> Prize.roll(by, dev.deadcraft.server.match.Loot.From.BOSS, true, life.now / (60.0 * Match.SECOND), life.random));
		}

		/** Who did their part of it: also whoever is down just now. */
		private List<UUID> fair() {
			double all = did.values().stream().mapToDouble(d -> d).sum(), best = did.values().stream().mapToDouble(d -> d).max().orElse(0);
			return did.entrySet().stream().filter(e -> (e.getValue() >= FAIR * all || e.getValue() == best) && (!fading() || e.getValue() >= LEAST)).map(Map.Entry::getKey).toList();
		}

		String the() {
			return name.startsWith("The ") ? "the " + name.substring(4) : name;
		}

		/** Everyone in the match that near to there, or to their middle. */
		List<ServerPlayer> around(Vec3 at, double blocks) {
			return life.heroes.stream().filter(p -> p.isAlive() && Spells.far(p, at) <= blocks).toList();
		}

		/** Each point of a push is a block a second. */
		void hurt(ServerPlayer p, double amount, Kind kind, Vec3 from, double along, double up) {
			MapLife.hurt(p, amount, kind, from, MapLife.away(from, p.position(), along, up));
		}

		/** Where they'll be by then if they go on like that. */
		static Vec3 ahead(ServerPlayer p, double ticks) {
			var h = HeroMoves.move(p);
			return Spells.middle(p).add(h == null ? Vec3.ZERO : new Vec3(h.vx, 0, h.vz).scale(ticks / 20 / 64));
		}

		/** A place in its square. */
		Vec3 clamped(Vec3 at, double wide) {
			var s = square(wide);
			return new Vec3(Math.clamp(at.x, s.minX, s.maxX), Math.clamp(at.y, s.minY, s.maxY), Math.clamp(at.z, s.minZ, s.maxZ));
		}
	}

	/** A boss that is one {@link Beast}, or one on another: they share their health. */
	abstract static class Walker extends Boss implements Beast.Mind {
		Beast body;
		private int path;

		Walker(MapLife life, Place p, String name, double health, int souls, BossEvent.BossBarColor colour) {
			super(life, p, name, health, souls, colour);
		}

		@Override
		LivingEntity body() {
			return body != null && !body.isRemoved() ? body : null;
		}

		@Override
		void unmake() {
			body.discard();
			body = null;
		}

		@Override
		public float takes(Beast beast, ServerPlayer by, float amount) {
			return takes(by, amount);
		}

		@Override
		public void died(Beast beast, ServerPlayer by) {
			died(by);
		}

		@Override
		public void tick(Beast beast) {
			if (beast == body) act();
		}

		@Override
		void rest() {
			body.setAggressive(false);
			if (Math.hypot(body.getX() - middle.x, body.getZ() - middle.z) > 2) go(middle, 1);
			else body.getNavigation().stop();
			if (Math.abs(body.getY() - middle.y) > 6) body.snapTo(middle, body.getYRot(), 0);
		}

		void go(Vec3 to, double speed) {
			if (life.now < path && !body.getNavigation().isDone()) return;
			path = life.now + 7;
			var at = clamped(to, body.getBbWidth());
			body.getNavigation().moveTo(at.x, at.y, at.z, speed);
		}

		/** How far their nearest part is from its own, along the ground. */
		double gap(ServerPlayer p) {
			return Math.hypot(p.getX() - body.getX(), p.getZ() - body.getZ()) - body.getBbWidth() / 2 - 0.3;
		}

		void look(Vec3 at) {
			body.getLookControl().setLookAt(at.x, at.y, at.z, 30, 30);
		}

		/** Turns all of it, for a blow that goes the way it looks. */
		void face(Vec3 at) {
			float yaw = (float) Math.toDegrees(Math.atan2(body.getX() - at.x, at.z - body.getZ()));
			body.setYRot(yaw);
			body.setYBodyRot(yaw);
			body.setYHeadRot(yaw);
		}
	}
}
