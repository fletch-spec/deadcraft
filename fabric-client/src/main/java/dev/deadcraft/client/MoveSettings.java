package dev.deadcraft.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/** What each player can set to their taste about Deadlock's movement: {@code /deadcraft move ring|sound|lag <percent>}. Kept between runs. */
enum MoveSettings {
	/** The stamina ring's size; 100 is Deadlock's own. 30 as asked for after playing (2026-12-28). */
	RING("The stamina ring's size", 30, 10, 150),
	/** How loud moving is, on top of Minecraft's Players slider. */
	SOUND("The loudness of moving", 100, 0, 200),
	/** How far the camera falls behind in a dash. */
	LAG("The camera's lag in a dash", 100, 0, 200);

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("deadcraft-movement.properties");

	private final String what;
	final int usual, least, most;
	private volatile int percent;

	MoveSettings(String what, int usual, int least, int most) {
		this.what = what;
		this.usual = percent = usual;
		this.least = least;
		this.most = most;
	}

	static {
		var saved = new Properties();
		try (var in = Files.newBufferedReader(FILE)) {
			saved.load(in);
		} catch (IOException e) {
			// Nothing set yet.
		}
		for (var s : values()) {
			try {
				s.percent = Math.clamp(Integer.parseInt(saved.getProperty(s.key(), "" + s.usual).trim()), s.least, s.most);
			} catch (NumberFormatException e) {
				Follow.LOG.warn("Deadcraft: {} has no number for {}", FILE, s.key());
			}
		}
	}

	String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	float share() {
		return percent / 100f;
	}

	/** Shows it, or changes it at once and for next time. */
	String say(Integer to) {
		if (to != null) {
			percent = Math.clamp(to, least, most);
			save();
		}
		return what + " is " + percent + "% of Deadlock's" + (percent == usual ? "." : "; Deadcraft's own is " + usual + "%.");
	}

	static void reset() {
		for (var s : values()) s.percent = s.usual;
		save();
	}

	private static void save() {
		var p = new Properties();
		for (var s : values()) if (s.percent != s.usual) p.setProperty(s.key(), "" + s.percent);
		try (var out = Files.newBufferedWriter(FILE)) {
			p.store(out, "Deadcraft: /deadcraft move ring, sound and lag, in percent");
		} catch (IOException e) {
			Follow.LOG.warn("Deadcraft: couldn't save {}: {}", FILE, e.toString());
		}
	}
}
