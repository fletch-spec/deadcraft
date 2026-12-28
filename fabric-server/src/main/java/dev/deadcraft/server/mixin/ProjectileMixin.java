package dev.deadcraft.server.mixin;

import dev.deadcraft.server.DhgServer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Golden statues break when something shot or thrown hits them. */
@Mixin(Projectile.class)
public abstract class ProjectileMixin {
	@Inject(method = "hitTargetOrDeflectSelf", at = @At("HEAD"), cancellable = true)
	private void deadcraft$hitsStatue(HitResult hit, CallbackInfoReturnable<ProjectileDeflection> cir) {
		var self = (Projectile) (Object) this;
		// Arrows and tridents fly on, to be picked up; the rest ends as it always does.
		if (hit instanceof EntityHitResult e && DhgServer.shot(self, e.getEntity()) && self instanceof AbstractArrow) cir.setReturnValue(ProjectileDeflection.NONE);
	}
}
