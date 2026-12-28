package dev.deadcraft.server;

import dev.deadcraft.server.match.Match;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.sounds.SoundEvents;

/**
 * A match's stages, one for each boss of the map: the first comes at minute 3, each of the others a minute after the one before has fallen,
 * always in the same order. When the last one has, the match hears of it ({@link Match#lastStageOver}).
 */
final class Stages {
	/** When the first one comes, and how long after a boss has fallen the next one does. */
	static final int FIRST = MapLife.minutes(3), BETWEEN = MapLife.minutes(1);

	private final MapLife life;
	private final List<Bosses.Boss> order;
	/** Which one is there, or comes next; as many as there are once all have fallen. */
	private int at;

	Stages(MapLife life, List<Bosses.Boss> bosses) {
		this.life = life;
		order = bosses.stream().sorted(Comparator.comparingInt(b -> Bosses.NAMES.indexOf(b.key))).toList();
		if (!order.isEmpty()) order.getFirst().from = FIRST;
	}

	/** After {@link Bosses#tick}. */
	void tick() {
		if (order.isEmpty()) return;
		if (at == order.size()) {
			life.runner.match().lastStageOver();
			return;
		}
		var boss = order.get(at);
		if (boss.fallen) {
			if (++at == order.size()) return;
			order.get(at).from = life.now + BETWEEN;
			soon(order.get(at));
		} else if (at == 0 && life.now == FIRST - BETWEEN) soon(boss);
		else if (at == order.size() - 1 && boss.out && life.now == boss.came && life.runner.match().rules().staged())
			life.runner.say(net.minecraft.network.chat.Component.literal("Once it has fallen nobody comes back any more, and the border closes on its square.").withStyle(ChatFormatting.RED));
	}

	private void soon(Bosses.Boss boss) {
		life.announce(boss.name + " comes in a minute.", ChatFormatting.DARK_PURPLE, SoundEvents.BELL_BLOCK, 0.5f);
	}

	int count() {
		return order.size();
	}

	/** The boss that's there now; null between two of them. */
	Bosses.Boss boss() {
		return at < order.size() && order.get(at).here() ? order.get(at) : null;
	}

	/** Ticks since the boss of that stage came, 0 for the first; -1 if it hasn't yet. */
	int since(int stage) {
		return stage < order.size() && order.get(stage).out ? life.now - order.get(stage).came : -1;
	}

	/** For the bar on top: which stage it is, or what comes when. */
	String says() {
		if (at == order.size()) return "";
		var boss = order.get(at);
		if (boss.out) return "Stage " + (at + 1) + " of " + order.size() + ": " + boss.the() + (boss.fading() ? ", losing its strength" : "");
		int left = Math.max(0, (boss.from - life.now + Match.SECOND - 1) / Match.SECOND);
		return String.format("%s in %d:%02d", boss.the(), left / 60, left % 60);
	}

	/** How much of that is left, 0 to 1: of the boss, or of the time until it comes. */
	double left() {
		if (at == order.size()) return 0;
		var boss = order.get(at);
		return Math.clamp(boss.out ? boss.left : (boss.from - life.now) / (double) (at == 0 ? FIRST : BETWEEN), 0, 1);
	}
}
