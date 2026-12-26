package dev.deadcraft.client.hero;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Street Brawl's wheels and rings from the player's own Deadlock ({@code roll_*.png}), read when first drawn. */
public final class RollArt {
	private static final Map<String, Identifier> loaded = new HashMap<>();

	private RollArt() {}

	/** The picture to draw, or null if this computer doesn't have it. */
	public static Identifier get(String name) {
		if (loaded.containsKey(name)) return loaded.get(name);
		Identifier id = null;
		var file = HeroRenderer.heroFile("roll_" + name + ".png");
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
