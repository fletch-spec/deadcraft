package dev.deadcraft.client.mixin;

import dev.deadcraft.client.Follow;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Places the player from the Deadlock hero once per frame, before the frame is ticked and drawn; picks from the camera. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	/** The block or entity under the crosshair: along the Deadlock camera's ray (Minecraft picks along the eye's). */
	@Inject(method = "pick", at = @At("TAIL"))
	private void deadcraft$pickFromCamera(float partialTicks, CallbackInfo ci) {
		dev.deadcraft.client.CrosshairPick.pick((Minecraft) (Object) this);
	}

	/** The attack button is the gun's, not Minecraft's fist's. */
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void deadcraft$noFist(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> ci) {
		if (dev.deadcraft.client.FightKeys.gun()) ci.setReturnValue(false);
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void deadcraft$noDigging(boolean held, CallbackInfo ci) {
		if (dev.deadcraft.client.FightKeys.gun()) ci.cancel();
	}

	@Inject(method = "runTick", at = @At("HEAD"))
	private void deadcraft$beginFrame(boolean advanceGameTime, CallbackInfo ci) {
		Follow.beginFrame();
		dev.deadcraft.client.HeroMovement.beginFrame((Minecraft) (Object) this);
		dev.deadcraft.client.Others.beginFrame((Minecraft) (Object) this);
		dev.deadcraft.client.Fights.frame();
	}
}
