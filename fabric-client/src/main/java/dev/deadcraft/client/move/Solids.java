package dev.deadcraft.client.move;

/** What a hero can bump into. */
public interface Solids {
	/** Calls {@code each} for every solid box that may touch this one; more than those does no harm. Deadlock's units, y up. */
	void near(double x0, double y0, double z0, double x1, double y1, double z1, Each each);

	interface Each {
		void box(double x0, double y0, double z0, double x1, double y1, double z1);
	}
}
