package dev.deadcraft.client.mixin;

import com.mojang.blaze3d.audio.SoundBuffer;
import dev.deadcraft.client.MoveSounds;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sounds from the player's own Deadlock are in no resource pack: hands them over where Minecraft would read a file, into its own store. */
@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin {
	@Shadow
	@Final
	private Map<Identifier, CompletableFuture<SoundBuffer>> cache;

	@Inject(method = "getCompleteBuffer", at = @At("HEAD"))
	private void deadcraft$sounds(Identifier file, CallbackInfoReturnable<CompletableFuture<SoundBuffer>> cir) {
		if (file.getNamespace().equals("deadcraft") && !cache.containsKey(file)) {
			var ours = MoveSounds.buffer(file);
			if (ours != null) cache.put(file, ours);
		}
	}
}
