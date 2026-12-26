package dev.deadcraft.net;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** {@code deadcraft-feedback.json}, a list, newest last, with its pictures in a folder beside it. On the host, or with the player if the host can't take it. */
public final class FeedbackFile {
	public static final String NAME = "deadcraft-feedback.json", PICTURES = "deadcraft-feedback";

	private FeedbackFile() {}

	/** Adds one, with its time, and the picture (a JPEG; empty for none) saved under a name made here. */
	public static synchronized void add(Path folder, JsonObject feedback, byte[] picture) throws IOException {
		var now = LocalDateTime.now();
		var o = new JsonObject();
		o.addProperty("time", now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
		feedback.entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
		if (picture.length > 0) {
			var pictures = Files.createDirectories(folder.resolve(PICTURES));
			String name = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")) + ".jpg";
			Files.write(pictures.resolve(name), picture);
			o.addProperty("picture", PICTURES + "/" + name);
		}
		Path file = folder.resolve(NAME), next = folder.resolve(NAME + ".new");
		var all = new JsonArray();
		if (Files.exists(file)) {
			try {
				all = JsonParser.parseString(Files.readString(file)).getAsJsonArray();
			} catch (JsonParseException | IllegalStateException e) {
				// Edited by hand and broken: kept aside, not lost.
				Files.move(file, folder.resolve(NAME + "." + System.currentTimeMillis() + ".broken"));
			}
		}
		all.add(o);
		Files.writeString(next, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(all));
		Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
	}
}
