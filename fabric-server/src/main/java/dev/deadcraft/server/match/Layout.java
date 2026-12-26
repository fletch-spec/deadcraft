package dev.deadcraft.server.match;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deadcraft.server.match.TestArena.Chest;
import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.ArrayList;
import java.util.List;

/**
 * What a match needs to know about where it's played: the {@link TestArena}, or a map someone else built, described
 * by a small file ({@code tools/maps}). Blocks relative to an origin (a map's own coordinates have theirs at 0).
 * {@code watchSpot}: where someone starts watching who isn't in the arena (they can fly from there).
 * {@code borderSize}: the border while a match is on, before it closes in to {@code lastCircle}; {@code openSize}: the
 * border otherwise, with the lobby inside it. The box from {@code from} to {@code to} holds all of it.
 */
public record Layout(String name, List<Spot> pedestals, List<Chest> chests, Spot lobbySpot, Spot watchSpot,
	double borderX, double borderZ, double borderSize, double lastCircle, double openSize, Pos from, Pos to) {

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
				new Pos((int) Math.ceil(x) + half, o.get("high").getAsInt() + 1, (int) Math.ceil(z) + half));
		} catch (IllegalStateException | NullPointerException | ClassCastException | IndexOutOfBoundsException | UnsupportedOperationException | com.google.gson.JsonParseException e) {
			throw new IllegalArgumentException("something in it is missing or the wrong kind (" + e.getMessage() + ")", e);
		}
	}

	private static Spot spot(JsonArray a) {
		return new Spot(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsFloat());
	}
}
