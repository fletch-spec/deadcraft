package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.server.match.Gear;
import dev.deadcraft.server.match.Gear.Place;
import dev.deadcraft.server.match.Gear.Sort;
import dev.deadcraft.server.match.Loot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.Random;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.Vec3;

/**
 * Minecraft's weapons and armour on a hero: one weapon in the off hand and one piece for each part of the body, whose numbers are {@link Gear}'s.
 * What lies in those slots is what counts; one that gets anywhere else in the inventory goes back, or to the ground.
 */
public final class Gears {
	private static final String KEY = "deadcraft_gear", QUALITY = "deadcraft_quality", ENCHANT = "deadcraft_enchant", PIECE = "deadcraft_piece";
	/** One just dropped isn't picked up again at once, ticks. */
	private static final int LIES = 30;
	/** Of what's to choose from, the share that is Minecraft's; and of that, weapons. */
	private static final double SHARE = 0.4, WEAPONS = 0.5;
	/** How wide what's shot is, units; and how long it flies, seconds. */
	private static final double WIDE = 9, FLIES = 1.6;

	/** Who draws a bow, and since which tick. */
	private static final Map<UUID, Integer> draws = new HashMap<>();
	/** Whose blows are with their weapon; all others' are with the fists. */
	private static final Set<UUID> blades = new HashSet<>();
	/** Drawn for this long an arrow does twice the damage, ticks; and how near something has to lie to be taken with the key, blocks. */
	private static final int DRAWN = 20;
	private static final double REACH = 1.8;

	private Gears() {}

	static void clear() {
		draws.clear();
		blades.clear();
	}

	// ---- as items ----------------------------------------------------------------------------

	static ItemStack stack(Gear g) {
		return stack(g, null);
	}

	/** {@code more}: something else to say about it, or null. */
	static ItemStack stack(Gear g, String more) {
		var stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(g.item())).orElse(Items.PAPER));
		int colour = g.piece() != null ? 0xFF9F5A : g.quality() == 4 ? 0xC9A0C0 : g.quality() == 3 ? 0x5FE8E0 : g.quality() == 2 ? 0xFFD24A : 0xE8E8E8;
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(g.name()).withStyle(s -> s.withColor(colour).withItalic(false)));
		var lines = new ArrayList<Component>();
		for (var line : g.tells()) lines.add(Component.literal(line).withStyle(s -> s.withColor(ChatFormatting.WHITE).withItalic(false)));
		if (more != null) lines.add(Component.literal(more).withStyle(s -> s.withColor(ChatFormatting.RED).withItalic(false)));
		stack.set(DataComponents.LORE, new ItemLore(lines));
		if (g.enchant() > 0) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		stack.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
		// Minecraft's own numbers mean nothing to a hero.
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		stack.set(DataComponents.MAX_STACK_SIZE, 1);
		var tag = new CompoundTag();
		tag.putString(KEY, g.sort().name());
		tag.putInt(QUALITY, g.quality());
		tag.putInt(ENCHANT, g.enchant());
		if (g.piece() != null) tag.putString(PIECE, g.piece());
		CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
		return stack;
	}

	/** Null if this isn't one of ours. */
	static Gear of(ItemStack stack) {
		var data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return null;
		var tag = data.copyTag();
		String name = tag.getStringOr(KEY, ""), piece = tag.getStringOr(PIECE, "");
		for (var sort : Sort.values()) if (sort.name().equals(name)) return new Gear(sort, tag.getIntOr(QUALITY, 1), tag.getIntOr(ENCHANT, 0), piece.isEmpty() ? null : piece);
		return null;
	}

	static EquipmentSlot slot(Place place) {
		return switch (place) {
			case HAND -> EquipmentSlot.OFFHAND;
			case HEAD -> EquipmentSlot.HEAD;
			case CHEST -> EquipmentSlot.CHEST;
			case LEGS -> EquipmentSlot.LEGS;
			case FEET -> EquipmentSlot.FEET;
		};
	}

	// ---- on a hero ---------------------------------------------------------------------------

	/** Theirs for that place; null for nothing. */
	static Gear worn(ServerPlayer player, Place place) {
		var g = of(player.getItemBySlot(slot(place)));
		return g == null || g.sort().place != place ? null : g;
	}

	static List<Gear> worn(ServerPlayer player) {
		var all = new ArrayList<Gear>();
		for (var place : Place.values()) if (worn(player, place) != null) all.add(worn(player, place));
		return all;
	}

	static double sum(List<Gear> worn, Boost b) {
		return Loot.join(b, worn.stream().mapToDouble(g -> g.adds(b)).toArray());
	}

	/** Takes it off them again. */
	static void remove(ServerPlayer player, Gear g) {
		if (g.equals(worn(player, g.sort().place))) player.setItemSlot(slot(g.sort().place), ItemStack.EMPTY);
	}

	/** Theirs from now on: made one with what they have if the two go together, or else in its place, and that falls to the ground. */
	static void give(ServerPlayer player, Gear g) {
		var had = worn(player, g.sort().place);
		var both = had == null ? g : Gear.together(had, g);
		if (both == null) {
			drop(player.level(), player.position(), had);
			both = g;
		}
		wear(player, both);
	}

	private static void wear(ServerPlayer player, Gear g) {
		var slot = slot(g.sort().place);
		var there = player.getItemBySlot(slot);
		player.setItemSlot(slot, stack(g));
		if (!there.isEmpty() && of(there) == null) player.getInventory().add(there);
	}

	/** Whether they'd gain by it: something they have nothing for, or that goes together with theirs, or is better than theirs. */
	static boolean useful(ServerPlayer player, Gear g) {
		var had = worn(player, g.sort().place);
		return had == null || Gear.together(had, g) != null || (had.sort() != g.sort() || had.piece() != null || g.piece() != null) && g.worth() > had.worth() - 1;
	}

	/** Hovering there as anything in Minecraft does, for whoever comes. */
	static ItemEntity drop(ServerLevel level, Vec3 at, Gear g) {
		var item = new ItemEntity(level, at.x, at.y + 0.4, at.z, stack(g), level.getRandom().nextGaussian() * 0.05, 0.22, level.getRandom().nextGaussian() * 0.05);
		item.setPickUpDelay(LIES);
		if (g.piece() != null) {
			item.setCustomName(item.getItem().getHoverName());
			item.setCustomNameVisible(true);
			// There is only one.
			item.setUnlimitedLifetime();
		}
		level.addFreshEntity(item);
		return item;
	}

	/** Someone walks over one. What makes theirs better is taken as they go; in place of something else only with the key for it ({@link #take}). Whether it's ours at all. */
	public static boolean touched(ServerPlayer player, ItemEntity item) {
		if (Supplies.touched(player, item)) return true;
		var g = of(item.getItem());
		if (g == null) return false;
		if (item.hasPickUpDelay() || player.isSpectator() || HeroMoves.fighter(player) == null) return true;
		var had = worn(player, g.sort().place);
		if (had != null && Gear.together(had, g) == null) {
			// Worse than theirs, and of the same kind: nothing anyone would want.
			if (had.sort() == g.sort() && had.piece() == null && g.piece() == null) return true;
			// A bot takes what's better.
			boolean bot = Bots.is(player);
			if (bot && g.worth() <= had.worth()) return true;
			if (!bot) {
				player.sendOverlayMessage(Component.keybind("key.inventory").append(": take " + g.name() + " in place of " + had.name()).withStyle(ChatFormatting.YELLOW));
				return true;
			}
		}
		takes(player, item, g);
		return true;
	}

	/** They've pressed the key: the nearest of ours at their feet is theirs, and what they had lies there. */
	static void take(ServerPlayer player) {
		if (player.isSpectator() || !player.isAlive() || HeroMoves.fighter(player) == null) return;
		player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(REACH, 1, REACH), i -> !i.hasPickUpDelay() && of(i.getItem()) != null).stream()
			.min(java.util.Comparator.comparingDouble(i -> i.distanceToSqr(player))).ifPresent(i -> takes(player, i, of(i.getItem())));
	}

	private static void takes(ServerPlayer player, ItemEntity item, Gear g) {
		item.discard();
		give(player, g);
		player.sendOverlayMessage(Component.literal(worn(player, g.sort().place).name() + ": " + String.join(", ", worn(player, g.sort().place).tells())).withStyle(ChatFormatting.GREEN));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8f, 1.1f);
	}

	/** Every tick. Whatever they've moved about goes back to where it counts, or, if there's something there, to the ground. */
	static void tidy(ServerPlayer player) {
		var bag = player.getInventory();
		for (int i = 0; i < bag.getContainerSize(); i++) {
			var g = of(bag.getItem(i));
			if (g == null) continue;
			var slot = slot(g.sort().place);
			if (bag.getItem(i) == player.getItemBySlot(slot)) continue;
			bag.setItem(i, ItemStack.EMPTY);
			if (worn(player, g.sort().place) == null) wear(player, g);
			else drop(player.level(), player.position(), g);
		}
	}

	// ---- to choose from ----------------------------------------------------------------------

	/** One to choose in a roll. */
	record Offered(Gear gear) implements Prize {
		@Override
		public String name() {
			return gear.name();
		}

		@Override
		public boolean enhanced() {
			return gear.enchant() > 0;
		}

		@Override
		public List<String> tells() {
			return gear.tells();
		}

		@Override
		public ItemStack shown(ServerPlayer player) {
			var had = worn(player, gear.sort().place);
			var both = had == null ? null : Gear.together(had, gear);
			return stack(gear, had == null ? null : both != null ? "with yours: " + both.name() + (both.enchant() > had.enchant() ? ", better enchanted" : "") : "for your " + had.name());
		}

		@Override
		public double worth(ServerPlayer player) {
			var had = worn(player, gear.sort().place);
			if (had == null) return gear.worth() + 1;
			var both = Gear.together(had, gear);
			return 2 * ((both == null ? gear : both).worth() - had.worth());
		}

		@Override
		public void give(ServerPlayer player) {
			Gears.give(player, gear);
		}
	}

	/** Some of three things to choose from are Minecraft's, but never all of them if there's something of Deadlock's. */
	static List<Prize> mixed(ServerPlayer player, List<Prize> items, Loot.From from, boolean enhanced, double minutes, Random random) {
		var three = new ArrayList<Prize>();
		var places = new ArrayList<Place>();
		for (int i = 0; i < 3; i++) {
			var item = i < items.size() ? items.get(i) : null;
			boolean last = i == 2 && !items.isEmpty() && three.stream().allMatch(p -> p instanceof Offered);
			var gear = item == null || !last && random.nextDouble() < SHARE ? any(player, places, Loot.tier(from, minutes, random), enhanced, random) : null;
			if (gear != null) places.add(gear.sort().place);
			if (gear != null || item != null) three.add(gear != null ? new Offered(gear) : item);
		}
		return three;
	}

	/** One they'd gain by, for none of those places; null if none comes to mind. */
	private static Gear any(ServerPlayer player, List<Place> not, int tier, boolean enhanced, Random random) {
		for (int tries = 0; tries < 12; tries++) {
			boolean weapon = random.nextDouble() < WEAPONS;
			var sorts = java.util.Arrays.stream(Sort.values()).filter(s -> s.place == Place.HAND == weapon && !not.contains(s.place)).toList();
			if (sorts.isEmpty()) continue;
			var g = Gear.any(sorts.get(random.nextInt(sorts.size())), tier, enhanced, random);
			if (useful(player, g)) return g;
		}
		return null;
	}

	// ---- in a fight --------------------------------------------------------------------------

	/** The right mouse button, with a sword, an axe or a mace: the melee that comes with it is struck with that, and everyone sees it in the hand. */
	static void blade(ServerPlayer player) {
		var g = worn(player, Place.HAND);
		if (g == null || g.sort().shoots() || player.isSpectator()) return;
		blades.add(player.getUUID());
		player.swing(net.minecraft.world.InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
	}

	/** The melee key: as in Deadlock. */
	static void fists(ServerPlayer player) {
		blades.remove(player.getUUID());
	}

	private static boolean bladed(ServerPlayer player) {
		return blades.contains(player.getUUID());
	}

	/** What their weapon would add to a blow, if this one isn't struck with it. */
	static double sheathed(ServerPlayer player) {
		var g = worn(player, Place.HAND);
		return g == null || bladed(player) ? 0 : g.adds(Boost.MELEE_DAMAGE);
	}

	/** How much more a blow does, by how fast they're falling, blocks a second. */
	static double falls(ServerPlayer player, double speed) {
		var g = worn(player, Place.HAND);
		return g == null || !bladed(player) ? 0 : g.falls(speed);
	}

	/** A blow of theirs has hit that. */
	static void struck(ServerPlayer player, LivingEntity whom) {
		var g = worn(player, Place.HAND);
		if (g != null && bladed(player) && g.splits() > 0) Combat.effect(whom, Effect.BULLET_WEAK, g.splits(), Gear.SPLIT_FOR);
	}

	/** Shoots or throws what's in their off hand, to where they aim. Whether it did. */
	static boolean shoot(ServerPlayer player) {
		return shoot(player, 0);
	}

	/** The right mouse button, with a bow or a crossbow. */
	static void draw(ServerPlayer player) {
		draws.put(player.getUUID(), player.level().getServer().getTickCount());
	}

	static void loose(ServerPlayer player) {
		var since = draws.remove(player.getUUID());
		if (since != null) shoot(player, Math.clamp((player.level().getServer().getTickCount() - since) / (double) DRAWN, 0, 1));
	}

	/** {@code drawn}: how far, 0 to 1. */
	private static boolean shoot(ServerPlayer player, double drawn) {
		var g = worn(player, Place.HAND);
		var stack = player.getOffhandItem();
		var by = Spells.Caster.of(player);
		if (g == null || !g.sort().shoots() || by == null || by.fighter() == null || by.fighter().helpless() || player.isSpectator() || player.getCooldowns().isOnCooldown(stack)) return false;
		if (g.sort().arrows() && !Supplies.take(player, Items.ARROW)) {
			player.sendOverlayMessage(Component.literal("No arrows: statues have some").withStyle(ChatFormatting.YELLOW));
			return false;
		}
		player.getCooldowns().addCooldown(stack, (int) Math.round(g.every() * 20));
		// Everyone sees it in the hand.
		player.swing(net.minecraft.world.InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		var origin = Hits.blocks(by.gun());
		double amount = g.damage(Combat.level(player)) * (1 + drawn);
		EntityType<?> looks = g.sort() == Sort.TRIDENT ? EntityTypes.TRIDENT : EntityTypes.ARROW;
		SoundEvent sound = g.sort() == Sort.TRIDENT ? SoundEvents.TRIDENT_THROW.value() : g.sort() == Sort.CROSSBOW ? SoundEvents.CROSSBOW_SHOOT : SoundEvents.ARROW_SHOOT;
		player.level().playSound(null, origin.x, origin.y, origin.z, sound, SoundSource.PLAYERS, 1, 1);
		thrown(by, looks, g.speed(), (who, at) -> {
			if (who instanceof LivingEntity to && Spells.may(player, to)) Combat.damage(to, new Combat.Blow(player, amount, Combat.Kind.BULLET, false, at, origin));
		});
		return true;
	}

	interface Meets {
		/** {@code who}: null at something solid, or when its time is up. */
		void at(Entity who, Vec3 at);
	}

	/** Something of theirs that flies straight to what's under their crosshair, {@code speed} blocks a second. Statues break of it. */
	static void thrown(Spells.Caster by, EntityType<?> looks, double speed, Meets meets) {
		var like = Arms.thrown(speed * 64, 0, FLIES, WIDE);
		var way = by.way();
		var player = by.player();
		// Only to be seen: what it hits is decided as for bullets, by what they saw.
		var shown = new Bolt(looks, player.level(), Hits.blocks(by.gun()), new Vec3(way.x(), way.y(), way.z()).scale(speed / 20), (int) (FLIES * 20), 0, List.of(), (hero, at) -> {});
		player.level().addFreshEntity(shown);
		Spells.launch(by, like, new Spells.Missile() {
			@Override
			public boolean hits(Entity who, Vec3 at) {
				shown.discard();
				if (Props.isProp(who)) {
					var runner = DhgServer.runner();
					if (runner != null) runner.shot(player, who);
					meets.at(null, at);
				} else meets.at(who, at);
				return false;
			}

			@Override
			public void ends(Vec3 at, Vec3 side) {
				shown.discard();
				meets.at(null, side == null ? at : at.add(side.scale(0.1)));
			}
		});
	}
}
