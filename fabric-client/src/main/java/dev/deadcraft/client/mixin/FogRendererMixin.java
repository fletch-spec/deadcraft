package dev.deadcraft.client.mixin;

import dev.deadcraft.client.NightFog;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Night's fog, when the server asks for it. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void deadcraft$night(CallbackInfoReturnable<FogData> cir) {
		NightFog.apply(cir.getReturnValue());
	}
}
