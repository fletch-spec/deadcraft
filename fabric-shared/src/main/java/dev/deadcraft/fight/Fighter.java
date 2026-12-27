package dev.deadcraft.fight;

import dev.deadcraft.move.HeroMove;
import dev.deadcraft.move.Solids;
import java.util.ArrayList;
import java.util.List;

/**
 * What a hero does with their hands, step by step with how they move ({@link HeroMove}): the gun, melee, the parry, and what's been put on
 * them. The player's own game and the server make the same steps from the same keys, so a shot is there at once and counts all the same.
 * Whether it hits anyone is only the server's to say.
 *
 * <p>Times are from Deadlock's data files, and those of melee and of slowing down to shoot are measured in three recorded matches.
 */
public final class Fighter {
	/** What happened in the last step, as bits of {@link #happened}. CAST is the first ability's; the others are the three above it. */
	public static final int FIRED = 1, RELOADS = 2, RELOADED = 4, SWUNG = 8, WINDS_UP = 16, LUNGED = 32, HITS_LIGHT = 64, HITS_HEAVY = 128, PARRIES = 256, CAST = 512;
	/** What they're doing, for {@link #doing}. */
	public static final int SHOOTING = 1, RELOADING = 2, WINDING_UP = 4, PARRYING = 8, STUNNED = 16, HIDDEN = 32, HELD_UP = 64;

	private static final double STEP = HeroMove.STEP, LONG_AGO = -99;
	/** While shooting and this long after, slower; and this long after, no sprint. */
	private static final double SHOT_SLOWS = 0.3, SHOT_SLOW = 0.75, NO_SPRINT = 1;
	/** Held this long, a melee is a heavy one. From one to the next; after a heavy one from when it sets off, by whether it hit. */
	public static final double WIND_UP = 0.5625;
	private static final double LIGHT_AGAIN = 0.75, HEAVY_AGAIN = 1.3, HEAVY_HIT_AGAIN = 1;
	private static final double LIGHT_REST = 0.516, HEAVY_REST = 0.3125, WANTED = 0.15;
	/** Melee slows them, winding up after this long, and holds them up in the air. */
	private static final double WIND_UP_SLOWS = 0.2, LIGHT_PACE = 0.4, HEAVY_PACE = 0.15, WIND_UP_FALL = 0.15, LIGHT_FALL = 0.4, WIND_UP_DRAG = 2.3;
	/** The speeds of a heavy melee's way there, seconds and units a second; a hero this near ends it. */
	private static final double[] LUNGE = {0, 470, 0.179, 800, 0.351, 800}, AIR_LUNGE = {0, 338, 0.174, 800, 0.3, 800}, SLIDE_LUNGE = {0, 367, 0.192, 404, 0.351, 1000};
	public static final double TOUCHING = 50;
	private static final double PARRY = 0.75, PARRY_AGAIN = 4.5, PARRY_MISSED = 1, PARRY_PACE = 0.5;
	/** More effects than this at once are dropped, the soonest over first. */
	private static final int MOST_EFFECTS = 16;

	private enum Melee { NONE, WIND_UP, LUNGE, STRIKE, REST }

	/** Whether someone is within {@link #TOUCHING} of a hero who lunges that way. */
	public interface Near {
		Near NOBODY = (hero, dx, dz) -> false;

		boolean anyone(HeroMove hero, double dx, double dz);
	}

	/** On them, until that time of theirs. */
	public record On(Effect effect, double amount, double until) {}

	public final Arms arms;
	private final int seed;
	public Skill[] skills;
	public int happened;
	/** Of the last shot: its number, and how far it may stray, degrees. */
	public int shots;
	public double shotSpread;

	private int now, before;
	private double spread, nextShot = LONG_AGO, lastShot = LONG_AGO;
	private int ammo, burst;
	private boolean reloading;
	private double loaded;
	private Melee melee = Melee.NONE;
	private boolean heavy;
	private int lunge;
	private double began = LONG_AGO, wanted = LONG_AGO, nextMelee = LONG_AGO, lungeX, lungeY, lungeZ;
	private double parried = LONG_AGO, nextParry = LONG_AGO, parryWon = LONG_AGO;
	private final double[] ready = {LONG_AGO, LONG_AGO, LONG_AGO, LONG_AGO}, cast = {LONG_AGO, LONG_AGO, LONG_AGO, LONG_AGO};
	private final double[] boosts = new double[Boost.values().length];
	private List<On> on = new ArrayList<>();

	/** {@code seed}: makes the strays of one player's shots, the same on both sides. */
	public Fighter(String hero, int seed) {
		arms = Arms.of(hero);
		this.seed = seed;
		skills = Skill.of(hero);
		ammo = arms.gun().magazine();
	}

	/** As another hero, in the middle of it all: a full magazine, and time and shots go on. */
	public Fighter as(String hero) {
		var f = new Fighter(hero, seed);
		f.now = now;
		f.before = before;
		f.shots = shots;
		return f;
	}

	public int seed() {
		return seed;
	}

	/** Makes one step of the fighting and then of the moving. With no fighter, only of the moving. */
	public static void step(Fighter fighter, HeroMove hero, Press press, Solids solids, Near near) {
		if (fighter == null) hero.step(STEP, HeroMove.keys(press.yaw(), press.pressed()), solids);
		else fighter.step(hero, press, solids, near);
	}

	private void step(HeroMove h, Press press, Solids solids, Near near) {
		happened = 0;
		now++;
		double t = time();
		on.removeIf(e -> e.until <= t);
		boolean helpless = helpless();
		int keys = h.held || helpless ? 0 : press.pressed(), pressed = keys & ~before;
		before = press.pressed();

		if (helpless) {
			burst = 0;
			if (melee != Melee.NONE) endMelee(h);
		}
		if ((pressed & Press.MELEE) != 0) wanted = t;
		melee(h, keys, press, near, t);
		if ((pressed & Press.PARRY) != 0 && melee == Melee.NONE && t >= nextParry && !busy(h)) {
			parried = t;
			nextParry = t + PARRY_AGAIN;
			happened |= PARRIES;
		}
		cast(h, press, pressed, t);
		gun(h, keys, pressed, t);

		h.pace = 1 + boost(Boost.SPEED);
		h.sprints = t - lastShot >= NO_SPRINT && melee == Melee.NONE && !parrying();
		h.fall = 1;
		h.airSlow = 0;
		if (t - lastShot < SHOT_SLOWS) h.pace *= SHOT_SLOW;
		if (parrying()) h.pace *= PARRY_PACE;
		if (melee == Melee.WIND_UP) {
			h.fall = WIND_UP_FALL;
			h.airSlow = WIND_UP_DRAG;
			if (t - began >= WIND_UP_SLOWS) h.pace = 0;
		} else if (melee == Melee.REST || melee == Melee.STRIKE) {
			h.pace *= heavy ? HEAVY_PACE : LIGHT_PACE;
			h.fall = heavy ? 0 : LIGHT_FALL;
		}
		for (var e : on) if (e.effect == Effect.SLOW) h.pace *= 1 - e.amount;
		if (has(Effect.LIFTED)) h.fall = 0;
		for (int i = 0; i < 4; i++) if (casting(i)) skills[i].step(this, h, press, t - cast[i]);
		h.step(STEP, HeroMove.keys(press.yaw(), helpless ? 0 : press.pressed()), solids);
	}

	/** Seconds since it began; everything here goes by it. */
	public double time() {
		return now * STEP;
	}

	private boolean helpless() {
		return has(Effect.STUN) || has(Effect.LIFTED);
	}

	/** Nothing else can begin now. */
	private boolean busy(HeroMove h) {
		return helpless() || h.held || h.mode == HeroMove.Mode.CLIMB || h.mode == HeroMove.Mode.LUNGE || time() - parried < PARRY_MISSED && parryWon < parried;
	}

	// ---- the gun -----------------------------------------------------------------------------

	private void gun(HeroMove h, int keys, int pressed, double t) {
		var gun = arms.gun();
		spread = Math.max(0, spread - gun.spreadDecay() * STEP);
		boolean fire = (keys & Press.FIRE) != 0;
		if (reloading) {
			// Melee only holds it up.
			if (melee == Melee.NONE && !helpless()) loaded += STEP * (1 + boost(Boost.RELOAD));
			if (gun.single()) {
				for (; reloading && loaded >= gun.reload(); loaded -= gun.reload()) {
					ammo++;
					if (ammo >= magazine()) reloaded();
				}
				if (fire && ammo > 0) reloading = false;
			} else if (loaded >= gun.reload()) {
				ammo = magazine();
				reloaded();
			}
		}
		if (melee != Melee.NONE || busy(h) || h.mode == HeroMove.Mode.DASH || h.mode == HeroMove.Mode.AIR_DASH) {
			burst = 0;
			return;
		}
		if (!reloading && (ammo <= 0 || (pressed & Press.RELOAD) != 0 && ammo < magazine())) {
			reloading = true;
			burst = 0;
			loaded = gun.single() ? gun.reload() - gun.firstShell() : 0;
			happened |= RELOADS;
		}
		if (reloading || !fire && burst == 0 || t < nextShot) return;
		if (burst == 0) burst = gun.burst();
		burst--;
		// Shot after shot, the time between them is kept on average, though each has to wait for a step.
		double from = t - nextShot < STEP ? nextShot : t;
		nextShot = from + (burst > 0 ? gun.burstGap() : gun.cycle()) / (1 + boost(Boost.FIRE_RATE));
		lastShot = t;
		shotSpread = gun.spread() + spread;
		spread = Math.min(gun.spreadMost(), spread + gun.spreadShot());
		shots++;
		// A slide shoots for nothing.
		if (h.mode != HeroMove.Mode.SLIDE) ammo--;
		if (ammo == 0) burst = 0;
		happened |= FIRED;
	}

	private void reloaded() {
		reloading = false;
		happened |= RELOADED;
	}

	public int ammo() {
		return ammo;
	}

	public int magazine() {
		return (int) Math.round(arms.gun().magazine() * (1 + boost(Boost.MAGAZINE)));
	}

	/** How far through reloading, 0 to 1; -1 if not. */
	public double reload() {
		if (!reloading) return -1;
		var gun = arms.gun();
		return Math.clamp(loaded / gun.reload(), 0, 1);
	}

	// ---- melee -------------------------------------------------------------------------------

	private void melee(HeroMove h, int keys, Press press, Near near, double t) {
		boolean held = (keys & Press.MELEE) != 0;
		switch (melee) {
			case NONE -> {
				if (!held && t - wanted > WANTED || t < nextMelee || busy(h) || h.mode == HeroMove.Mode.DASH || h.mode == HeroMove.Mode.AIR_DASH) return;
				melee = Melee.WIND_UP;
				wanted = LONG_AGO;
				began = t;
				heavy = false;
				burst = 0;
				happened |= WINDS_UP;
			}
			case WIND_UP -> {
				if (h.mode == HeroMove.Mode.CLIMB) endMelee(h);
				else if (!held) {
					melee = Melee.STRIKE;
					nextMelee = began + LIGHT_AGAIN;
					happened |= SWUNG;
				} else if (t - began >= WIND_UP) {
					melee = Melee.LUNGE;
					heavy = true;
					began = t;
					nextMelee = t + HEAVY_AGAIN;
					lunge = h.mode == HeroMove.Mode.SLIDE ? 2 : h.grounded ? 0 : 1;
					double a = StrictMath.toRadians(press.yaw()), p = lunge == 1 ? StrictMath.toRadians(press.aimPitch()) : 0;
					lungeX = -StrictMath.sin(a) * StrictMath.cos(p);
					lungeY = -StrictMath.sin(p);
					lungeZ = StrictMath.cos(a) * StrictMath.cos(p);
					happened |= LUNGED;
					lunge(h, near, t);
				}
			}
			case LUNGE -> lunge(h, near, t);
			case STRIKE -> {
				melee = Melee.REST;
				began = t;
				happened |= heavy ? HITS_HEAVY : HITS_LIGHT;
			}
			case REST -> {
				if (t - began >= (heavy ? HEAVY_REST : LIGHT_REST)) melee = Melee.NONE;
			}
		}
	}

	private void lunge(HeroMove h, Near near, double t) {
		double[] curve = lunge == 0 ? LUNGE : lunge == 1 ? AIR_LUNGE : SLIDE_LUNGE;
		double since = t - began;
		if (since >= curve[4] || since > 0 && h.mode != HeroMove.Mode.LUNGE || near.anyone(h, lungeX, lungeZ)) {
			melee = Melee.STRIKE;
			if (h.mode == HeroMove.Mode.LUNGE) h.mode = HeroMove.Mode.MOVE;
			h.vx = h.vy = h.vz = 0;
			return;
		}
		int i = since < curve[2] ? 0 : 2;
		double speed = curve[i + 1] + (curve[i + 3] - curve[i + 1]) * (since - curve[i]) / (curve[i + 2] - curve[i]);
		h.mode = HeroMove.Mode.LUNGE;
		h.vx = lungeX * speed;
		h.vy = lungeY * speed;
		h.vz = lungeZ * speed;
	}

	private void endMelee(HeroMove h) {
		if (melee == Melee.LUNGE && h.mode == HeroMove.Mode.LUNGE) h.mode = HeroMove.Mode.MOVE;
		melee = Melee.NONE;
	}

	/** The server's: the heavy melee hit someone, so the next comes sooner. */
	public void hit() {
		nextMelee = Math.min(nextMelee, nextMelee - HEAVY_AGAIN + HEAVY_HIT_AGAIN);
	}

	// ---- the parry ---------------------------------------------------------------------------

	public boolean parrying() {
		return time() - parried < PARRY && parryWon < parried;
	}

	/** The server's: it caught someone. It can be done again at once. */
	public void parryWon() {
		parryWon = time();
		nextParry = LONG_AGO;
	}

	/** Seconds until it can be done again, 0 if it can. */
	public double parryIn() {
		return Math.max(0, nextParry - time());
	}

	// ---- abilities ---------------------------------------------------------------------------

	private void cast(HeroMove h, Press press, int pressed, double t) {
		for (int i = 0; i < 4; i++) {
			if ((pressed & Press.ABILITY << i) == 0 || skills[i] == null || t < ready[i] || busy(h) || has(Effect.SILENCE)) continue;
			ready[i] = t + skills[i].cooldown() / (1 + boost(Boost.COOLDOWN));
			cast[i] = t;
			if (melee == Melee.WIND_UP) endMelee(h);
			happened |= CAST << i;
		}
	}

	/** Whether it's still going on. */
	public boolean casting(int slot) {
		return skills[slot] != null && time() - cast[slot] <= skills[slot].lasts();
	}

	/** Seconds until it can be cast, 0 if it can. */
	public double castIn(int slot) {
		return Math.max(0, ready[slot] - time());
	}

	// ---- what's been put on them -------------------------------------------------------------

	public void put(Effect effect, double amount, double seconds) {
		if (!(seconds > 0) || Double.isNaN(amount)) return;
		on.add(new On(effect, Math.clamp(amount, 0, 1), time() + seconds));
		if (on.size() > MOST_EFFECTS) on.remove(on.stream().min(java.util.Comparator.comparingDouble(On::until)).orElseThrow());
	}

	public void take(Effect effect) {
		on.removeIf(e -> e.effect == effect);
	}

	public boolean has(Effect effect) {
		for (var e : on) if (e.effect == effect) return true;
		return false;
	}

	/** The amounts of all of one kind together: 0 for none, 1 for everything. */
	public double amount(Effect effect) {
		double left = 1;
		for (var e : on) if (e.effect == effect) left *= 1 - e.amount;
		return 1 - left;
	}

	public List<On> effects() {
		return List.copyOf(on);
	}

	public double boost(Boost b) {
		return boosts[b.ordinal()];
	}

	public void boost(Boost b, double share) {
		boosts[b.ordinal()] = Math.max(-0.9, share);
		if (b == Boost.MAGAZINE) ammo = Math.min(ammo, magazine());
	}

	public int doing() {
		return (time() - lastShot < SHOT_SLOWS ? SHOOTING : 0) | (reloading ? RELOADING : 0) | (melee == Melee.WIND_UP ? WINDING_UP : 0) | (parrying() ? PARRYING : 0) | (has(Effect.STUN) ? STUNNED : 0)
			| (has(Effect.INVISIBLE) ? HIDDEN : 0) | (has(Effect.LIFTED) ? HELD_UP : 0);
	}

	/** Back to how a life begins: a full magazine, nothing put on them, everything ready. */
	public void fresh() {
		ammo = magazine();
		reloading = false;
		burst = 0;
		melee = Melee.NONE;
		nextShot = lastShot = wanted = nextMelee = parried = nextParry = parryWon = LONG_AGO;
		java.util.Arrays.fill(ready, LONG_AGO);
		java.util.Arrays.fill(cast, LONG_AGO);
		on.clear();
	}

	// ---- as numbers --------------------------------------------------------------------------

	/** Everything about it that changes. */
	public double[] state() {
		double[] s = new double[36 + boosts.length + on.size() * 3];
		int i = 0;
		for (double d : new double[] {now, before, shots, shotSpread, spread, nextShot, lastShot, ammo, burst, reloading ? 1 : 0, loaded, melee.ordinal(), heavy ? 1 : 0, lunge, began, wanted, nextMelee,
			lungeX, lungeY, lungeZ, parried, nextParry, parryWon}) s[i++] = d;
		for (double d : ready) s[i++] = d;
		for (double d : cast) s[i++] = d;
		for (double d : boosts) s[i++] = d;
		s[i++] = on.size();
		for (var e : on) {
			s[i++] = e.effect.ordinal();
			s[i++] = e.amount;
			s[i++] = e.until;
		}
		return java.util.Arrays.copyOf(s, i);
	}

	public void state(double[] s) {
		int i = 0;
		now = (int) s[i++];
		before = (int) s[i++];
		shots = (int) s[i++];
		shotSpread = s[i++];
		spread = s[i++];
		nextShot = s[i++];
		lastShot = s[i++];
		ammo = (int) s[i++];
		burst = (int) s[i++];
		reloading = s[i++] != 0;
		loaded = s[i++];
		melee = Melee.values()[(int) s[i++]];
		heavy = s[i++] != 0;
		lunge = (int) s[i++];
		began = s[i++];
		wanted = s[i++];
		nextMelee = s[i++];
		lungeX = s[i++];
		lungeY = s[i++];
		lungeZ = s[i++];
		parried = s[i++];
		nextParry = s[i++];
		parryWon = s[i++];
		for (int k = 0; k < 4; k++) ready[k] = s[i++];
		for (int k = 0; k < 4; k++) cast[k] = s[i++];
		for (int k = 0; k < boosts.length; k++) boosts[k] = s[i++];
		int n = (int) s[i++];
		on = new ArrayList<>();
		for (int k = 0; k < n; k++) on.add(new On(Effect.values()[(int) s[i++]], s[i++], s[i++]));
	}
}
