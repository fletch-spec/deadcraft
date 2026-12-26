package dev.deadcraft.client.hero;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;

/**
 * A texture drawn smoothly, near and far: Minecraft's own show their pixels close up and have no smaller copies for the
 * distance, where a detailed one glitters.
 */
final class HeroTexture extends AbstractTexture {
	/** Uploads {@code image} and closes it. */
	HeroTexture(String name, NativeImage image) {
		int levels = 1 + (31 - Integer.numberOfLeadingZeros(Math.min(image.getWidth(), image.getHeight())));
		var device = RenderSystem.getDevice();
		texture = device.createTexture(name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, image.getWidth(), image.getHeight(), 1, levels);
		textureView = device.createTextureView(texture);
		sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, levels > 1);
		var encoder = device.createCommandEncoder();
		for (int level = 0; ; level++) {
			encoder.writeToTexture(texture, image, level, 0, 0, 0);
			if (level == levels - 1) break;
			NativeImage half = half(image);
			image.close();
			image = half;
		}
		image.close();
	}

	/** One pixel of {@code argb}. */
	static HeroTexture pixel(String name, int argb) {
		var image = new NativeImage(1, 1, false);
		image.setPixel(0, 0, argb);
		return new HeroTexture("deadcraft hero " + name, image);
	}

	private static NativeImage half(NativeImage image) {
		int w = Math.max(1, image.getWidth() / 2), h = Math.max(1, image.getHeight() / 2);
		int right = image.getWidth() > 1 ? 1 : 0, down = image.getHeight() > 1 ? 1 : 0;
		var half = new NativeImage(w, h, false);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			int x0 = x << right, y0 = y << down;
			half.setPixel(x, y, average(image.getPixel(x0, y0), image.getPixel(x0 + right, y0), image.getPixel(x0, y0 + down), image.getPixel(x0 + right, y0 + down)));
		}
		return half;
	}

	/** The average ARGB colour, each counting as much as it covers. */
	static int average(int a, int b, int c, int d) {
		int cover = (a >>> 24) + (b >>> 24) + (c >>> 24) + (d >>> 24);
		if (cover == 0) return a;
		int out = (cover + 2) / 4 << 24;
		for (int shift = 0; shift <= 16; shift += 8) {
			int sum = (a >>> 24) * (a >> shift & 255) + (b >>> 24) * (b >> shift & 255) + (c >>> 24) * (c >> shift & 255) + (d >>> 24) * (d >> shift & 255);
			out |= (sum + cover / 2) / cover << shift;
		}
		return out;
	}
}
