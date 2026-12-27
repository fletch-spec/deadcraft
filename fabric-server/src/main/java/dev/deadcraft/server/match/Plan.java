package dev.deadcraft.server.match;

import dev.deadcraft.server.match.TestArena.Kind;
import dev.deadcraft.server.match.TestArena.Pos;
import java.util.Map;

/** An arena of our own, built from code: every block that isn't air, inside its layout's box. */
public interface Plan {
	Map<Pos, Kind> blocks();

	Layout layout();
}
