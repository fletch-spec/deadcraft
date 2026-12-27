package dev.deadcraft.server.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public interface TrackedEntityAccess {
	@Invoker("updatePlayer")
	void deadcraft$updatePlayer(ServerPlayer viewer);
}
