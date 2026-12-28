package dev.deadcraft.server.match;

import static dev.deadcraft.fight.Boost.*;

import dev.deadcraft.fight.Boost;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Deadlock's items, each a plain change to some of a hero's numbers ({@link Boost}): nothing to activate, so none needs a button. Names, tiers
 * and most amounts are Deadlock's own, from scripts/abilities.vdata of build 6965. What only counts there for a while, or every so many
 * seconds, is less here and counts always.
 */
public final class Loot {
	public enum Slot { WEAPON, VITALITY, SPIRIT }

	/** {@code icon}: the vanilla item that stands for it, chosen to do nothing when used. */
	public record Item(String id, String name, int tier, Slot slot, String icon, Map<Boost, Double> adds) {
		/** What it adds to that; an enhanced one half as much again, of what's good. */
		public double adds(Boost b, boolean enhanced) {
			double d = adds.getOrDefault(b, 0.0);
			return !enhanced || d < 0 ? d : b == STAMINA ? Math.ceil(d * ENHANCED) : d * ENHANCED;
		}
	}

	/** One that somebody has, or is offered. */
	public record Had(Item item, boolean enhanced) {
		/** Which is worth more: the tier first. */
		public int worth() {
			return item.tier * 2 + (enhanced ? 1 : 0);
		}
	}

	public enum ChestKind { OUTER, CENTRE }

	/** Where a roll comes from, by the tier it gives at the beginning of a match, on average. TIMED: a machine broken with a well timed blow. */
	public enum From {
		MACHINE(1.8), TIMED(2.5), PLAYER(2.2), URN(2.8), BOSS(3.4);

		final double tier;

		From(double tier) {
			this.tier = tier;
		}
	}

	public static final double ENHANCED = 1.5;
	private static final int TIERS = 4;
	/** Rolls are a tier better after so many minutes. */
	private static final double BETTER_AFTER = 14;

	public static final List<Item> ITEMS = List.of(
		item("clip_size", "Extended Magazine", 1, Slot.WEAPON, "iron_nugget", MAGAZINE, 0.3, BULLET_DAMAGE, 0.08),
		item("close_range", "Close Quarters", 1, Slot.WEAPON, "flint", CLOSE_DAMAGE, 0.2, MELEE_ARMOUR, 0.2),
		item("headshot_booster", "Headshot Booster", 1, Slot.WEAPON, "copper_ingot", HEAD_DAMAGE, 0.25, MORE_HEALTH, 30),
		item("rapid_rounds", "Rapid Rounds", 1, Slot.WEAPON, "gunpowder", FIRE_RATE, 0.09),
		item("health", "Extra Health", 1, Slot.VITALITY, "slime_ball", MORE_HEALTH, 210),
		item("improved_stamina", "Extra Stamina", 1, Slot.VITALITY, "feather", STAMINA, 1, STAMINA_REGEN, 0.12),
		item("sprint_booster", "Sprint Boots", 1, Slot.VITALITY, "rabbit_hide", SPRINT, 2, MORE_REGEN, 2),
		item("endurance", "Extra Regen", 1, Slot.VITALITY, "clay_ball", MORE_REGEN, 4),
		item("lifestrike_gauntlets", "Melee Lifesteal", 1, Slot.VITALITY, "bone", MELEE_DAMAGE, 0.12, MELEE_LIFESTEAL, 0.6),
		item("melee_rebuttal", "Rebuttal", 1, Slot.VITALITY, "brick", MORE_HEALTH, 75, MELEE_ARMOUR, 0.18),
		item("improved_spirit", "Extra Spirit", 1, Slot.SPIRIT, "quartz", SPIRIT, 10),
		item("mystic_regeneration", "Mystic Regeneration", 1, Slot.SPIRIT, "prismarine_crystals", MORE_REGEN, 2, MORE_HEALTH, 50),
		item("long_range", "Long Range", 2, Slot.WEAPON, "gold_nugget", FAR_DAMAGE, 0.4, SPRINT, 0.75),
		item("blitz_bullets", "Swift Striker", 2, Slot.WEAPON, "sugar", FIRE_RATE, 0.2, SPRINT, 0.75),
		item("titan_round", "Titanic Magazine", 2, Slot.WEAPON, "iron_ingot", MAGAZINE, 1, BULLET_DAMAGE, 0.14),
		item("melee_charge", "Melee Charge", 2, Slot.WEAPON, "blaze_powder", MELEE_DAMAGE, 0.25, BULLET_ARMOUR, 0.06),
		item("kinetic_sash", "Kinetic Dash", 2, Slot.WEAPON, "rabbit_foot", STAMINA, 1, STAMINA_REGEN, 0.12, FIRE_RATE, 0.08),
		item("vampire", "Bullet Lifesteal", 2, Slot.VITALITY, "ghast_tear", LIFESTEAL, 0.15, MORE_HEALTH, 90, BULLET_DAMAGE, 0.1),
		item("regenerating_bullet_shield", "Battle Vest", 2, Slot.VITALITY, "leather", BULLET_ARMOUR, 0.18, FIRE_RATE, 0.07, MORE_REGEN, 3),
		item("cardio_calibrator", "Enduring Speed", 2, Slot.VITALITY, "turtle_scute", MOVE, 1, MORE_REGEN, 2),
		item("magic_shield", "Enchanter's Emblem", 2, Slot.VITALITY, "lapis_lazuli", ABILITY_ARMOUR, 0.18, SPIRIT, 15, MORE_REGEN, 2),
		item("debuff_reducer", "Debuff Reducer", 2, Slot.VITALITY, "magma_cream", STEADY, 0.25, MORE_HEALTH, 90),
		item("health_stealing_magic", "Spirit Lifesteal", 2, Slot.VITALITY, "fermented_spider_eye", ABILITY_LIFESTEAL, 0.15, SPIRIT, 8, MORE_HEALTH, 90),
		item("soaring_spirit", "Improved Spirit", 2, Slot.SPIRIT, "amethyst_shard", SPIRIT, 18, MORE_HEALTH, 75, SPRINT, 1),
		item("magic_tempo", "Compress Cooldown", 2, Slot.SPIRIT, "glowstone_dust", COOLDOWN, 0.18),
		item("sharpshooter", "Sharpshooter", 3, Slot.WEAPON, "gold_ingot", FAR_DAMAGE, 0.6, BULLET_DAMAGE, 0.1, SPRINT, 1, MOVE, -0.7),
		item("close_quarter_combat", "Point Blank", 3, Slot.WEAPON, "blaze_rod", CLOSE_DAMAGE, 0.5, MELEE_ARMOUR, 0.3, MORE_HEALTH, 75),
		item("burst_fire", "Burst Fire", 3, Slot.WEAPON, "breeze_rod", FIRE_RATE, 0.26, MOVE, 1),
		item("weighted_shots", "Weighted Shots", 3, Slot.WEAPON, "raw_iron", BULLET_DAMAGE, 0.3, STEADY, 0.22, MOVE, -0.5),
		item("hollow_point_rounds", "Hollow Point", 3, Slot.WEAPON, "raw_copper", BULLET_DAMAGE, 0.25, MORE_HEALTH, 125, MORE_REGEN, 4),
		item("headhunter", "Headhunter", 3, Slot.WEAPON, "raw_gold", HEAD_DAMAGE, 0.45, BULLET_DAMAGE, 0.05, MORE_HEALTH, 50, MOVE, 0.5),
		item("chonky", "Fortitude", 3, Slot.VITALITY, "diamond", MORE_HEALTH, 375, MOVE, 0.5, MORE_REGEN, 4),
		item("superior_stamina", "Stamina Mastery", 3, Slot.VITALITY, "phantom_membrane", STAMINA, 2, STAMINA_REGEN, 0.18),
		item("improved_bullet_armor", "Bullet Resilience", 3, Slot.VITALITY, "netherite_scrap", BULLET_ARMOUR, 0.35, MORE_REGEN, 5),
		item("tech_purge", "Spirit Resilience", 3, Slot.VITALITY, "emerald", ABILITY_ARMOUR, 0.3, MORE_REGEN, 3),
		item("boxing_glove", "Lifestrike", 3, Slot.VITALITY, "popped_chorus_fruit", MELEE_DAMAGE, 0.25, MELEE_LIFESTEAL, 0.8, MORE_HEALTH, 125),
		item("cooldown_reduction", "Superior Cooldown", 3, Slot.SPIRIT, "prismarine_shard", COOLDOWN, 0.25, MORE_REGEN, 4),
		item("crushing_fists", "Crushing Fists", 4, Slot.WEAPON, "nautilus_shell", MELEE_DAMAGE, 0.5, BULLET_ARMOUR, 0.12, STAMINA, 1),
		item("glass_cannon", "Glass Cannon", 4, Slot.WEAPON, "shulker_shell", BULLET_DAMAGE, 0.85, HEALTH, -0.13),
		item("juggernaut", "Juggernaut", 4, Slot.VITALITY, "netherite_ingot", MOVE, 1.5, MORE_REGEN, 15, MELEE_ARMOUR, 0.25, BULLET_ARMOUR, 0.12),
		item("damage_recycler", "Leech", 4, Slot.VITALITY, "heart_of_the_sea", LIFESTEAL, 0.3, ABILITY_LIFESTEAL, 0.3, SPIRIT, 12, BULLET_DAMAGE, 0.12, MORE_HEALTH, 180),
		item("boundless_spirit", "Boundless Spirit", 4, Slot.SPIRIT, "echo_shard", SPIRIT, 40, MORE_HEALTH, 75, MORE_REGEN, 4),
		item("transcendent_cooldown", "Transcendent Cooldown", 4, Slot.SPIRIT, "disc_fragment_5", COOLDOWN, 0.35, MORE_REGEN, 4));

	private Loot() {}

	private static Item item(String id, String name, int tier, Slot slot, String icon, Object... adds) {
		var map = new EnumMap<Boost, Double>(Boost.class);
		for (int i = 0; i < adds.length; i += 2) map.put((Boost) adds[i], ((Number) adds[i + 1]).doubleValue());
		return new Item("upgrade_" + id, name, tier, slot, icon, Map.copyOf(map));
	}

	/** By its {@code upgrade_...} name; null if there's none. */
	public static Item of(String id) {
		for (var i : ITEMS) if (i.id.equals(id)) return i;
		return null;
	}

	/** What a hero gets from all of theirs together. Resistances don't add up: each takes its share of what the others let through. */
	public static double sum(List<Had> had, Boost b) {
		return join(b, had.stream().mapToDouble(h -> h.item.adds(b, h.enhanced)).toArray());
	}

	/** The same for amounts from anywhere. */
	public static double join(Boost b, double... amounts) {
		boolean armour = b == BULLET_ARMOUR || b == ABILITY_ARMOUR || b == MELEE_ARMOUR || b == STEADY;
		double sum = 0, through = 1;
		for (double d : amounts) {
			sum += d;
			through *= 1 - Math.min(0.9, d);
		}
		return armour ? 1 - through : sum;
	}

	/**
	 * Three different things to choose from, {@code minutes} into the match. Never one they have, unless this one is enhanced and theirs isn't;
	 * and once they can carry no more, nothing worse than {@code least} ({@link Had#worth}).
	 */
	public static List<Had> three(From from, boolean enhanced, double minutes, List<Had> had, int least, RandomGenerator random) {
		var three = new ArrayList<Had>();
		while (three.size() < 3) {
			var one = one(tier(from, minutes, random), enhanced, had, least, three, random);
			if (one == null) break;
			three.add(one);
		}
		return three;
	}

	public static int tier(From from, double minutes, RandomGenerator random) {
		return Math.clamp((int) Math.floor(from.tier + minutes / BETTER_AFTER + random.nextDouble()), 1, TIERS);
	}

	/** One of that tier; or if there's none left, of the next ones up, and then down. */
	private static Had one(int tier, boolean enhanced, List<Had> had, int least, List<Had> besides, RandomGenerator random) {
		for (int k = 0; k < TIERS * 2; k++) {
			int t = k < TIERS ? tier + k : tier - (k - TIERS) - 1;
			var left = ITEMS.stream().filter(i -> i.tier == t).map(i -> new Had(i, enhanced)).filter(h -> h.worth() >= least && besides.stream().noneMatch(b -> b.item == h.item) && !has(had, h)).toList();
			if (left.isEmpty()) continue;
			// Its kind first, each as likely: there are far more of some than of others.
			var kinds = left.stream().map(h -> h.item().slot()).distinct().toList();
			var kind = kinds.get(random.nextInt(kinds.size()));
			var those = left.stream().filter(h -> h.item().slot() == kind).toList();
			return those.get(random.nextInt(those.size()));
		}
		return null;
	}

	/** Whether they have it already, as good or better. */
	public static boolean has(List<Had> had, Had what) {
		return had.stream().anyMatch(h -> h.item == what.item && (h.enhanced || !what.enhanced));
	}

	/** What it does, a line for each number. */
	public static List<String> tells(Had h) {
		var lines = new ArrayList<String>();
		for (var b : Boost.values()) {
			double d = h.item.adds(b, h.enhanced);
			if (d != 0) lines.add(tell(b, d));
		}
		return lines;
	}

	private static String tell(Boost b, double d) {
		return switch (b) {
			case BULLET_DAMAGE -> share(d) + " bullet damage";
			case FIRE_RATE -> share(d) + " fire rate";
			case MAGAZINE -> share(d) + " ammunition";
			case RELOAD -> share(d) + " reload speed";
			case MELEE_DAMAGE -> share(d) + " melee damage";
			case SPEED -> share(d) + " speed";
			case HEALTH -> share(d) + " health";
			case REGEN -> share(d) + " healing";
			case COOLDOWN -> share(d) + " ability recharge";
			case ABILITY_DAMAGE -> share(d) + " ability damage";
			case BULLET_ARMOUR -> share(d) + " bullet resistance";
			case ABILITY_ARMOUR -> share(d) + " ability resistance";
			case LIFESTEAL -> share(d) + " bullet lifesteal";
			case MELEE_LIFESTEAL -> share(d) + " melee lifesteal";
			case SPIRIT -> plain(d) + " spirit";
			case MORE_HEALTH -> plain(d) + " health";
			case MORE_REGEN -> plain(d) + " health a second";
			case STEADY -> share(d) + " shorter effects";
			case HEAD_DAMAGE -> share(d) + " headshot damage";
			case CLOSE_DAMAGE -> share(d) + " damage within 15 m";
			case FAR_DAMAGE -> share(d) + " damage beyond 15 m";
			case MELEE_ARMOUR -> share(d) + " melee resistance";
			case ABILITY_LIFESTEAL -> share(d) + " ability lifesteal";
			case STAMINA -> plain(d) + " stamina";
			case STAMINA_REGEN -> share(d) + " stamina recovery";
			case MOVE -> plain(d) + " m/s speed";
			case SPRINT -> plain(d) + " m/s sprint";
		};
	}

	private static String share(double d) {
		return (d < 0 ? "-" : "+") + Math.round(Math.abs(d) * 100) + "%";
	}

	static String plain(double d) {
		double a = Math.abs(Math.round(d * 100) / 100.0);
		return (d < 0 ? "-" : "+") + (a == Math.rint(a) ? String.valueOf((long) a) : String.valueOf(a));
	}

	/** What one chest holds, no item twice. Outer: 2 or 3 of tier 1 and 2. Centre: 3 or 4 of tier 2 and 3. */
	public static List<Item> roll(ChestKind kind, RandomGenerator random) {
		boolean centre = kind == ChestKind.CENTRE;
		int count = (centre ? 3 : 2) + random.nextInt(2);
		int common = centre ? 2 : 1;
		float better = centre ? 0.5f : 0.25f;
		List<Item> chosen = new ArrayList<>();
		while (chosen.size() < count) {
			int tier = random.nextFloat() < better ? common + 1 : common;
			List<Item> left = ITEMS.stream().filter(i -> i.tier() == tier && !chosen.contains(i)).toList();
			if (!left.isEmpty()) chosen.add(left.get(random.nextInt(left.size())));
		}
		return chosen;
	}
}
