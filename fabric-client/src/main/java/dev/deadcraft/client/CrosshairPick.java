package dev.deadcraft.client;

import dev.deadcraft.client.hero.ArenaProps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the crosshair points at, while the Deadlock camera is on: Minecraft picks along the player's eye ray, but
 * the camera sits behind and beside the hero, so the outlined block wasn't the one under the crosshair (round 10).
 * Picks along the camera's ray through the screen's centre instead, keeping Minecraft's reach measured from the
 * player's eye (the server checks it from there).
 */
public final class CrosshairPick {
	private CrosshairPick() {
	}

	/** Which way to throw or shoot, Minecraft's degrees. */
	public record Aim(float yaw, float pitch) {}

	/** Things further off than this are as good as at the end of the world, blocks. */
	private static final double FAR = 128;

	/** From the player's eyes to what's under the crosshair, however far; the way they look, if nothing draws them from outside. */
	public static Aim aim() {
		var mc = Minecraft.getInstance();
		var player = mc.player;
		if (player == null) return new Aim(0, 0);
		if (!Follow.steered() || !DeadlockCamera.enabled() || mc.level == null) return new Aim(player.getYRot(), player.getXRot());
		var camera = mc.gameRenderer.mainCamera();
		var f = camera.forwardVector();
		Vec3 eyes = player.getEyePosition(), dir = new Vec3(f.x(), f.y(), f.z()).normalize();
		// From beside the player on: what's between the camera and them isn't aimed at.
		Vec3 from = camera.position().add(dir.scale(Math.max(0, eyes.subtract(camera.position()).dot(dir))));
		Vec3 to = from.add(dir.scale(FAR));
		BlockHitResult block = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) to = block.getLocation();
		EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, from, to, new AABB(from, to).inflate(1), e -> e != player && !e.isSpectator() && e.isPickable(), from.distanceToSqr(to));
		if (entity != null) to = entity.getLocation();
		Vec3 way = to.subtract(eyes);
		if (way.lengthSqr() < 1) way = dir;
		return new Aim((float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
	}

	/** After Minecraft's own pick: replaces {@code hitResult} and {@code crosshairPickEntity} with the camera ray's. */
	public static void pick(Minecraft mc) {
		var player = mc.player;
		if (!Follow.steered() || !DeadlockCamera.enabled() || player == null || mc.level == null) return;
		var camera = mc.gameRenderer.mainCamera();
		var f = camera.forwardVector();
		Vec3 from = camera.position(), dir = new Vec3(f.x(), f.y(), f.z()).normalize();
		double reach = Math.max(player.blockInteractionRange(), player.entityInteractionRange());
		double far = from.distanceTo(player.getEyePosition()) + reach + 1;
		Vec3 to = from.add(dir.scale(far));
		BlockHitResult block = mc.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		double blockDistance = block.getType() == HitResult.Type.MISS ? far : from.distanceTo(block.getLocation());
		Vec3 end = from.add(dir.scale(blockDistance));
		EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, from, end, new AABB(from, end).inflate(1),
			// Statues are for shooting and throwing at: "using" one would keep a snowball in the hand.
			e -> e != player && !e.isSpectator() && e.isPickable() && !(e instanceof Interaction && ArenaProps.statue(e.blockPosition())), blockDistance * blockDistance);
		if (entity != null && player.isWithinEntityInteractionRange(entity.getEntity(), 0)) {
			mc.hitResult = entity;
			mc.crosshairPickEntity = entity.getEntity();
			return;
		}
		mc.crosshairPickEntity = null;
		mc.hitResult = block.getType() != HitResult.Type.MISS && player.isWithinBlockInteractionRange(block.getBlockPos(), 0) ? block
			: BlockHitResult.miss(to, Direction.UP, net.minecraft.core.BlockPos.containing(to));
	}
}
