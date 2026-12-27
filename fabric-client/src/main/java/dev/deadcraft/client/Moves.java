package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deadcraft.net.Payloads;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Dash and double jump on Minecraft's own movement, where the server allows them. Each costs one stamina, which comes back
 * by itself; in the air there's one of each until landing. The player's own game moves them, as with all of Minecraft's
 * movement, so neither waits for the server.
 */
final class Moves {
	/** Blocks a tick for so many ticks, and what's kept afterwards. In the air it doesn't fall meanwhile. */
	private static final double DASH = 0.95, AFTER_DASH = 0.2, AIR_JUMP = 0.56, AIR_JUMP_PUSH = 0.1;
	private static final int DASH_TICKS = 5;
	private static final KeyMapping KEY = new KeyMapping("key.deadcraft.dash", InputConstants.KEY_LSHIFT, KeyMapping.Category.MOVEMENT);

	/** Speed builds up over so many ticks of going one way, up to sprinting's. */
	private static final int PACE_TICKS = 30;
	private static final double PACE = 0.3;
	private static final Identifier PACE_ID = Identifier.fromNamespaceAndPath("deadcraft", "pace");
	private static final Path KEYS_SET = FabricLoader.getInstance().getConfigDir().resolve("deadcraft-keys-set");

	private static float pace;
	private static Vec3 heading = Vec3.ZERO;
	private static int most, regen;
	private static float stamina;
	private static int dashing, inAir;
	private static Vec3 way = Vec3.ZERO;
	private static boolean jumpHeld, jumpedInAir, dashedInAir;

	private Moves() {}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		ClientLifecycleEvents.CLIENT_STARTED.register(Moves::keys);
	}

	/** Once: Deadlock's keys, dash on Shift and crouch on Ctrl, unless they've chosen their own. */
	private static void keys(Minecraft mc) {
		if (Files.exists(KEYS_SET)) return;
		var o = mc.options;
		String dash = KEY.saveString();
		if (o.keyShift.isDefault() && (KEY.isDefault() || dash.equals("key.keyboard.left.alt"))) {
			KEY.setKey(KEY.getDefaultKey());
			o.keyShift.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_LCONTROL));
			// Speed comes by itself here.
			if (o.keySprint.isDefault()) o.keySprint.setKey(InputConstants.UNKNOWN);
			KeyMapping.resetMapping();
			o.save();
		}
		try {
			Files.createDirectories(KEYS_SET.getParent());
			Files.createFile(KEYS_SET);
		} catch (IOException e) {
			// Looked at again next time, then.
		}
	}

	/** Faster the longer they go one way, in any direction; a sharp turn, a wall, crouching or drawing a bow starts it again. */
	private static void pace(Minecraft mc, LocalPlayer player) {
		var input = wanted(mc, player);
		if (input.lengthSqr() == 0 || player.isShiftKeyDown() || player.isUsingItem() || player.horizontalCollision || player.isInWater() || player.isSpectator()) {
			pace = 0;
			heading = input;
		} else {
			if (input.dot(heading) < 0.5) {
				pace = 0;
				heading = input;
			}
			// Follows slowly, so a gentle curve is still one way.
			heading = heading.lerp(input, 0.2).normalize();
			if (player.onGround()) pace = Math.min(1, pace + 1f / PACE_TICKS);
		}
		// At full speed forwards it is a sprint, which is as fast.
		if (pace >= 1 && mc.options.keyUp.isDown() && !player.isSprinting()) player.setSprinting(true);
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(PACE_ID, player.isSprinting() ? 0 : PACE * pace, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	private static void noPace(LocalPlayer player) {
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(PACE_ID);
	}

	static void allow(Payloads.Moves now) {
		most = now.stamina();
		regen = Math.max(1, now.regen());
		stamina = most;
		dashing = 0;
	}

	static void clear() {
		most = 0;
	}

	static boolean allowed() {
		return most > 0;
	}

	static float stamina() {
		return stamina;
	}

	static boolean dashDown() {
		return KEY.isDown();
	}

	static String key() {
		return KEY.getTranslatedKeyMessage().getString();
	}

	/** Before the player moves. */
	static void tick(Minecraft mc) {
		boolean dash = false;
		while (KEY.consumeClick()) dash = true;
		var player = mc.player;
		if (player == null || mc.isPaused()) return;
		boolean jump = mc.options.keyJump.isDown(), jumpNow = jump && !jumpHeld;
		jumpHeld = jump;
		if (most == 0) {
			noPace(player);
			return;
		}
		pace(mc, player);
		stamina = Math.min(most, stamina + 1f / regen);
		if (player.onGround()) {
			inAir = 0;
			jumpedInAir = dashedInAir = false;
		} else inAir++;
		if (player.isSpectator() || player.getAbilities().flying || player.isFallFlying() || player.isPassenger() || player.isInWater() || !player.isAlive()) {
			dashing = 0;
			return;
		}

		// With wings on, jumping in the air opens them.
		boolean wings = player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
		if (jumpNow && inAir > 1 && !jumpedInAir && !wings && !player.onClimbable() && spend(player, false)) {
			jumpedInAir = true;
			dashing = 0;
			var input = wanted(mc, player);
			var v = player.getDeltaMovement();
			player.setDeltaMovement(v.x + input.x * AIR_JUMP_PUSH, AIR_JUMP, v.z + input.z * AIR_JUMP_PUSH);
			player.resetFallDistance();
		} else if (dash && dashing == 0 && !dashedInAir && spend(player, true)) {
			dashedInAir = !player.onGround();
			dashing = DASH_TICKS;
			var input = wanted(mc, player);
			double yaw = Math.toRadians(player.getYRot());
			way = input.lengthSqr() > 0 ? input : new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		}
		if (dashing > 0) {
			dashing--;
			double speed = dashing == 0 ? AFTER_DASH : DASH;
			// Upwards is kept: a jump and a dash together go up and far.
			double up = player.onGround() ? player.getDeltaMovement().y : Math.max(0, player.getDeltaMovement().y);
			player.setDeltaMovement(way.x * speed, up, way.z * speed);
			player.resetFallDistance();
			// Into a wall: over.
			if (player.horizontalCollision && dashing < DASH_TICKS - 1) dashing = 0;
		}
	}

	private static boolean spend(LocalPlayer player, boolean dash) {
		if (stamina < 1) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.DISPENSER_FAIL, 1.4f, 0.3f));
			return false;
		}
		stamina--;
		if (ClientPlayNetworking.canSend(Payloads.Moved.TYPE)) ClientPlayNetworking.send(new Payloads.Moved(dash));
		player.playSound(dash ? SoundEvents.BREEZE_SLIDE : SoundEvents.BREEZE_JUMP, 0.5f, dash ? 1.5f : 1.3f);
		return true;
	}

	/** The way the movement keys point, one long; or nothing. */
	private static Vec3 wanted(Minecraft mc, LocalPlayer player) {
		var o = mc.options;
		double ahead = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0), left = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
		if (ahead == 0 && left == 0) return Vec3.ZERO;
		double yaw = Math.toRadians(player.getYRot());
		return new Vec3(-Math.sin(yaw) * ahead + Math.cos(yaw) * left, 0, Math.cos(yaw) * ahead + Math.sin(yaw) * left).normalize();
	}

	/** Right of the hotbar: a bar for each stamina, and the key. */
	static void draw(GuiGraphicsExtractor g) {
		var mc = Minecraft.getInstance();
		if (most == 0 || mc.player == null || mc.player.isSpectator()) return;
		int x = g.guiWidth() / 2 + 99, y = g.guiHeight() - 19;
		for (int i = 0; i < most; i++) {
			float full = Math.clamp(stamina - i, 0f, 1f);
			int left = x + i * 9;
			g.fill(left - 1, y - 1, left + 7, y + 17, 0xC0000000);
			g.fill(left, y + 16 - (int) (16 * full), left + 6, y + 16, full >= 1 ? 0xFFFFD75E : 0xFF8A7A4A);
		}
		g.text(mc.font, key(), x - 1, y - 11, 0xFFE8E0C8);
	}
}
