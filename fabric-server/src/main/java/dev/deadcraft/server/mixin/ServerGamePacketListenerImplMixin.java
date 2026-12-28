package dev.deadcraft.server.mixin;

import dev.deadcraft.server.HeroMoves;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Where a player moving as a hero is, the server works out itself: see {@link HeroMoves}. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {
	@Shadow
	public ServerPlayer player;

	@Inject(method = "handlePlayerPositionChange", at = @At("HEAD"), cancellable = true)
	private void deadcraft$heroesMoveByKeys(double x, double y, double z, float yaw, float pitch, boolean ground, boolean wall, CallbackInfo ci) {
		if (HeroMoves.ignores(player, x, y, z)) ci.cancel();
	}

	@Inject(method = "teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V", at = @At("TAIL"))
	private void deadcraft$heroPut(PositionMoveRotation to, Set<Relative> relative, CallbackInfo ci) {
		HeroMoves.teleported(player);
	}
}
