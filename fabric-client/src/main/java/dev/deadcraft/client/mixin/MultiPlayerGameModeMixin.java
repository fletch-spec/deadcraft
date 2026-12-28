package dev.deadcraft.client.mixin;

import dev.deadcraft.client.CrosshairPick;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** What a hero throws goes to what's under the crosshair, not beside it: the camera looks over their shoulder. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
	@Redirect(method = "lambda$useItem$0", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getYRot()F"))
	private float deadcraft$aimYaw(Player player) {
		return CrosshairPick.aim().yaw();
	}

	@Redirect(method = "lambda$useItem$0", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getXRot()F"))
	private float deadcraft$aimPitch(Player player) {
		return CrosshairPick.aim().pitch();
	}
}
