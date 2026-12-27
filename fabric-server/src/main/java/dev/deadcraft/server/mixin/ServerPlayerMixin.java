package dev.deadcraft.server.mixin;

import dev.deadcraft.server.Stealth;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Players beyond the night's fog, and invisible ones, aren't sent at all: without the fog there would be nobody to see. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
	@Inject(method = "broadcastToPlayer", at = @At("HEAD"), cancellable = true)
	private void deadcraft$beyondTheFog(ServerPlayer viewer, CallbackInfoReturnable<Boolean> cir) {
		if (Stealth.hides((ServerPlayer) (Object) this, viewer)) cir.setReturnValue(false);
	}
}
