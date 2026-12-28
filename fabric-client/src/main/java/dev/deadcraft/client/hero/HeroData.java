package dev.deadcraft.client.hero;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the client knows about a hero beyond the model: the gun, the signature abilities and the clips they play, and
 * which clips stand in for shared ones the hero lacks. Read from {@code <hero>.json}, which {@code tools/hero-export}
 * writes from the player's own Deadlock install.
 *
 * @param muzzle the model attachment bullets are drawn from
 * @param abilities the four signature abilities, by slot
 * @param standIns a shared clip's name to the hero's own clip to play for it
 */
public record HeroData(String hero, String muzzle, Weapon weapon, List<Ability> abilities, Map<String, String> standIns) {
	private static final int VERSION = 1;
	private static final double UNITS_PER_BLOCK = 64;
	/** Source's default gravity, units/s/s, which Deadlock's bullets' gravity scale is taken to be of (unverified). */
	private static final double GRAVITY = 800;

	/**
	 * The gun, in Deadlock's units (abilities.vdata).
	 *
	 * @param ricochet how its bullets bounce, or null
	 */
	public record Weapon(String name, double bulletSpeed, double gravityScale, double lifetime, double radius, float damage, int pellets,
		double cycleTime, int burst, double falloffStart, double falloffEnd, float falloffEndScale, Ricochet ricochet) {
		/** Blocks per second. */
		public double speed() {
			return bulletSpeed / UNITS_PER_BLOCK;
		}

		/** Blocks per second per second. */
		public double gravity() {
			return gravityScale * GRAVITY / UNITS_PER_BLOCK;
		}

		public double radiusBlocks() {
			return radius / UNITS_PER_BLOCK;
		}

		/** Deadlock's falloff: full damage up to its start, the end's share from its end, straight between. */
		public float falloff(double blocks) {
			double units = blocks * UNITS_PER_BLOCK;
			if (units <= falloffStart) return 1;
			if (units >= falloffEnd) return falloffEndScale;
			return (float) (1 + (falloffEndScale - 1) * (units - falloffStart) / (falloffEnd - falloffStart));
		}
	}

	/**
	 * A bullet that hits bounces towards an enemy within {@code coneAngle} degrees of where it would glance off, keeping
	 * at least {@code minKeep} of its speed.
	 */
	public record Ricochet(double coneAngle, double minKeep, float damageScale) {}

	/** When an ability casts: as its button goes down, on a later event (it aims first), or never by itself. */
	public enum Cast { PRESS, EVENT, PASSIVE }

	/** What ends a held ability: Deadlock's channel, its duration, or landing. */
	public enum Until { CHANNEL, TIME, GROUND }

	/** Starts {@code from} seconds in and plays at {@code rate} until the clip's {@code until}, then at its own speed. */
	public record Pace(float from, float rate, float until) {}

	/**
	 * A signature ability.
	 *
	 * @param clip what it plays (null: nothing); a one-shot, unless {@code until} says it is held
	 * @param loop plays after {@code clip} while held (null: {@code clip} holds its last frame)
	 * @param end plays when let go, {@code airEnd} off the ground (null: it just fades)
	 * @param aim the aim clips while held (null: the weapon's)
	 * @param wholeBody the legs play it too, moving or in the air
	 */
	public record Ability(String name, Cast cast, float castDelay, float duration, String clip, String loop, String end, String airEnd,
		Until until, String aim, boolean wholeBody, Pace pace) {
		public boolean held() {
			return until != null;
		}
	}

	/** Celeste as built in, for an export made before the data files (her numbers and clips, tuned in game). */
	public static final HeroData CELESTE = new HeroData("unicorn", "weapon_top_fx",
		new Weapon("citadel_weapon_unicorn_set", 1968.5, 0.2, 5, 18, 18, 1, 0.58, 1, 866.142, 2362.2, 0.1f, new Ricochet(30, 0.25, 1)),
		List.of(
			new Ability("ability_unicorn_radiantblast", Cast.PRESS, 0.3f, 8, "ability_unicorn_radiant_blast", null, null, null, null, null, false,
				new Pace(0.35f, 2, 0.95f)),
			new Ability("ability_unicorn_prismaticguard", Cast.PRESS, 0, 0, "ability_unicorn_prismaticguard", null, null, null, null, null, false, null),
			new Ability("ability_unicorn_luminousstrike", Cast.EVENT, 0.2f, 0, "throw", null, null, null, null, null, false, null),
			new Ability("ability_unicorn_dazzlingorb", Cast.PRESS, 0.75f, 0, "ability_unicorn_dazzlingorb_start", "ability_unicorn_dazzlingorb_loop",
				"ability_unicorn_dazzlingorb_end", "ability_unicorn_dazzlingorb_inair_end", Until.CHANNEL, "aim_dazzling_orb", false, new Pace(0, 1.4f, 0.5f))),
		Map.of());

	/** The signature slot (0 to 3) of the ability with this name, or -1. */
	public int slot(String ability) {
		for (int i = 0; i < abilities.size(); i++) if (abilities.get(i).name().equalsIgnoreCase(ability)) return i;
		return -1;
	}

	/** Reads {@code file}; without one, only Celeste is known. */
	public static HeroData load(Path file, String hero) throws IOException {
		if (!Files.exists(file)) {
			if (hero.equals(CELESTE.hero)) return CELESTE;
			throw new IOException("no " + file);
		}
		return parse(Files.readString(file));
	}

	static HeroData parse(String json) throws IOException {
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			int version = o.get("version").getAsInt();
			if (version != VERSION) throw new IOException("hero data version " + version + ", expected " + VERSION);
			JsonObject w = o.getAsJsonObject("weapon"), r = w.getAsJsonObject("ricochet");
			Weapon weapon = new Weapon(w.get("name").getAsString(), number(w, "bulletSpeed"), number(w, "gravityScale"), number(w, "lifetime"),
				number(w, "radius"), (float) number(w, "damage"), (int) number(w, "pellets"), number(w, "cycleTime"), (int) number(w, "burst"),
				number(w, "falloffStart"), number(w, "falloffEnd"), (float) number(w, "falloffEndScale"),
				r == null ? null : new Ricochet(number(r, "coneAngle"), number(r, "minKeep"), (float) number(r, "damageScale")));
			List<Ability> abilities = new ArrayList<>();
			for (var e : o.getAsJsonArray("abilities")) {
				JsonObject a = e.getAsJsonObject();
				String until = text(a, "until");
				abilities.add(new Ability(a.get("name").getAsString(), Cast.valueOf(a.get("cast").getAsString().toUpperCase(java.util.Locale.ROOT)),
					(float) number(a, "castDelay"), (float) number(a, "duration"), text(a, "clip"), text(a, "loop"), text(a, "end"), text(a, "airEnd"),
					until == null ? null : Until.valueOf(until.toUpperCase(java.util.Locale.ROOT)), text(a, "aim"),
					a.has("wholeBody") && a.get("wholeBody").getAsBoolean(),
					a.has("rate") ? new Pace((float) number(a, "from"), (float) number(a, "rate"), (float) number(a, "fastUntil")) : null));
			}
			if (abilities.size() != 4) throw new IOException(abilities.size() + " signature abilities, expected 4");
			Map<String, String> standIns = new LinkedHashMap<>();
			for (var e : o.getAsJsonObject("standIns").entrySet()) standIns.put(e.getKey(), e.getValue().getAsString());
			return new HeroData(o.get("hero").getAsString(), o.get("muzzle").getAsString(), weapon, List.copyOf(abilities), Map.copyOf(standIns));
		} catch (JsonParseException | IllegalArgumentException | IllegalStateException | NullPointerException e) {
			throw new IOException("bad hero data: " + e, e);
		}
	}

	private static double number(JsonObject o, String key) {
		return o.get(key).getAsDouble();
	}

	private static String text(JsonObject o, String key) {
		return o.has(key) ? o.get(key).getAsString() : null;
	}
}
