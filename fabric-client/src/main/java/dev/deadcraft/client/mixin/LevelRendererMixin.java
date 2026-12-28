package dev.deadcraft.client.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import dev.deadcraft.client.hero.LevelPass;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Heroes skinned on the graphics card are drawn with the level's solid entities, in the same pass. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	@Inject(method = "executeSolid", at = @At("TAIL"))
	private void deadcraft$heroes(ChunkSectionsToRender chunks, FeatureRenderDispatcher.PreparedFrame features, RenderPass pass, CallbackInfo ci) {
		LevelPass.afterSolidEntities(pass);
	}
}
