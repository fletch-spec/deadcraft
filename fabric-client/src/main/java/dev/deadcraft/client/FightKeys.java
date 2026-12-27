package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deadcraft.fight.Press;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;

/** The keys to fight with, as in Deadlock: the attack button shoots, R reloads, Q is melee (held: a heavy one), F parries. */
public final class FightKeys {
	private static final KeyMapping RELOAD = key("reload", InputConstants.KEY_R), MELEE = key("melee", InputConstants.KEY_Q), PARRY = key("parry", InputConstants.KEY_F);
	private static final Path KEYS_SET = FabricLoader.getInstance().getConfigDir().resolve("deadcraft-fight-keys-set");
	/** Pressed since the last step, though it may be up again. */
	private static int tapped;

	private FightKeys() {}

	private static KeyMapping key(String name, int key) {
		return new KeyMapping("key.deadcraft." + name, key, KeyMapping.Category.GAMEPLAY);
	}

	static void register() {
		for (var k : new KeyMapping[] {RELOAD, MELEE, PARRY}) KeyMappingHelper.registerKeyMapping(k);
		ClientLifecycleEvents.CLIENT_STARTED.register(FightKeys::free);
	}

	/** Once: Minecraft's own uses of Q and F (drop, swap hands) make room, unless they've been moved already. Dropping goes to G. */
	private static void free(Minecraft mc) {
		if (Files.exists(KEYS_SET)) return;
		var o = mc.options;
		if (o.keyDrop.isDefault() && MELEE.isDefault()) o.keyDrop.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_G));
		if (o.keySwapOffhand.isDefault() && PARRY.isDefault()) o.keySwapOffhand.setKey(InputConstants.UNKNOWN);
		KeyMapping.resetMapping();
		o.save();
		try {
			Files.createDirectories(KEYS_SET.getParent());
			Files.createFile(KEYS_SET);
		} catch (IOException e) {
			// Looked at again next time, then.
		}
	}

	static String reload() {
		return name(RELOAD);
	}

	static String melee() {
		return name(MELEE);
	}

	static String parry() {
		return name(PARRY);
	}

	private static String name(KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}

	/** Whether the attack button is the gun's now: not with one of Minecraft's weapons or tools in hand, which it uses instead. */
	public static boolean gun() {
		var mc = Minecraft.getInstance();
		if (mc.player == null || !HeroMovement.fighting()) return false;
		var held = mc.player.getMainHandItem();
		return !held.has(DataComponents.WEAPON) && !held.has(DataComponents.TOOL);
	}

	/** As {@link Press}'s bits: held now, or tapped since {@link #taken}. */
	static int now(Minecraft mc) {
		boolean here = mc.gui.screen() == null;
		int held = 0;
		held |= bit(RELOAD, Press.RELOAD) | bit(MELEE, Press.MELEE) | bit(PARRY, Press.PARRY);
		boolean attack = mc.options.keyAttack.isDown();
		if (gun()) {
			while (mc.options.keyAttack.consumeClick()) tapped |= Press.FIRE;
			if (attack) held |= Press.FIRE;
		}
		if (!here) return tapped = 0;
		return held | tapped;
	}

	private static int bit(KeyMapping key, int bit) {
		while (key.consumeClick()) tapped |= bit;
		return key.isDown() ? bit : 0;
	}

	/** A step has had them. */
	static void taken() {
		tapped = 0;
	}
}
