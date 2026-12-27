package dev.deadcraft.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/** What a match without heroes is played with: ordinary Minecraft items, some of them enhanced. */
final class Gear {
	/** One thing to pick: the first stack is the one shown, the rest (a bow's arrows) come with it. */
	record Choice(String name, List<ItemStack> stacks, boolean enhanced) {}

	private record Extra(ResourceKey<Enchantment> enchantment, int level) {}

	/** {@code times}: how much more of it an enhanced one is, for what can't be enchanted. */
	private record Kind(String name, Item item, int count, int arrows, int times, Extra... extras) {}

	private static final List<Kind> COMMON = List.of(
		new Kind("Stone Sword", Items.STONE_SWORD, 1, 0, 1, new Extra(Enchantments.SHARPNESS, 2), new Extra(Enchantments.FIRE_ASPECT, 1)),
		new Kind("Stone Axe", Items.STONE_AXE, 1, 0, 1, new Extra(Enchantments.SHARPNESS, 2)),
		new Kind("Bow and Arrows", Items.BOW, 1, 12, 1, new Extra(Enchantments.POWER, 2), new Extra(Enchantments.PUNCH, 1)),
		new Kind("Crossbow and Arrows", Items.CROSSBOW, 1, 8, 1, new Extra(Enchantments.QUICK_CHARGE, 2)),
		new Kind("Golden Apple", Items.GOLDEN_APPLE, 1, 0, 2),
		new Kind("Wind Charges", Items.WIND_CHARGE, 6, 0, 2),
		new Kind("Snowballs", Items.SNOWBALL, 16, 0, 2),
		new Kind("Fishing Rod", Items.FISHING_ROD, 1, 0, 1, new Extra(Enchantments.UNBREAKING, 3)),
		new Kind("Shield", Items.SHIELD, 1, 0, 1, new Extra(Enchantments.UNBREAKING, 3)),
		new Kind("Iron Helmet", Items.IRON_HELMET, 1, 0, 1, new Extra(Enchantments.PROTECTION, 2)),
		new Kind("Iron Leggings", Items.IRON_LEGGINGS, 1, 0, 1, new Extra(Enchantments.PROTECTION, 2)),
		new Kind("Iron Boots", Items.IRON_BOOTS, 1, 0, 1, new Extra(Enchantments.PROTECTION, 2), new Extra(Enchantments.FEATHER_FALLING, 3)));

	private static final List<Kind> BETTER = List.of(
		new Kind("Iron Sword", Items.IRON_SWORD, 1, 0, 1, new Extra(Enchantments.SHARPNESS, 3), new Extra(Enchantments.FIRE_ASPECT, 1)),
		new Kind("Iron Axe", Items.IRON_AXE, 1, 0, 1, new Extra(Enchantments.SHARPNESS, 2)),
		new Kind("Bow and Arrows", Items.BOW, 1, 24, 1, new Extra(Enchantments.POWER, 3), new Extra(Enchantments.FLAME, 1)),
		new Kind("Crossbow and Arrows", Items.CROSSBOW, 1, 20, 1, new Extra(Enchantments.MULTISHOT, 1), new Extra(Enchantments.QUICK_CHARGE, 2)),
		new Kind("Trident", Items.TRIDENT, 1, 0, 1, new Extra(Enchantments.LOYALTY, 3), new Extra(Enchantments.IMPALING, 2)),
		new Kind("Mace", Items.MACE, 1, 0, 1, new Extra(Enchantments.WIND_BURST, 1)),
		new Kind("Golden Apples", Items.GOLDEN_APPLE, 2, 0, 2),
		new Kind("Diamond Helmet", Items.DIAMOND_HELMET, 1, 0, 1, new Extra(Enchantments.PROTECTION, 2)),
		new Kind("Diamond Leggings", Items.DIAMOND_LEGGINGS, 1, 0, 1, new Extra(Enchantments.PROTECTION, 2)),
		new Kind("Diamond Boots", Items.DIAMOND_BOOTS, 1, 0, 1, new Extra(Enchantments.PROTECTION, 2), new Extra(Enchantments.FEATHER_FALLING, 4)));

	/** Everyone's from the start: enough to break a few statues with, or to push someone off an island. */
	static final int SNOWBALLS = 8;

	private Gear() {}

	/** Three different things, from the better list or the common one. */
	static List<Choice> roll(boolean better, boolean enhanced, Random random, RegistryAccess registries) {
		var left = new ArrayList<>(better ? BETTER : COMMON);
		var three = new ArrayList<Choice>();
		while (three.size() < 3) three.add(choice(left.remove(random.nextInt(left.size())), enhanced, registries));
		if (!better && random.nextInt(4) == 0) three.set(2, potion(random));
		return three;
	}

	private static Choice potion(Random random) {
		return switch (random.nextInt(3)) {
			case 0 -> new Choice("Splash Healing", List.of(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.STRONG_HEALING)), false);
			case 1 -> new Choice("Swiftness", List.of(PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS)), false);
			default -> new Choice("Splash Poison", List.of(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.POISON)), false);
		};
	}

	private static Choice choice(Kind kind, boolean enhanced, RegistryAccess registries) {
		var stack = new ItemStack(kind.item, Math.min(kind.count * (enhanced ? kind.times : 1), new ItemStack(kind.item).getMaxStackSize()));
		if (enhanced) {
			var all = registries.lookupOrThrow(Registries.ENCHANTMENT);
			for (Extra extra : kind.extras) stack.enchant(all.getOrThrow(extra.enchantment), extra.level);
			stack.set(DataComponents.CUSTOM_NAME, Component.literal("Enhanced " + kind.name).withStyle(s -> s.withColor(ChatFormatting.LIGHT_PURPLE).withItalic(false)));
		}
		// Nobody should lose a sword to wear in a match this short.
		if (stack.isDamageableItem()) stack.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
		var stacks = new ArrayList<ItemStack>(List.of(stack));
		if (kind.arrows > 0) stacks.add(new ItemStack(Items.ARROW, kind.arrows));
		return new Choice(kind.name, stacks, enhanced);
	}

	/** Up to three things the fallen player had, for whoever took them out. Their arrows come with a bow or crossbow. */
	static List<Choice> of(ServerPlayer fallen, Random random) {
		var had = new ArrayList<ItemStack>();
		int arrows = 0;
		var bag = fallen.getInventory();
		for (int i = 0; i < bag.getContainerSize(); i++) {
			var stack = bag.getItem(i);
			if (stack.isEmpty() || stack.is(Items.ELYTRA)) continue;
			// Everyone starts with some.
			if (stack.is(Items.SNOWBALL) && stack.getCount() <= SNOWBALLS) continue;
			if (stack.is(Items.ARROW)) arrows += stack.getCount();
			else had.add(stack.copy());
		}
		java.util.Collections.shuffle(had, random);
		var three = new ArrayList<Choice>();
		for (var stack : had.subList(0, Math.min(3, had.size()))) {
			var stacks = new ArrayList<>(List.of(stack));
			if (arrows > 0 && (stack.is(Items.BOW) || stack.is(Items.CROSSBOW))) {
				stacks.add(new ItemStack(Items.ARROW, Math.min(64, arrows)));
				arrows = 0;
			}
			three.add(new Choice(stack.getItem().getName(stack).getString(), stacks, stack.isEnchanted()));
		}
		if (three.size() < 3 && arrows > 0) three.add(new Choice("Arrows", List.of(new ItemStack(Items.ARROW, Math.min(64, arrows))), false));
		return three;
	}

	/** Armour goes straight on if that place is free; what doesn't fit lands at their feet. */
	static void give(ServerPlayer player, Choice choice) {
		for (var each : choice.stacks()) {
			var stack = each.copy();
			var slot = player.getEquipmentSlotForItem(stack);
			if ((slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR || stack.is(Items.SHIELD)) && player.getItemBySlot(slot).isEmpty()) {
				player.setItemSlot(slot, stack);
			} else if (!player.getInventory().add(stack)) {
				var at = player.position();
				player.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(player.level(), at.x, at.y, at.z, stack));
			}
		}
	}

	static ItemStack wings() {
		var stack = new ItemStack(Items.ELYTRA);
		stack.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
		return stack;
	}
}
