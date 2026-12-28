package dev.deadcraft.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import dev.deadcraft.net.Payloads;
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

/**
 * The keys to fight with, as in Deadlock: the attack button shoots, R reloads, Q is melee (held: a heavy one), F parries, 1 to 4 are the abilities. While
 * those are the hero's, the hotbar has the wheel and the other numbers.
 */
public final class FightKeys {
	private static final KeyMapping RELOAD = key("reload", InputConstants.KEY_R);
	static final KeyMapping MELEE = key("melee", InputConstants.KEY_Q);
	private static final KeyMapping PARRY = key("parry", InputConstants.KEY_F);
	private static final KeyMapping[] ABILITIES = {key("ability1", InputConstants.KEY_1), key("ability2", InputConstants.KEY_2), key("ability3", InputConstants.KEY_3), key("ability4", InputConstants.KEY_4)};
	private static final Path KEYS_SET = FabricLoader.getInstance().getConfigDir().resolve("deadcraft-fight-keys-set");
	/** Pressed since the last step, though it may be up again. */
	private static int tapped;
	/** Pressed to pick an item, and not let go since: that's not to cast as well. */
	private static int picked;

	private FightKeys() {}

	private static KeyMapping key(String name, int key) {
		return new KeyMapping("key.deadcraft." + name, key, KeyMapping.Category.GAMEPLAY);
	}

	static void register() {
		for (var k : new KeyMapping[] {RELOAD, MELEE, PARRY}) KeyMappingHelper.registerKeyMapping(k);
		for (var k : ABILITIES) KeyMappingHelper.registerKeyMapping(k);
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

	static String ability(int slot) {
		return name(ABILITIES[slot]);
	}

	/** Before Minecraft reads its keys: those that cast don't change what's held. */
	static void hotbar(Minecraft mc) {
		if (!HeroMovement.fighting() || RollHud.picking() || mc.gui.screen() != null) return;
		for (var slot : mc.options.keyHotbarSlots) for (var k : ABILITIES)
			if (slot.same(k)) while (slot.consumeClick()) ;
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
		for (int i = 0; i < 4; i++) {
			int bit = Press.ABILITY << i, down = bit(ABILITIES[i], bit);
			if (down == 0) picked &= ~bit;
			else if (RollHud.picking()) picked |= bit;
			if (RollHud.picking() || (picked & bit) != 0) tapped &= ~bit;
			else held |= down;
		}
		boolean attack = mc.options.keyAttack.isDown();
		if (gun()) {
			while (mc.options.keyAttack.consumeClick()) tapped |= Press.FIRE;
			if (attack) held |= Press.FIRE;
		}
		if (!here) {
			drawing = striking = clicked = false;
			return tapped = 0;
		}
		uses(mc);
		if (striking) held |= Press.MELEE;
		return held | tapped;
	}

	/** The right mouse button is down: drawing a bow, or striking with a blade. {@code clicked}: pressed since the last step, maybe let go already. */
	private static boolean drawing, striking, clicked, blade;

	/** Whether their second weapon is in the hand. */
	public static boolean drawing() {
		return drawing || striking;
	}

	/** Minecraft would use what's in the other hand. */
	static void clicked() {
		clicked = true;
	}

	/** The second weapon goes by the right mouse button, unless there's something to use up in the main hand or a button under the crosshair. */
	private static void uses(Minecraft mc) {
		var other = mc.player.getOffhandItem();
		boolean button = mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
			&& mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof net.minecraft.world.level.block.ButtonBlock;
		boolean ours = HeroMovement.fighting() && !mc.player.isSpectator() && gear(other) && !other.is(net.minecraft.world.item.Items.TRIDENT)
			&& !dev.deadcraft.net.Uses.supply(mc.player.getMainHandItem()) && (!button || drawing || striking);
		boolean down = ours && mc.options.keyUse.isDown(), begins = ours && !drawing && !striking && (down || clicked), bow = dev.deadcraft.net.Uses.weapon(other);
		clicked = false;
		if (begins && bow) tell(Payloads.Pick.DRAW);
		if ((begins || drawing) && !down) tell(Payloads.Pick.LOOSE);
		if (begins && !bow) {
			tell(Payloads.Pick.BLADE);
			blade = true;
			tapped |= Press.MELEE;
		} else if (blade && !striking && (tapped & Press.MELEE) != 0) {
			tell(Payloads.Pick.FISTS);
			blade = false;
		}
		drawing = down && bow;
		striking = down && !bow;
	}

	/** One of the match's weapons or pieces of armour. */
	private static boolean gear(net.minecraft.world.item.ItemStack stack) {
		var data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().contains("deadcraft_gear");
	}

	private static void tell(int what) {
		if (ClientPlayNetworking.canSend(Payloads.Pick.TYPE)) ClientPlayNetworking.send(new Payloads.Pick(what, 0));
	}

	/** The inventory's key takes what lies at one's feet, if there's a weapon or a piece of armour there. Before Minecraft has it. */
	static void take(Minecraft mc) {
		if (mc.player == null || mc.level == null || mc.gui.screen() != null || !HeroMovement.fighting() || mc.player.isSpectator()) return;
		if (mc.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, mc.player.getBoundingBox().inflate(1.8, 1, 1.8), i -> gear(i.getItem())).isEmpty()) return;
		while (mc.options.keyInventory.consumeClick()) tell(Payloads.Pick.TAKE);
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
