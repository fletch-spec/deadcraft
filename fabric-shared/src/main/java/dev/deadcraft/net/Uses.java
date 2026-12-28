package dev.deadcraft.net;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What the right mouse button does our way and not Minecraft's, on both sides: a hero's client only says so, and the server does it. */
public final class Uses {
	private Uses() {}

	/** Shot or thrown from the off hand. */
	public static boolean weapon(ItemStack stack) {
		return stack.is(Items.BOW) || stack.is(Items.CROSSBOW) || stack.is(Items.TRIDENT);
	}

	/** Used up. */
	public static boolean supply(ItemStack stack) {
		return stack.is(Items.APPLE) || stack.is(Items.POTION) || stack.is(Items.SNOWBALL) || stack.is(Items.WIND_CHARGE);
	}
}
