package dev.deadcraft.server;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * What happened in matches, a line of JSON each, in {@code deadcraft-matches.jsonl} beside the server: what was offered
 * and picked, how often the machines' timing was hit, who took out whom with what. For tuning; it stays on the host.
 */
final class MatchLog {
	private static final Path FILE = Path.of("deadcraft-matches.jsonl");

	private MatchLog() {}

	/** {@code fields}: name, value, name, value... */
	static void add(String event, Object... fields) {
		var o = new JsonObject();
		o.addProperty("time", System.currentTimeMillis() / 1000);
		o.addProperty("event", event);
		for (int i = 0; i < fields.length; i += 2) {
			if (fields[i + 1] instanceof Number n) o.addProperty((String) fields[i], n);
			else if (fields[i + 1] instanceof Boolean b) o.addProperty((String) fields[i], b);
			else o.addProperty((String) fields[i], String.valueOf(fields[i + 1]));
		}
		try {
			Files.writeString(FILE, o + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException e) {
			DhgServer.LOG.warn("Deadcraft: can't write {}: {}", FILE, e.getMessage());
		}
	}
}
