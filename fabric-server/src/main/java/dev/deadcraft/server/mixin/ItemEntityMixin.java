package dev.deadcraft.server.mixin;

import dev.deadcraft.server.Gears;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Weapons and armour go to where they're worn, or stay where they lie. */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void deadcraft$gear(Player player, CallbackInfo ci) {
		if (player instanceof ServerPlayer p && Gears.touched(p, (ItemEntity) (Object) this)) ci.cancel();
	}
}
