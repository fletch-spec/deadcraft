package dev.deadcraft.server.match;

import static dev.deadcraft.server.match.CityBlocks.HALF;
import static dev.deadcraft.server.match.CityBlocks.SIDES;
import static dev.deadcraft.server.match.CityBlocks.chance;
import static dev.deadcraft.server.match.CityBlocks.mix;

import dev.deadcraft.server.match.CityBlocks.Paint;
import dev.deadcraft.server.match.CityBlocks.Stuff;
import dev.deadcraft.server.match.CityHouses.Look;
import dev.deadcraft.server.match.TestArena.Chest;
import dev.deadcraft.server.match.TestArena.Pos;
import dev.deadcraft.server.match.TestArena.Spot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An occult city at night, 336 blocks square, for Deadlock's movement (no Minecraft in here). Y 0 is the first layer above most streets, x goes
 * east and z south. A canal from the harbour in the east ends in the middle of the west side; Candlebridge crosses it in the very middle. North of it the
 * cathedral on its hill, south the hotel; north-west the theatres, south-west the park, north-east the harbour, south-east the rail yard; under
 * all of it the Undertow. The plan and what it was measured by: docs/CITY.md.
 *
 * <p>Here: the ground, the streets and what's in them, and where everything of the game goes. The rest: {@link CityHouses} (ordinary houses),
 * {@link CityNorth}, {@link CityWest}, {@link CityEast}, {@link CitySouth}, {@link CityUnder}, {@link CityLobby} and {@link CityAnimals}.
 */
public final class City implements Plan {
	/** Goes up with every change to the blocks: a city built by an older version is built again. */
	public static final int VERSION = 2;
	public static final String NAME = "The City";
	/** Where water is, its surface is the top of this layer. It's a barrier with water in it: it looks like water, and everyone walks on it. */
	static final int WATER = -5;
	static final String SEA = "barrier[waterlogged=true]", LAMP = "ochre_froglight";
	private static final int BARRIER_TOP = 60;

	final CityBlocks b = new CityBlocks();
	final CityHouses houses = new CityHouses(b);
	final CityUnder under = new CityUnder(this);
	private final List<Spot> starts = new ArrayList<>();
	private final List<Chest> chests = new ArrayList<>();
	private final List<Layout.Place> places = new ArrayList<>();
	private final CityLobby lobby;
	/** Where nothing should be put by chance: x0, z0, x1, z1. */
	private final List<int[]> kept = new ArrayList<>();

	public City() {
		CityNorth.plan(this);
		CityWest.plan(this);
		CityEast.plan(this);
		CitySouth.plan(this);
		ground();
		houses.build();
		CitySouth.canal(this);
		CityNorth.build(this);
		CityWest.build(this);
		CityEast.build(this);
		CitySouth.build(this);
		under.build();
		// From a fire escape over the gap to the cathedral's hill.
		b.box(-47, 5, -34, -46, 5, -32, "stone_brick_slab[type=top]");
		streets();
		cover();
		edge();
		lobby = new CityLobby(b);
		b.join();
		var finds = new CityFinds(this, starts, chests, places, kept);
		finds.find();
		CityAnimals.build(this);
		finds.frogs();
		CityLight.shine(b, HALF);
	}

	@Override
	public String block(int x, int y, int z) {
		return b.get(x, y, z);
	}

	/** All its kinds of block: for tests. */
	List<String> kinds() {
		return b.kinds();
	}

	@Override
	public Layout layout() {
		var extras = new Layout.Extras(lobby.practice(), lobby.signs(), List.of(), null, true, List.copyOf(places));
		return new Layout(NAME, starts, chests, lobby.spot(), new Spot(0, 34, 26, 180), 0, 0, HALF * 2, 24, 10_000,
			new Pos(-HALF, CityBlocks.BOTTOM, CityBlocks.NORTH), new Pos(HALF, CityBlocks.TOP, HALF), extras);
	}

	// ---- places ------------------------------------------------------------------------------

	/** {@code more}: names and values by turns. */
	void place(String kind, int x, int y, int z, Object... more) {
		String there = b.get(x, y, z);
		if (there != null && (there.contains("grass") || there.contains("fern") || there.contains("shrub") || there.contains("eyeblossom"))) b.set(x, y, z, null);
		var said = new LinkedHashMap<String, String>();
		for (int i = 0; i < more.length; i += 2) said.put((String) more[i], String.valueOf(more[i + 1]));
		places.add(new Layout.Place(kind, new Pos(x, y, z), 0, Map.copyOf(said)));
	}

	void roof(String name, int x, int y, int z, int radius) {
		place("roof", x, y, z, "name", name, "radius", radius);
	}

	void start(int x, int y, int z) {
		b.disc(x, z, 2.5, y - 1, y - 1, (bx, by, bz) -> "polished_blackstone_bricks");
		b.set(x, y - 1, z, "chiseled_quartz_block");
		starts.add(new Spot(x, y, z, (float) Math.toDegrees(Math.atan2(x, -z))));
		keep(x - 3, z - 3, x + 3, z + 3);
	}

	/** Somewhere for a machine: hard to get to, or in the middle of a fight. */
	void machine(int x, int y, int z) {
		chests.add(new Chest(new Pos(x, y, z), Loot.ChestKind.CENTRE));
	}

	void keep(int x0, int z0, int x1, int z1) {
		kept.add(new int[] {x0, z0, x1, z1});
	}

	boolean kept(int x, int z) {
		return kept.stream().anyMatch(k -> x >= k[0] && z >= k[1] && x <= k[2] && z <= k[3]);
	}

	// ---- ground ------------------------------------------------------------------------------

	/** What the ground is, by district; null leaves it to the streets. */
	private final int[][] level = new int[HALF * 2][HALF * 2];
	private final Paint[][] ground = new Paint[HALF * 2][HALF * 2];
	private static final Paint EARTH = mix(0.4, "deepslate", "cobbled_deepslate", "stone");

	/** The ground there: how high its first free layer is, in half blocks, and what of; null for a street. */
	void level(int x0, int z0, int x1, int z1, int halves, Paint paint) {
		for (int x = Math.max(x0, -HALF); x <= Math.min(x1, HALF - 1); x++) for (int z = Math.max(z0, -HALF); z <= Math.min(z1, HALF - 1); z++) {
			level[x + HALF][z + HALF] = halves;
			ground[x + HALF][z + HALF] = paint;
		}
	}

	int level(int x, int z) {
		return x < -HALF || z < -HALF || x >= HALF || z >= HALF ? 0 : level[x + HALF][z + HALF];
	}

	private static final Paint ROAD = mix(0.35, "gray_concrete", "smooth_basalt", "deepslate_tiles", "cyan_terracotta"), COBBLES = mix(0.45, "cobbled_deepslate", "deepslate_tiles", "polished_deepslate", "cobblestone"),
		PAVEMENT = mix(0.3, "stone_bricks", "andesite", "polished_andesite", "cracked_stone_bricks"), GUTTER = mix(0.3, "polished_deepslate", "deepslate_bricks");

	private void ground() {
		for (int x = -HALF; x < HALF; x++) for (int z = -HALF; z < HALF; z++) {
			int halves = level[x + HALF][z + HALF], y = Math.floorDiv(halves, 2);
			var paint = ground[x + HALF][z + HALF];
			boolean water = paint == WATERS;
			for (int d = Math.min(-6, y - 2); d < y; d++) b.set(x, d, z, EARTH.at(x, d, z));
			if (water) {
				b.set(x, y - 1, z, SEA);
				b.set(x, y - 2, z, chance(x, 3, z) < 0.15 ? "dark_prismarine" : "black_concrete");
				continue;
			}
			if (paint == null) {
				int near = 9;
				for (int r = 1; r <= 3 && near == 9; r++) for (int[] s : SIDES) if (houses.top(x + s[0] * r, z + s[1] * r) > y) near = r;
				paint = near <= 2 ? PAVEMENT : near == 3 ? GUTTER : Math.abs(x) + Math.abs(z) < 90 || x < -60 && z < 0 ? COBBLES : ROAD;
			}
			b.set(x, y - 1, z, paint.at(x, y - 1, z));
			if (halves % 2 != 0) b.set(x, y, z, paint.at(x, y - 1, z).contains("moss") ? "mossy_cobblestone_slab[type=bottom]" : "stone_brick_slab[type=bottom]");
		}
	}

	static final Paint WATERS = (x, y, z) -> SEA;

	/** Stairs as wide as the box is, half a block for every one, down that way from {@code y}, till {@code low}. */
	void steps(int x0, int z0, int x1, int z1, int dx, int dz, int y, int low, Stuff s) {
		int long_ = dx != 0 ? x1 - x0 + 1 : z1 - z0 + 1;
		for (int i = 0; i < long_; i++) {
			int halves = Math.max(low * 2, y * 2 - i - 1);
			int ax = dx > 0 ? x0 + i : dx < 0 ? x1 - i : x0, bx = dx == 0 ? x1 : ax, az = dz > 0 ? z0 + i : dz < 0 ? z1 - i : z0, bz = dz == 0 ? z1 : az;
			int top = Math.floorDiv(halves, 2);
			b.box(ax, Math.min(low, top) - 2, az, bx, top - 1, bz, s.full());
			if (halves % 2 != 0) b.box(ax, top, az, bx, top, bz, s.low());
			b.clear(ax, halves % 2 != 0 ? top + 1 : top, az, bx, y + 5, bz);
		}
	}

	/** Steep stairs, one up for each one along, going up that way from the first step at (x, y, z); {@code wide} to the right of that. Solid underneath down to {@code floor}. */
	void flight(int x, int y, int z, int dx, int dz, int wide, int high, int floor, Stuff s, Paint fill) {
		for (int i = 0; i < high; i++) for (int w = 0; w < wide; w++) {
			int bx = x + dx * i - dz * w, bz = z + dz * i + dx * w;
			b.set(bx, y + i, bz, s.up(dx, dz));
			for (int d = floor; d < y + i; d++) b.set(bx, d, bz, fill.at(bx, d, bz));
			b.clear(bx, y + i + 1, bz, bx, y + i + 4, bz);
		}
	}

	/** The wall round the world. */
	private void edge() {
		for (int i = -HALF; i < HALF; i++) for (int y = -8; y < BARRIER_TOP; y++) {
			b.add(i, y, -HALF, "barrier");
			b.add(i, y, HALF - 1, "barrier");
			b.add(-HALF, y, i, "barrier");
			b.add(HALF - 1, y, i, "barrier");
		}
	}

	// ---- what stands about -------------------------------------------------------------------

	/** Lamps along the streets, and small things by the walls. */
	private void streets() {
		var lamps = new ArrayList<int[]>();
		for (int z = -HALF + 4; z < HALF - 4; z += 1) for (int x = -HALF + 4; x < HALF - 4; x++) {
			int y = Math.floorDiv(level(x, z), 2);
			if (level(x, z) % 2 != 0 || !b.air(x, y, z) || b.air(x, y - 1, z) || kept(x, z) || houses.top(x, z) > y || ground[x + HALF][z + HALF] == WATERS) continue;
			int near = 0;
			for (int[] s : SIDES) for (int r = 1; r <= 2; r++) if (houses.top(x + s[0] * r, z + s[1] * r) > y + 5) near = near == 0 ? r : Math.min(near, r);
			if (near != 2 || !open(x, y, z)) continue;
			int bx = x, bz = z;
			if (lamps.stream().anyMatch(l -> Math.hypot(l[0] - bx, l[1] - bz) < 15)) continue;
			lamps.add(new int[] {x, z});
			lamp(x, y, z);
		}
	}

	/** Something to step behind on each boss's square: four things two blocks wide, well off its middle, or six round the dragon's. */
	private void cover() {
		for (var boss : places) {
			if (!boss.kind().equals("boss")) continue;
			String name = boss.more().get("name");
			int around = name.equals("dragon") ? 6 : 4;
			double r = boss.number("half", 12) * 0.62;
			for (int i = 0; i < around; i++) {
				double a = Math.PI * 2 * (i + 0.5) / around;
				int x = boss.at().x() + (int) Math.round(r * Math.cos(a)), y = boss.at().y(), z = boss.at().z() + (int) Math.round(r * Math.sin(a));
				Paint of = switch (name) {
					case "warden" -> mix(0.3, "deepslate_bricks", "cracked_deepslate_bricks", "sculk");
					case "wither" -> mix(0.3, "stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks");
					case "captain" -> i % 2 == 0 ? (bx, by, bz) -> "red_terracotta" : (bx, by, bz) -> "waxed_oxidized_cut_copper";
					default -> mix(0.4, "cobbled_deepslate", "deepslate", "mossy_cobblestone");
				};
				int high = 3 + (int) (chance(x, 31, z) * 2);
				b.clear(x - 1, y, z - 1, x + 2, y + high + 1, z + 2);
				b.box(x, y, z, x + 1, y + high - 1, z + 1, of);
				if (!name.equals("captain")) b.set(x + i % 2, y + high, z, name.equals("warden") ? "soul_lantern" : "candle[candles=3,lit=true]");
			}
		}
	}

	/** Room all round, and overhead. */
	private boolean open(int x, int y, int z) {
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int h = 0; h < 6; h++) if (!b.air(x + dx, y + h, z + dz)) return false;
		return true;
	}

	void lamp(int x, int y, int z) {
		boolean soul = chance(x, 9, z) < 0.12;
		b.set(x, y, z, "chiseled_polished_blackstone");
		for (int h = 1; h <= 3; h++) b.set(x, y + h, z, "polished_blackstone_wall");
		b.set(x, y + 4, z, soul ? "soul_lantern" : "waxed_copper_bulb[lit=true]");
		if (!soul) b.set(x, y + 5, z, "polished_blackstone_slab[type=bottom]");
	}

	/** Someone in a robe, of stone, with lit eyes, looking that way; {@code high} at least 4. */
	void statue(int x, int y, int z, int dx, int dz, int high, String stone, String eyes) {
		int sx = dz == 0 ? 0 : 1, sz = dx == 0 ? 0 : 1;
		b.box(x - 1, y, z - 1, x + 1, y, z + 1, "polished_blackstone_bricks");
		for (int h = 1; h <= high; h++) for (int a = -1; a <= 1; a++) {
			if (a != 0 && h >= high) continue;
			b.set(x + a * sx, y + h, z + a * sz, stone);
			if (h <= high / 3) b.set(x + a * sx + dx, y + h, z + a * sz + dz, stone);
		}
		b.set(x, y + high, z, eyes);
		b.set(x, y + high + 1, z, "polished_blackstone_slab[type=bottom]");
		// Hands held out, with a flame.
		b.set(x + dx, y + high * 2 / 3, z + dz, "polished_blackstone_slab[type=top]");
		b.set(x + dx, y + high * 2 / 3 + 1, z + dz, "candle[candles=3,lit=true]");
	}

	/** A sign laid into the ground: a circle, a star of {@code points}, and an eye in the middle. */
	void seal(int cx, int cz, int y, double r, int points, int skip, String line, String glow) {
		Paint lines = (x, by, z) -> chance(x, 77, z) < 0.12 ? glow : line;
		for (double a = 0; a < 360; a += 20 / r) for (double at : new double[] {r, r - 1.6}) {
			int x = (int) Math.round(cx + at * Math.cos(Math.toRadians(a))), z = (int) Math.round(cz + at * Math.sin(Math.toRadians(a)));
			if (!b.air(x, y, z)) b.set(x, y, z, lines.at(x, y, z));
		}
		for (int i = 0; i < points; i++) {
			double a = Math.toRadians(360.0 * i / points - 90), c = Math.toRadians(360.0 * (i + skip) / points - 90);
			b.line(cx + (r - 1.6) * Math.cos(a), cz + (r - 1.6) * Math.sin(a), cx + (r - 1.6) * Math.cos(c), cz + (r - 1.6) * Math.sin(c), y, 0.9, lines);
		}
		b.set(cx, y, cz, glow);
	}

	/** Things in boxes and barrels, one to three high. */
	void goods(int x, int y, int z, int wide, int deep, int high) {
		for (int dx = 0; dx < wide; dx++) for (int dz = 0; dz < deep; dz++) {
			int up = 1 + (int) (chance(x + dx / 2, 4, z + dz / 2) * high);
			for (int h = 0; h < up; h++) b.add(x + dx, y + h, z + dz, mix(0.6, "spruce_planks", "stripped_spruce_wood", "dark_oak_planks", "hay_block").at(x + dx / 2, h, z + dz / 2));
		}
	}

	/** {@code kind}: 0 a bare pale oak, 1 a poplar in autumn, 2 a dark one. */
	void tree(int x, int y, int z, int kind) {
		int high = 5 + (int) (chance(x, y, z) * 4);
		String log = kind == 0 ? "pale_oak_log[axis=y]" : kind == 1 ? "poplar_log[axis=y]" : "dark_oak_log[axis=y]",
			leaves = kind == 0 ? "pale_oak_leaves[persistent=true]" : kind == 1 ? chance(z, y, x) < 0.5 ? "red_poplar_leaves[persistent=true]" : "orange_poplar_leaves[persistent=true]" : "dark_oak_leaves[persistent=true]";
		double r = kind == 1 ? 2.3 : 3.3;
		int from = kind == 1 ? high - 3 : high - 1, to = kind == 1 ? high + 4 : high + 2;
		for (int h = from; h <= to; h++) {
			double t = (h - from) / (double) (to - from), at = r * Math.sqrt(Math.max(0.1, 1 - Math.pow(2 * t - 0.8, 2) * 0.6));
			for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++)
				if (Math.hypot(dx, dz) <= at - chance(x + dx, y + h, z + dz) * 0.9) b.add(x + dx, y + h, z + dz, leaves);
		}
		for (int h = 0; h < high; h++) b.set(x, y + h, z, log);
		if (kind == 0) for (int i = 0; i < 5; i++) {
			int dx = (int) (chance(x, i, z) * 7) - 3, dz = (int) (chance(z, i, x) * 7) - 3;
			if (b.air(x + dx, y + from - 1, z + dz) && !b.air(x + dx, y + from, z + dz)) b.set(x + dx, y + from - 1, z + dz, "pale_hanging_moss[tip=true]");
		}
	}

	/** A long cloth down a wall. */
	void banner(CityBlocks.Face f, int u, int h, int long_, String colour, String sign) {
		for (int i = 0; i < long_; i++) for (int a = 0; a < 3; a++) f.set(u + a, h - i, 0, i == long_ - 1 && a != 1 ? f.air(u + a, h - i, -1) ? null : "polished_blackstone_bricks" : a == 1 && i > 0 && i < 4 ? sign : colour + "_wool");
	}

	/** An eye of light on a wall, {@code wide} across. */
	void eye(CityBlocks.Face f, int u, int h, int wide, String light, String pupil) {
		for (int a = -wide; a <= wide; a++) {
			double t = a / (double) wide;
			int up = (int) Math.round(wide * 0.5 * (1 - t * t));
			f.set(u + a, h + up, 0, light);
			f.set(u + a, h - up, 0, light);
		}
		for (int a = -2; a <= 2; a++) for (int c = -2; c <= 2; c++) {
			double d = Math.hypot(a, c);
			if (d < 2.4) f.set(u + a, h + c, 0, d < 1.2 ? "black_concrete" : pupil);
		}
	}

	/** Looks for each part of the city. */
	static final Look[] OLD = {CityHouses.GRIM, CityHouses.TOWN, CityHouses.ASH}, GAY = {CityHouses.BLOOD, CityHouses.CLAY, CityHouses.TOWN, CityHouses.GRIM}, RICH = {CityHouses.FINE, CityHouses.ASH, CityHouses.GRIM},
		WORK = {CityHouses.MILL, CityHouses.SHED, CityHouses.TOWN};
}
