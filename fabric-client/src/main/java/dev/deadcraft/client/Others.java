package dev.deadcraft.client;

import dev.deadcraft.client.hero.HeroAnimator;
import dev.deadcraft.client.hero.PlayerHeroes;
import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Shots;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.net.Payloads.Sight;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Other players who move as heroes, shown where the server says they were: every frame, with what they do and its sounds. */
public final class Others {
	private static final double B = 64;
	/** No news of someone for this long, seconds: they're gone. */
	private static final double GONE = 10;
	/** A move that nobody was there to draw is dropped after this long, seconds. */
	private static final double MISSED = 0.2;

	private record Started(Sight sight, double at) {}

	private static final class Other {
		final int session;
		final Playback playback = new Playback();
		final MoveSounds sounds = new MoveSounds();
		final List<Started> started = new ArrayList<>();
		int happened;
		boolean shown;
		double heard, lastShot = -99;

		Other(int session) {
			this.session = session;
		}
	}

	private static final Map<Integer, Other> others = new HashMap<>();
	private static double before;

	private Others() {}

	private static double now() {
		return System.nanoTime() / 1e9;
	}

	static void seen(Payloads.Seen seen) {
		var o = others.get(seen.entity());
		if (o != null && (seen.sights().isEmpty() || o.session != seen.session())) {
			o.sounds.stop();
			others.remove(seen.entity());
			o = null;
		}
		if (seen.sights().isEmpty()) return;
		if (o == null) others.put(seen.entity(), o = new Other(seen.session()));
		o.heard = now();
		o.playback.add(seen.sights(), o.heard);
	}

	static void clear() {
		others.values().forEach(o -> o.sounds.stop());
		others.clear();
	}

	/** At the start of every frame. */
	public static void beginFrame(Minecraft mc) {
		if (others.isEmpty()) return;
		double now = now(), dt = Math.clamp(now - before, 0, 0.1);
		before = now;
		if (mc.level == null) return;
		others.values().removeIf(o -> {
			boolean gone = now - o.heard > GONE;
			if (gone) o.sounds.stop();
			return gone;
		});
		others.forEach((id, o) -> {
			o.happened = 0;
			o.shown = o.playback.frame(now, sight -> {
				o.happened |= sight.happened();
				if (sight.happened() != 0 || sight.act().happened() != 0) o.started.add(new Started(sight, now));
				if (sight.act().happened() != 0 && mc.level.getEntity(id) instanceof Player p) {
					o.sounds.of(PlayerHeroes.heroOf(p.getUUID()), PlayerHeroes.playing(p.getUUID()), p.position());
					Fights.theirs(id, PlayerHeroes.heroOf(p.getUUID()), sight, o.session, o.sounds, now - o.lastShot > 0.5);
					if ((sight.act().happened() & Fighter.FIRED) != 0) o.lastShot = now;
				}
			});
			o.started.removeIf(s -> now - s.at > MISSED);
			if (!o.shown || !(mc.level.getEntity(id) instanceof Player p) || p == mc.player) return;
			place(p, o);
			sounds(mc, p, o, dt);
		});
	}

	/** After Minecraft has moved them its own way. */
	static void tick(Minecraft mc) {
		if (mc.level == null) return;
		others.forEach((id, o) -> {
			if (!o.shown || !(mc.level.getEntity(id) instanceof Player p) || p == mc.player) return;
			place(p, o);
			p.walkAnimation.update((float) Math.min(Math.hypot(o.playback.vx, o.playback.vz) / B / 20 * 4, 1), 0.4f, 1);
		});
	}

	private static void place(Player p, Other o) {
		var at = o.playback;
		double x = at.x / B, y = at.y / B, z = at.z / B;
		p.setPos(x, y, z);
		p.xo = p.xOld = x;
		p.yo = p.yOld = y;
		p.zo = p.zOld = z;
		p.setDeltaMovement(Vec3.ZERO);
		p.setOnGround(at.now().grounded());
		p.setYRot(at.yaw);
		p.setXRot(at.pitch);
		p.yRotO = p.yHeadRot = p.yHeadRotO = p.yBodyRot = p.yBodyRotO = at.yaw;
		p.xRotO = at.pitch;
	}

	private static void sounds(Minecraft mc, Player p, Other o, double dt) {
		var s = o.playback.now();
		var under = mc.level.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ()));
		o.sounds.of(PlayerHeroes.heroOf(p.getUUID()), PlayerHeroes.playing(p.getUUID()), p.position());
		o.sounds.frame(o.happened, mode(s), s.grounded(), s.crouched(), Math.hypot(o.playback.vx, o.playback.vz), under.isAir() ? null : under.getSoundType(), dt);
	}

	private static HeroMove.Mode mode(Sight s) {
		return HeroMove.Mode.values()[s.mode()];
	}

	/** How this player moves now, for whoever draws them; null if Minecraft moves them. */
	public static HeroAnimator.Input input(Player p) {
		var o = others.get(p.getId());
		if (o == null || !o.shown) return null;
		var at = o.playback;
		var s = at.now();
		double a = Math.toRadians(at.yaw);
		return MoveAnimation.input(MoveAnimation.input(at.vx / B, at.vy / B, at.vz / B, at.yaw, at.pitch, s.grounded(), s.crouched(), mode(s) == HeroMove.Mode.SLIDE,
			Follow.wallBeside(Minecraft.getInstance(), p, -Math.sin(a), Math.cos(a))), s.act().doing(), s.act().reload());
	}

	/** What they've begun since this was last asked. */
	public static void started(Player p, MoveAnimation.Ability to, Runnable shot) {
		var o = others.get(p.getId());
		if (o == null) return;
		double a = Math.toRadians(o.playback.yaw);
		for (var s : o.started) MoveAnimation.start(s.sight.happened(), s.sight.vx(), s.sight.vz(), Math.cos(s.sight.dash()), Math.sin(s.sight.dash()), s.sight.climb(), -Math.sin(a), Math.cos(a), to);
		for (var s : o.started) Fights.animate(PlayerHeroes.heroOf(p.getUUID()), s.sight.act().happened(), name -> to.play(name, null, Double.NaN), shot);
		o.started.clear();
	}

	/** Where someone else is shown, for hitting them; which of their steps that is; and how fast they rise. */
	record Shown(int entity, Shots.Body body, Arms arms, double step, double vy) {
		/** Where they are at a step close to that one. */
		Shots.Body at(double other) {
			return Double.isNaN(other) ? body : body.later((other - step) * HeroMove.STEP, vy);
		}
	}

	static List<Shown> bodies() {
		var mc = Minecraft.getInstance();
		if (others.isEmpty() || mc.level == null) return List.of();
		var bodies = new ArrayList<Shown>();
		others.forEach((id, o) -> {
			if (!o.shown || !(mc.level.getEntity(id) instanceof Player p) || p == mc.player || p.isSpectator()) return;
			var at = o.playback;
			var s = at.now();
			String hero = PlayerHeroes.heroOf(p.getUUID());
			bodies.add(new Shown(id, new Shots.Body(at.x, at.y, at.z, at.vx, at.vz, at.yaw, s.crouched(), mode(s) == HeroMove.Mode.SLIDE), Arms.of(hero == null ? "" : hero), at.step(), s.grounded() ? 0 : at.vy));
		});
		return bodies;
	}

	static boolean shown(int entity) {
		var o = others.get(entity);
		return o != null && o.shown;
	}

	/** Which step of each of them the last frame showed. */
	static List<Payloads.Saw> saw() {
		var saw = new ArrayList<Payloads.Saw>();
		others.forEach((id, o) -> {
			if (o.shown) saw.add(new Payloads.Saw(id, o.session, (float) o.playback.step()));
		});
		return saw;
	}

	/** For the scripted runs: which of their own steps this player is shown at, or NaN. */
	static double step(int entity) {
		var o = others.get(entity);
		return o == null || !o.shown ? Double.NaN : o.playback.step();
	}

	static int session(int entity) {
		var o = others.get(entity);
		return o == null ? -1 : o.session;
	}

	static double spare(int entity) {
		var o = others.get(entity);
		return o == null ? Double.NaN : o.playback.spare();
	}
}
