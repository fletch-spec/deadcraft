package dev.deadcraft.server;

import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Loot;
import dev.deadcraft.server.match.Match;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** The item roll: three things to pick one from. One at a time for each player; more wait their turn. */
final class Rolls {
	/** Under attack for this long, or undecided for this long, one is picked for them. */
	private static final int ATTACKED = 3 * Match.SECOND, UNDECIDED = 20 * Match.SECOND;

	private static final class Roll {
		final int id;
		final String title, from;
		final Supplier<List<Loot.Had>> rolls;
		List<Loot.Had> choices;
		int opened = -1, until;
		boolean attacked;
		/** Nothing is given. */
		boolean practice;

		Roll(int id, String title, String from, Supplier<List<Loot.Had>> rolls, List<Loot.Had> choices) {
			this.id = id;
			this.title = title;
			this.from = from;
			this.rolls = rolls;
			this.choices = choices;
		}
	}

	private final Map<UUID, Deque<Roll>> waiting = new HashMap<>();
	private final Random random;
	private int nextId = 1;

	Rolls(Random random) {
		this.random = random;
	}

	/** {@code from}: what earned it, for the log. {@code rolls}: again when its turn comes, if it had to wait: by then they may have what it was. */
	void offer(ServerPlayer player, String title, String from, Supplier<List<Loot.Had>> rolls) {
		var choices = rolls.get();
		if (choices.isEmpty()) return;
		var queue = waiting.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
		queue.add(new Roll(nextId++, title, from, rolls, choices));
		if (queue.size() == 1) open(player, queue.peek());
	}

	/** One to try, in the lobby. */
	void practice(ServerPlayer player, String title, List<Loot.Had> choices) {
		if (choices.isEmpty()) return;
		var queue = waiting.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
		var roll = new Roll(nextId++, title, "practice", () -> choices, choices);
		roll.practice = true;
		queue.add(roll);
		if (queue.size() == 1) open(player, roll);
	}

	private static String name(Loot.Had h) {
		return (h.enhanced() ? "Enhanced " : "") + h.item().name() + " (" + String.join(", ", Loot.tells(h)) + ")";
	}

	private void open(ServerPlayer player, Roll roll) {
		roll.opened = player.level().getServer().getTickCount();
		roll.until = roll.opened + UNDECIDED;
		if (HeroNews.listening(player)) {
			ServerPlayNetworking.send(player, new Payloads.Offer(roll.id, roll.title, roll.choices.stream()
				.map(c -> new Payloads.Choice(c.item().name(), Carried.shown(player, c), c.enhanced())).toList()));
			return;
		}
		// Without our client: pick in chat.
		var line = Component.literal(roll.title + ": ").withStyle(ChatFormatting.GOLD);
		for (int i = 0; i < roll.choices.size(); i++) {
			String command = "/dhg pick " + (i + 1);
			line.append(Component.literal("[" + name(roll.choices.get(i)) + "]").withStyle(s -> s.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.RunCommand(command)))).append(" ");
		}
		player.sendSystemMessage(line);
	}

	/** {@code id} 0: whichever is open. Returns why not, or null. */
	String pick(ServerPlayer player, int id, int index) {
		var queue = waiting.get(player.getUUID());
		var roll = queue == null ? null : queue.peek();
		if (roll == null || id != 0 && id != roll.id) return "There's nothing to pick.";
		if (index < 0 || index >= roll.choices.size()) return "Pick 1 to " + roll.choices.size() + ".";
		take(player, queue, index, false);
		return null;
	}

	private void take(ServerPlayer player, Deque<Roll> queue, int index, boolean automatic) {
		var roll = queue.remove();
		var choice = roll.choices.get(index);
		if (!roll.practice) Carried.give(player, choice);
		if (HeroNews.listening(player)) ServerPlayNetworking.send(player, new Payloads.Picked(roll.id, index));
		else if (!roll.practice) player.sendSystemMessage(Component.literal("You got " + name(choice) + ".").withStyle(ChatFormatting.GREEN));
		if (roll.practice) player.sendSystemMessage(Component.literal("In a match, " + name(choice) + " would be yours now.").withStyle(ChatFormatting.GRAY));
		else MatchLog.add("pick", "player", player.getScoreboardName(), "from", roll.from, "got", choice.item().name(), "enhanced", choice.enhanced(),
			"of", String.join(", ", roll.choices.stream().map(h -> h.item().name()).toList()), "automatic", automatic, "attacked", roll.attacked,
			"seconds", (player.level().getServer().getTickCount() - roll.opened) / (double) Match.SECOND);
		if (queue.isEmpty()) return;
		var next = queue.peek();
		var now = next.rolls.get();
		if (!now.isEmpty()) next.choices = now;
		open(player, next);
	}

	/** Another player hurt them: the clock runs from the first hit. */
	void attacked(ServerPlayer player) {
		var queue = waiting.get(player.getUUID());
		var roll = queue == null ? null : queue.peek();
		if (roll == null || roll.attacked) return;
		roll.attacked = true;
		roll.until = Math.min(roll.until, player.level().getServer().getTickCount() + ATTACKED);
		if (HeroNews.listening(player)) ServerPlayNetworking.send(player, new Payloads.Hurry(roll.id, ATTACKED));
	}

	void tick(List<ServerPlayer> players, int now) {
		for (var player : players) {
			var queue = waiting.get(player.getUUID());
			if (queue != null && !queue.isEmpty() && now >= queue.peek().until) take(player, queue, random.nextInt(queue.peek().choices.size()), true);
		}
	}

	/** Out of the match: whatever they hadn't picked is lost. */
	void drop(ServerPlayer player) {
		var queue = waiting.remove(player.getUUID());
		if (queue != null && !queue.isEmpty() && HeroNews.listening(player)) ServerPlayNetworking.send(player, new Payloads.Picked(queue.peek().id, -1));
	}

	void clear(List<ServerPlayer> players) {
		players.forEach(this::drop);
		waiting.clear();
	}

	/** What they have to choose from now; nothing if there's no roll open. */
	List<Loot.Had> choices(ServerPlayer player) {
		var queue = waiting.get(player.getUUID());
		return queue == null || queue.isEmpty() ? List.of() : queue.peek().choices;
	}

	int open(UUID player) {
		var queue = waiting.get(player);
		return queue == null ? 0 : queue.size();
	}
}
