package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.mix;

/** Where the sheep, the cow and the pig live, far from one another: grass and hay were nearly there already. */
final class CityAnimals {
	private CityAnimals() {}

	/** Once everything else has its place: the statues and crates would all lie elsewhere otherwise. */
	static void build(City c) {
		// On the cloister's grass, with arches all round.
		c.place("animal", -36, 6, -75, "what", "sheep", "name", "Sheep Cloister");
		// By the park's pond.
		var b = c.b;
		b.set(-116, 0, 47, "hay_block[axis=x]");
		b.box(-116, 0, 48, -116, 1, 48, "hay_block[axis=y]");
		c.place("animal", -120, 0, 49, "what", "cow", "name", "Cow Meadow");
		pigs(c);
	}

	/** In the street between the hotel and the rail yard: a patch of mud, a stall against the wall, and hay. */
	private static void pigs(City c) {
		var b = c.b;
		int x = 53, z = 88;
		b.disc(x, z, 4.6, -1, -1, mix(0.45, "packed_mud", "mud", "coarse_dirt"));
		for (int dx = 0; dx < 3; dx++) for (int dz = -2; dz <= 2; dz++) b.set(46 + dx, 3, z + dz, (dz % 2 == 0 ? "pink_wool" : "white_wool") + "_slab[type=bottom]");
		for (int dz = -2; dz <= 2; dz += 4) b.box(48, 0, z + dz, 48, 2, z + dz, "dark_oak_fence");
		b.box(46, 0, z - 1, 46, 0, z + 1, "spruce_planks");
		b.set(46, 1, z, "candle[candles=3,lit=true]");
		b.set(47, 2, z, "lantern[hanging=true]");
		b.box(x + 3, 0, z - 4, x + 4, 0, z - 4, "hay_block[axis=x]");
		b.set(x + 4, 1, z - 4, "hay_block[axis=y]");
		c.place("animal", x, 0, z, "what", "pig", "name", "Pig Market");
	}
}
