package dev.deadcraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deadcraft.client.hero.PropPicture;
import dev.deadcraft.client.hero.RollArt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** "How to play": opens by itself the first time someone joins a Deadcraft game; later from the pause menu or with H. */
final class GuideScreen extends Screen {
	private static final int GOLD = 0xFFFFD75E, WHITE = 0xFFFFFFFF, GREY = 0xFFB8B8B8;
	private static final Path SEEN = FabricLoader.getInstance().getConfigDir().resolve("deadcraft-guide-seen");
	private static final KeyMapping KEY = new KeyMapping("key.deadcraft.guide", InputConstants.KEY_H, KeyMapping.Category.MULTIPLAYER);
	/** Joined, and not shown yet. */
	private static boolean due;

	private final Screen back;
	private final boolean byItself;

	private GuideScreen(Screen back, boolean byItself) {
		super(Component.literal("How to play"));
		this.back = back;
		this.byItself = byItself;
	}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null || mc.gui.screen() != null) return;
			boolean asked = false;
			while (KEY.consumeClick()) asked = true;
			if (asked || due) mc.gui.setScreen(new GuideScreen(null, !asked));
			due = false;
		});
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (screen instanceof PauseScreen pause && pause.showsPauseMenu() && ClientPlayNetworking.canSend(dev.deadcraft.net.Payloads.Hello.TYPE))
				Screens.getWidgets(screen).add(Button.builder(Component.literal("How to play"), b -> mc.gui.setScreen(new GuideScreen(screen, false))).bounds(6, 6, 80, 20).build());
		});
	}

	/** On joining a server that has Deadcraft. */
	static void joined() {
		due = !Files.exists(SEEN);
	}

	/** Nobody should be reading while they're thrown into the air; if they hadn't finished, it opens again next time. */
	static void matchStarting(Minecraft mc) {
		due = false;
		if (mc.gui.screen() instanceof GuideScreen guide && guide.byItself) mc.gui.setScreen(null);
	}

	@Override
	protected void init() {
		addRenderableWidget(Button.builder(Component.literal("Got it"), b -> onClose()).bounds(width / 2 - 60, height - 26, 120, 20).build());
	}

	@Override
	public void onClose() {
		try {
			Files.createDirectories(SEEN.getParent());
			if (!Files.exists(SEEN)) Files.createFile(SEEN);
		} catch (IOException e) {
			// Shown again next time, then.
		}
		minecraft.gui.setScreen(back);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		var options = minecraft.options;
		String jump = options.keyJump.getTranslatedKeyMessage().getString();
		String keys = options.keyHotbarSlots[0].getTranslatedKeyMessage().getString() + ", " + options.keyHotbarSlots[1].getTranslatedKeyMessage().getString()
			+ " or " + options.keyHotbarSlots[2].getTranslatedKeyMessage().getString();
		String[] titles = {HeroMovement.steered() ? "1. Move" : "1. Fly", "2. Break", "3. Pick"};
		Component[] texts = {
			Component.literal(HeroMovement.steered() ? "As in Deadlock. " + DashKey.name() + " dashes, " + options.keyShift.getTranslatedKeyMessage().getString() + " crouches and slides, and " + jump + " again in the air goes higher. Look for gold and blue sparks. Hold " + SmallMap.key() + " for the map. On the islands, falling off means you're out."
				: "You're thrown into the air. Press " + jump + " as you fall to open your wings. Look for gold and blue sparks. Your first landing is safe."),
			Component.literal(HeroMovement.steered()
				? "Golden statue: shoot it, from anywhere. Machine: four melee hits (" + FightKeys.melee() + "), for better items. Land the last in the light and it's enhanced. " + FightKeys.reload() + " reloads, " + FightKeys.parry() + " parries a melee."
				: "Golden statue: throw a snowball or shoot it, from anywhere. Machine: four full punches, for better items. Land the last in the light and it's enhanced."),
			Component.literal("Press " + keys + " to keep one item. You can still move. Attacked for 3 seconds? One is picked for you. After a kill, pick from what they had."),
		};
		int gap = 10, each = Math.min(150, (width - gap * 4) / 3), left = (width - each * 3 - gap * 2) / 2;
		int lines = 0;
		for (var text : texts) lines = Math.max(lines, font.split(text, each - 10).size());
		int top = 20, bottom = height - 52, words = lines * font.lineHeight, picture = Math.clamp(bottom - top - words - 28, 16, 110);
		int tall = picture + words + 28;
		top += Math.max(0, (bottom - top - tall) / 2);
		g.centeredText(font, title, width / 2, top - 14, GOLD);
		for (int i = 0; i < 3; i++) {
			int x = left + i * (each + gap), middle = x + each / 2;
			g.fill(x, top, x + each, top + tall, 0xB0101018);
			g.centeredText(font, titles[i], middle, top + picture + 9, GOLD);
			g.textWithWordWrap(font, texts[i], x + 5, top + picture + 23, each - 10, WHITE);
			int y = top + 5 + picture / 2;
			switch (i) {
				case 0 -> item(g, new ItemStack(HeroMovement.steered() ? Items.FEATHER : Items.ELYTRA), middle, y, picture * 0.8f);
				case 1 -> {
					prop(g, "prop_statue", Items.GOLD_BLOCK.getDefaultInstance(), middle - each / 5, y, picture);
					prop(g, "prop_sacrifice", Items.OAK_PLANKS.getDefaultInstance(), middle + each / 5, y, picture);
				}
				default -> {
					var items = new ItemStack[] {new ItemStack(Items.BOW), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.GOLDEN_APPLE)};
					int ring = Math.min(picture, (each - 6) / 3);
					for (int k = 0; k < 3; k++) {
						int at = middle + (k - 1) * ring;
						if (RollArt.get("ring") != null) g.blit(RenderPipelines.GUI_TEXTURED, RollArt.get("ring"), at - ring / 2, y - ring / 2, 0, 0, ring, ring, ring, ring);
						item(g, items[k], at, y, ring * 0.4f);
					}
				}
			}
		}
		g.centeredText(font, "Last one standing wins. Ready? Press a button on the tree, or say so in chat.", width / 2, height - 48, WHITE);
		g.centeredText(font, "Press " + KEY.getTranslatedKeyMessage().getString() + " to see this again. " + FeedbackScreen.keys(), width / 2, height - 37, GREY);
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
