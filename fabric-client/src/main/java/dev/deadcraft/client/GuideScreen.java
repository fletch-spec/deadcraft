package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deadcraft.client.hero.PropPicture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** "How to play": from {@link HeroScreen}, the pause menu or with H. */
final class GuideScreen extends Screen {
	private static final int GOLD = 0xFFFFD75E, WHITE = 0xFFFFFFFF, GREY = 0xFFB8B8B8;
	private static final KeyMapping KEY = new KeyMapping("key.deadcraft.guide", InputConstants.KEY_H, KeyMapping.Category.MULTIPLAYER);

	/** Shown again when this one closes; null for none. */
	final Screen back;

	GuideScreen(Screen back) {
		super(Component.literal("How to play"));
		this.back = back;
	}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null || mc.gui.screen() != null) return;
			boolean asked = false;
			while (KEY.consumeClick()) asked = true;
			if (asked) mc.gui.setScreen(new GuideScreen(null));
		});
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (screen instanceof PauseScreen pause && pause.showsPauseMenu() && ClientPlayNetworking.canSend(dev.deadcraft.net.Payloads.Hello.TYPE))
				Screens.getWidgets(screen).add(Button.builder(Component.literal("How to play"), b -> mc.gui.setScreen(new GuideScreen(screen))).bounds(6, 6, 80, 20).build());
		});
	}

	@Override
	protected void init() {
		addRenderableWidget(Button.builder(Component.literal("Got it"), b -> onClose()).bounds(width / 2 - 60, height - 26, 120, 20).build());
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(back);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		String[] titles = {"1. Move and fight", "2. Get stronger", "3. Find things", "4. Win"};
		String[] texts = texts();
		int gap = 8, each = Math.min(160, (width - gap * 5) / 4), left = (width - each * 4 - gap * 3) / 2, room = height - 52 - 20 - 28 - 16;
		// Smaller words on a small screen, down to half: still readable at the large sizes that need it.
		float size = 1;
		while (size > 0.5f && tallest(texts, each, size) > room) size -= 0.05f;
		int words = tallest(texts, each, size), picture = Math.clamp(room + 16 - words, 16, 100), tall = picture + words + 28;
		int top = 20 + Math.max(0, (height - 52 - 20 - tall) / 2);
		g.centeredText(font, title, width / 2, top - 14, GOLD);
		for (int i = 0; i < 4; i++) {
			int x = left + i * (each + gap), middle = x + each / 2;
			g.fill(x, top, x + each, top + tall, 0xB0101018);
			g.centeredText(font, titles[i], middle, top + picture + 9, GOLD);
			g.pose().pushMatrix();
			g.pose().translate(x + 5, top + picture + 23);
			g.pose().scale(size, size);
			g.textWithWordWrap(font, Component.literal(texts[i]), 0, 0, (int) ((each - 10) / size), WHITE);
			g.pose().popMatrix();
			int y = top + 5 + picture / 2;
			switch (i) {
				case 0 -> item(g, new ItemStack(Items.FEATHER), middle, y, picture * 0.7f);
				case 1 -> item(g, new ItemStack(Items.EXPERIENCE_BOTTLE), middle, y, picture * 0.7f);
				case 2 -> {
					prop(g, "prop_statue", Items.GOLD_BLOCK.getDefaultInstance(), middle - each / 5, y, picture);
					prop(g, "prop_sacrifice", Items.OAK_PLANKS.getDefaultInstance(), middle + each / 5, y, picture);
				}
				default -> item(g, new ItemStack(Items.DRAGON_HEAD), middle, y, picture * 0.7f);
			}
		}
		// Nobody to wait for or play against yet.
		String alone = minecraft.hasSingleplayerServer() && minecraft.getConnection() != null && minecraft.getConnection().getOnlinePlayers().size() < 2 ? "Alone? Type /dhg bots 5. " : "";
		g.centeredText(font, alone + "Ready? Press a button on the tree.", width / 2, height - 48, WHITE);
		g.centeredText(font, HeroScreen.KEY.getTranslatedKeyMessage().getString() + ": heroes, and what to do. " + KEY.getTranslatedKeyMessage().getString() + ": this again. " + FeedbackScreen.keys(), width / 2, height - 37, GREY);
	}

	private String[] texts() {
		var o = minecraft.options;
		String jump = name(o.keyJump), melee = FightKeys.melee();
		return new String[] {
			"As in Deadlock. " + DashKey.name() + " dashes, " + name(o.keyShift) + " crouches and slides, " + jump + " again in the air goes higher. "
				+ name(o.keyAttack) + " shoots, " + FightKeys.reload() + " reloads, " + melee + " is melee, " + FightKeys.parry() + " parries. " + FightKeys.ability(0) + " to " + FightKeys.ability(3) + ": your abilities.",
			"Souls bring levels, and levels your abilities. Camps, bosses, crates and the urn give them, and whoever you defeat. " + name(o.keyPlayerList) + ": the map, and how everyone is doing.",
			"Golden statue: break it for things to use, or to get a little stronger. Machine: four times " + melee + ", then pick one of three. Land the last in the light and it's better still. " + name(o.keyUse) + " uses a second weapon.",
			"Four bosses, one after another. Until the last has fallen you come back. Then the border closes, a death is final, and the last one standing wins.",
		};
	}

	private static String name(KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}

	private int tallest(String[] texts, int each, float size) {
		int lines = 0;
		for (var text : texts) lines = Math.max(lines, font.split(Component.literal(text), (int) ((each - 10) / size)).size());
		return Math.round(lines * font.lineHeight * size);
	}

	private static void prop(GuiGraphicsExtractor g, String name, ItemStack instead, int x, int y, int size) {
		var picture = PropPicture.get(name);
		if (picture == null) {
			item(g, instead, x, y, size * 0.4f);
			return;
		}
		int w = size * picture.width() / picture.height();
		g.blit(RenderPipelines.GUI_TEXTURED, picture.id(), x - w / 2, y - size / 2, 0, 0, w, size, w, size);
	}

	private static void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y, float size) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(size / 16, size / 16);
		g.item(stack, -8, -8);
		g.pose().popMatrix();
	}
}
