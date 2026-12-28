package dev.deadcraft.server.mixin;

import dev.deadcraft.server.DhgServer;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No advancements and new recipes over the picture for what a match hands out. */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
	@Inject(method = "award", at = @At("HEAD"), cancellable = true)
	private void deadcraft$none(AdvancementHolder what, String criterion, CallbackInfoReturnable<Boolean> cir) {
		if (DhgServer.runner() != null) cir.setReturnValue(false);
	}
}
