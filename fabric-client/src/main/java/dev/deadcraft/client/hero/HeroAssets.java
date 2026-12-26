package dev.deadcraft.client.hero;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * One hero as {@code tools/hero-export} packed it from the player's own Deadlock install, ready to draw: the mesh and
 * clips, textures, the gun and abilities. Loaded once and shared by everyone who plays that hero. Render thread only.
 */
final class HeroAssets {
	/** {@code problem} is why it can't be drawn (then {@code hero} is null), or empty. */
	private record Entry(HeroAssets hero, String problem) {}

	private static final Map<String, Entry> loaded = new HashMap<>();

	final String name;
	final HeroModel model;
	final HeroData data;
	final RenderType[] renderTypes;
	/** Null if it couldn't be put on the graphics card. */
	final HeroGpu.Mesh mesh;
	/** Nodes that vertices hang mainly from, but for the weapon's: Celeste's reload tosses that far above her head. */
	final boolean[] bodyNodes;

	/** The hero, loading it if this is the first time; null if it can't be ({@link #problem}). */
	static HeroAssets get(String name) {
		return loaded.computeIfAbsent(name, HeroAssets::load).hero;
	}

	static String problem(String name) {
		Entry e = loaded.get(name);
		return e == null ? "" : e.problem;
	}

	static boolean isLoaded(String name) {
		return loaded.containsKey(name);
	}

	/** Forgets a hero, to read its files again. Anything still drawing it must be closed first. */
	static void forget(String name) {
		Entry e = loaded.remove(name);
		if (e != null && e.hero != null && e.hero.mesh != null) e.hero.mesh.close();
	}

	private static Entry load(String hero) {
		Path file = HeroRenderer.heroFile(hero + ".dchero");
		String how = " (run: dotnet run --project tools/hero-export " + hero + ")";
		if (!Files.exists(file)) {
			String problem = "no " + file + how;
			HeroRenderer.LOG.warn("Deadcraft: hero model: {}", problem);
			return new Entry(null, problem);
		}
		try {
			return new Entry(new HeroAssets(hero, file), "");
		} catch (Exception e) {
			String problem = "can't load " + hero + ": " + e.getMessage() + how;
			HeroRenderer.LOG.warn("Deadcraft: hero model: {}", problem, e);
			return new Entry(null, problem);
		}
	}

	private HeroAssets(String hero, Path file) throws Exception {
		long t0 = System.nanoTime();
		name = hero;
		model = HeroModel.load(file);
		data = HeroData.load(HeroRenderer.heroFile(hero + ".json"), hero);
		renderTypes = new RenderType[model.materials.size()];
		Identifier[] ids = new Identifier[renderTypes.length];
		var textures = Minecraft.getInstance().getTextureManager();
		for (int i = 0; i < renderTypes.length; i++) {
			var mat = model.materials.get(i);
			Identifier id = Identifier.fromNamespaceAndPath("deadcraft", "hero/" + hero + "/" + i);
			if (!mat.texture().isEmpty() && Files.exists(model.directory.resolve(mat.texture()))) {
				try (InputStream s = Files.newInputStream(model.directory.resolve(mat.texture()))) {
					NativeImage image = NativeImage.read(s);
					textures.register(id, new DynamicTexture(() -> "deadcraft hero " + mat.name(), image));
				}
			} else {
				NativeImage white = new NativeImage(1, 1, false);
				white.setPixel(0, 0, 0xFFFFFFFF);
				textures.register(id, new DynamicTexture(() -> "deadcraft hero white", white));
			}
			// Cutout without culling: hair cards and cloth are single-sided planes.
			renderTypes[i] = RenderTypes.entityCutout(id);
			ids[i] = id;
		}
		boolean[] props = model.subtree(HeroAnimator.ROOT_PROPS);
		bodyNodes = new boolean[model.nodeCount()];
		for (int v = 0; v < model.vertexCount(); v++) bodyNodes[model.skinNodes[model.joints[v * 4]]] = true;
		for (int n = 0; n < bodyNodes.length; n++) bodyNodes[n] &= !props[n];
		HeroGpu.Mesh uploaded = null;
		if (HeroGpu.working()) {
			try {
				uploaded = new HeroGpu.Mesh(model, ids);
			} catch (Throwable t) {
				HeroGpu.fail("uploading " + hero, t);
			}
		}
		mesh = uploaded;
		int tris = model.materials.stream().mapToInt(x -> x.indices().length / 3).sum();
		HeroRenderer.LOG.info("Deadcraft: hero model {} loaded: {} vertices, {} triangles, {} joints, {} clips, in {} ms", hero,
			model.vertexCount(), tris, model.skinnedJointCount(), model.clips.size(), (System.nanoTime() - t0) / 1_000_000);
	}
}
