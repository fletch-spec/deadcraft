package dev.deadcraft.client.hero;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Street Brawl's wheels and rings, and the shop's pictures of items, from the player's own Deadlock ({@code roll_*.png}, {@code items/*.png}), read when first drawn. */
public final class RollArt {
	private static final Map<String, Identifier> loaded = new HashMap<>();

	private RollArt() {}

	/** The picture to draw, or null if this computer doesn't have it. */
	public static Identifier get(String name) {
		return get(name, "roll_" + name + ".png");
	}

	/** One of Deadlock's items, for the vanilla one that stands for it; null if it's something else, or this computer doesn't have the picture. */
	public static Identifier item(ItemStack stack) {
		String id = id(stack);
		return id.isEmpty() || !id.matches("upgrade_[a-z0-9_]+") ? null : get(id, "items/" + id + ".png");
	}

	public static boolean enhanced(ItemStack stack) {
		var data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr("deadcraft_enhanced", false);
	}

	/** Whether it stands for one of Deadlock's items. */
	public static boolean isItem(ItemStack stack) {
		return !id(stack).isEmpty();
	}

	private static String id(ItemStack stack) {
		var data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr("deadcraft_item", "");
	}

	private static Identifier get(String name, String from) {
		if (loaded.containsKey(name)) return loaded.get(name);
		Identifier id = null;
		var file = HeroRenderer.heroFile(from);
		if (Files.exists(file)) {
			try (InputStream in = Files.newInputStream(file)) {
				id = Identifier.fromNamespaceAndPath("deadcraft", "roll/" + name);
				Minecraft.getInstance().getTextureManager().register(id, new HeroTexture("deadcraft roll " + name, NativeImage.read(in)));
			} catch (Exception e) {
				HeroRenderer.LOG.warn("Deadcraft: can't read {}", file, e);
				id = null;
			}
		}
		loaded.put(name, id);
		return id;
	}
}
