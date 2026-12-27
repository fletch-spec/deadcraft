package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** The key to dash, and Deadlock's keys for moving. */
final class DashKey {
	private static final KeyMapping KEY = new KeyMapping("key.deadcraft.dash", InputConstants.KEY_LSHIFT, KeyMapping.Category.MOVEMENT);
	private static final Path KEYS_SET = FabricLoader.getInstance().getConfigDir().resolve("deadcraft-keys-set");

	private DashKey() {}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		ClientLifecycleEvents.CLIENT_STARTED.register(DashKey::keys);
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

	static boolean down() {
		return KEY.isDown();
	}

	/** What it's called on this keyboard. */
	static String name() {
		return KEY.getTranslatedKeyMessage().getString();
	}
}
