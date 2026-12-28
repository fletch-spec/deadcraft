package dev.deadcraft.server;

import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.server.match.Loot;
import dev.deadcraft.server.match.Loot.Had;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * What a hero carries, and what that does for them. It lies in their inventory, and what lies there is what counts: whatever puts something in
 * or takes it out has nothing else to see to. Nine count, in the first row over the hotbar. Weapons and armour are {@link Gears}'.
 */
final class Carried {
	static final int MOST = 9;

	private record Counted(Fighter fighter, double[] sums) {}

	private static final Map<UUID, Counted> counted = new HashMap<>();

	private Carried() {}

	static void clear() {
		counted.clear();
		Lasting.clear();
		Gears.clear();
	}

	static void left(ServerPlayer player) {
		counted.remove(player.getUUID());
		Lasting.left(player);
	}

	/** Theirs that count: the first {@link #MOST} different ones, from the hotbar on. */
	static List<Had> of(ServerPlayer player) {
		var had = new ArrayList<Had>();
		var bag = player.getInventory();
		for (int i = 0; i < bag.getContainerSize() && had.size() < MOST; i++) {
			var one = DeadlockItems.of(bag.getItem(i));
			if (one != null && had.stream().noneMatch(h -> h.item() == one.item())) had.add(one);
		}
		return had;
	}

	/** What they'd give up for one more: nothing while there's room, nor for the better one of something they have. */
	private static Had worst(List<Had> had, Had for_) {
		if (had.size() < MOST || had.stream().anyMatch(h -> h.item() == for_.item())) return null;
		var worst = had.getFirst();
		for (var h : had) if (h.worth() < worst.worth()) worst = h;
		return worst;
	}

	/** To choose from, for someone who has what they have. */
	static List<Had> roll(ServerPlayer player, Loot.From from, boolean enhanced, double minutes, Random random) {
		var had = of(player);
		int least = had.size() < MOST ? 0 : had.stream().mapToInt(Had::worth).min().orElse(0);
		return Loot.three(from, enhanced, minutes, had, least, random);
	}

	static void remove(ServerPlayer player, Had what) {
		var bag = player.getInventory();
		for (int i = 0; i < bag.getContainerSize(); i++) if (what.equals(DeadlockItems.of(bag.getItem(i)))) {
			bag.setItem(i, ItemStack.EMPTY);
			return;
		}
	}

	/** As it's shown to someone who's to choose. */
	static ItemStack shown(ServerPlayer player, Had what) {
		var instead = worst(of(player), what);
		return DeadlockItems.stack(what, instead == null ? null : "for your " + instead.item().name());
	}

	/** In place of the same one if they have it, or of the worst of theirs if they can carry no more. */
	static void give(ServerPlayer player, Had what) {
		// What's on the cursor or in the small grid is theirs too.
		var menu = player.inventoryMenu;
		var bag = player.getInventory();
		if (DeadlockItems.of(player.containerMenu.getCarried()) != null) {
			var held = player.containerMenu.getCarried();
			player.containerMenu.setCarried(ItemStack.EMPTY);
			back(player, held);
		}
		for (int i = 0; i < menu.getCraftSlots().getContainerSize(); i++)
			if (DeadlockItems.of(menu.getCraftSlots().getItem(i)) != null) back(player, menu.getCraftSlots().removeItemNoUpdate(i));
		// A roll that waited may be for something they've had better since.
		if (Loot.has(of(player), what)) return;
		var instead = worst(of(player), what);
		for (int i = 0; i < bag.getContainerSize(); i++) {
			var there = DeadlockItems.of(bag.getItem(i));
			if (there == null || there.item() != what.item() && there != instead && !there.equals(instead)) continue;
			bag.setItem(i, DeadlockItems.stack(what, null));
			return;
		}
		back(player, DeadlockItems.stack(what, null));
	}

	/** Into their pockets, the hotbar last: that's for what's used up. Or at their feet. */
	private static void back(ServerPlayer player, ItemStack stack) {
		var bag = player.getInventory();
		for (int i = net.minecraft.world.entity.player.Inventory.getSelectionSize(); i < bag.getNonEquipmentItems().size(); i++) if (bag.getItem(i).isEmpty()) {
			bag.setItem(i, stack);
			return;
		}
		if (bag.add(stack)) return;
		var at = player.position();
		player.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(player.level(), at.x, at.y, at.z, stack));
	}

	/** Out of the hotbar, while there's room elsewhere. */
	private static void tidy(ServerPlayer player) {
		var bag = player.getInventory();
		int free = net.minecraft.world.entity.player.Inventory.getSelectionSize();
		for (int i = 0; i < net.minecraft.world.entity.player.Inventory.getSelectionSize(); i++) {
			if (DeadlockItems.of(bag.getItem(i)) == null) continue;
			while (free < bag.getNonEquipmentItems().size() && !bag.getItem(free).isEmpty()) free++;
			if (free == bag.getNonEquipmentItems().size()) return;
			bag.setItem(free, bag.getItem(i));
			bag.setItem(i, ItemStack.EMPTY);
		}
	}

	/** Whatever has changed in their pockets counts from now on. */
	static void tick(MinecraftServer server) {
		for (var player : server.getPlayerList().getPlayers()) {
			if (HeroMoves.fighter(player) != null) {
				Gears.tidy(player);
				tidy(player);
			}
			count(player);
		}
	}

	static void count(ServerPlayer player) {
		var f = HeroMoves.fighter(player);
		if (f == null) return;
		var had = of(player);
		var all = Boost.values();
		var sums = new double[all.length];
		var worn = Gears.worn(player);
		for (var b : all) sums[b.ordinal()] = Loot.join(b, Loot.sum(had, b), Lasting.sum(player, b), Gears.sum(worn, b));
		var before = counted.get(player.getUUID());
		if (before != null && before.fighter == f && java.util.Arrays.equals(before.sums, sums)) return;
		counted.put(player.getUUID(), new Counted(f, sums));
		if (before == null && java.util.Arrays.stream(sums).allMatch(d -> d == 0)) return;
		for (var b : all) f.boost(b, sums[b.ordinal()]);
		HeroMoves.changed(player);
	}
}
