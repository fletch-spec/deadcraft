package dev.deadcraft.server;

import dev.deadcraft.server.match.Loot;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * Deadlock items as vanilla ones, so the world still opens without this mod: a renamed vanilla item with
 * Deadlock's name for it in its custom data.
 */
public final class DeadlockItems {
	private static final String KEY = "deadcraft_item";

	private DeadlockItems() {}

	public static ItemStack stack(Loot.Item item) {
		var icon = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(item.icon())).orElse(Items.PAPER);
		var stack = new ItemStack(icon);
		ChatFormatting colour = switch (item.slot()) {
			case WEAPON -> ChatFormatting.GOLD;
			case VITALITY -> ChatFormatting.GREEN;
			case SPIRIT -> ChatFormatting.LIGHT_PURPLE;
		};
		String slot = item.slot().name().charAt(0) + item.slot().name().substring(1).toLowerCase(java.util.Locale.ROOT);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(item.name()).withStyle(s -> s.withColor(colour).withItalic(false)));
		stack.set(DataComponents.LORE, new ItemLore(List.of(
			Component.literal(slot + ", tier " + item.tier()).withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false)))));
		stack.set(DataComponents.MAX_STACK_SIZE, 1);
		var tag = new CompoundTag();
		tag.putString(KEY, item.id());
		CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
		return stack;
	}

	/** Deadlock's name for the item ({@code upgrade_...}), or "" if this isn't one of ours. */
	public static String idOf(ItemStack stack) {
		var data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr(KEY, "");
	}
}
