package dev.deadcraft.server.match;

import dev.deadcraft.server.match.TestArena.Chest;
import java.util.ArrayList;
import java.util.List;

/** Maps stack chests side by side; machines are bigger. Groups chests near each other: each group makes one place. */
public final class Clusters {
	private Clusters() {}

	/** Every chest once. Chests within {@code reach} blocks of a group's first one are in that group. */
	public static List<List<Chest>> of(List<Chest> chests, double reach) {
		List<List<Chest>> groups = new ArrayList<>();
		for (Chest chest : chests) {
			groups.stream().filter(g -> distance(g.getFirst(), chest) <= reach).findFirst().orElseGet(() -> {
				var fresh = new ArrayList<Chest>();
				groups.add(fresh);
				return fresh;
			}).add(chest);
		}
		return groups;
	}

	private static double distance(Chest a, Chest b) {
		return Math.sqrt(Math.pow(a.pos().x() - b.pos().x(), 2) + Math.pow(a.pos().y() - b.pos().y(), 2) + Math.pow(a.pos().z() - b.pos().z(), 2));
	}
}
