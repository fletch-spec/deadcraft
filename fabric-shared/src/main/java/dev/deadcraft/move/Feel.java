package dev.deadcraft.move;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

/**
 * Every number {@link HeroMove} goes by, in Deadlock's units (64 to a block) and seconds. Three kinds, marked on each:
 * <b>file</b>, from Deadlock's own data files and settings (build 6965); <b>replays</b>, measured in recordings of three real matches
 * (October and November 2026, 27 heroes, every tick); and <b>guess</b>. Not final, so they can be tried out in game.
 */
public final class Feel {
	/** Deadlock's metres. */
	static final double METRE = 39.37;

	// The hero: Celeste's unless of() is asked for another. All file, and the same in the replays.
	double run = (6.2 + 1.6) * METRE, base = 6.2 * METRE; // with sprint, which comes by itself, and without: while fighting
	double crouch = 4.75 * METRE;
	double stamina = 4, staminaRegen = 0.18867;
	double dashDistance = 10 * METRE, dashTime = 0.62;
	double airDashTime = 0.43;

	// On the ground.
	double friction = 4, stopSpeed = 100;          // file, replays; after a dash too
	double accelerate = 4, minAccelSpeed = 400;    // file; together they give the run-up in the replays
	double step = 36;                              // guess: Deadlock's is 18, but Minecraft's slabs and stairs are 32

	// In the air.
	double gravity = 600;                          // replays: Celeste floats; the others get the game's 800
	double airDrag = 0.2;                          // file, replays
	double airControl = 116, airPush = 1280;       // replays: the speed the keys can steer to in the air, and how hard; Celeste's too
	double jump = 300;                             // file, replays
	double airJump = 525;                          // file (75% over a jump), replays
	double airJumpPush = 200;                      // replays: an air jump adds this much the way the keys point, up to the speed it runs at
	double airJumps = 1, airDashes = 1;            // replays: more only with items
	double lateJump = 0.15;                        // file: still a ground jump this long after an edge
	double early = 0.1;                            // guess: a key pressed this long before it can work still counts

	// Dashes.
	double dashJump = 425, dashJumpSpeed = 704;    // file, replays: 19 m in the time a dash jump takes at gravity 800
	double dashJumpFrom = 0.3, dashJumpUntil = 0.55, dashJumpMissed = 250; // file
	// An air dash is a push towards a speed that falls evenly to airDashEnd of itself; what goes across it is left alone.
	double airDashDistance = 8 * METRE, airDashEnd = 0.2, airDashShare = 0.6; // file (the last: 40% less), and to the unit in the replays
	double airDashPush = 7;                        // replays: how hard, in shares of that speed a second; Celeste's
	double airDashAfter = 4, airDashAfterTime = 0.1, airDashAfterFrom = 12 * METRE, airDashAfterFull = 14 * METRE; // file: slowing right after, only above these speeds
	double dashOffEdgeDrag = 0.7;                  // file

	// Slides. Friction here is a share of the ordinary one.
	double slideFrom = 350, slideUntil = 170;      // file, replays
	double slideFriction = 0.8, slideGrace = 0.05, slideGraceTime = 0.6, slideLandedGraceTime = 0.75; // file, replays
	double dashSlide = 650, dashSlideFriction = 0.175, dashSlideTime = 1; // file, replays
	double slopeFriction = 0.15, uphillMin = 1, uphillMax = 1.5; // file, replays
	double slopeMin = 8, slopeMax = 45;            // file, degrees
	double slopeAccelMin = 500, slopeAccelMax = 850, slopeSpeedMin = 1200, slopeSpeedMax = 1500, slopeStart = 300; // file
	double slideTurn = 90;                         // file, degrees a second
	double slideJumpDrag = 2, slideJumpDragTime = 0.5; // file
	double dashSlideEarly = 450, dashSlideSoonest = 0.125; // file, replays: crouch pressed before dashJumpFrom; the soonest in 2,739 of them
	double dashSlideJumpKeep = 0.75;               // replays: a jump out of a dash slide keeps this much, unless it has gone downhill since
	double slideAgain = 0.15;                      // file

	// Walls.
	double wallJump = 525, wallOutMin = 225, wallOutMax = 310, wallAlong = 100; // file, replays
	double wallPowerMin = 0.2, wallPowerTime = 1.25, wallPowerBias = 0.2; // file
	double wallKeysOff = 0.95;                     // file, replays: pushing back at the wall does nothing this long
	double wallReach = 18;                         // file: 8, and 10 to 30 by speed
	double wallStamina = 0.5, wallFree = 1;        // file, replays
	double wallSlide = 600;                        // file
	double mantleHeight = 134, mantleReach = 32;   // file
	double mantleOver = 0.2, mantleAfter = 0.1;    // file, replays; October's logs: a jump at a ledge turns into a climb this soon
	double mantleOut = 177;                        // replays
	double mantleSlide = 540;                      // replays: on at this with crouch held (a "mantle glide"), whatever the speed before

	// Its size. Crouched is Deadlock's 64 less a hair, or it wouldn't fit under a block that's one above the ground.
	public static final double HALF = 20, STANDING = 112, CROUCHED = 63.5;

	/** Another of the heroes; anyone unknown moves as Celeste. */
	public static Feel of(String hero) {
		var f = new Feel();
		switch (hero) {
			case "haze" -> f.hero(8.2, 1.6, 0.62, 0.43);
			case "inferno" -> f.hero(6.7, 1.6, 0.68, 0.47);
			case "atlas" -> f.hero(6.4, 1.6, 0.72, 0.51);
			case "gigawatt" -> f.hero(6.7, 1.8, 0.68, 0.47);
			case "wraith" -> f.hero(6.8, 1.2, 0.68, 0.47);
			default -> {}
		}
		return f;
	}

	private void hero(double run, double sprint, double dash, double airDash) {
		this.run = (run + sprint) * METRE;
		base = run * METRE;
		dashTime = dash;
		airDashTime = airDash;
		// All but Celeste (and Ivy, who isn't here) fall and steer in the air alike. Infernus and Wraith weren't in the replays.
		gravity = 800;
		airControl = 80;
		airPush = 800;
		airDashPush = 6;
		stamina = 3;
		staminaRegen = 0.222222;
	}

	/** How long climbing up takes, by the ledge's height above the feet (file, replays). */
	static double climbTime(double height) {
		return height < 48 ? 0.2 : height < 80 ? 0.3 : height < 112 ? 0.4 : 0.5;
	}

	public static List<String> names() {
		return Arrays.stream(Feel.class.getDeclaredFields()).filter(f -> !Modifier.isStatic(f.getModifiers())).map(java.lang.reflect.Field::getName).toList();
	}

	/** Takes over all of another's numbers. */
	public void like(Feel other) {
		for (String name : names()) set(name, other.get(name));
	}

	public double get(String name) {
		try {
			return Feel.class.getDeclaredField(name).getDouble(this);
		} catch (ReflectiveOperationException e) {
			throw new IllegalArgumentException(name);
		}
	}

	public void set(String name, double value) {
		if (!names().contains(name) || !Double.isFinite(value) || value < 0) throw new IllegalArgumentException(name);
		try {
			Feel.class.getDeclaredField(name).setDouble(this, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalArgumentException(name);
		}
	}
}
