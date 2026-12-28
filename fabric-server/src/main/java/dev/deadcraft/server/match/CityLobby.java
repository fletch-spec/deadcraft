package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.mix;

import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.List;

/** Where everyone waits: a garden on a roof north of the {@link City}, looking over it, with the ready buttons on its tree. */
final class CityLobby {
	private static final int Y = 26, Z = -206, HALF = 12, TREE_X = -5, TREE_Z = Z - 4;

	CityLobby(CityBlocks b) {
		b.box(-HALF, CityBlocks.BOTTOM, Z - HALF, HALF, Y - 1, Z + HALF, mix(0.2, "deepslate_bricks", "cracked_deepslate_bricks", "polished_deepslate"));
		for (int[] s : CityBlocks.SIDES) {
			var f = b.new Face(-HALF, 0, Z - HALF, HALF, Z + HALF, s[0], s[1]);
			for (int u = 0; u < f.wide; u++) for (int h = -18; h < Y - 2; h++) {
				if (u % 4 == 0) f.set(u, h, 0, "polished_blackstone");
				else if (Math.floorMod(h, 4) > 0 && Math.floorMod(h, 4) < 3) {
					f.set(u, h, 0, "glass_pane");
					f.set(u, h, -1, CityBlocks.chance(u / 4 + s[0] * 9, Math.floorDiv(h, 4), s[1]) < 0.4 ? City.LAMP : "black_concrete");
				}
			}
		}
		b.box(-HALF, Y - 1, Z - HALF, HALF, Y - 1, Z + HALF, (x, y, z) -> Math.hypot(x, z - Z) < 5 || Math.abs(x) < 2 ? "polished_andesite" : "moss_block");
		b.walls(-HALF, Y, Z - HALF, HALF, Y, Z + HALF, 1, (x, y, z) -> "stone_bricks");
		b.walls(-HALF, Y + 1, Z - HALF, HALF, Y + 9, Z + HALF, 1, (x, y, z) -> y == Y + 1 && x % 6 == 0 && (z - Z) % 6 == 0 ? "lantern" : "barrier");
		b.box(-HALF, Y + 10, Z - HALF, HALF, Y + 10, Z + HALF, "barrier");
		// The tree with the buttons.
		for (int h = 0; h < 6; h++) b.set(TREE_X, Y + h, TREE_Z, "dark_oak_log[axis=y]");
		for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int h = 4; h <= 7; h++)
			if (Math.hypot(Math.hypot(dx, dz), (h - 5) * 1.4) < 3.2) b.add(TREE_X + dx, Y + h, TREE_Z + dz, "red_poplar_leaves[persistent=true]");
		for (int i = -1; i <= 1; i += 2) b.set(TREE_X + i, Y + 3, TREE_Z + i, "lantern[hanging=true]");
		for (int[] s : CityBlocks.SIDES) b.set(TREE_X + s[0], Y + 1, TREE_Z + s[1], "stone_button[face=wall,facing=" + CityBlocks.way(s[0], s[1]) + "]");
		b.set(6, Y, Z - 5, "ochre_froglight");
		b.set(-9, Y, Z + 8, "ochre_froglight");
		b.set(9, Y, Z + 8, "ochre_froglight");
	}

	Spot spot() {
		return new Spot(0, Y, Z - 3, 0);
	}

	List<Layout.Practice> practice() {
		return List.of(new Layout.Practice(new Pos(-4, Y, Z + 4), 180, false), new Layout.Practice(new Pos(4, Y, Z + 4), 180, true));
	}

	List<Layout.Sign> signs() {
		return List.of(
			new Layout.Sign(new Pos(-2, Y, Z + 4), 8, List.of("Practise here!", "Statue: shoot", "it, then pick", "1, 2 or 3")),
			new Layout.Sign(new Pos(2, Y, Z + 4), 8, List.of("Machine: four", "melee hits,", "the last one", "in the light")),
			new Layout.Sign(new Pos(0, Y, Z + 5), 8, List.of("The City", "Hold M for the", "map. Every roof", "has a way up")),
			new Layout.Sign(new Pos(6, Y, Z + 3), 8, List.of("Jump again in", "the air. Press", "Left Shift", "to dash")),
			new Layout.Sign(new Pos(TREE_X + 1, Y, TREE_Z + 1), 12, List.of("Ready?", "Press a button", "on this tree", "")));
	}
}
