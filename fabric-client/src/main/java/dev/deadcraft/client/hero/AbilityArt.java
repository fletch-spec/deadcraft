package dev.deadcraft.client.hero;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** The abilities' pictures, from the player's own Deadlock ({@code icons/1.png} to {@code 4.png} in the hero's {@code .dcfx}), read when first drawn. */
public final class AbilityArt {
	private static final Map<String, Identifier> loaded = new HashMap<>();

	private AbilityArt() {}

	/** White, to be coloured; null if this computer doesn't have it. */
	public static Identifier get(String hero, int slot) {
		String name = hero + (slot + 1);
		if (loaded.containsKey(name)) return loaded.get(name);
		Identifier id = null;
		var file = HeroRenderer.heroFile(hero + ".dcfx");
		if (Files.exists(file)) {
			try (var zip = new ZipFile(file.toFile())) {
				var entry = zip.getEntry("icons/" + (slot + 1) + ".png");
				if (entry != null) try (var in = zip.getInputStream(entry)) {
					id = Identifier.fromNamespaceAndPath("deadcraft", "ability/" + name);
					Minecraft.getInstance().getTextureManager().register(id, new HeroTexture("deadcraft ability " + name, NativeImage.read(in)));
				}
			} catch (Exception e) {
				HeroRenderer.LOG.warn("Deadcraft: can't read the abilities' pictures in {}", file, e);
				id = null;
			}
		}
		loaded.put(name, id);
		return id;
	}
}
