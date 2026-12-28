package dev.deadcraft.client.hero;

import com.mojang.renderpearl.api.commands.RenderPass;

/** Where the level's solid pass calls in (from a mixin, which can't reach this package's own classes). */
public final class LevelPass {
	private LevelPass() {}

	public static void afterSolidEntities(RenderPass pass) {
		HeroGpu.draw(pass);
	}
}
