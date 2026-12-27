package dev.deadcraft.client.mixin;

import dev.deadcraft.net.Payloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.WorldBorderRenderer;
import net.minecraft.client.renderer.state.level.WorldBorderRenderState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No striped wall in our matches: {@code BorderWall} draws the border instead. */
@Mixin(WorldBorderRenderer.class)
public abstract class WorldBorderRendererMixin {
	@Inject(method = "extract", at = @At("RETURN"))
	private void deadcraft$unseen(WorldBorder border, float delta, Vec3 camera, double far, WorldBorderRenderState state, CallbackInfo ci) {
		if (ClientPlayNetworking.canSend(Payloads.Hello.TYPE)) state.alpha = 0;
	}
}
