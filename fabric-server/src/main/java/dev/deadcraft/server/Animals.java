package dev.deadcraft.server;

import dev.deadcraft.fight.Boost;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Match;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.CowSoundVariants;
import net.minecraft.world.entity.animal.pig.PigSoundVariants;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Animals that make whoever kills them stronger until their next fall ({@link Lasting}): a sheep, a cow and a pig, each always at its own place, and
 * frogs, up to three at a time, by any water. They don't fight: they stroll about, and run from whoever hurts them.
 */
final class Animals {
	/** The sheep, the cow and the pig are back so long after they were killed. */
	static final int BACK = MapLife.minutes(1);
	/** Frogs at a time; the first of each comes between those minutes; and how many frogs make anyone faster. */
	static final int FROGS = 3, MOST = 5;
	static final int FIRST = MapLife.minutes(1), FIRST_BY = MapLife.minutes(3);
	/** The next one, after one was killed: ticks, from and to; and if it was the last one there. */
	private static final int NEXT = 40 * Match.SECOND, NEXT_BY = 90 * Match.SECOND, ALONE = 20 * Match.SECOND;
	/** Blocks between a frog and where the last one was, between two frogs, and from a new one to any hero. */
	private static final double ELSEWHERE = 45, APART = 30, UNSEEN = 16;
	/** They're only in the world while a hero is this near, and until they're this far. */
	private static final double THERE = 72, GONE = 88;
	/** How long they run after they were hurt, ticks; and how much faster than they stroll. */
	private static final int SCARED = 4 * Match.SECOND;
	private static final double RUNS = 1.7;
	/** How far they go from their place, blocks: along the ground, and up. */
	private static final double UP = 4;

	/** {@code amount}: of its boost. {@code far}: how far from its place it goes, blocks. */
	enum Kind {
		FROG("5% faster", EntityTypes.FROG, 50, 0.24, 1.5, 5, Boost.SPEED, 0.05, new Beast.Voice(SoundEvents.FROG_AMBIENT, SoundEvents.FROG_HURT, SoundEvents.FROG_DEATH)),
		SHEEP("10 more spirit", EntityTypes.SHEEP, 120, 0.22, 1, 9, Boost.SPIRIT, 10, new Beast.Voice(SoundEvents.SHEEP_AMBIENT, SoundEvents.SHEEP_HURT, SoundEvents.SHEEP_DEATH)),
		COW("120 more health", EntityTypes.COW, 120, 0.2, 1, 9, Boost.MORE_HEALTH, 120, moos()),
		PIG("10% more gun damage", EntityTypes.PIG, 120, 0.24, 1, 9, Boost.BULLET_DAMAGE, 0.1, oinks());

		final String gives;
		final EntityType<?> looks;
		/** In heroes' damage: a few seconds of shooting at level 2. */
		final double health;
		final double speed, scale, far, amount;
		final Boost boost;
		final Beast.Voice voice;

		Kind(String gives, EntityType<?> looks, double health, double speed, double scale, double far, Boost boost, double amount, Beast.Voice voice) {
			this.gives = gives;
			this.looks = looks;
			this.health = health;
			this.speed = speed;
			this.scale = scale;
			this.far = far;
			this.boost = boost;
			this.amount = amount;
			this.voice = voice;
		}

		private static Beast.Voice moos() {
			var all = SoundEvents.COW_SOUNDS.get(CowSoundVariants.SoundSet.CLASSIC);
			return new Beast.Voice(all.ambientSound().value(), all.hurtSound().value(), all.deathSound().value());
		}

		private static Beast.Voice oinks() {
			var all = SoundEvents.PIG_SOUNDS.get(PigSoundVariants.SoundSet.CLASSIC).adultSounds();
			return new Beast.Voice(all.ambientSound().value(), all.hurtSound().value(), all.deathSound().value());
		}

		/** What {@link Lasting} knows it by. */
		String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** One with a place of its own; null if there's none of that name. */
		static Kind of(String name) {
			for (var k : values()) if (k != FROG && k.key().equals(name)) return k;
			return null;
		}

		static List<String> names() {
			return Arrays.stream(values()).filter(k -> k != FROG).map(Kind::key).toList();
		}
	}

	private final MapLife life;
	private final List<Vec3> waters = new ArrayList<>();
	private final List<One> all = new ArrayList<>();

	Animals(MapLife life, List<Place> animals, List<Place> waters) {
		this.life = life;
		waters.forEach(p -> this.waters.add(life.at(p)));
		if (!waters.isEmpty()) for (int i = 0; i < FROGS; i++) all.add(new One(Kind.FROG, null, FIRST + life.random.nextInt(FIRST_BY - FIRST)));
		animals.forEach(this::add);
	}

	void add(Place p) {
		var kind = Kind.of(p.more().getOrDefault("what", ""));
		if (kind != null) all.add(new One(kind, life.at(p), 0));
	}

	/** One more frog, there and now. */
	void frog(Place p) {
		all.add(new One(Kind.FROG, life.at(p), 0));
		waters.add(life.at(p));
	}

	void tick() {
		for (int i = 0; i < all.size(); i++) if (life.now % 10 == i % 10) all.get(i).look();
	}

	private final class One implements Beast.Mind {
		final Kind kind;
		/** Null for a frog that isn't anywhere yet. */
		Vec3 home, last;
		AABB ground;
		/** From when on it's there. */
		int from;
		Beast body;
		int scared = -1, path;
		ServerPlayer by;

		One(Kind kind, Vec3 home, int from) {
			this.kind = kind;
			this.from = from;
			at(home);
		}

		private void at(Vec3 home) {
			this.home = home;
			ground = home == null ? null : new AABB(home, home).inflate(kind.far, 0, kind.far).setMaxY(home.y + UP);
		}

		boolean here() {
			return home != null && life.now >= from;
		}

		/** Now and then: whether it's to be in the world, and for a frog where. */
		void look() {
			if (body != null && body.isRemoved()) body = null;
			if (life.now < from) return;
			// The border has reached it: another comes further in.
			if (kind == Kind.FROG && home != null && life.runner.inside(home.x, home.z, 0) < 2) {
				last = home;
				at(null);
				if (body != null) body.discard();
				body = null;
			}
			if (home == null) at(water());
			if (home == null) return;
			boolean there = life.near(home, body == null ? THERE : GONE);
			if (there == (body != null)) return;
			if (!there) {
				// One that's falling over is left to it.
				if (!body.isAlive()) return;
				body.discard();
				body = null;
				return;
			}
			body = new Beast(kind.looks, life.level, this, kind.voice, ground, false, kind.health / 10);
			body.speed(kind.speed);
			if (kind.scale != 1) body.getAttribute(Attributes.SCALE).setBaseValue(kind.scale);
			float yaw = life.random.nextFloat() * 360;
			body.snapTo(home, yaw, 0);
			body.setYHeadRot(yaw);
			scared = -1;
			path = 0;
			life.add(body);
		}

		/** Where the next frog comes: inside the border for a while yet, not where one was, and not before anyone's eyes. Null if there's nowhere now. */
		private Vec3 water() {
			var fit = waters.stream().filter(w -> life.runner.inside(w.x, w.z, 60) > 6 && (last == null || w.distanceTo(last) > ELSEWHERE)
				&& all.stream().noneMatch(o -> o != this && o.kind == Kind.FROG && o.home != null && o.home.distanceTo(w) < APART)
				&& life.heroes.stream().noneMatch(p -> p.position().distanceTo(w) < UNSEEN)).toList();
			return fit.isEmpty() ? null : fit.get(life.random.nextInt(fit.size()));
		}

		@Override
		public float takes(Beast b, ServerPlayer by, float amount) {
			this.by = by;
			if (life.now >= scared) path = 0;
			scared = life.now + SCARED;
			return amount;
		}

		@Override
		public void died(Beast b, ServerPlayer by) {
			if (kind == Kind.FROG) {
				last = home;
				at(null);
				boolean alone = all.stream().noneMatch(o -> o.kind == Kind.FROG && o.here());
				from = life.now + (alone ? ALONE : NEXT + life.random.nextInt(NEXT_BY - NEXT));
			} else from = life.now + BACK;
			// Someone who has fallen since has nothing to carry on with.
			if (by != null && life.heroes.contains(by)) give(by, kind);
		}

		@Override
		public void tick(Beast b) {
			if (home == null || b.stunned()) {
				b.getNavigation().stop();
				return;
			}
			if (b.getY() < home.y - UP) b.snapTo(home, b.getYRot(), 0);
			boolean runs = life.now < scared && by != null;
			if (life.now < path && (!runs || !b.getNavigation().isDone())) return;
			path = life.now + (runs ? 10 : 50 + life.random.nextInt(110));
			var to = runs ? away(b) : home.add((life.random.nextDouble() * 1.6 - 0.8) * kind.far, 0, (life.random.nextDouble() * 1.6 - 0.8) * kind.far);
			b.getNavigation().moveTo(to.x, to.y, to.z, runs ? RUNS : 1);
		}

		/** Somewhere it may go, a few steps off, that's far from whoever hurt it. */
		private Vec3 away(Beast b) {
			Vec3 best = home;
			double most = -1e9;
			for (int i = 0; i < 8; i++) {
				double a = Math.PI * 2 * (i + life.random.nextDouble()) / 8;
				var to = new Vec3(Math.clamp(b.getX() + Math.sin(a) * 6, ground.minX, ground.maxX), b.getY(), Math.clamp(b.getZ() + Math.cos(a) * 6, ground.minZ, ground.maxZ));
				double how = to.distanceTo(by.position()) + to.distanceTo(b.position()) * 0.7;
				if (how <= most) continue;
				most = how;
				best = to;
			}
			return best;
		}
	}

	/** Frogs add up to {@link #MOST}; of the others one is all there is. */
	private void give(ServerPlayer to, Kind kind) {
		String says = kind.name().charAt(0) + kind.key().substring(1) + ": " + kind.gives;
		if (kind == Kind.FROG) {
			int n = Math.min(MOST, frogs(to) + 1);
			Lasting.set(to, kind.key(), kind.boost, kind.amount * n, true);
			says += ", " + n + " of " + MOST;
		} else {
			if (Lasting.has(to, kind.key())) says += ", which you had already";
			Lasting.set(to, kind.key(), kind.boost, kind.amount, true);
		}
		MatchLog.add("animal", "player", to.getScoreboardName(), "which", kind.key());
		to.sendOverlayMessage(Component.literal(says).withStyle(ChatFormatting.AQUA));
		life.sound(to.position(), SoundEvents.BEACON_POWER_SELECT, 0.8, 1.8);
	}

	/** How many frogs' speed they have. */
	static int frogs(ServerPlayer p) {
		return (int) Math.round(Lasting.amount(p, Kind.FROG.key()) / Kind.FROG.amount);
	}

	// ---- for bots and tests ------------------------------------------------------------------

	/** {@code which}: always the same for the same one. {@code body}: null while nobody is near. */
	record Seen(int which, Kind kind, Vec3 at, Beast body) {}

	/** Those that are there now, whether or not anyone is near enough for them to be in the world. */
	List<Seen> all() {
		var seen = new ArrayList<Seen>();
		for (int i = 0; i < all.size(); i++) if (seen(i) != null) seen.add(seen(i));
		return seen;
	}

	/** That one, or null while it's gone. */
	Seen seen(int which) {
		var one = all.get(which);
		if (!one.here()) return null;
		var body = one.body != null && one.body.isAlive() ? one.body : null;
		return new Seen(which, one.kind, body == null ? one.home : body.position(), body);
	}
}
