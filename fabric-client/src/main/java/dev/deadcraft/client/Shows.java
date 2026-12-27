package dev.deadcraft.client;

import dev.deadcraft.client.fx.Effects;
import dev.deadcraft.net.Payloads;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * What the server says is to be seen ({@link Payloads.Show}): each kind has a {@link Look}, registered by name, which starts Deadlock's own
 * effects ({@link #fx}), or hand-built ones, and sounds ({@link Shown#sound}). A kind nobody has registered isn't shown, and said so once in the log.
 */
public final class Shows {
	/** What a kind looks like. */
	public interface Look {
		void begins(Shown s);

		/** Over, there, before its time or because it met something; {@code how} as the server means it. */
		default void gone(Shown s, int how, Vec3 at) {}
	}

	private static final Map<String, Look> looks = new HashMap<>();
	private static final Map<Integer, Shown> shown = new HashMap<>();
	private static final Set<String> unknown = new HashSet<>();
	/** For the scripted runs: how many of each kind. */
	static final Map<String, Integer> counts = new java.util.TreeMap<>();

	private Shows() {}

	public static void look(String what, Look look) {
		if (looks.put(what, look) != null) throw new IllegalStateException("two looks for " + what);
	}

	/** One of them, while it's there. */
	public static final class Shown {
		public Payloads.Show news;
		private double since = Fights.now();
		private boolean over;
		private Vec3 last;
		/** Where it's drawn from at first, if that's not where it is: a hero's hand. */
		private Vec3 off = Vec3.ZERO;

		private Shown(Payloads.Show news) {
			this.news = news;
			last = new Vec3(news.x(), news.y(), news.z());
		}

		/** Sent again, it goes on from there. */
		private void goes(Payloads.Show news) {
			var was = at();
			this.news = news;
			since = Fights.now();
			off = was.subtract(news.x(), news.y(), news.z());
		}

		public double age() {
			return Fights.now() - since;
		}

		public boolean over() {
			return over || age() > news.seconds();
		}

		/** Whether whoever did it is this player. */
		public boolean mine() {
			var p = Minecraft.getInstance().player;
			return p != null && p.getId() == news.by();
		}

		/** Where it is now: on whomever it's on (their feet), or as far as it has flown. */
		public Vec3 at() {
			if (over) return last;
			if (news.on() >= 0) {
				var level = Minecraft.getInstance().level;
				var e = level == null ? null : level.getEntity(news.on());
				if (e == null) over = true;
				else last = e.position();
				return last;
			}
			if (news.seconds() <= 0.11f) return last;
			double t = age();
			var at = new Vec3(news.x() + news.vx() * t, news.y() + news.vy() * t - news.fall() * t * t / 2, news.z() + news.vz() * t);
			double blend = Math.max(0, 1 - t / 0.12);
			return last = at.add(off.scale(blend * blend));
		}

		/** The middle of whomever it's on, or where it is. */
		public Vec3 middle() {
			var level = Minecraft.getInstance().level;
			var e = news.on() < 0 || level == null ? null : level.getEntity(news.on());
			return e == null ? at() : at().add(0, e.getBbHeight() / 2, 0);
		}

		/** The middle of whoever did it, or where it is once they're gone. */
		public Vec3 caster() {
			var level = Minecraft.getInstance().level;
			var e = level == null ? null : level.getEntity(news.by());
			return e == null ? middle() : e.position().add(0, e.getBbHeight() / 2, 0);
		}

		/** Where it goes, or reaches. */
		public Vec3 way() {
			return new Vec3(news.vx(), news.vy(), news.vz());
		}

		/** The other end of something that reaches from one place to another. */
		public Vec3 to() {
			return new Vec3(news.x() + news.vx(), news.y() + news.vy(), news.z() + news.vz());
		}

		/** Something thrown is drawn from that place on the hero first, if it's this player's own hero. */
		public void from(String attachment) {
			var hand = mine() ? Effects.attachmentWorld(attachment) : null;
			if (hand != null && hand.distanceTo(last) < 3) off = hand.subtract(last);
		}

		/** One of Deadlock's sounds, by its name there, where it is; the hero's own pack must have it. */
		public void sound(String hero, String event) {
			MoveSounds.ability(hero, event, mine() && (news.on() < 0 || news.on() == news.by()) && age() < 0.05 && news.vx() == 0 ? null : middle());
		}

		/** The same, over and over until it's over. */
		public void loop(String hero, String event) {
			boolean self = mine() && news.on() == news.by();
			MoveSounds.loop(hero, event, self ? null : this::middle, this::over);
		}
	}

	static void show(Payloads.Show news) {
		if (Minecraft.getInstance().level == null) return;
		if (!shown.containsKey(news.id())) counts.merge(news.what(), 1, Integer::sum);
		var look = looks.get(news.what());
		if (look == null) {
			if (unknown.add(news.what())) Follow.LOG.warn("Deadcraft: nothing to show for {}", news.what());
			return;
		}
		shown.values().removeIf(s -> s.age() > s.news.seconds() + 5);
		var there = shown.get(news.id());
		if (there != null) {
			there.goes(news);
			return;
		}
		var s = new Shown(news);
		shown.put(news.id(), s);
		look.begins(s);
	}

	static void gone(Payloads.Gone g) {
		var s = shown.remove(g.id());
		if (s == null) return;
		s.over = true;
		if (g.how() == Payloads.Gone.UNSEEN) return;
		s.last = new Vec3(g.x(), g.y(), g.z());
		looks.get(s.news.what()).gone(s, g.how(), s.last);
	}

	static void clear() {
		shown.values().forEach(s -> s.over = true);
		shown.clear();
	}

	// ---- for looks ---------------------------------------------------------------------------

	/**
	 * One of Deadlock's own effects: {@code Shows.fx("haze", "particles/abilities/haze/haze_flurry.vpcf").value(1, radius, radius, radius).on(shown)}. What
	 * its control points are for can be read from the effect itself; places and values not set are where it starts, and 0. If something comes out
	 * wrong here (too bright, a part that needs what we can't draw), {@link #bright} and {@link #without} help.
	 */
	public static Fx fx(String hero, String path) {
		return new Fx(hero, path);
	}

	public static final class Fx {
		private final String hero, path;
		private final Map<Integer, java.util.function.Supplier<Vec3>> places = new HashMap<>();
		private final Map<Integer, double[]> values = new HashMap<>();
		private final Set<String> without = new HashSet<>();
		private double bright = 1, size = 1;
		private boolean feet;

		private Fx(String hero, String path) {
			this.hero = hero;
			this.path = path;
		}

		/** A control point that follows a place in the world. */
		public Fx place(int cp, java.util.function.Supplier<Vec3> at) {
			places.put(cp, at);
			return this;
		}

		/** A control point that's a value, Deadlock's units. */
		public Fx value(int cp, double x, double y, double z) {
			values.put(cp, new double[] {x, y, z});
			return this;
		}

		public Fx bright(double share) {
			bright = share;
			return this;
		}

		public Fx size(double share) {
			size = share;
			return this;
		}

		public Fx without(String part) {
			without.add(part);
			return this;
		}

		/** At their feet, not their middle. */
		public Fx feet() {
			feet = true;
			return this;
		}

		/** Stays with it until it's over. */
		public void on(Shown s) {
			var way = s.way().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : s.way().normalize();
			start(() -> feet ? s.at() : s.middle(), way, t -> !s.over(), true);
		}

		/** At a place, facing that way, and goes on for that long at most. */
		public void at(Vec3 at, Vec3 way, double seconds) {
			start(() -> at, way, t -> t < seconds, seconds > 8);
		}

		private void start(java.util.function.Supplier<Vec3> at, Vec3 way, java.util.function.DoublePredicate still, boolean stays) {
			var active = Effects.play(hero, path, at.get(), way, (a, t) -> {
				a.place(0, at.get(), way);
				places.forEach((cp, place) -> {
					var there = place.get();
					if (there != null) a.place(cp, there, way);
				});
				values.forEach((cp, v) -> a.value(cp, v[0], v[1], v[2]));
				return still.test(t);
			});
			if (active == null) return;
			without.forEach(active::without);
			active.bright(bright);
			active.size(size);
			if (stays) active.stays();
		}
	}
}
