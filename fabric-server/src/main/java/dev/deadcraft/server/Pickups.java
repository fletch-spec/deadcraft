package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.server.match.Layout.Place;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Things to walk over that help for two minutes: which one is somewhere is the same all match, so it can be learnt. */
final class Pickups {
	static final int BACK = MapLife.minutes(4);
	/** Seconds. */
	static final double LASTS = 120;
	private static final double TOUCH = 1.2, THERE = 56, GONE = 64;

	/** {@code amount}: of its effect. HEALTH is health a second, and a quarter of all of theirs at once. */
	enum Kind {
		FIRE("Faster fire", Items.BLAZE_POWDER, 0xFF9A2E, Effect.FRENZY, 0.2),
		SPEED("Faster movement", Items.FEATHER, 0x6FE0FF, Effect.HASTE, 64),
		HEALTH("Health", Items.GLISTERING_MELON_SLICE, 0xFF5A6E, Effect.MENDING, 6),
		COOLDOWN("Shorter cooldowns", Items.CLOCK, 0xC58BFF, Effect.READY, 0.25);

		private static final double AT_ONCE = 0.25;

		final String title;
		final Item looks;
		final int colour;
		final Effect effect;
		final double amount;

		Kind(String title, Item looks, int colour, Effect effect, double amount) {
			this.title = title;
			this.looks = looks;
			this.colour = colour;
			this.effect = effect;
			this.amount = amount;
		}

		static Kind of(String name) {
			for (var k : values()) if (k.name().equalsIgnoreCase(name)) return k;
			return null;
		}

		static List<String> names() {
			return Arrays.stream(values()).map(k -> k.name().toLowerCase(java.util.Locale.ROOT)).toList();
		}
	}

	private static final class Pickup {
		final Vec3 at;
		final Kind kind;
		Floating shown;
		int back;

		Pickup(Vec3 at, Kind kind) {
			this.at = at;
			this.kind = kind;
		}
	}

	private final MapLife life;
	private final List<Pickup> pickups = new ArrayList<>();

	Pickups(MapLife life, List<Place> places) {
		this.life = life;
		places.forEach(this::add);
	}

	void add(Place p) {
		var kind = Kind.of(p.more().getOrDefault("what", ""));
		pickups.add(new Pickup(life.at(p), kind == null ? Kind.values()[pickups.size() % Kind.values().length] : kind));
	}

	void tick() {
		for (int i = 0; i < pickups.size(); i++) {
			var p = pickups.get(i);
			if (life.now % 10 == i % 10) {
				if (p.shown != null && p.shown.isRemoved()) p.shown = null;
				boolean there = life.now >= p.back && life.near(p.at, p.shown == null ? THERE : GONE);
				if (there && p.shown == null) p.shown = life.add(new Floating(life.level, p.at, new ItemStack(p.kind.looks), 0.9, 0.9));
				else if (!there && p.shown != null) take(p);
				if (p.shown != null) life.level.sendParticles(new DustParticleOptions(p.kind.colour, 1.2f), p.at.x, p.at.y + 0.6, p.at.z, 4, 0.35, 0.4, 0.35, 0);
			}
			if (p.shown == null) continue;
			var by = life.touching(p.at, TOUCH);
			if (by == null || HeroMoves.fighter(by) == null) continue;
			take(p);
			p.back = life.now + BACK;
			give(by, p.kind);
		}
	}

	/** What each player last had of each. */
	private final java.util.Map<java.util.UUID, java.util.Map<Kind, dev.deadcraft.fight.Fighter.On>> given = new java.util.HashMap<>();

	private static void take(Pickup p) {
		p.shown.discard();
		p.shown = null;
	}

	/** Another of the same begins its two minutes anew. */
	private void give(ServerPlayer to, Kind kind) {
		var f = HeroMoves.fighter(to);
		var had = given.computeIfAbsent(to.getUUID(), k -> new java.util.EnumMap<>(Kind.class));
		// Only the pickup's own: an ability may have given them the same.
		if (had.get(kind) != null) f.take(had.get(kind));
		Combat.effect(to, kind.effect, kind.amount, LASTS);
		had.put(kind, f.effects().getLast());
		if (kind == Kind.HEALTH) Combat.heal(to, Combat.most(to) * Kind.AT_ONCE);
		// Our own client lists it.
		if (!HeroNews.listening(to)) to.sendOverlayMessage(Component.literal(kind.title + " for 2 minutes").withStyle(ChatFormatting.AQUA));
		life.sound(to.position(), SoundEvents.BEACON_POWER_SELECT, 0.8, 1.6);
	}

	/** A match is over: what they had of these is too. */
	void clear() {
		for (var p : life.level.getServer().getPlayerList().getPlayers()) {
			var f = HeroMoves.fighter(p);
			if (f == null) continue;
			for (var one : given.getOrDefault(p.getUUID(), java.util.Map.of()).values()) f.take(one);
			HeroMoves.changed(p);
		}
		given.clear();
	}

	record Lies(Vec3 at, Kind kind) {}

	/** Those that lie there, whether or not anyone is near enough for them to be shown. */
	List<Lies> all() {
		return pickups.stream().filter(p -> life.now >= p.back).map(p -> new Lies(p.at, p.kind)).toList();
	}

	/** For tests: where that kind lies now; null if it doesn't. */
	Vec3 lying(Kind kind) {
		return pickups.stream().filter(p -> p.kind == kind && p.shown != null).map(p -> p.at).findFirst().orElse(null);
	}
}
