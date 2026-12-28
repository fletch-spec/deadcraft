package dev.deadcraft.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.deadcraft.client.Follow;
import dev.deadcraft.client.hero.HeroRenderer;
import dev.deadcraft.client.hero.PlayerHeroes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Players are drawn as their Deadlock heroes instead of Minecraft's player model: the local player while linked to
 * Deadlock, and everyone a Deadcraft server gave a hero.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, S extends LivingEntityRenderState> extends EntityRenderer<T, S> {
	private LivingEntityRendererMixin(EntityRendererProvider.Context context) {
		super(context);
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At("HEAD"), cancellable = true)
	private void deadcraft$heroModel(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
		CameraRenderState camera, CallbackInfo ci) {
		if (!(state instanceof AvatarRenderState avatar)) return;
		var player = Minecraft.getInstance().player;
		if (Follow.steered() && player != null && avatar.id == player.getId() && HeroRenderer.ready()) {
			HeroRenderer.submit(avatar, poseStack, collector);
			ci.cancel();
		} else if (PlayerHeroes.submit(avatar, poseStack, collector)) {
			// What's left of Minecraft's own drawing: the name.
			@SuppressWarnings("unchecked") S named = (S) state;
			submitNameDisplay(named, poseStack, collector, camera);
			ci.cancel();
		}
	}
}
