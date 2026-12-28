package dev.deadcraft.client.hero;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** A still of a machine or statue, or of a hero's face, for menus, drawn once on the CPU from the player's own files: none can come with the mod. */
public final class PropPicture {
	private static final int LONG_SIDE = 512;
	/** Turned a little, so it isn't flat. */
	private static final double TURN = Math.toRadians(-22);
	/** How much of a hero there is in a picture of the face, metres. */
	private static final float FACE = 0.75f;

	/** {@code width} and {@code height} in pixels. */
	public record Picture(Identifier id, int width, int height) {}

	private static final Map<String, Picture> made = new HashMap<>();

	private PropPicture() {}

	/** {@code prop_statue} or {@code prop_sacrifice}; null if this computer doesn't have its files. */
	public static Picture get(String name) {
		if (made.containsKey(name)) return made.get(name);
		Picture picture = null;
		var assets = HeroAssets.get(name);
		if (assets != null) {
			try {
				picture = draw(name, assets.model);
			} catch (Exception e) {
				HeroRenderer.LOG.warn("Deadcraft: can't draw a picture of {}", name, e);
			}
		}
		made.put(name, picture);
		return picture;
	}

	/** Head and shoulders of a hero standing there, a square; null if it can't be drawn. */
	static Picture face(HeroAssets hero) {
		try {
			var animator = new HeroAnimator(hero.model, hero.data);
			animator.quiet = true;
			float[] joints = animator.update(new HeroAnimator.Input(0, 0, 0, true, 0, 0, HeroAnimator.Wall.NONE), 0), world = animator.lastWorld();
			int head = hero.model.node("head") * 12;
			float x = world[head + 3] * (float) Math.cos(TURN) + world[head + 11] * (float) Math.sin(TURN), y = world[head + 7];
			return draw("face_" + hero.name, hero.model, joints, new float[] {x - FACE / 2, x + FACE / 2, y - FACE * 0.55f, y + FACE * 0.45f});
		} catch (Exception e) {
			HeroRenderer.LOG.warn("Deadcraft: can't draw a face of {}", hero.name, e);
			return null;
		}
	}

	private static Picture draw(String name, HeroModel model) throws IOException {
		var pose = model.newPose();
		pose.clear();
		var idle = model.clips.get("idle");
		if (idle != null) pose.add(idle, 0, 1);
		pose.finish();
		float[] joints = new float[model.skinnedJointCount() * 12];
		model.skin(pose, new float[model.nodeCount() * 12], new HeroModel.Rig(), joints);
		return draw(name, model, joints, null);
	}

	/** {@code frame}: how far it's seen to the left, right, bottom and top, metres; null for all of it. */
	private static Picture draw(String name, HeroModel model, float[] joints, float[] frame) throws IOException {
		var body = new HeroCpu(model);
		body.skin(joints);

		// Seen from the front (+Z), flat: x to the right, y up.
		int n = model.vertexCount();
		float[] x = new float[n], y = new float[n], z = new float[n], light = new float[n];
		float cos = (float) Math.cos(TURN), sin = (float) Math.sin(TURN);
		float left = Float.MAX_VALUE, right = -left, bottom = left, top = -left;
		for (int v = 0; v < n; v++) {
			float[] p = body.skinned, q = body.skinnedNormals;
			x[v] = p[v * 3] * cos + p[v * 3 + 2] * sin;
			y[v] = p[v * 3 + 1];
			z[v] = p[v * 3 + 2] * cos - p[v * 3] * sin;
			float nx = q[v * 3] * cos + q[v * 3 + 2] * sin, nz = q[v * 3 + 2] * cos - q[v * 3] * sin;
			light[v] = Math.clamp(0.55f + 0.45f * (-0.35f * nx + 0.55f * q[v * 3 + 1] + 0.75f * nz), 0.35f, 1);
			left = Math.min(left, x[v]);
			right = Math.max(right, x[v]);
			bottom = Math.min(bottom, y[v]);
			top = Math.max(top, y[v]);
		}
		if (frame != null) {
			left = frame[0];
			right = frame[1];
			bottom = frame[2];
			top = frame[3];
		}
		float scale = (LONG_SIDE - 4) / Math.max(right - left, top - bottom);
		int w = (int) Math.ceil((right - left) * scale) + 4, h = (int) Math.ceil((top - bottom) * scale) + 4;
		for (int v = 0; v < n; v++) {
			x[v] = (x[v] - left) * scale + 2;
			y[v] = (top - y[v]) * scale + 2;
		}

		var image = new NativeImage(w, h, true);
		float[] depth = new float[w * h];
		Arrays.fill(depth, -Float.MAX_VALUE);
		for (var material : model.materials) {
			var file = model.directory.resolve(material.texture());
			if (material.additive() || material.texture().isEmpty() || !Files.exists(file)) continue;
			try (var in = Files.newInputStream(file); var texture = NativeImage.read(in)) {
				fill(image, depth, texture, material.indices(), model.uvs, model.colours, x, y, z, light);
			}
		}
		var id = Identifier.fromNamespaceAndPath("deadcraft", "picture/" + name);
		Minecraft.getInstance().getTextureManager().register(id, new HeroTexture("deadcraft picture " + name, image));
		return new Picture(id, w, h);
	}

	private static void fill(NativeImage image, float[] depth, NativeImage texture, int[] indices, float[] uv, int[] colours, float[] x, float[] y, float[] z, float[] light) {
		int w = image.getWidth(), h = image.getHeight(), tw = texture.getWidth(), th = texture.getHeight();
		for (int t = 0; t < indices.length; t += 3) {
			int a = indices[t], b = indices[t + 1], c = indices[t + 2];
			float area = (x[b] - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (y[b] - y[a]);
			if (Math.abs(area) < 1e-6f) continue;
			int x0 = Math.max(0, (int) Math.min(x[a], Math.min(x[b], x[c]))), x1 = Math.min(w - 1, (int) Math.max(x[a], Math.max(x[b], x[c])) + 1);
			int y0 = Math.max(0, (int) Math.min(y[a], Math.min(y[b], y[c]))), y1 = Math.min(h - 1, (int) Math.max(y[a], Math.max(y[b], y[c])) + 1);
			for (int py = y0; py <= y1; py++) for (int px = x0; px <= x1; px++) {
				float cx = px + 0.5f, cy = py + 0.5f;
				float wb = ((cx - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (cy - y[a])) / area;
				float wc = ((x[b] - x[a]) * (cy - y[a]) - (cx - x[a]) * (y[b] - y[a])) / area;
				float wa = 1 - wb - wc;
				if (wa < 0 || wb < 0 || wc < 0) continue;
				float d = wa * z[a] + wb * z[b] + wc * z[c];
				if (d <= depth[py * w + px]) continue;
				float u = wa * uv[a * 2] + wb * uv[b * 2] + wc * uv[c * 2], v = wa * uv[a * 2 + 1] + wb * uv[b * 2 + 1] + wc * uv[c * 2 + 1];
				int argb = texture.getPixel(Math.floorMod((int) Math.floor(u * tw), tw), Math.floorMod((int) Math.floor(v * th), th));
				if (argb >>> 24 < 128) continue;
				depth[py * w + px] = d;
				float l = wa * light[a] + wb * light[b] + wc * light[c];
				// Vertex colours are RGBA; the statue's gold is in them.
				int out = 0xFF;
				for (int shift = 16; shift >= 0; shift -= 8) {
					float tint = (wa * (colours[a] >>> shift + 8 & 255) + wb * (colours[b] >>> shift + 8 & 255) + wc * (colours[c] >>> shift + 8 & 255)) / 255;
					out = out << 8 | Math.clamp((int) ((argb >> shift & 255) * l * tint), 0, 255);
				}
				image.setPixel(px, py, out);
			}
		}
	}
}
