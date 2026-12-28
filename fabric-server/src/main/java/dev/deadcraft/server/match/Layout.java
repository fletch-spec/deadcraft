package dev.deadcraft.server.match;

import dev.deadcraft.server.match.TestArena.Chest;
import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.List;
import java.util.Map;

/**
 * What a match needs to know about where it's played: one of our {@link Plan}s. Blocks relative to an origin.
 * {@code watchSpot}: where someone starts watching who isn't in the arena (they can fly from there).
 * {@code borderSize}: the border while a match is on, before it closes in to {@code lastCircle}; {@code openSize}: the
 * border otherwise, with the lobby inside it. The box from {@code from} to {@code to} holds all of it.
 */
public record Layout(String name, List<Spot> pedestals, List<Chest> chests, Spot lobbySpot, Spot watchSpot,
	double borderX, double borderZ, double borderSize, double lastCircle, double openSize, Pos from, Pos to, Extras extras) {

	/** A machine or statue in the lobby, to try. */
	public record Practice(Pos at, float yaw, boolean machine) {}

	/** What a sign should say, and which way it's turned, 0 to 15. */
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

	/** {@code fallBelow}: whoever is lower than this has fallen off, and is out; null if there's ground. */
	public record Extras(List<Practice> practice, List<Sign> signs, Integer fallBelow, List<Place> places) {
		public static final Extras NONE = new Extras(List.of(), List.of(), null, List.of());
	}

	public Layout(String name, List<Spot> pedestals, List<Chest> chests, Spot lobbySpot, Spot watchSpot, double borderX, double borderZ,
		double borderSize, double lastCircle, double openSize, Pos from, Pos to) {
		this(name, pedestals, chests, lobbySpot, watchSpot, borderX, borderZ, borderSize, lastCircle, openSize, from, to, Extras.NONE);
	}

	public Layout {
		pedestals = List.copyOf(pedestals);
		chests = List.copyOf(chests);
	}
}
