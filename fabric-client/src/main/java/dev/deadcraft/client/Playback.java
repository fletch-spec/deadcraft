package dev.deadcraft.client;

import dev.deadcraft.move.HeroMove;
import dev.deadcraft.net.Payloads.Sight;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;

/**
 * Another player's movement as it's shown here: a little late, by as much as their news lately came late and unevenly, so there's
 * always the next place to go to. Times are that player's own steps. No Minecraft in here.
 */
final class Playback {
	/** How late news came is remembered this long, seconds. */
	private static final double REMEMBERED = 3;
	private static final double SPARE = 0.005;
	/** With no news, or none before they're somewhere else altogether: on at the last speed for this long, then still. */
	private static final double ON = 0.1;

	/** On the ground it goes on up or down as it lately did, over this many steps: stairs. By half a stair at most, units. */
	private static final int LATELY = 10;
	private static final double HALF_STAIR = 16;

	/** {@code need}: how far behind it had to be shown for this news to be there in time. */
	private record Late(double at, double need) {}

	private final ArrayDeque<Sight> next = new ArrayDeque<>();
	private final ArrayDeque<Late> late = new ArrayDeque<>();
	private final ArrayDeque<Sight> lately = new ArrayDeque<>();
	private Sight last, newest;
	private double behind = Double.NaN, before, time;

	/** Deadlock's units. */
	double x, y, z, vx, vy, vz;
	float yaw, pitch;

	void add(List<Sight> sights, double now) {
		if (sights.isEmpty()) return;
		if (newest != null) late.add(new Late(now, now - newest.step() * HeroMove.STEP));
		for (var s : sights) {
			if (newest != null && s.step() <= newest.step()) continue;
			next.add(s);
			newest = s;
		}
		// The first: as if the next will come just as late.
		if (late.isEmpty()) late.add(new Late(now, now - newest.step() * HeroMove.STEP + 0.05));
	}

	/** Moves on to {@code now}, seconds. {@code happened}: for each place passed. False before there's anything to show. */
	boolean frame(double now, Consumer<Sight> happened) {
		if (last == null && next.isEmpty()) return false;
		while (late.size() > 1 && late.peek().at < now - REMEMBERED) late.remove();
		double want = SPARE;
		boolean any = false;
		for (var l : late) {
			want = any ? Math.max(want, l.need + SPARE) : l.need + SPARE;
			any = true;
		}
		double dt = Math.clamp(now - before, 0, 0.1);
		before = now;
		if (Double.isNaN(behind)) behind = want;
		// It catches up and falls back too slowly to be seen, unless there's much to do.
		else if (behind < want) behind = Math.min(want, behind + dt * Math.max(0.1, (want - behind) * 4));
		else behind = Math.max(want, behind - dt * Math.max(0.05, (behind - want) * 0.5));
		time = Math.max(time, now - behind);
		if (last == null) {
			last = next.remove();
			time = Math.max(time, at(last));
			happened.accept(last);
		}
		while (!next.isEmpty() && at(next.peek()) <= time) {
			last = next.remove();
			happened.accept(last);
			if (!last.grounded() || last.placed()) lately.clear();
			lately.add(last);
			while (lately.peek().step() < last.step() - LATELY) lately.remove();
		}
		if (next.isEmpty() || next.peek().placed()) {
			double t = Math.min(ON, time - at(last));
			set(last, last.x() + last.vx() * t, last.y() + (last.grounded() ? stairs(t) : last.vy() * t), last.z() + last.vz() * t);
		} else between(last, next.peek());
		return true;
	}

	private double stairs(double t) {
		if (lately.size() < 2) return 0;
		var from = lately.peek();
		return Math.clamp((last.y() - from.y()) / (at(last) - at(from)) * t, -HALF_STAIR, HALF_STAIR);
	}

	private static double at(Sight s) {
		return s.step() * HeroMove.STEP;
	}

	private void set(Sight s, double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
		vx = s.vx();
		vy = s.vy();
		vz = s.vz();
		yaw = s.yaw();
		pitch = s.pitch();
	}

	/** A curve through both places that leaves and arrives at their speeds. */
	private void between(Sight a, Sight b) {
		double d = at(b) - at(a), t = Math.clamp((time - at(a)) / d, 0, 1);
		x = curve(a.x(), b.x(), a.vx() * d, b.vx() * d, t);
		y = curve(a.y(), b.y(), a.vy() * d, b.vy() * d, t);
		z = curve(a.z(), b.z(), a.vz() * d, b.vz() * d, t);
		vx = a.vx() + (b.vx() - a.vx()) * t;
		vy = a.vy() + (b.vy() - a.vy()) * t;
		vz = a.vz() + (b.vz() - a.vz()) * t;
		float turn = ((b.yaw() - a.yaw()) % 360 + 540) % 360 - 180;
		yaw = a.yaw() + turn * (float) t;
		pitch = a.pitch() + (b.pitch() - a.pitch()) * (float) t;
	}

	private static double curve(double a, double b, double from, double to, double t) {
		// Speeds that don't lead from one to the other: something happened in between, and straight there is safer.
		double way = b - a;
		if (Math.abs(from - way) > Math.abs(way) + 16 || Math.abs(to - way) > Math.abs(way) + 16) return a + way * t;
		double t2 = t * t, t3 = t2 * t;
		return a * (2 * t3 - 3 * t2 + 1) + from * (t3 - 2 * t2 + t) + b * (3 * t2 - 2 * t3) + to * (t3 - t2);
	}

	/** The place last passed: how they move there. */
	Sight now() {
		return last;
	}

	/** Which of that player's steps is shown, with fractions. */
	double step() {
		return time / HeroMove.STEP;
	}

	/** How far behind the news it's shown, seconds; for the log: only its changes mean anything. */
	double spare() {
		return newest == null ? 0 : newest.step() * HeroMove.STEP - time;
	}
}
