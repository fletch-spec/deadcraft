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
	/** What happened in the last step, as bits of {@link #happened}. */
	public static final int FIRED = 1, RELOADS = 2, RELOADED = 4, SWUNG = 8, WINDS_UP = 16, LUNGED = 32, HITS_LIGHT = 64, HITS_HEAVY = 128, PARRIES = 256;
	/** The same, of abilities: one begins, takes effect, and is over. Each is the first ability's; the others' are the three above it. */
	public static final int CAST = 1 << 9, BEGAN = 1 << 13, ENDED = 1 << 17;
	/** What they're doing, for {@link #doing}. CASTING: an ability goes on, from its beginning; the first one's, as above. */
	public static final int SHOOTING = 1, RELOADING = 2, WINDING_UP = 4, PARRYING = 8, STUNNED = 16, HIDDEN = 32, HELD_UP = 64, CASTING = 128, ASLEEP = 1 << 11;

	private static final double STEP = HeroMove.STEP, LONG_AGO = -99;
	/** What someone {@link Effect#LADEN} can't do. */
	private static final int LADEN_KEYS = Press.FIRE | Press.RELOAD | Press.MELEE | Press.ABILITY * 15 | HeroMove.DASH_PRESSED;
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

	/** How much an ability can remember by itself, numbers. */
	public static final int MEMORY = 4;

	/** One ability's. */
	private static final class Slot {
		/** When it was pressed and hasn't taken effect yet, when it last did, until when it goes on, when the next charge is back, and when it can be cast again. */
		double began = LONG_AGO, cast = LONG_AGO, until = LONG_AGO, next = LONG_AGO, gap = LONG_AGO;
		/** Charges not back yet. */
		int spent;
		final double[] memory = new double[MEMORY];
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
	/** What's solid, while a step is being made: for abilities that look where they'll get to. Null otherwise. */
	public Solids solids;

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
	private final Slot[] slots = {new Slot(), new Slot(), new Slot(), new Slot()};
	/** The ability being aimed, or -1. */
	private int aiming = -1;
	/** Where they aimed the last time that counted, degrees. */
	private float aimYaw, aimPitch;
	private int level = 1;
	private final int[] order;
	private final double[] boosts = new double[Boost.values().length];
	private List<On> on = new ArrayList<>();

	/** {@code seed}: makes the strays of one player's shots, the same on both sides. */
	public Fighter(String hero, int seed) {
		arms = Arms.of(hero);
		this.seed = seed;
		skills = Skill.of(hero).clone();
		order = Skill.order(hero);
		ammo = arms.gun().magazine();
	}

	/** Whatever it's doing is over at once, and the hero's feet are its own again. */
	public void stop(HeroMove h) {
		for (int i = 0; i < 4; i++) {
			slots[i].began = LONG_AGO;
			end(i, h);
		}
		endMelee(h);
		if (h.mode == HeroMove.Mode.LUNGE) h.mode = HeroMove.Mode.MOVE;
	}

	/** As another hero, in the middle of it all: a full magazine, and time and shots go on. */
	public Fighter as(String hero) {
		var f = new Fighter(hero, seed);
		f.now = now;
		f.before = before;
		f.shots = shots;
		f.level = level;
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
		this.solids = solids;
		// Without a key that aims, both sides go by the last time there was one.
		if (press.aimed()) {
			aimYaw = press.aimYaw();
			aimPitch = press.aimPitch();
		} else press = new Press(press.yaw(), press.pressed(), aimYaw, aimPitch);
		double t = time();
		on.removeIf(e -> e.until <= t);
		boolean helpless = helpless();
		boolean laden = has(Effect.LADEN);
		int free = laden ? press.pressed() & ~LADEN_KEYS : press.pressed();
		int keys = h.held || helpless ? 0 : free, pressed = keys & ~before;
		before = press.pressed();

		if (helpless || laden) {
			burst = 0;
			if (melee != Melee.NONE) endMelee(h);
			aiming = -1;
			for (var s : slots) s.began = LONG_AGO;
			for (int i = 0; i < 4; i++) if (skills[i] != null && (skills[i].hands() || laden && skills[i].rushes())) end(i, h);
		}
		if ((pressed & Press.MELEE) != 0) wanted = t;
		melee(h, keys, press, near, t);
		if ((pressed & Press.PARRY) != 0 && melee == Melee.NONE && t >= nextParry && !busy(h)) {
			parried = t;
			nextParry = t + PARRY_AGAIN;
			happened |= PARRIES;
		}
		cast(h, press, keys, pressed, t);
		gun(h, keys, pressed, t);

		h.sprints = t - lastShot >= NO_SPRINT && melee == Melee.NONE && !parrying();
		h.pace = Math.max(0.3, 1 + boost(Boost.SPEED) + (sum(Effect.HASTE) + (boost(Boost.MOVE) + (h.sprints ? boost(Boost.SPRINT) : 0)) * Num.METRE) / h.top());
		h.moreStamina = boost(Boost.STAMINA);
		h.staminaPace = Math.max(0.1, 1 + boost(Boost.STAMINA_REGEN));
		h.dashes = 1 - amount(Effect.SHORT_DASH);
		h.fall = 1;
		h.airSlow = 0;
		h.carried = false;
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
		for (int i = 0; i < 4; i++) {
			if (slots[i].began > LONG_AGO) {
				h.pace *= skills[i].pace(this);
				skills[i].before(this, h, press, t - slots[i].began);
			}
			if (casting(i)) skills[i].step(this, h, press, t - slots[i].cast);
		}
		h.step(STEP, HeroMove.keys(press.yaw(), helpless ? 0 : free), solids);
		for (int i = 0; i < 4; i++) if (casting(i)) skills[i].moved(this, h, press, t - slots[i].cast);
		this.solids = null;
	}

	/** Seconds since it began; everything here goes by it. */
	public double time() {
		return now * STEP;
	}

	/** Can do nothing but look. */
	public boolean helpless() {
		return has(Effect.STUN) || has(Effect.SLEEP) || has(Effect.LIFTED);
	}

	/** Nothing else can begin now. */
	private boolean busy(HeroMove h) {
		for (int i = 0; i < 4; i++) if (slots[i].began > LONG_AGO || skills[i] != null && skills[i].hands() && casting(i)) return true;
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
		nextShot = from + (burst > 0 ? gun.burstGap() : gun.cycle()) / (1 + boost(Boost.FIRE_RATE) + sum(Effect.FRENZY));
		lastShot = t;
		shotSpread = gun.spread() + spread;
		spread = Math.min(gun.spreadMost(), spread + gun.spreadShot());
		shots++;
		// A slide shoots for nothing.
		if (h.mode != HeroMove.Mode.SLIDE && !has(Effect.ENDLESS)) ammo--;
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
				if (!held && t - wanted > WANTED || t < nextMelee || busy(h) || !punches() || h.mode == HeroMove.Mode.DASH || h.mode == HeroMove.Mode.AIR_DASH) return;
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

	private boolean punches() {
		for (int i = 0; i < 4; i++) if (casting(i) && !skills[i].punches()) return false;
		return true;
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

	private void cast(HeroMove h, Press press, int keys, int pressed, double t) {
		for (int i = 0; i < 4; i++) {
			var skill = skills[i];
			var s = slots[i];
			if (skill == null) continue;
			for (int most = charges(i); s.spent > 0 && t >= s.next; s.next += cooldown(i)) s.spent = Math.min(most, s.spent) - 1;
			if (s.until > LONG_AGO && t > s.until) end(i, h);
			if (s.began > LONG_AGO && t - s.began >= skill.delay(this)) takeEffect(i, h, press, t);
			boolean now = (pressed & Press.ABILITY << i) != 0, held = (keys & Press.ABILITY << i) != 0;
			if (now && s.until > LONG_AGO) {
				skill.again(this, h, press);
				continue;
			}
			if (aiming == i ? held : !now || skill.passive() || !ready(i) || busy(h) || has(Effect.SILENCE) || !skill.can(this, h)) continue;
			if (now && skill.aims()) {
				aiming = i;
				continue;
			}
			if (aiming == i && (busy(h) || has(Effect.SILENCE) || !skill.can(this, h))) {
				aiming = -1;
				continue;
			}
			aiming = -1;
			if (melee == Melee.WIND_UP) endMelee(h);
			burst = 0;
			s.began = t;
			happened |= BEGAN << i;
			if (skill.delay(this) <= 0) takeEffect(i, h, press, t);
		}
	}

	private void takeEffect(int i, HeroMove h, Press press, double t) {
		var skill = skills[i];
		var s = slots[i];
		s.began = LONG_AGO;
		if (s.spent == 0) s.next = t + cooldown(i);
		s.spent++;
		s.gap = t + skill.gap(this);
		s.cast = t;
		if (!skill.keeps()) java.util.Arrays.fill(s.memory, 0);
		double lasts = skill.lasts(this);
		s.until = lasts > 0 ? t + lasts : LONG_AGO;
		happened |= CAST << i;
		skill.cast(this, h, press);
	}

	private boolean ready(int slot) {
		return tier(slot) >= 0 && slots[slot].spent < charges(slot) && time() >= slots[slot].gap;
	}

	private double cooldown(int slot) {
		return skills[slot].cooldown(this) / (1 + boost(Boost.COOLDOWN));
	}

	/** Ends an ability that goes on. */
	public void end(int slot, HeroMove h) {
		if (slots[slot].until <= LONG_AGO) return;
		slots[slot].until = LONG_AGO;
		happened |= ENDED << slot;
		skills[slot].over(this, h);
	}

	/** Whether it has taken effect and still goes on. */
	public boolean casting(int slot) {
		return skills[slot] != null && slots[slot].until > LONG_AGO;
	}

	/** Whether it has begun and not taken effect yet. */
	public boolean beginning(int slot) {
		return slots[slot].began > LONG_AGO;
	}

	/** The keys, as {@link Press}'s, that have to be held on for them: of abilities that aren't done with aiming yet. Without one it isn't said where they aim. */
	public int aimedBy() {
		int keys = 0;
		for (int i = 0; i < 4; i++) if (beginning(i) || casting(i) && skills[i].follows()) keys |= Press.ABILITY << i;
		return keys;
	}

	/** The ability being aimed, or -1. */
	public int aiming() {
		return aiming;
	}

	/** What's left of one that goes on, seconds. */
	public double left(int slot) {
		return casting(slot) ? slots[slot].until - time() : 0;
	}

	/** Goes on until then, seconds from now. */
	public void until(int slot, double seconds) {
		if (casting(slot)) slots[slot].until = time() + seconds;
	}

	/** An ability's own numbers, all 0 when it takes effect unless it {@link Skill#keeps} them. */
	public double[] memory(int slot) {
		return slots[slot].memory;
	}

	/** Seconds until it can be cast, 0 if it can. */
	public double castIn(int slot) {
		if (skills[slot] == null || tier(slot) < 0) return 0;
		var s = slots[slot];
		return Math.max(0, (s.spent < charges(slot) ? s.gap : Math.max(s.next, s.gap)) - time());
	}

	/** Seconds {@link #castIn} counts down from. */
	public double castAgain(int slot) {
		return slots[slot].spent < charges(slot) ? skills[slot].gap(this) : cooldown(slot);
	}

	/** Charges there are, and those left now. */
	public int charges(int slot) {
		return Math.max(1, skills[slot].charges(this));
	}

	public int chargesLeft(int slot) {
		return Math.max(0, charges(slot) - slots[slot].spent);
	}

	/** Gives back a charge, or more. */
	public void recharge(int slot, int by) {
		slots[slot].spent = Math.max(0, slots[slot].spent - by);
	}

	/** Everything can be cast again at once. */
	public void ready() {
		for (var s : slots) {
			s.spent = 0;
			s.gap = LONG_AGO;
		}
	}

	// ---- levels ------------------------------------------------------------------------------

	public int level() {
		return level;
	}

	public void level(int to) {
		level = Math.clamp(to, 1, Arms.LEVEL_MOST);
	}

	/** How many of its upgrades an ability has; -1 if it isn't there yet. */
	public int tier(int slot) {
		int tier = -1;
		for (int i = 0; i < level && i < order.length; i++) if (order[i] == slot) tier++;
		return tier;
	}

	/** The level at which an ability is there with that many upgrades. */
	public int levelFor(int slot, int tier) {
		for (int i = 0; i < order.length; i++) if (order[i] == slot && tier-- == 0) return i + 1;
		return -1;
	}

	/** Which ability a level brings or betters; -1 past the last. */
	public int brings(int level) {
		return level < 1 || level > order.length ? -1 : order[level - 1];
	}

	/** What makes abilities do more. */
	public double spirit() {
		return arms.spirit() * (level - 1) + boost(Boost.SPIRIT);
	}

	// ---- what's been put on them -------------------------------------------------------------

	public void put(Effect effect, double amount, double seconds) {
		if (!(seconds > 0) || Double.isNaN(amount)) return;
		if (has(Effect.UNSTOPPABLE) && (effect == Effect.SLOW || effect == Effect.SHORT_DASH || effect == Effect.SILENCE || stops(effect))) return;
		on.add(new On(effect, effect.plain() ? Math.max(0, amount) : Math.clamp(amount, 0, 1), time() + seconds * (effect.good ? 1 : 1 - Math.clamp(boost(Boost.STEADY), 0, 0.9))));
		if (on.size() > MOST_EFFECTS) on.remove(on.stream().min(java.util.Comparator.comparingDouble(On::until)).orElseThrow());
	}

	/** Whether it leaves them helpless. */
	private static boolean stops(Effect e) {
		return e == Effect.STUN || e == Effect.SLEEP || e == Effect.LIFTED;
	}

	/** Takes everything bad off them. */
	public void cleanse() {
		on.removeIf(e -> !e.effect.good);
	}

	/** The amounts of all of one kind added up. */
	public double sum(Effect effect) {
		double sum = 0;
		for (var e : on) if (e.effect == effect) sum += e.amount;
		return sum;
	}

	/** Seconds the longest of one kind still has. */
	public double left(Effect effect) {
		double left = 0;
		for (var e : on) if (e.effect == effect) left = Math.max(left, e.until - time());
		return left;
	}

	public void take(Effect effect) {
		on.removeIf(e -> e.effect == effect);
	}

	/** Only those of that strength: something else may have given the others. */
	public void take(Effect effect, double amount) {
		on.removeIf(e -> e.effect == effect && Math.abs(e.amount - amount) < 1e-3);
	}

	/** Only that one. */
	public void take(On one) {
		on.remove(one);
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

	/** From items and from their abilities. */
	public double boost(Boost b) {
		double more = boosts[b.ordinal()];
		for (int i = 0; i < 4; i++) if (skills[i] != null && tier(i) >= 0) more += skills[i].boost(this, b);
		return b == Boost.MORE_REGEN ? more + sum(Effect.MENDING) : b == Boost.COOLDOWN ? more + sum(Effect.READY) : more;
	}

	/** What items add. */
	public void boost(Boost b, double share) {
		// Shares never take all of it; plain amounts are what they are.
		boosts[b.ordinal()] = b.plain() ? share : Math.max(-0.9, share);
		if (b == Boost.MAGAZINE) ammo = Math.min(ammo, magazine());
	}

	public int doing() {
		int casting = 0;
		for (int i = 0; i < 4; i++) if (casting(i) || beginning(i)) casting |= CASTING << i;
		return casting | (time() - lastShot < SHOT_SLOWS ? SHOOTING : 0) | (reloading ? RELOADING : 0) | (melee == Melee.WIND_UP ? WINDING_UP : 0) | (parrying() ? PARRYING : 0) | (has(Effect.STUN) ? STUNNED : 0)
			| (has(Effect.INVISIBLE) ? HIDDEN : 0) | (has(Effect.LIFTED) ? HELD_UP : 0) | (has(Effect.SLEEP) ? ASLEEP : 0);
	}

	/** Back to how a life begins: a full magazine, nothing put on them, everything ready. */
	public void fresh() {
		ammo = magazine();
		reloading = false;
		burst = 0;
		melee = Melee.NONE;
		nextShot = lastShot = wanted = nextMelee = parried = nextParry = parryWon = LONG_AGO;
		aiming = -1;
		for (int i = 0; i < 4; i++) slots[i] = new Slot();
		on.clear();
	}

	// ---- as numbers --------------------------------------------------------------------------

	/** Everything about it that changes. */
	public double[] state() {
		double[] s = new double[40 + 4 * (6 + MEMORY) + boosts.length + on.size() * 3];
		int i = 0;
		for (double d : new double[] {now, before, shots, shotSpread, spread, nextShot, lastShot, ammo, burst, reloading ? 1 : 0, loaded, melee.ordinal(), heavy ? 1 : 0, lunge, began, wanted, nextMelee,
			lungeX, lungeY, lungeZ, parried, nextParry, parryWon, level, aiming, aimYaw, aimPitch}) s[i++] = d;
		for (var slot : slots) {
			for (double d : new double[] {slot.began, slot.cast, slot.until, slot.next, slot.gap, slot.spent}) s[i++] = d;
			for (double d : slot.memory) s[i++] = d;
		}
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
		level = (int) s[i++];
		aiming = (int) s[i++];
		aimYaw = (float) s[i++];
		aimPitch = (float) s[i++];
		for (var slot : slots) {
			slot.began = s[i++];
			slot.cast = s[i++];
			slot.until = s[i++];
			slot.next = s[i++];
			slot.gap = s[i++];
			slot.spent = (int) s[i++];
			for (int k = 0; k < MEMORY; k++) slot.memory[k] = s[i++];
		}
		for (int k = 0; k < boosts.length; k++) boosts[k] = s[i++];
		int n = (int) s[i++];
		on = new ArrayList<>();
		for (int k = 0; k < n; k++) on.add(new On(Effect.values()[(int) s[i++]], s[i++], s[i++]));
	}
}
