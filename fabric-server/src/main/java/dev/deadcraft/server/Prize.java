package dev.deadcraft.server;

import dev.deadcraft.server.match.Loot;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Something to choose in a roll: one of Deadlock's items, a piece of Minecraft's gear, or something that isn't carried at all. */
interface Prize {
	String name();

	default boolean enhanced() {
		return false;
	}

	/** What it does, a line for each number. */
	List<String> tells();

	/** As it's shown to someone who's to choose. */
	ItemStack shown(ServerPlayer player);

	/** How much it's worth to them, by the tier of an item twice, and one more for an enhanced one ({@link Loot.Had#worth}); for bots. */
	double worth(ServerPlayer player);

	void give(ServerPlayer player);

	/** One of Deadlock's items. */
	record Item(Loot.Had had) implements Prize {
		@Override
		public String name() {
			return had.item().name();
		}

		@Override
		public boolean enhanced() {
			return had.enhanced();
		}

		@Override
		public List<String> tells() {
			return Loot.tells(had);
		}

		@Override
		public ItemStack shown(ServerPlayer player) {
			return Carried.shown(player, had);
		}

		@Override
		public double worth(ServerPlayer player) {
			return had.worth();
		}

		@Override
		public void give(ServerPlayer player) {
			Carried.give(player, had);
		}
	}

	/** Three to choose from, of Deadlock's items and Minecraft's gear. */
	static List<Prize> roll(ServerPlayer player, Loot.From from, boolean enhanced, double minutes, java.util.Random random) {
		return Gears.mixed(player, items(Carried.roll(player, from, enhanced, minutes, random)), from, enhanced, minutes, random);
	}

	/** Up to three things the fallen one had when they fell, for whoever took them out, and others to make it three. What's chosen the fallen one loses. */
	static List<Prize> taken(ServerPlayer fallen, List<Prize> had, ServerPlayer by, double minutes, java.util.Random random) {
		var theirs = Carried.of(by);
		var three = new java.util.ArrayList<Prize>();
		var all = new java.util.ArrayList<>(had);
		java.util.Collections.shuffle(all, random);
		for (var p : all) if (three.size() < 3 && (p instanceof Item i ? !Loot.has(theirs, i.had) : Gears.useful(by, ((Gears.Offered) p).gear()))) three.add(new Taken(fallen, p));
		for (var p : roll(by, Loot.From.PLAYER, false, minutes, random)) if (three.size() < 3 && three.stream().noneMatch(t -> t.name().equals(p.name()))) three.add(p);
		return three;
	}

	/** All that someone has on them of either kind. */
	static List<Prize> all(ServerPlayer player) {
		var all = new java.util.ArrayList<>(items(Carried.of(player)));
		for (var g : Gears.worn(player)) all.add(new Gears.Offered(g));
		return all;
	}

	/** Somebody else's, until it's chosen. */
	record Taken(ServerPlayer from, Prize what) implements Prize {
		@Override
		public String name() {
			return what.name();
		}

		@Override
		public boolean enhanced() {
			return what.enhanced();
		}

		@Override
		public List<String> tells() {
			return what.tells();
		}

		@Override
		public ItemStack shown(ServerPlayer player) {
			return what.shown(player);
		}

		@Override
		public double worth(ServerPlayer player) {
			return what.worth(player);
		}

		@Override
		public void give(ServerPlayer player) {
			if (what instanceof Item i) Carried.remove(from, i.had);
			else Gears.remove(from, ((Gears.Offered) what).gear());
			if (!from.hasDisconnected()) from.sendSystemMessage(net.minecraft.network.chat.Component.literal(player.getScoreboardName() + " took your " + what.name() + ".").withStyle(net.minecraft.ChatFormatting.RED));
			what.give(player);
		}
	}

	static List<Prize> items(List<Loot.Had> had) {
		return had.stream().map(h -> (Prize) new Item(h)).toList();
	}
}
