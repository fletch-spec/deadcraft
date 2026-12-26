package dev.deadcraft.server.match;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * What chests hold: Deadlock items, all passive for now (nothing to activate, so none needs a button or its
 * own effect). Names are the ones Deadworks' {@code AddItem} takes, from Deadlock's scripts/abilities.vdata,
 * read from build 6965; the tier is Deadlock's own.
 */
public final class Loot {
	public enum Slot { WEAPON, VITALITY, SPIRIT }

	/** {@code icon}: the vanilla item that stands for it, chosen to do nothing when used. */
	public record Item(String id, String name, int tier, Slot slot, String icon) {}

	public enum ChestKind { OUTER, CENTRE }

	public static final List<Item> ITEMS = List.of(
		new Item("upgrade_clip_size", "Extended Magazine", 1, Slot.WEAPON, "iron_nugget"),
		new Item("upgrade_close_range", "Close Quarters", 1, Slot.WEAPON, "flint"),
		new Item("upgrade_headshot_booster", "Headshot Booster", 1, Slot.WEAPON, "copper_ingot"),
		new Item("upgrade_rapid_rounds", "Rapid Rounds", 1, Slot.WEAPON, "gunpowder"),
		new Item("upgrade_health", "Extra Health", 1, Slot.VITALITY, "slime_ball"),
		new Item("upgrade_improved_stamina", "Extra Stamina", 1, Slot.VITALITY, "feather"),
		new Item("upgrade_sprint_booster", "Sprint Boots", 1, Slot.VITALITY, "rabbit_hide"),
		new Item("upgrade_endurance", "Extra Regen", 1, Slot.VITALITY, "clay_ball"),
		new Item("upgrade_long_range", "Long Range", 2, Slot.WEAPON, "gold_nugget"),
		new Item("upgrade_vampire", "Bullet Lifesteal", 2, Slot.VITALITY, "ghast_tear"),
		new Item("upgrade_regenerating_bullet_shield", "Battle Vest", 2, Slot.VITALITY, "leather"),
		new Item("upgrade_cardio_calibrator", "Enduring Speed", 2, Slot.VITALITY, "rabbit_foot"),
		new Item("upgrade_magic_shield", "Enchanter's Emblem", 2, Slot.VITALITY, "lapis_lazuli"),
		new Item("upgrade_soaring_spirit", "Improved Spirit", 2, Slot.SPIRIT, "amethyst_shard"),
		new Item("upgrade_sharpshooter", "Sharpshooter", 3, Slot.WEAPON, "gold_ingot"),
		new Item("upgrade_close_quarter_combat", "Point Blank", 3, Slot.WEAPON, "blaze_rod"),
		new Item("upgrade_chonky", "Fortitude", 3, Slot.VITALITY, "diamond"),
		new Item("upgrade_superior_stamina", "Stamina Mastery", 3, Slot.VITALITY, "phantom_membrane"),
		new Item("upgrade_improved_bullet_armor", "Bullet Resilience", 3, Slot.VITALITY, "netherite_scrap"),
		new Item("upgrade_tech_purge", "Spirit Resilience", 3, Slot.VITALITY, "emerald"));

	private Loot() {}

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
