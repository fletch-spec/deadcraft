package dev.deadcraft.server;

import com.google.gson.JsonObject;
import dev.deadcraft.net.FeedbackFile;
import dev.deadcraft.net.Payloads;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** What players send with F6 and F7, kept beside the server ({@link FeedbackFile}) with where they were and what was going on. */
final class Feedback {
	private static final int WAIT_TICKS = 40, MOST = 100;

	/** For each player: the tick of the last one. How many since the server started, whoever leaves and comes back. */
	private static final Map<UUID, Integer> last = new HashMap<>(), sent = new HashMap<>();

	private Feedback() {}

	static void register() {
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Feedback.TYPE, (feedback, context) -> take(context.player(), feedback));
	}

	static void left(ServerPlayer player) {
		last.remove(player.getUUID());
	}

	private static void take(ServerPlayer player, Payloads.Feedback feedback) {
		int now = player.level().getServer().getTickCount();
		byte[] picture = feedback.picture();
		String text = feedback.text().strip();
		boolean jpeg = picture.length > 3 && (picture[0] & 255) == 0xFF && (picture[1] & 255) == 0xD8 && (picture[2] & 255) == 0xFF;
		if (picture.length > 0 && !jpeg || text.isEmpty() && !jpeg) return;
		if (now - last.getOrDefault(player.getUUID(), now - WAIT_TICKS) < WAIT_TICKS || sent.merge(player.getUUID(), 1, Integer::sum) > MOST) {
			player.sendSystemMessage(Component.literal("Feedback not saved: too much at once.").withStyle(ChatFormatting.RED));
			return;
		}
		last.put(player.getUUID(), now);
		var o = new JsonObject();
		o.addProperty("player", player.getScoreboardName());
		o.addProperty("text", text);
		o.addProperty("x", Math.round(player.getX() * 10) / 10.0);
		o.addProperty("y", Math.round(player.getY() * 10) / 10.0);
		o.addProperty("z", Math.round(player.getZ() * 10) / 10.0);
		o.addProperty("yaw", Math.round(player.getYRot()));
		o.addProperty("pitch", Math.round(player.getXRot()));
		o.addProperty("ping", player.connection.latency());
		o.addProperty("fps", feedback.fps());
		o.addProperty("version", feedback.version());
		if (DhgServer.runner() != null) DhgServer.runner().describe(player, o);
		var server = player.level().getServer();
		CompletableFuture.runAsync(() -> {
			boolean saved = true;
			try {
				FeedbackFile.add(Path.of(""), o, picture);
			} catch (IOException | RuntimeException e) {
				saved = false;
				DhgServer.LOG.warn("Deadcraft: can't save feedback", e);
			}
			var reply = saved ? Component.literal("Feedback saved. Thank you!").withStyle(ChatFormatting.GREEN)
				: Component.literal("The server couldn't save your feedback.").withStyle(ChatFormatting.RED);
			server.execute(() -> player.sendSystemMessage(reply));
		});
	}
}
