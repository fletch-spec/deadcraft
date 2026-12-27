package dev.deadcraft.server.match;

/** An arena of our own, built from code, inside its layout's box. */
public interface Plan {
	/** The block there, as Minecraft writes it ("stone_brick_slab[type=top]"); null for air. */
	String block(int x, int y, int z);

	Layout layout();
}
