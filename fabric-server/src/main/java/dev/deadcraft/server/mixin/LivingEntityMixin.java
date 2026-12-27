package dev.deadcraft.server.mixin;

import dev.deadcraft.server.HeroMoves;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Blows push heroes too. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"))
	private void deadcraft$beforeBlow(double power, double x, double z, DamageSource source, float damage, boolean flag, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player) HeroMoves.beforeBlow(player);
	}

	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("RETURN"))
	private void deadcraft$afterBlow(double power, double x, double z, DamageSource source, float damage, boolean flag, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player) HeroMoves.afterBlow(player);
	}
}
