package dev.deadcraft.move;

/**
 * A hero moving as in Deadlock, worked out here instead of by Deadlock: running, jumping, dashing, sliding, wall jumps and
 * climbing, among boxes. No Minecraft in here. Deadlock's units (64 to a block) with Minecraft's axes (y up), seconds.
 *
 * <p>Goes in steps of {@link #STEP}, like Deadlock's 64 ticks a second. For a frame in between, {@link #ahead} says where the
 * step now under way has got to, so what's drawn is never behind the keys.
 *
 * <p>The same keys among the same boxes give the same result to the last bit on every computer ({@link StrictMath}): a server can
 * check a player's moves by making them again ({@link Referee}).
 */
public final class HeroMove implements Cloneable {
	public static final double STEP = 1 / 64.0;
	/** Kept between the hero and what it touches. */
	private static final double SKIN = 0.01;

	public enum Mode { MOVE, DASH, AIR_DASH, SLIDE, CLIMB,
		/** Driven by a melee: at the speed it's given, and the keys do nothing. */
		LUNGE }

	/** What happened in the last step, as bits of {@link #happened}. */
	public static final int JUMPED = 1, AIR_JUMPED = 2, WALL_JUMPED = 4, DASHED = 8, AIR_DASHED = 16, SLID = 32, CLIMBED = 64, LANDED = 128, NO_STAMINA = 256, DASH_JUMPED = 512;

	/**
	 * The keys. {@code x, z}: the way the movement keys point, one long, or zero; {@code faceX, faceZ}: the way the hero looks.
	 * {@code jumped, dashed}: pressed since the last step; {@code jump, crouch}: held.
	 */
	public record Keys(double x, double z, double faceX, double faceZ, boolean jump, boolean crouch, boolean jumped, boolean dashed) {
		public static final Keys NONE = new Keys(0, 0, 0, 1, false, false, false, false);

		public boolean any() {
			return x != 0 || z != 0;
		}
	}

	/** A step's keys as they're sent: bits of {@code pressed}, and where the player looks, in Minecraft's degrees. */
	public static final int AHEAD = 1, BACK = 2, LEFT = 4, RIGHT = 8, JUMP = 16, CROUCH = 32, JUMP_PRESSED = 64, DASH_PRESSED = 128;

	public static Keys keys(float yaw, int pressed) {
		double ahead = ((pressed & AHEAD) != 0 ? 1 : 0) - ((pressed & BACK) != 0 ? 1 : 0), left = ((pressed & LEFT) != 0 ? 1 : 0) - ((pressed & RIGHT) != 0 ? 1 : 0);
		double a = StrictMath.toRadians(yaw), fx = -StrictMath.sin(a), fz = StrictMath.cos(a), l = Math.max(1, Math.sqrt(ahead * ahead + left * left));
		return new Keys((fx * ahead + fz * left) / l, (fz * ahead - fx * left) / l, fx, fz, (pressed & JUMP) != 0, (pressed & CROUCH) != 0, (pressed & JUMP_PRESSED) != 0, (pressed & DASH_PRESSED) != 0);
	}

	private static final double LONG_AGO = -99;

	public final Feel feel;
	/** The middle of its feet, and its speed. */
	public double x, y, z, vx, vy, vz;
	public boolean grounded, crouched;
	/** Can look, but not move: waiting for a match to begin. */
	public boolean held;
	public double stamina;
	public Mode mode = Mode.MOVE;
	public int happened;
	/** How far stairs have lifted and dropped it, ever: the camera smooths what's added. */
	public double stepped;
	/** What it's doing besides moving, set before each step: how fast it runs and falls, as shares; whether it sprints; how much the air slows it at least; and how far a dash goes, as a share. */
	public double pace = 1, fall = 1, airSlow, dashes = 1;
	public boolean sprints = true;
	/** Set before each step too: stamina beyond a hero's own, and how fast it comes back, as a share. */
	public double moreStamina, staminaPace = 1;
	/** Set before each step too: an ability gives it its speed along the ground. The keys only jump, and nothing slows it; it falls as ever. */
	public boolean carried;

	private double now, jumpWanted = LONG_AGO, dashWanted = LONG_AGO, leftGround = LONG_AGO, jumpedAt = LONG_AGO, landedAt = LONG_AGO;
	private double began = LONG_AGO, dirX, dirZ;
	private double airDashEnded = LONG_AGO, slideEnded = LONG_AGO, slideJumped = LONG_AGO, dashedOff = LONG_AGO, dashSlid = LONG_AGO, flatSince = LONG_AGO;
	private boolean landedSlide, crouchHeld;
	private double crouchPressed = LONG_AGO;
	private int airJumps, airDashes, wallJumps;
	private double wallJumpedAt = LONG_AGO, wallX, wallZ;
	private double climbY, climbUp, fromX, fromY, fromZ, toX, toZ;

	public HeroMove(Feel feel) {
		this.feel = feel;
		stamina = feel.stamina;
	}

	/** Standing still somewhere else. */
	public void place(double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
		vx = vy = vz = 0;
		mode = Mode.MOVE;
		grounded = crouched = false;
		leftGround = jumpedAt = LONG_AGO;
		airJumps = airDashes = wallJumps = 0;
	}

	public double height() {
		return crouched ? Feel.CROUCHED : Feel.STANDING;
	}

	public double speed() {
		return StrictMath.hypot(vx, vz);
	}

	/** How high the ledge it's climbing is above where it started, blocks. */
	public double climbing() {
		return (climbY - fromY) / 64;
	}

	/** The way it dashes, one long. */
	public double dashX() {
		return dirX;
	}

	public double dashZ() {
		return dirZ;
	}

	/** Air jumps and air dashes used since it last stood on something. */
	public int airJumps() {
		return airJumps;
	}

	public int airDashes() {
		return airDashes;
	}

	/** In a dash with the stamina for a dash jump: how long until one is possible, negative while it is. NaN otherwise. */
	public double untilDashJump() {
		double since = now - began;
		return mode == Mode.DASH && stamina >= 1 && since <= feel.dashJumpUntil ? feel.dashJumpFrom - since : Double.NaN;
	}

	/** Where it will be this long after the last step, with these keys. This one stays as it is. */
	public HeroMove ahead(double dt, Keys keys, Solids solids) {
		HeroMove then;
		try {
			then = (HeroMove) clone();
		} catch (CloneNotSupportedException e) {
			throw new AssertionError(e);
		}
		if (dt > 0) then.step(dt, keys, solids);
		return then;
	}

	/** All the stamina it can have. */
	public double mostStamina() {
		return feel.stamina + moreStamina;
	}

	/** How fast it runs, sprinting ({@link #sprints}) or not, units a second. */
	public double top() {
		return sprints ? feel.run : feel.base;
	}

	/** Thrown: this much faster, and off the ground if that's upwards. Ends a dash, a slide or a climb. */
	public void push(double byX, double byY, double byZ) {
		mode = Mode.MOVE;
		vx += byX;
		vz += byZ;
		if (byY <= 0) return;
		vy = grounded ? byY : vy + byY;
		if (grounded) leftGround = jumpedAt = now;
		grounded = false;
	}

	/** Everything about it that changes, but for the numbers it moves by ({@link #feel}). */
	public double[] state() {
		return new double[] {x, y, z, vx, vy, vz, grounded ? 1 : 0, crouched ? 1 : 0, held ? 1 : 0, stamina, mode.ordinal(), stepped, now, jumpWanted, dashWanted, leftGround, jumpedAt, landedAt,
			began, dirX, dirZ, airDashEnded, slideEnded, slideJumped, dashedOff, dashSlid, flatSince, landedSlide ? 1 : 0, crouchHeld ? 1 : 0, crouchPressed,
			airJumps, airDashes, wallJumps, wallJumpedAt, wallX, wallZ, climbY, climbUp, fromX, fromY, fromZ, toX, toZ};
	}

	public void state(double[] s) {
		int i = 0;
		x = s[i++];
		y = s[i++];
		z = s[i++];
		vx = s[i++];
		vy = s[i++];
		vz = s[i++];
		grounded = s[i++] != 0;
		crouched = s[i++] != 0;
		held = s[i++] != 0;
		stamina = s[i++];
		mode = Mode.values()[(int) s[i++]];
		stepped = s[i++];
		now = s[i++];
		jumpWanted = s[i++];
		dashWanted = s[i++];
		leftGround = s[i++];
		jumpedAt = s[i++];
		landedAt = s[i++];
		began = s[i++];
		dirX = s[i++];
		dirZ = s[i++];
		airDashEnded = s[i++];
		slideEnded = s[i++];
		slideJumped = s[i++];
		dashedOff = s[i++];
		dashSlid = s[i++];
		flatSince = s[i++];
		landedSlide = s[i++] != 0;
		crouchHeld = s[i++] != 0;
		crouchPressed = s[i++];
		airJumps = (int) s[i++];
		airDashes = (int) s[i++];
		wallJumps = (int) s[i++];
		wallJumpedAt = s[i++];
		wallX = s[i++];
		wallZ = s[i++];
		climbY = s[i++];
		climbUp = s[i++];
		fromX = s[i++];
		fromY = s[i++];
		fromZ = s[i++];
		toX = s[i++];
		toZ = s[i++];
	}

	public void step(double dt, Keys keys, Solids solids) {
		happened = 0;
		if (held) keys = new Keys(0, 0, keys.faceX, keys.faceZ, false, false, false, false);
		if (keys.jumped) jumpWanted = now;
		if (keys.dashed) dashWanted = now;
		if (keys.crouch && !crouchHeld) crouchPressed = now;
		crouchHeld = keys.crouch;
		stamina = Math.min(mostStamina(), stamina + feel.staminaRegen * staminaPace * dt);
		if (mode == Mode.MOVE && !grounded) standUp(solids);
		if (mode != Mode.CLIMB && mode != Mode.LUNGE) act(keys, solids);
		if (mode == Mode.CLIMB) {
			now += dt;
			climb(keys);
			return;
		}
		if (mode != Mode.LUNGE) slide(keys, solids);
		size(keys, solids);

		double fall = feel.gravity * this.fall;
		switch (mode) {
			case DASH -> {
				vx = dirX * feel.dashDistance * dashes / feel.dashTime;
				vz = dirZ * feel.dashDistance * dashes / feel.dashTime;
				if (now - began >= feel.dashTime) {
					mode = Mode.MOVE;
				} else if (!grounded) {
					mode = Mode.MOVE;
					dashedOff = began + feel.dashTime;
				}
			}
			case AIR_DASH -> {
				// Deadlock looks at the clock one step late.
				if (now - began - STEP >= feel.airDashTime || grounded) {
					mode = Mode.MOVE;
					airDashEnded = now;
				} else {
					// Pushed up to the dash's speed of the moment along it, whatever it had; what it had across stays. Slower than that, no drag.
					double over = Math.min(1, (now - began) / feel.airDashTime), most = feel.airDashDistance / (feel.airDashTime * (1 + feel.airDashEnd) / 2);
					double wish = feel.airDashShare * most * (1 - (1 - feel.airDashEnd) * over);
					if (vx * dirX + vz * dirZ < wish) push(dirX, dirZ, wish, feel.airDashPush * wish * dt);
					else drag(feel.airDrag, dt);
					vy = fall = 0;
				}
			}
			case SLIDE -> sliding(keys, solids, dt);
			case LUNGE -> fall = 0;
			default -> {}
		}
		if (mode == Mode.MOVE && !carried) {
			if (grounded) run(keys, dt);
			else fly(keys, dt);
		}

		boolean was = grounded;
		// Half the fall before moving and half after: the same arc whatever the length of the step.
		vy -= fall * dt / 2;
		if (was && vy < 0) vy = 0;
		move(dt, was, solids);
		vy -= fall * dt / 2;
		ground(was, solids, fall > 0);
		if (!grounded && touching(keys, solids)) vy = Math.max(vy, -feel.wallSlide);
		now += dt;
	}

	/** What the keys start. */
	private void act(Keys keys, Solids solids) {
		if (now - dashWanted <= feel.early) dash(keys);
		if (now - jumpWanted <= feel.early) jump(keys, solids);
		// Holding jump, a ledge is climbed as soon as it comes within reach.
		if (!carried && keys.jump && !grounded && now - jumpedAt >= feel.mantleAfter) ledge(keys, solids);
	}

	// ---- moving ------------------------------------------------------------------------------

	private void run(Keys keys, double dt) {
		double top = (crouched ? feel.crouch : sprints ? feel.run : feel.base) * pace, speed = speed();
		boolean over = speed > top + 1;
		slow(Math.max(speed, feel.stopSpeed) * feel.friction * dt, over && keys.x * vx + keys.z * vz > 0 ? top : 0);
		push(keys.x, keys.z, top, feel.accelerate * Math.max(top, feel.minAccelSpeed) * dt);
	}

	private void fly(Keys keys, double dt) {
		double drag = feel.airDrag;
		if (now - slideJumped < feel.slideJumpDragTime) drag *= feel.slideJumpDrag;
		if (now < dashedOff) drag = feel.dashOffEdgeDrag;
		double after = now - airDashEnded + dt;
		if (after <= feel.airDashAfterTime + dt / 2)
			drag = Math.max(drag, feel.airDashAfter * after / feel.airDashAfterTime * Math.clamp((speed() - feel.airDashAfterFrom) / (feel.airDashAfterFull - feel.airDashAfterFrom), 0, 1));
		drag(Math.max(drag, airSlow), dt);
		double wx = keys.x, wz = keys.z;
		if (now - wallJumpedAt < feel.wallKeysOff) {
			double back = wx * wallX + wz * wallZ;
			if (back < 0) {
				wx -= back * wallX;
				wz -= back * wallZ;
			}
		}
		push(wx, wz, feel.airControl, feel.airPush * dt);
	}

	/** Faster along (wx, wz), by at most {@code most}, up to {@code top} that way; as in every Source game. */
	private void push(double wx, double wz, double top, double most) {
		double add = Math.min(most, top * StrictMath.hypot(wx, wz) - (vx * wx + vz * wz));
		if (add <= 0) return;
		vx += wx * add;
		vz += wz * add;
	}

	private void drag(double drag, double dt) {
		double keep = StrictMath.exp(-drag * dt);
		vx *= keep;
		vz *= keep;
	}

	private void slow(double by, double least) {
		double speed = speed();
		if (speed <= least || speed == 0) return;
		double keep = Math.max(least, speed - by) / speed;
		vx *= keep;
		vz *= keep;
	}

	// ---- dash --------------------------------------------------------------------------------

	private void dash(Keys keys) {
		if (mode == Mode.DASH || mode == Mode.AIR_DASH) return;
		if (carried || dashes <= 0) {
			dashWanted = LONG_AGO;
			return;
		}
		if (!grounded && airDashes >= feel.airDashes) return;
		if (!spend(1)) {
			dashWanted = LONG_AGO;
			return;
		}
		dashWanted = LONG_AGO;
		dirX = keys.any() ? keys.x : keys.faceX;
		dirZ = keys.any() ? keys.z : keys.faceZ;
		began = now;
		if (grounded) {
			mode = Mode.DASH;
			happened |= DASHED;
		} else {
			mode = Mode.AIR_DASH;
			airDashes++;
			vy = 0;
			happened |= AIR_DASHED;
		}
	}

	private boolean spend(double cost) {
		if (stamina < cost) {
			happened |= NO_STAMINA;
			return false;
		}
		stamina -= cost;
		return true;
	}

	// ---- jumps -------------------------------------------------------------------------------

	private void jump(Keys keys, Solids solids) {
		if (grounded || now - leftGround <= feel.lateJump && jumpedAt < leftGround) {
			if (mode == Mode.DASH) {
				double since = now - began;
				if (since >= feel.dashJumpFrom && since <= feel.dashJumpUntil && stamina >= 1) {
					stamina--;
					vx = dirX * feel.dashJumpSpeed;
					vz = dirZ * feel.dashJumpSpeed;
					up(feel.dashJump, JUMPED | DASH_JUMPED);
				} else {
					double keep = Math.min(1, feel.dashJumpMissed / Math.max(1, speed()));
					vx *= keep;
					vz *= keep;
					up(feel.jump, JUMPED);
				}
				return;
			}
			if (mode == Mode.SLIDE) {
				if (flatSince <= dashSlid) {
					vx *= feel.dashSlideJumpKeep;
					vz *= feel.dashSlideJumpKeep;
				}
				slideJumped = now;
				slideEnded = LONG_AGO;
			}
			up(feel.jump, JUMPED);
			return;
		}
		if (mode == Mode.AIR_DASH && now - began < feel.airDashTime / 2) return;
		if (!carried && ledge(keys, solids)) {
			jumpWanted = LONG_AGO;
			return;
		}
		if (wall(keys, solids, feel.wallReach + Math.clamp((speed() - 300) / 300, 0, 1) * 20)) {
			double cost = wallJumps < feel.wallFree ? 0 : feel.wallStamina;
			if (stamina >= cost) {
				stamina -= cost;
				wallJump(keys);
				return;
			}
		}
		if (airJumps >= feel.airJumps) return;
		if (!spend(1)) {
			jumpWanted = LONG_AGO;
			return;
		}
		airJumps++;
		push(keys.x, keys.z, feel.run, feel.airJumpPush);
		up(feel.airJump, AIR_JUMPED);
	}

	private void up(double speed, int what) {
		// Deadlock takes the first step's gravity off before moving: in the replays every jump is that little lower.
		vy = speed - feel.gravity * STEP / 2;
		grounded = false;
		mode = Mode.MOVE;
		jumpedAt = now;
		leftGround = now;
		jumpWanted = LONG_AGO;
		dashedOff = LONG_AGO;
		happened |= what;
	}

	private void wallJump(Keys keys) {
		double t = Math.clamp((now - wallJumpedAt) / feel.wallPowerTime, 0, 1);
		double power = feel.wallPowerMin + (1 - feel.wallPowerMin) * t / ((1 / feel.wallPowerBias - 2) * (1 - t) + 1);
		double away = keys.x * wallX + keys.z * wallZ, into = vx * wallX + vz * wallZ;
		double alongX = vx - into * wallX, alongZ = vz - into * wallZ;
		double out = feel.wallOutMin + (feel.wallOutMax - feel.wallOutMin) * Math.clamp((away + 1) / 2, 0, 1);
		double side = feel.wallAlong * Math.clamp((550 - StrictMath.hypot(alongX, alongZ)) / 300, 0, 1);
		vx = alongX + wallX * out + (keys.x - away * wallX) * side;
		vz = alongZ + wallZ * out + (keys.z - away * wallZ) * side;
		wallJumps++;
		wallJumpedAt = now;
		up(feel.wallJump * power, WALL_JUMPED);
	}

	/** The nearest wall within reach, into wallX and wallZ (pointing away from it); the one the keys push at first. */
	private boolean wall(Keys keys, Solids solids, double reach) {
		double best = Double.MAX_VALUE;
		boolean found = false;
		for (int i = 0; i < 4; i++) {
			double dx = i == 0 ? 1 : i == 1 ? -1 : 0, dz = i == 2 ? 1 : i == 3 ? -1 : 0;
			var hit = sweep(solids, x, y + feel.step, z, height() - feel.step, dx * reach, 0, dz * reach);
			if (hit.t >= 1) continue;
			double score = hit.t * reach - 10 * (keys.x * dx + keys.z * dz);
			if (score < best) {
				best = score;
				wallX = -dx;
				wallZ = -dz;
				found = true;
			}
		}
		return found;
	}

	private boolean touching(Keys keys, Solids solids) {
		if (!keys.any() || vy > -feel.wallSlide) return false;
		return sweep(solids, x, y, z, height(), keys.x * 2, 0, keys.z * 2).t < 1;
	}

	// ---- climbing ----------------------------------------------------------------------------

	/** Starts climbing if the keys push at a ledge it can reach. */
	private boolean ledge(Keys keys, Solids solids) {
		if (!keys.any() || mode == Mode.CLIMB) return false;
		boolean byX = Math.abs(keys.x) >= Math.abs(keys.z);
		double dx = byX ? Math.signum(keys.x) : 0, dz = byX ? 0 : Math.signum(keys.z);
		var wall = sweep(solids, x, y, z, height(), dx * feel.mantleReach, 0, dz * feel.mantleReach);
		if (wall.t >= 1 || wall.axis == 1) return false;
		double over = wall.t * feel.mantleReach + Feel.HALF + 16, tx = x + dx * over, tz = z + dz * over;
		// Its top: the lowest one up there with room to crouch on.
		double[] top = {Double.MAX_VALUE};
		double lowest = y + feel.step / 2, highest = y + feel.mantleHeight;
		solids.near(tx - 1, lowest, tz - 1, tx + 1, highest, tz + 1, (x0, y0, z0, x1, y1, z1) -> {
			if (y1 > lowest && y1 <= highest && y1 < top[0] && x0 < tx && x1 > tx && z0 < tz && z1 > tz && free(solids, tx, y1 + SKIN, tz, Feel.CROUCHED)) top[0] = y1;
		});
		if (top[0] == Double.MAX_VALUE || sweep(solids, x, y, z, Feel.CROUCHED, 0, top[0] + SKIN - y, 0).t < 1) return false;
		mode = Mode.CLIMB;
		began = now;
		fromX = x;
		fromY = y;
		fromZ = z;
		toX = tx;
		toZ = tz;
		climbY = top[0] + SKIN;
		climbUp = Feel.climbTime(climbY - y);
		dirX = dx;
		dirZ = dz;
		vx = vy = vz = 0;
		crouched = true;
		jumpWanted = LONG_AGO;
		happened |= CLIMBED;
		return true;
	}

	private void climb(Keys keys) {
		double t = now - began, up = Math.clamp(t / climbUp, 0, 1), over = Math.clamp((t - climbUp) / feel.mantleOver, 0, 1);
		y = fromY + (climbY - fromY) * up;
		x = fromX + (toX - fromX) * over;
		z = fromZ + (toZ - fromZ) * over;
		if (over < 1) return;
		mode = Mode.MOVE;
		vx = dirX * feel.mantleOut;
		vz = dirZ * feel.mantleOut;
		land();
		if (!keys.crouch) return;
		// Straight into a slide, the way the keys point.
		vx = (keys.any() ? keys.x : keys.faceX) * feel.mantleSlide;
		vz = (keys.any() ? keys.z : keys.faceZ) * feel.mantleSlide;
		dashSlid = LONG_AGO;
		startSlide();
	}

	// ---- slide -------------------------------------------------------------------------------

	private void slide(Keys keys, Solids solids) {
		if (mode == Mode.SLIDE) {
			if (!keys.crouch || speed() < feel.slideUntil) {
				mode = Mode.MOVE;
				slideEnded = now;
			}
			return;
		}
		if (carried || !keys.crouch || !grounded || now - slideEnded < feel.slideAgain) return;
		if (mode == Mode.DASH) {
			// Crouch pressed too early in the dash: a slow slide at once. Held since before it: a proper one as soon as there can be one.
			double since = now - began;
			boolean early = since < feel.dashJumpFrom;
			if (early && (crouchPressed < began || since < feel.dashSlideSoonest)) return;
			vx = dirX * (early ? feel.dashSlideEarly : feel.dashSlide);
			vz = dirZ * (early ? feel.dashSlideEarly : feel.dashSlide);
			dashSlid = now;
		} else if (speed() < feel.slideFrom) {
			if (speed() < feel.stopSpeed || slope(solids, vx, vz) < feel.slopeMin) return;
			double boost = Math.max(1, feel.slopeStart / speed());
			vx *= boost;
			vz *= boost;
		}
		startSlide();
	}

	private void startSlide() {
		mode = Mode.SLIDE;
		flatSince = now;
		landedSlide = now - landedAt < feel.slideAgain;
		happened |= SLID;
	}

	private void sliding(Keys keys, Solids solids, double dt) {
		if (!grounded) {
			// It goes on when it lands, if it's still fast enough.
			mode = Mode.MOVE;
			return;
		}
		if (keys.any()) {
			double turn = StrictMath.atan2(vx * keys.z - vz * keys.x, vx * keys.x + vz * keys.z), most = StrictMath.toRadians(feel.slideTurn) * dt;
			turn = Math.clamp(turn, -most, most);
			double c = StrictMath.cos(turn), s = StrictMath.sin(turn), was = vx;
			vx = was * c - vz * s;
			vz = was * s + vz * c;
		}
		double slope = slope(solids, vx, vz), share;
		if (slope >= feel.slopeMin) {
			double steep = Math.clamp((slope - feel.slopeMin) / (feel.slopeMax - feel.slopeMin), 0, 1), speed = speed();
			double most = feel.slopeSpeedMin + (feel.slopeSpeedMax - feel.slopeSpeedMin) * steep;
			double faster = Math.min((feel.slopeAccelMin + (feel.slopeAccelMax - feel.slopeAccelMin) * steep) * dt, Math.max(0, most - speed));
			if (speed > 0) {
				vx += vx / speed * faster;
				vz += vz / speed * faster;
			}
			share = feel.slopeFriction;
			flatSince = now;
		} else if (slope <= -feel.slopeMin) share = feel.uphillMin + (feel.uphillMax - feel.uphillMin) * Math.clamp((-slope - feel.slopeMin) / (feel.slopeMax - feel.slopeMin), 0, 1);
		else if (now - dashSlid < feel.dashSlideTime) share = feel.dashSlideFriction;
		else if (now - flatSince < (landedSlide ? feel.slideLandedGraceTime : feel.slideGraceTime)) share = feel.slideGrace;
		else share = feel.slideFriction;
		double keep = StrictMath.exp(-feel.friction * share * dt);
		vx *= keep;
		vz *= keep;
	}

	/**
	 * How steeply the ground falls that way, in degrees; less than zero for uphill. Blocks have no slopes, so a slope is steps that go
	 * on: down both to the next block and to the one after (or from the one before). One step alone isn't one.
	 */
	double slope(Solids solids, double dx, double dz) {
		double speed = StrictMath.hypot(dx, dz);
		if (speed == 0) return 0;
		double ux = dx / speed * 64, uz = dz / speed * 64, here = floor(solids, x, z);
		double next = here - floor(solids, x + ux, z + uz), after = next + floorDrop(solids, ux, uz), before = floor(solids, x - ux, z - uz) - here;
		after -= next;
		double drop = alike(next, after) ? (next + after) / 2 : alike(before, next) ? (before + next) / 2 : 0;
		return StrictMath.toDegrees(StrictMath.atan2(drop, 64));
	}

	private double floorDrop(Solids solids, double ux, double uz) {
		return floor(solids, x + ux, z + uz) - floor(solids, x + 2 * ux, z + 2 * uz);
	}

	private boolean alike(double a, double b) {
		return a > 1 && b > 1 && Math.max(a, b) <= 66 || a < -1 && b < -1 && Math.min(a, b) >= -66;
	}

	/** The ground's height at a point, from two blocks above the feet down to four below. */
	private double floor(Solids solids, double px, double pz) {
		double[] top = {y - 256};
		double above = y + 134;
		solids.near(px, y - 256, pz, px, above, pz, (x0, y0, z0, x1, y1, z1) -> {
			if (px >= x0 && px <= x1 && pz >= z0 && pz <= z1 && y1 <= above && y1 > top[0]) top[0] = y1;
		});
		return top[0];
	}

	// ---- its size, the ground and bumping into things ----------------------------------------

	private void size(Keys keys, Solids solids) {
		boolean small = mode == Mode.SLIDE || keys.crouch && mode == Mode.MOVE;
		if (small) crouched = true;
		else if (crouched && free(solids, x, y, z, Feel.STANDING)) crouched = false;
	}

	private void ground(boolean was, Solids solids, boolean falls) {
		if (vy > 0 || !falls && !was) {
			if (was) leftGround = now;
			grounded = false;
			return;
		}
		// Down a stair it stays on the ground; a slide holds on over a whole block.
		double reach = !was ? 1 : mode == Mode.SLIDE ? 66 : feel.step;
		var hit = sweep(solids, x, y, z, height(), 0, -reach, 0);
		if (hit.t >= 1) {
			if (was) leftGround = now;
			grounded = false;
			return;
		}
		double down = hit.t * reach;
		if (down > SKIN * 2) {
			y -= down - SKIN;
			if (was) stepped -= down - SKIN;
		}
		vy = 0;
		if (!was) land();
	}

	private void land() {
		grounded = true;
		vy = 0;
		landedAt = now;
		airJumps = airDashes = wallJumps = 0;
		wallJumpedAt = LONG_AGO;
		happened |= LANDED;
	}

	private void move(double dt, boolean onGround, Solids solids) {
		double sx = x, sy = y, sz = z, ux = vx, uy = vy, uz = vz;
		boolean bumped = bump(dt, solids);
		if (!bumped || !onGround) return;
		// Something in the way at foot height: the same again from a stair higher, and the better of the two.
		double ax = x, ay = y, az = z, avx = vx, avy = vy, avz = vz, plain = StrictMath.hypot(ax - sx, az - sz);
		x = sx;
		y = sy + sweep(solids, sx, sy, sz, height(), 0, feel.step, 0).t * feel.step;
		z = sz;
		vx = ux;
		vy = 0;
		vz = uz;
		bump(dt, solids);
		var down = sweep(solids, x, y, z, height(), 0, -(y - sy) - 1, 0);
		if (down.t < 1 && StrictMath.hypot(x - sx, z - sz) > plain + 0.01) {
			y -= down.t * (y - sy + 1) - SKIN;
			stepped += y - sy;
			vy = uy;
			return;
		}
		x = ax;
		y = ay;
		z = az;
		vx = avx;
		vy = avy;
		vz = avz;
	}

	/** Moves, sliding along what it meets. True if it met a wall. */
	private boolean bump(double dt, Solids solids) {
		boolean bumped = false;
		double left = dt;
		for (int i = 0; i < 5 && left > 1e-9; i++) {
			double dx = vx * left, dy = vy * left, dz = vz * left;
			var hit = sweep(solids, x, y, z, height(), dx, dy, dz);
			x += dx * hit.t;
			y += dy * hit.t;
			z += dz * hit.t;
			if (hit.t >= 1) break;
			left *= 1 - hit.t;
			switch (hit.axis) {
				case 0 -> {
					x = hit.at;
					vx = 0;
					bumped = true;
				}
				case 1 -> {
					y = hit.at;
					vy = 0;
				}
				default -> {
					z = hit.at;
					vz = 0;
					bumped = true;
				}
			}
		}
		return bumped;
	}

	/** Feet in something that wasn't there before, a block deep at most: on top of it, instead of falling through. Whether they were. */
	public boolean standUp(Solids solids) {
		double[] top = {y};
		double h = Feel.HALF - 1;
		solids.near(x - h, y, z - h, x + h, y + 1, z + h, (x0, y0, z0, x1, y1, z1) -> {
			if (x0 < x + h && x1 > x - h && z0 < z + h && z1 > z - h && y0 <= y && y1 > y + 0.5 && y1 <= y + 64) top[0] = Math.max(top[0], y1);
		});
		if (top[0] == y || !free(solids, x, top[0] + SKIN, z, height())) return false;
		y = top[0] + SKIN;
		vy = Math.max(vy, 0);
		return true;
	}

	/** Whether a hero standing there would be clear of everything solid. */
	public static boolean fits(Solids solids, double x, double y, double z) {
		return free(solids, x, y, z, Feel.STANDING);
	}

	private static boolean free(Solids solids, double x, double y, double z, double height) {
		boolean[] free = {true};
		solids.near(x - Feel.HALF, y, z - Feel.HALF, x + Feel.HALF, y + height, z + Feel.HALF, (x0, y0, z0, x1, y1, z1) -> {
			if (x0 < x + Feel.HALF && x1 > x - Feel.HALF && y0 < y + height && y1 > y && z0 < z + Feel.HALF && z1 > z - Feel.HALF) free[0] = false;
		});
		return free[0];
	}

	/** How much of a move it gets through ({@code t}, 1 for all), what stops it (0, 1, 2 for x, y, z) and where that leaves it on that axis. */
	private static final class Hit {
		double t = 1, at;
		int axis = -1;
	}

	private static Hit sweep(Solids solids, double x, double y, double z, double height, double dx, double dy, double dz) {
		var hit = new Hit();
		double h = Feel.HALF, ax = x - h, ay = y, az = z - h, bx = x + h, by = y + height, bz = z + h;
		solids.near(Math.min(ax, ax + dx) - 1, Math.min(ay, ay + dy) - 1, Math.min(az, az + dz) - 1, Math.max(bx, bx + dx) + 1, Math.max(by, by + dy) + 1, Math.max(bz, bz + dz) + 1,
			(x0, y0, z0, x1, y1, z1) -> {
				// When it reaches the box on each axis, and when it has left it again.
				double inX = in(ax, bx, x0, x1, dx), inY = in(ay, by, y0, y1, dy), inZ = in(az, bz, z0, z1, dz);
				double in = Math.max(inX, Math.max(inY, inZ));
				if (!(in > -1e8) || in >= hit.t) return;  // already inside it (free to get out), or something else is nearer
				if (in >= Math.min(out(ax, bx, x0, x1, dx), Math.min(out(ay, by, y0, y1, dy), out(az, bz, z0, z1, dz)))) return;
				int axis = in == inX ? 0 : in == inY ? 1 : 2;
				hit.t = Math.max(0, in);
				hit.axis = axis;
				hit.at = switch (axis) {
					case 0 -> dx > 0 ? x0 - h - SKIN : x1 + h + SKIN;
					case 1 -> dy > 0 ? y0 - height - SKIN : y1 + SKIN;
					default -> dz > 0 ? z0 - h - SKIN : z1 + h + SKIN;
				};
			});
		return hit;
	}

	/** Slightly inside still counts as outside, so rounding never lets it through. */
	private static final double ROUND = 1e-3;

	private static double in(double a, double b, double lo, double hi, double d) {
		if (b <= lo + ROUND) return d > 0 ? Math.max(0, (lo - SKIN - b) / d) : Double.POSITIVE_INFINITY;
		if (a >= hi - ROUND) return d < 0 ? Math.max(0, (hi + SKIN - a) / d) : Double.POSITIVE_INFINITY;
		return -1e9;
	}

	private static double out(double a, double b, double lo, double hi, double d) {
		return d > 0 ? (hi - a) / d : d < 0 ? (lo - b) / d : Double.POSITIVE_INFINITY;
	}
}
