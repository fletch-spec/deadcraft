package dev.deadcraft.server;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/** What tests do every tick. Minecraft's own way for it notes down every tick a test may ever take, and goes through all of them in each. */
final class EachTick {
	private static final List<Runnable> all = new CopyOnWriteArrayList<>();
	private static boolean registered;

	private EachTick() {}

	/** From now on, at the beginning of each. */
	static void run(Runnable what) {
		if (!registered) ServerTickEvents.START_SERVER_TICK.register(server -> all.forEach(Runnable::run));
		registered = true;
		all.add(what);
	}
}
