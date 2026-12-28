package dev.deadcraft.server.match;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deadcraft.server.match.TestArena.Chest;
import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a match needs to know about where it's played: the {@link TestArena}, or a map someone else built, described
 * by a small file ({@code tools/maps}). Blocks relative to an origin (a map's own coordinates have theirs at 0).
 * {@code watchSpot}: where someone starts watching who isn't in the arena (they can fly from there).
 * {@code borderSize}: the border while a match is on, before it closes in to {@code lastCircle}; {@code openSize}: the
 * border otherwise, with the lobby inside it. The box from {@code from} to {@code to} holds all of it.
 */
public record Layout(String name, List<Spot> pedestals, List<Chest> chests, Spot lobbySpot, Spot watchSpot,
	double borderX, double borderZ, double borderSize, double lastCircle, double openSize, Pos from, Pos to, Extras extras) {

	/** A machine or statue in the lobby, to try. */
	public record Practice(Pos at, float yaw, boolean machine) {}

	/** What a sign should say; {@code turn} (0 to 15) puts a new one there, -1 is for one that's there. */
	public record Sign(Pos at, int turn, List<String> text) {}

	/**
	 * Somewhere a map wants something of ours, by its kind ("boss", "crate", "urn": whatever the game knows; it leaves the others alone).
	 * {@code more}: anything else the kind needs, by name. What there is, everything standing on the ground at {@code at}:
	 * <ul>
	 * <li>"camp": mobs. {@code strength} 1 to 3; {@code radius}: how far from there they may go, blocks; {@code piece}: what of {@link Gear#PIECES} one of them has
	 * <li>"boss": {@code name} "warden", "wither", "dragon" or "captain"; {@code half}: its square reaches that far each way, blocks; {@code high}: and that far up
	 * <li>"urn": where the soul urn may appear; "dropoff": where it's to be brought, with a {@code name}
	 * <li>"crate": something to break, a block of its own there; "pickup": something to pick up that helps for a while
	 * <li>"animal": {@code what} "sheep", "cow" or "pig", with a {@code name} for its place; "frog": where frogs may appear, by some water
	 * <li>"roof" and "district": a {@code name} for a place, with {@code radius}; nothing stands there
	 * </ul>
	 */
	public record Place(String kind, Pos at, float yaw, Map<String, String> more) {
		public double number(String name, double otherwise) {
			return more.containsKey(name) ? Double.parseDouble(more.get(name)) : otherwise;
		}
	}

	/** This map's places of that kind. */
	public List<Place> places(String kind) {
		return extras.places.stream().filter(p -> p.kind.equals(kind)).toList();
	}

	/** Changes to a map for our game. {@code clear}: blocks in the lobby's way. {@code fallBelow}: whoever is lower than this has fallen off, and is out; null if there's ground. {@code onFoot}: nobody is thrown into the air at the start; it's crossed by jumping and dashing. */
	public record Extras(List<Practice> practice, List<Sign> signs, List<Pos> clear, Integer fallBelow, boolean onFoot, List<Place> places) {
		public static final Extras NONE = new Extras(List.of(), List.of(), List.of(), null, false, List.of());
	}

	public Layout(String name, List<Spot> pedestals, List<Chest> chests, Spot lobbySpot, Spot watchSpot, double borderX, double borderZ,
		double borderSize, double lastCircle, double openSize, Pos from, Pos to) {
		this(name, pedestals, chests, lobbySpot, watchSpot, borderX, borderZ, borderSize, lastCircle, openSize, from, to, Extras.NONE);
	}

	/** The map of a world whose folder holds this file. */
	public static final String FILE = "deadcraft-map.json";
	private static final double NO_BORDER = 10_000;
	private static final int WATCH_ABOVE = 14;

	public Layout {
		pedestals = List.copyOf(pedestals);
		chests = List.copyOf(chests);
	}

	/** Reads a map's file. Throws with a message for the host if something is missing. */
	public static Layout read(String json) {
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject(), border = o.getAsJsonObject("border"), centre = o.getAsJsonObject("centre");
			var spots = new ArrayList<Spot>();
			for (var s : o.getAsJsonArray("starts")) spots.add(spot(s.getAsJsonArray()));
			if (spots.size() < Match.MAX_PLAYERS) throw new IllegalArgumentException("it has " + spots.size() + " start spots, not " + Match.MAX_PLAYERS);
			double cx = centre.get("x").getAsDouble(), cz = centre.get("z").getAsDouble(), r = centre.get("radius").getAsDouble();
			var chests = new ArrayList<Chest>();
			for (var c : o.getAsJsonArray("chests")) {
				var a = c.getAsJsonArray();
				var pos = new Pos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
				chests.add(new Chest(pos, Math.hypot(pos.x() - cx, pos.z() - cz) <= r ? Loot.ChestKind.CENTRE : Loot.ChestKind.OUTER));
			}
			double x = border.get("x").getAsDouble(), z = border.get("z").getAsDouble(), size = border.get("size").getAsDouble(), last = border.get("last").getAsDouble();
			if (!(last > 0 && last < size)) throw new IllegalArgumentException("its border closes from " + size + " to " + last);
			int half = (int) Math.ceil(size / 2);
			return new Layout(o.get("name").getAsString(), spots, chests, spot(o.getAsJsonArray("lobby")),
				new Spot((int) cx, spots.getFirst().y() + WATCH_ABOVE, (int) cz, 0), x, z, size, last, NO_BORDER,
				new Pos((int) Math.floor(x) - half, o.get("low").getAsInt(), (int) Math.floor(z) - half),
				new Pos((int) Math.ceil(x) + half, o.get("high").getAsInt() + 1, (int) Math.ceil(z) + half), extras(o));
		} catch (IllegalStateException | NullPointerException | ClassCastException | IndexOutOfBoundsException | UnsupportedOperationException | com.google.gson.JsonParseException e) {
			throw new IllegalArgumentException("something in it is missing or the wrong kind (" + e.getMessage() + ")", e);
		}
	}

	private static Extras extras(JsonObject o) {
		var practice = new ArrayList<Practice>();
		var signs = new ArrayList<Sign>();
		var clear = new ArrayList<Pos>();
		if (o.has("practice")) for (var e : o.getAsJsonArray("practice")) {
			var p = e.getAsJsonObject();
			practice.add(new Practice(pos(p.getAsJsonArray("at")), p.get("turn").getAsFloat(), p.get("machine").getAsBoolean()));
		}
		if (o.has("signs")) for (var e : o.getAsJsonArray("signs")) {
			var s = e.getAsJsonObject();
			var text = new ArrayList<String>();
			for (var line : s.getAsJsonArray("text")) text.add(line.getAsString());
			if (text.size() != 4) throw new IllegalArgumentException("a sign has " + text.size() + " lines, not 4");
			signs.add(new Sign(pos(s.getAsJsonArray("at")), s.has("turn") ? s.get("turn").getAsInt() : -1, List.copyOf(text)));
		}
		var places = new ArrayList<Place>();
		if (o.has("places")) for (var e : o.getAsJsonArray("places")) {
			var p = e.getAsJsonObject();
			var more = new LinkedHashMap<String, String>();
			for (var f : p.entrySet()) if (!List.of("kind", "at", "turn").contains(f.getKey())) more.put(f.getKey(), f.getValue().getAsString());
			places.add(new Place(p.get("kind").getAsString(), pos(p.getAsJsonArray("at")), p.has("turn") ? p.get("turn").getAsFloat() : 0, Collections.unmodifiableMap(more)));
		}
		if (o.has("clear")) for (var e : o.getAsJsonArray("clear")) clear.add(pos(e.getAsJsonArray()));
		return new Extras(List.copyOf(practice), List.copyOf(signs), List.copyOf(clear), o.has("fall") ? o.get("fall").getAsInt() : null, false, List.copyOf(places));
	}

	private static Pos pos(JsonArray a) {
		return new Pos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
	}

	private static Spot spot(JsonArray a) {
		return new Spot(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsFloat());
	}
}
