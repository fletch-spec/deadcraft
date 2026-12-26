package dev.deadcraft.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.deadcraft.net.FeedbackFile;
import dev.deadcraft.net.Payloads;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** F6: say what you think. F7: the same, with a picture of what was on screen just before. The server keeps it. */
final class FeedbackScreen extends Screen {
	private static final int GOLD = 0xFFFFD75E, WHITE = 0xFFFFFFFF, GREY = 0xFFB8B8B8, MOST_WIDE = 1280;
	private static final Identifier PREVIEW = Identifier.fromNamespaceAndPath("deadcraft", "feedback_preview");
	private static final KeyMapping TEXT = new KeyMapping("key.deadcraft.feedback", InputConstants.KEY_F6, KeyMapping.Category.MULTIPLAYER);
	private static final KeyMapping PICTURE = new KeyMapping("key.deadcraft.feedback_picture", InputConstants.KEY_F7, KeyMapping.Category.MULTIPLAYER);
	/** What was typed and not sent, for next time. */
	private static String draft = "";
	private static boolean taking;

	/** Null without a picture; the screen owns it, and its texture. */
	private final NativeImage picture;
	private final int fps;
	private MultiLineEditBox box;
	private Button send;

	private FeedbackScreen(NativeImage picture, int fps) {
		super(Component.literal(picture == null ? "Send feedback" : "Send feedback with this picture"));
		this.picture = picture;
		this.fps = fps;
	}

	static void register() {
		KeyMappingHelper.registerKeyMapping(TEXT);
		KeyMappingHelper.registerKeyMapping(PICTURE);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null || mc.gui.screen() != null) return;
			boolean text = false, picture = false;
			while (TEXT.consumeClick()) text = true;
			while (PICTURE.consumeClick()) picture = true;
			if (taking) return;
			int fps = mc.getFps();
			if (picture) {
				taking = true;
				// The last frame, before our box covers it.
				Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> mc.execute(() -> {
					taking = false;
					if (mc.player == null || mc.gui.screen() != null) image.close();
					else mc.gui.setScreen(new FeedbackScreen(image, fps));
				}));
			} else if (text) mc.gui.setScreen(new FeedbackScreen(null, fps));
		});
	}

	static String keys() {
		return TEXT.getTranslatedKeyMessage().getString() + ": send feedback. " + PICTURE.getTranslatedKeyMessage().getString() + ": with a picture.";
	}

	private int boxWidth() {
		return Math.min(340, width - 20);
	}

	/** The picture's height on this screen; 0 without one. */
	private int pictureHeight() {
		if (picture == null) return 0;
		return Math.clamp(Math.min(height - 160, (long) boxWidth() * picture.getHeight() / picture.getWidth()), 0, 170);
	}

	private int top() {
		return Math.max(20, (height - pictureHeight() - 140) / 2);
	}

	@Override
	protected void init() {
		if (picture != null && minecraft.getTextureManager().getTexture(PREVIEW) instanceof DynamicTexture == false) {
			var copy = new NativeImage(picture.getWidth(), picture.getHeight(), false);
			copy.copyFrom(picture);
			minecraft.getTextureManager().register(PREVIEW, new DynamicTexture(() -> "deadcraft feedback", copy));
		}
		int w = boxWidth(), x = (width - w) / 2, y = top() + pictureHeight() + 8;
		box = MultiLineEditBox.builder().setX(x).setY(y).setPlaceholder(Component.literal("What happened, or what would be better?")).build(font, w, 64, title);
		box.setCharacterLimit(Payloads.Feedback.MAX_FEEDBACK);
		box.setValue(draft);
		box.setValueListener(text -> {
			draft = text;
			allow();
		});
		addRenderableWidget(box);
		send = addRenderableWidget(Button.builder(Component.literal("Send"), b -> send()).bounds(x, y + 80, w / 2 - 3, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(x + w / 2 + 3, y + 80, w / 2 - 3, 20).build());
		allow();
		setInitialFocus(box);
	}

	private void allow() {
		send.active = picture != null || !draft.isBlank();
	}

	/** Enter sends; with Shift it starts a new line. */
	@Override
	public boolean keyPressed(KeyEvent key) {
		if (key.isConfirmation() && !key.hasShiftDown() && getFocused() == box) {
			if (send.active) send();
			return true;
		}
		return super.keyPressed(key);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		if (picture == null) return;
		minecraft.getTextureManager().release(PREVIEW);
		picture.close();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		int tall = pictureHeight(), y = top();
		g.centeredText(font, title, width / 2, y - 14, GOLD);
		if (tall > 0) {
			int wide = tall * picture.getWidth() / picture.getHeight();
			g.fill(width / 2 - wide / 2 - 1, y - 1, width / 2 - wide / 2 + wide + 1, y + tall + 1, WHITE);
			g.blit(RenderPipelines.GUI_TEXTURED, PREVIEW, width / 2 - wide / 2, y, 0, 0, wide, tall, wide, tall);
		}
		g.centeredText(font, "Enter sends. Shift+Enter: new line. The match goes on.", width / 2, y + tall + 114, GREY);
	}

	private void send() {
		String text = draft.strip();
		var pixels = picture == null ? null : picture.getPixels();
		int w = picture == null ? 0 : picture.getWidth(), h = picture == null ? 0 : picture.getHeight();
		draft = "";
		var mc = minecraft;
		onClose();
		CompletableFuture.supplyAsync(() -> pixels == null ? new byte[0] : jpeg(pixels, w, h)).whenComplete((jpeg, failed) -> mc.execute(() -> {
			if (failed != null) org.slf4j.LoggerFactory.getLogger("deadcraft").warn("Deadcraft: no picture for the feedback", failed);
			deliver(mc, text, failed == null ? jpeg : new byte[0]);
		}));
	}

	private void deliver(Minecraft mc, String text, byte[] jpeg) {
		if (mc.player == null) {
			draft = text;
			return;
		}
		if (text.isEmpty() && jpeg.length == 0) return;
		String version = FabricLoader.getInstance().getModContainer("deadcraft").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
		if (ClientPlayNetworking.canSend(Payloads.Feedback.TYPE)) {
			ClientPlayNetworking.send(new Payloads.Feedback(text, jpeg, fps, version.substring(0, Math.min(32, version.length()))));
			return;
		}
		// This server can't take it: kept here.
		var o = new JsonObject();
		o.addProperty("player", mc.player.getScoreboardName());
		o.addProperty("text", text);
		o.addProperty("x", Math.round(mc.player.getX() * 10) / 10.0);
		o.addProperty("y", Math.round(mc.player.getY() * 10) / 10.0);
		o.addProperty("z", Math.round(mc.player.getZ() * 10) / 10.0);
		o.addProperty("fps", fps);
		o.addProperty("version", version);
		try {
			FeedbackFile.add(mc.gameDirectory.toPath(), o, jpeg);
			mc.player.sendSystemMessage(Component.literal("This server doesn't take feedback. Saved on your computer: " + mc.gameDirectory.toPath().toAbsolutePath().normalize().resolve(FeedbackFile.NAME)).withStyle(ChatFormatting.YELLOW));
		} catch (IOException e) {
			mc.player.sendSystemMessage(Component.literal("Couldn't save your feedback: " + e.getMessage()).withStyle(ChatFormatting.RED));
		}
	}

	/** At most {@link #MOST_WIDE} wide, and small enough to send. */
	private static byte[] jpeg(int[] argb, int w, int h) {
		var full = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		full.setRGB(0, 0, w, h, argb, 0, w);
		int wide = Math.min(w, MOST_WIDE), tall = Math.max(1, h * wide / w);
		var small = new BufferedImage(wide, tall, BufferedImage.TYPE_INT_RGB);
		var g = small.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.drawImage(full, 0, 0, wide, tall, null);
		g.dispose();
		for (float quality = 0.85f; ; quality -= 0.2f) {
			var out = new ByteArrayOutputStream();
			var writer = ImageIO.getImageWritersByFormatName("jpg").next();
			try (var stream = ImageIO.createImageOutputStream(out)) {
				var how = writer.getDefaultWriteParam();
				how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
				how.setCompressionQuality(quality);
				writer.setOutput(stream);
				writer.write(null, new IIOImage(small, null, null), how);
			} catch (IOException e) {
				throw new java.io.UncheckedIOException(e);
			} finally {
				writer.dispose();
			}
			if (out.size() <= Payloads.Feedback.MAX_PICTURE) return out.toByteArray();
			if (quality < 0.3f) return new byte[0];
		}
	}
}
