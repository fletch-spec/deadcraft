package dev.deadcraft.server;

import dev.deadcraft.fight.Boost;
import dev.deadcraft.server.match.Loot;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/** What whoever did their part of a boss may choose for it: one of three that make them stronger until the match is over, whether or not they fall. */
final class Spoils {
	/** For each boss anew: they add up. */
	static final double HEALTH = 150, SPIRIT = 12, BULLETS = 0.12;

	/** {@code boss}: the one it's for, by its place's name. */
	record Stronger(String boss, Boost what, double amount) implements Prize {
		@Override
		public String name() {
			return switch (what) {
				case MORE_HEALTH -> "More health";
				case SPIRIT -> "More spirit";
				default -> "More gun damage";
			};
		}

		private String told(double much) {
			return what == Boost.BULLET_DAMAGE ? "+" + Math.round(much * 100) + "% bullet damage" : "+" + Math.round(much) + (what == Boost.SPIRIT ? " spirit" : " health");
		}

		@Override
		public List<String> tells() {
			return List.of(told(amount));
		}

		@Override
		public ItemStack shown(ServerPlayer player) {
			var stack = new ItemStack(what == Boost.MORE_HEALTH ? Items.GOLDEN_APPLE : what == Boost.SPIRIT ? Items.AMETHYST_SHARD : Items.SPECTRAL_ARROW);
			var colour = what == Boost.MORE_HEALTH ? ChatFormatting.GREEN : what == Boost.SPIRIT ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD;
			stack.set(DataComponents.CUSTOM_NAME, Component.literal(name()).withStyle(s -> s.withColor(colour).withItalic(false)));
			var lines = new ArrayList<Component>();
			lines.add(line(told(amount), ChatFormatting.WHITE));
			lines.add(line("Until the match is over", ChatFormatting.GRAY));
			double had = Lasting.sum(player, what);
			if (had > 0) lines.add(line("You have " + told(had) + " already", ChatFormatting.GRAY));
			stack.set(DataComponents.LORE, new ItemLore(lines));
			return stack;
		}

		private static Component line(String text, ChatFormatting colour) {
			return Component.literal(text).withStyle(s -> s.withColor(colour).withItalic(false));
		}

		/** As much as a good item, and most for whatever they'd gain the biggest share of. */
		@Override
		public double worth(ServerPlayer player) {
			var f = HeroMoves.fighter(player);
			double gain = what == Boost.MORE_HEALTH ? amount / Combat.most(player) : f == null ? 0 : what == Boost.SPIRIT ? amount / (100 + f.spirit()) : 0.8 * amount / (1 + f.boost(what));
			return 6 + 10 * gain;
		}

		@Override
		public void give(ServerPlayer player) {
			Lasting.set(player, "boss:" + boss, what, amount, false);
		}
	}

	private record Owed(UUID to, String boss, String the) {}

	private final List<Owed> owed = new ArrayList<>();

	static List<Prize> three(String boss) {
		return List.of(new Stronger(boss, Boost.MORE_HEALTH, HEALTH), new Stronger(boss, Boost.SPIRIT, SPIRIT), new Stronger(boss, Boost.BULLET_DAMAGE, BULLETS));
	}

	/** Theirs to choose, as soon as they're in the match and up. {@code the}: how the boss is called in a sentence. */
	void owe(UUID player, String boss, String the) {
		owed.add(new Owed(player, boss, the));
	}

	void tick(MapLife life) {
		owed.removeIf(o -> {
			for (var p : life.heroes) if (p.getUUID().equals(o.to)) {
				life.runner.rolls().offer(p, "Your part of " + o.the, "boss", () -> three(o.boss));
				return true;
			}
			return false;
		});
	}
}
