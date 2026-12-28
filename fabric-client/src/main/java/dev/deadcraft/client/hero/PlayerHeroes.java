package dev.deadcraft.client.hero;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the players a Deadcraft server gave heroes to as those heroes, moving as they do in Minecraft. A hero whose
 * files aren't on this computer stays a Minecraft player. Render thread only.
 */
public final class PlayerHeroes {
	/** Not drawn for this long (out of sight, or gone): their place on the graphics card is freed. */
	private static final long FORGET_NANOS = 10_000_000_000L;
	/** A name floats this far above the head's joint, blocks. */
	private static final double NAME_ABOVE_HEAD = 0.45;
	/** Minecraft draws a crouching player this much lower; heroes crouch by themselves. */
	private static final float CROUCH_DROP = 2 / 16f;

	/** {@code preview}: the one in the inventory screen, who stands apart from the one in the world. */
	private record Key(UUID player, boolean preview) {}

	private static final class Drawn {
		final DrawnHero hero;
		final PlayerMotion motion = new PlayerMotion();
		long last;

		Drawn(DrawnHero hero) {
			this.hero = hero;
		}
	}

	private static Map<UUID, String> heroes = Map.of();
	private static final Map<Key, Drawn> drawn = new HashMap<>();
	/** Heroes still to load, one a tick, so meeting several at once isn't one long pause. */
	private static final Deque<String> toLoad = new ArrayDeque<>();
	private static final Set<String> told = new HashSet<>();

	private PlayerHeroes() {}

	/** The server's list of who plays whom. */
	public static void set(Map<UUID, String> now) {
		heroes = now;
		drawn.entrySet().removeIf(e -> {
			boolean gone = !e.getValue().hero.assets.name.equals(now.get(e.getKey().player()));
			if (gone) e.getValue().hero.close();
			return gone;
		});
		for (String hero : now.values()) if (!HeroAssets.isLoaded(hero) && !toLoad.contains(hero)) toLoad.add(hero);
	}

	/** On leaving a server. */
	public static void clear() {
		set(Map.of());
		toLoad.clear();
		told.clear();
	}

	/** Stops drawing everyone who plays {@code hero}, before its files are read again. */
	static void forget(String hero) {
		drawn.values().removeIf(d -> {
			boolean it = d.hero.assets.name.equals(hero);
			if (it) d.hero.close();
			return it;
		});
	}

	/** Every client tick. */
	public static void tick(Minecraft mc) {
		String next = toLoad.poll();
		if (next != null && HeroAssets.get(next) == null && told.add(next) && mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("Deadcraft: can't draw " + next + ", so whoever plays them looks like a Minecraft player. Run Deadcraft Setup again to make the hero files.")
				.withStyle(ChatFormatting.YELLOW));
		}
		long now = System.nanoTime();
		drawn.values().removeIf(d -> {
			boolean old = now - d.last > FORGET_NANOS;
			if (old) d.hero.close();
			return old;
		});
	}

	/** Takes back how much lower Minecraft puts a crouching player, or the hero's feet would be in the ground. */
	static void stand(AvatarRenderState state, PoseStack poseStack) {
		if (state.isCrouching) poseStack.translate(0, CROUCH_DROP * state.scale, 0);
	}

	/** Draws this player as their hero; false if they have none, and Minecraft should draw them. */
	public static boolean submit(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		if (state instanceof HeroPreview.Shown shown) {
			HeroPreview.submit(shown, poseStack, collector);
			return true;
		}
		if (heroes.isEmpty() || state.isSpectator || state.isInvisible) return false;
		var level = Minecraft.getInstance().level;
		if (level == null || !(level.getEntity(state.id) instanceof Player player)) return false;
		String name = heroes.get(player.getUUID());
		if (name == null) return false;
		var assets = HeroAssets.get(name);
		if (assets == null) return false;

		Drawn d = drawn.computeIfAbsent(new Key(player.getUUID(), !RenderSystem.isRenderingLevel), k -> {
			var hero = new DrawnHero(assets);
			hero.animator.quiet = true;
			return new Drawn(hero);
		});
		long now = System.nanoTime();
		float dt = d.last == 0 ? 0 : Math.min(0.1f, (now - d.last) / 1e9f);
		d.last = now;
		float yaw = state.bodyRot + state.yRot;
		boolean crouched = state.isCrouching || player.getPose() == Pose.SWIMMING;
		var in = d.motion.step((player.getX() - player.xo) * 20, (player.getY() - player.yo) * 20, (player.getZ() - player.zo) * 20,
			player.onGround() || player.isPassenger(), crouched, yaw, state.xRot, player.isSwinging() && player.getCurrentSwing().hand() == net.minecraft.world.InteractionHand.MAIN_HAND ? player.getSwingAnimation(1) : 0, dt);
		// The server says how heroes move; for the others it's read from how Minecraft moves them.
		var moves = dev.deadcraft.client.Others.input(player);
		if (moves != null) in = moves;
		d.hero.setInput(in);
		d.hero.draws = player == net.minecraft.client.Minecraft.getInstance().player && dev.deadcraft.client.FightKeys.drawing();
		if (moves != null) {
			var going = in;
			dev.deadcraft.client.Others.started(player, (ability, way, ledge) -> d.hero.animator.ability(ability, way == null ? going : way, ledge), d.hero.animator::shot);
		} else if (d.motion.jumped) d.hero.animator.ability("jump", in, Double.NaN);
		if (d.motion.punched) d.hero.animator.ability("melee", in, Double.NaN);

		poseStack.pushPose();
		stand(state, poseStack);
		d.hero.submit(state, yaw, state.hasRedOverlay, poseStack, collector);
		poseStack.popPose();
		if (state.nameTagAttachment != null) {
			Vec3 at = state.nameTagAttachment;
			state.nameTagAttachment = new Vec3(at.x, Math.max(at.y, d.hero.headHeight() + NAME_ABOVE_HEAD - 0.5), at.z);
		}
		return true;
	}

	/** The hero the server says they play, or null. */
	public static String heroOf(UUID player) {
		return heroes.get(player);
	}

	/** What their hero's movement plays; null if they aren't being drawn now. */
	public static HeroAnimator.Playing playing(UUID player) {
		var d = drawn.get(new Key(player, false));
		return d == null || !d.hero.drawnRecently() ? null : d.hero.animator.playing();
	}

	/** Who is drawn as whom, for tests and the log. */
	public static String status() {
		var s = new StringBuilder();
		drawn.forEach((k, d) -> {
			if (!k.preview()) s.append(k.player()).append('=').append(d.hero.assets.name).append(d.hero.onGpu() ? " (GPU) " : " (CPU) ").append(d.hero.animator.state()).append("; ");
		});
		return s.toString();
	}
}
