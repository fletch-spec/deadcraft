package dev.deadcraft.client;

import dev.deadcraft.net.Payloads;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** What everyone may know the place of now ({@link Payloads.Marks}): the urn, its drop-offs, bosses. For the screen and the small map. */
public final class Marks {
	private static List<Payloads.Mark> marks = List.of();

	private Marks() {}

	static void set(Payloads.Marks now) {
		marks = List.copyOf(now.marks());
	}

	static void clear() {
		marks = List.of();
	}

	static List<Payloads.Mark> now() {
		return marks;
	}

	/** Where it is at this moment: with whom it moves, if they're here. */
	static Vec3 at(Payloads.Mark m) {
		var level = Minecraft.getInstance().level;
		var e = m.entity() < 0 || level == null ? null : level.getEntity(m.entity());
		return e == null ? new Vec3(m.x(), m.y(), m.z()) : e.position().add(0, e.getBbHeight() / 2, 0);
	}
}
