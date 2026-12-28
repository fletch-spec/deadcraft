package dev.deadcraft.client.hero;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EntityTypes;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Heroes on a screen instead of in the world: one that stands there and can be turned, and a face of each. Render thread only. */
public final class HeroPreview {
	/** Blocks from top to bottom of the picture: the tallest of them, with a little room. */
	private static final float TALL = 2.35f;
	/** Looked down on by so many degrees. */
	private static final float TILT = 6;

	/** Goes the same way as a player in the inventory's preview; {@link PlayerHeroes} hands it on to us. */
	static final class Shown extends AvatarRenderState {
		String hero;
	}

	private static final Map<String, PropPicture.Picture> faces = new HashMap<>();
	private static DrawnHero drawn;

	private HeroPreview() {}

	/** Whether its files have been read, or tried to: the first time takes a moment. */
	public static boolean tried(String hero) {
		return HeroAssets.isLoaded(hero);
	}

	/** Reads its files and draws its face, if that hasn't been done. Whether this computer has them. */
	public static boolean load(String hero) {
		return face(hero) != null;
	}

	/** Head and shoulders; null if this computer doesn't have the hero's files. */
	public static PropPicture.Picture face(String hero) {
		if (faces.containsKey(hero)) return faces.get(hero);
		var assets = HeroAssets.get(hero);
		var face = assets == null ? null : PropPicture.face(assets);
		faces.put(hero, face);
		return face;
	}

	/** In that part of the screen, turned by so many degrees. Nothing if this computer doesn't have the hero's files. */
	public static void draw(GuiGraphicsExtractor g, String hero, int x0, int y0, int x1, int y1, float turned) {
		var assets = HeroAssets.get(hero);
		if (assets == null) return;
		if (drawn == null || drawn.assets != assets) {
			close();
			drawn = new DrawnHero(assets);
			drawn.animator.quiet = true;
		}
		var state = new Shown();
		state.hero = hero;
		state.id = -1;
		state.entityType = EntityTypes.PLAYER;
		state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
		var turn = new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-TILT)).rotateY((float) Math.toRadians(turned));
		g.entity(state, (y1 - y0) / TALL, new Vector3f(0, TALL / 2 - 0.05f, 0), turn, null, x0, y0, x1, y1);
	}

	static void submit(Shown state, PoseStack poseStack, SubmitNodeCollector collector) {
		if (drawn != null && drawn.assets.name.equals(state.hero)) drawn.submit(state, 0, false, poseStack, collector);
	}

	/** Its place on the graphics card is free again. */
	public static void close() {
		if (drawn != null) drawn.close();
		drawn = null;
	}
}
