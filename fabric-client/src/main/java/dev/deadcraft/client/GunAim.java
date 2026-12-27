package dev.deadcraft.client;

import dev.deadcraft.fight.Shots;
import dev.deadcraft.fight.Shots.Point;
import dev.deadcraft.move.BlockSolids;
import dev.deadcraft.move.HeroMove;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Where the gun points: from where its bullets start to whatever is under the crosshair, as the last frame showed it. */
final class GunAim {
	private static final double B = 64;
	/** Nothing there: as far as bullets go, blocks. */
	private static final double FAR = 110;
	/** Nearer than this to the gun, it's aimed as the camera looks. */
	private static final double TOO_NEAR = 1.2;

	private GunAim() {}

	/** Points of theirs, blocks. */
	static Vec3 blocks(Point p) {
		return new Vec3(p.x() / B, p.y() / B, p.z() / B);
	}

	static Point units(Vec3 v) {
		return new Point(v.x * B, v.y * B, v.z * B);
	}

	static CrosshairPick.Aim aim(HeroMove hero, float yaw) {
		var mc = Minecraft.getInstance();
		var player = mc.player;
		var camera = mc.gameRenderer.mainCamera();
		var f = camera.forwardVector();
		Vec3 eyes = player.getEyePosition(), dir = new Vec3(f.x(), f.y(), f.z()).normalize();
		// From beside the player on: what's between the camera and them isn't aimed at.
		Vec3 from = camera.position().add(dir.scale(Math.max(0, eyes.subtract(camera.position()).dot(dir)))), to = from.add(dir.scale(FAR));
		var block = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) to = block.getLocation();
		// Heroes by the shape they're hit by, anything else by Minecraft's.
		double nearest = 1;
		for (var o : Others.bodies()) {
			var hit = Shots.hit(o.body(), o.arms(), units(from), units(to), 0);
			if (hit != null) nearest = Math.min(nearest, hit.t());
		}
		for (var e : mc.level.getEntities(player, new AABB(from, to).inflate(1), e -> e.isPickable() && !e.isSpectator() && !(Others.shown(e.getId())))) {
			var hit = e.getBoundingBox().clip(from, to);
			if (hit.isPresent()) nearest = Math.min(nearest, hit.get().distanceTo(from) / Math.max(1e-6, to.distanceTo(from)));
		}
		to = from.add(to.subtract(from).scale(nearest));
		Vec3 way = to.subtract(blocks(Shots.from(hero, yaw, new BlockSolids(mc.level))));
		if (way.length() < TOO_NEAR || way.normalize().dot(dir) < 0.5) way = dir;
		return new CrosshairPick.Aim((float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
	}
}
