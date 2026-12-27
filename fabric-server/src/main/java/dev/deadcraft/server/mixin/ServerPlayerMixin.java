package dev.deadcraft.server.mixin;

import dev.deadcraft.server.Night;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** At night, players beyond the fog aren't sent at all: without the fog there would be nobody to see. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
	@Inject(method = "broadcastToPlayer", at = @At("HEAD"), cancellable = true)
	private void deadcraft$beyondTheFog(ServerPlayer viewer, CallbackInfoReturnable<Boolean> cir) {
		if (Night.hides((ServerPlayer) (Object) this, viewer)) cir.setReturnValue(false);
	}
}
