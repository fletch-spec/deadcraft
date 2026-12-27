package dev.deadcraft.client.testmixin;

import dev.deadcraft.client.Delay;
import io.netty.channel.ChannelPipeline;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts {@link Delay} between the scripted client and its server, one in its own game too. */
@Mixin(Connection.class)
public abstract class ConnectionMixin {
	@Shadow
	public abstract PacketFlow getReceiving();

	@Inject(method = "configurePacketHandler", at = @At("TAIL"))
	private void deadcraft$farAway(ChannelPipeline pipeline, CallbackInfo ci) {
		if (Delay.on() && getReceiving() == PacketFlow.CLIENTBOUND) pipeline.addFirst("deadcraft_delay", new Delay());
	}
}
