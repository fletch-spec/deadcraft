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

	static List<Prize> items(List<Loot.Had> had) {
		return had.stream().map(h -> (Prize) new Item(h)).toList();
	}
}
