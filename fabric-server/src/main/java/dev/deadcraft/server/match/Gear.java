package dev.deadcraft.server.match;

import dev.deadcraft.fight.Boost;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * One of Minecraft's weapons, for the off hand, or a piece of its armour. {@code quality}: 1 to 4, iron, gold, diamond and netherite; always 1 for
 * what Minecraft makes in one way only. {@code enchant}: 0 to 5, of the one enchantment its sort has. {@code piece}: the name of a camp's own, or null.
 */
public record Gear(Sort sort, int quality, int enchant, String piece) {
	public enum Place { HAND, HEAD, CHEST, LEGS, FEET }

	/** {@code share}: what an armour piece is of a whole suit. */
	public enum Sort {
		SWORD("sword", "Sword", "Sharpness", Place.HAND, true, 0), AXE("axe", "Axe", "Sharpness", Place.HAND, true, 0), MACE("mace", "Mace", "Density", Place.HAND, false, 0),
		TRIDENT("trident", "Trident", "Impaling", Place.HAND, false, 0), BOW("bow", "Bow", "Power", Place.HAND, false, 0), CROSSBOW("crossbow", "Crossbow", "Quick Charge", Place.HAND, false, 0),
		HELMET("helmet", "Helmet", "Protection", Place.HEAD, true, 0.2), CHESTPLATE("chestplate", "Chestplate", "Protection", Place.CHEST, true, 0.35),
		LEGGINGS("leggings", "Leggings", "Protection", Place.LEGS, true, 0.25), BOOTS("boots", "Boots", "Protection", Place.FEET, true, 0.2);

		final String id, title, enchantment;
		public final Place place;
		/** Whether it comes in iron, gold, diamond and netherite. */
		final boolean made;
		final double share;

		Sort(String id, String title, String enchantment, Place place, boolean made, double share) {
			this.id = id;
			this.title = title;
			this.enchantment = enchantment;
			this.place = place;
			this.made = made;
			this.share = share;
		}

		/** Whether the right mouse button shoots or throws it. */
		public boolean shoots() {
			return this == TRIDENT || this == BOW || this == CROSSBOW;
		}

		/** Whether that takes an arrow. */
		public boolean arrows() {
			return this == BOW || this == CROSSBOW;
		}
	}

	public static final int BEST = 4, MOST = 5;
	private static final String[] MADE = {"iron", "golden", "diamond", "netherite"}, NAMES = {"Iron", "Gold", "Diamond", "Netherite"}, ROMAN = {"", " I", " II", " III", " IV", " V"};
	/** What a whole suit takes off every blow, by quality, and more for each level of protection. */
	private static final double[] SUIT = {0.12, 0.17, 0.23, 0.3};
	private static final double PROTECTION = 0.025;
	private static final double[] SWORDS = {0.25, 0.33, 0.42, 0.55}, AXES = {0.18, 0.25, 0.33, 0.44};
	private static final double SHARPER = 0.08, MACES = 0.25;
	/** For whom a blow with an axe has hit: bullets hurt them this much more, and more by quality, for so many seconds. */
	private static final double SPLITS = 0.08, SPLITS_MORE = 0.03;
	public static final double SPLIT_FOR = 4;
	/** A mace's blow does this share more for each block a second its owner falls, at most so much. */
	private static final double FALLS = 0.06, FALLS_MOST = 1.2, DENSER = 0.15;

	public Gear {
		quality = sort.made ? Math.clamp(quality, 1, BEST) : 1;
		enchant = Math.clamp(enchant, 0, MOST);
	}

	public Gear(Sort sort, int quality, int enchant) {
		this(sort, quality, enchant, null);
	}

	/** Its item in Minecraft. */
	public String item() {
		return sort.made ? MADE[quality - 1] + "_" + sort.id : sort.id;
	}

	public String name() {
		return piece != null ? piece : kind();
	}

	private String kind() {
		return sort.made ? NAMES[quality - 1] + " " + sort.title : sort.title;
	}

	/**
	 * What comes of having one and finding another: the better one, or of two alike the next better, and the same for their enchantments. Null
	 * if they don't go together, or if nothing would be better for it. A camp's own piece never does.
	 */
	public static Gear together(Gear had, Gear found) {
		if (had.sort != found.sort || had.piece != null || found.piece != null) return null;
		int quality = had.quality == found.quality ? had.quality + 1 : Math.max(had.quality, found.quality);
		int enchant = had.enchant == found.enchant && had.enchant > 0 ? had.enchant + 1 : Math.max(had.enchant, found.enchant);
		var both = new Gear(had.sort, quality, enchant);
		return both.equals(had) ? null : both;
	}

	/** What it adds while it's worn or in the off hand. */
	public double adds(Boost b) {
		return switch (b) {
			// Against bullets counts against blows too.
			case BULLET_ARMOUR, ABILITY_ARMOUR -> sort.share * (SUIT[quality - 1] + PROTECTION * enchant);
			case MELEE_DAMAGE -> switch (sort) {
				case SWORD -> SWORDS[quality - 1] + SHARPER * enchant;
				case AXE -> AXES[quality - 1] + SHARPER * enchant;
				case MACE -> MACES;
				case TRIDENT -> SWORDS[0] + SHARPER * enchant;
				default -> 0;
			};
			default -> 0;
		};
	}

	/** How much more bullets hurt whoever its blow has hit; 0 for all but axes. */
	public double splits() {
		return sort == Sort.AXE ? SPLITS + SPLITS_MORE * (quality - 1) : 0;
	}

	/** How much more a blow does, falling that fast, blocks a second; 0 for all but maces. */
	public double falls(double speed) {
		return sort == Sort.MACE ? Math.min(FALLS_MOST, FALLS * Math.max(0, speed)) * (1 + DENSER * enchant) : 0;
	}

	/** What an arrow, a bolt or the trident does, at that level. */
	public double damage(int level) {
		double plain = switch (sort) {
			case BOW -> 38 * (1 + 0.15 * enchant);
			case CROSSBOW -> 72;
			case TRIDENT -> 60 * (1 + 0.15 * enchant);
			default -> 0;
		};
		return plain * (1 + 0.04 * (level - 1));
	}

	/** Seconds from one to the next. */
	public double every() {
		return switch (sort) {
			case BOW -> 1.4;
			case CROSSBOW -> 3 * (1 - 0.1 * enchant);
			case TRIDENT -> 5;
			default -> 0;
		};
	}

	/** Blocks a second. */
	public double speed() {
		return sort == Sort.CROSSBOW ? 75 : sort == Sort.BOW ? 60 : 45;
	}

	/** What it is and does, a line each. */
	public List<String> tells() {
		var lines = new ArrayList<String>();
		if (piece != null) lines.add(kind());
		if (enchant > 0) lines.add(sort.enchantment + ROMAN[enchant]);
		if (sort.place != Place.HAND) lines.add("+" + share(adds(Boost.BULLET_ARMOUR)) + " resistance to everything");
		if (adds(Boost.MELEE_DAMAGE) > 0) lines.add("+" + share(adds(Boost.MELEE_DAMAGE)) + " melee damage");
		if (splits() > 0) lines.add("Hit, bullets hurt them " + share(splits()) + " more");
		if (sort == Sort.MACE) lines.add("Up to +" + share(falls(999)) + " more from a fall");
		if (sort.shoots()) lines.add((sort.arrows() ? "Melee key or right mouse: " : "Right mouse throws it: ") + Math.round(damage(1)) + " damage, every " + Loot.plain(every()).substring(1) + " s");
		if (sort.arrows()) lines.add("Held for a second: twice that. Takes arrows");
		return lines;
	}

	private static String share(double d) {
		return Math.round(d * 100) + "%";
	}

	/** Beside {@link Loot.Had#worth}: 2 to 9. */
	public double worth() {
		return (sort.made ? quality * 1.6 : 3) + enchant * 0.7 + (sort.place == Place.HAND ? 1 : 0);
	}

	/** One of that tier, 1 to 4: how good it is, or how well enchanted if there's only one kind of it. */
	public static Gear any(Sort sort, int tier, boolean enhanced, RandomGenerator random) {
		int more = (enhanced ? 1 : 0) + (random.nextInt(3) == 0 ? 1 : 0);
		return sort.made ? new Gear(sort, tier, more) : new Gear(sort, 1, tier - 1 + more);
	}

	// ---- the camps' own ----------------------------------------------------------------------

	private static Map.Entry<String, Gear> piece(String name, Sort sort, int quality, int enchant) {
		return Map.entry(name, new Gear(sort, quality, enchant, name));
	}

	/** Each lies with one camp of the city, by the name its plan gives. */
	public static final Map<String, Gear> PIECES = Map.ofEntries(
		piece("The Harbourmaster's Toothpick", Sort.TRIDENT, 1, 3), piece("Undeclared Goods", Sort.CHESTPLATE, 2, 3), piece("Gull Repellent", Sort.CROSSBOW, 1, 3), piece("Mind the Gap", Sort.HELMET, 4, 3),
		piece("Delayed Until Further Notice", Sort.LEGGINGS, 3, 3), piece("The Points Lever", Sort.AXE, 2, 3), piece("Left Luggage", Sort.BOOTS, 2, 3), piece("Low Tide", Sort.BOW, 1, 3),
		piece("Thou Shalt Not", Sort.SWORD, 4, 3), piece("Gravedigger's Overtime", Sort.AXE, 3, 3), piece("Vow of Silence", Sort.HELMET, 2, 3), piece("Rude Awakening", Sort.MACE, 1, 4),
		piece("Do Not Disturb", Sort.CHESTPLATE, 4, 3), piece("Room Service", Sort.SWORD, 2, 3), piece("Caution: Wet Floor", Sort.BOOTS, 4, 3), piece("Late Checkout", Sort.BOW, 1, 2),
		piece("The Toll Collector's Trousers", Sort.LEGGINGS, 4, 3), piece("Stage Fright", Sort.CROSSBOW, 1, 2), piece("The Understudy", Sort.SWORD, 3, 3), piece("Standing Ovation", Sort.TRIDENT, 1, 4),
		piece("Heart of Stone", Sort.AXE, 4, 3), piece("Keep Off the Grass", Sort.BOOTS, 2, 3), piece("Pigeon Proof", Sort.HELMET, 2, 3), piece("Second Fiddle", Sort.CHESTPLATE, 3, 3));
}
