package dev.deadcraft.server;

import net.minecraft.world.item.component.CustomData;
import net.minecraft.nbt.CompoundTag;
import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.net.Uses;
import dev.deadcraft.server.match.Gear;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.Vec3;

/** What's used up: a statue leaves some, hovering where it stood, and the right mouse button uses what's in the hand. */
final class Supplies {
	/** Of all of theirs: what an apple and a potion heal; and from how hurt a bot takes one. */
	private static final double APPLE = 0.15, POTION = 0.35;
	/** Ticks from one to the next. */
	private static final int EATS = 30, DRINKS = 160, THROWS = 8;
	private static final double SNOW = 14, SNOW_SLOWS = 0.3, SNOW_FOR = 1.5;

	private Supplies() {}

	// ---- from a statue -----------------------------------------------------------------------

	/** Something hovers where it stood; arrows sooner for someone who can shoot them. */
	static ItemEntity leave(ServerPlayer for_, Vec3 at, Random random) {
		var weapon = Gears.worn(for_, Gear.Place.HAND);
		int arrows = weapon != null && weapon.sort().arrows() ? 45 : 12, n = random.nextInt(88 + arrows);
		var stack = n < 36 ? Boon.values()[n / 12].stack() : n < 60 ? new ItemStack(Items.APPLE, 2) : n < 78 ? potion() : n < 88 ? new ItemStack(Items.SNOWBALL, 5) : new ItemStack(Items.ARROW, 8);
		var level = for_.level();
		var item = new ItemEntity(level, at.x, at.y + 0.5, at.z, stack, random.nextGaussian() * 0.04, 0.2, random.nextGaussian() * 0.04);
		item.setPickUpDelay(10);
		if (stack.has(DataComponents.CUSTOM_DATA)) {
			item.setCustomName(stack.getHoverName());
			item.setCustomNameVisible(true);
		}
		level.addFreshEntity(item);
		return item;
	}

	private static final String BOON = "deadcraft_boon";

	/** A little stronger, for the rest of the match, for whoever picks it up; they add up. */
	enum Boon {
		HEALTH(Boost.MORE_HEALTH, 20, Items.GOLDEN_APPLE, "+20 health", ChatFormatting.GREEN), GUN(Boost.BULLET_DAMAGE, 0.02, Items.SPECTRAL_ARROW, "+2% gun damage", ChatFormatting.GOLD),
		SPIRIT(Boost.SPIRIT, 2, Items.AMETHYST_SHARD, "+2 spirit", ChatFormatting.LIGHT_PURPLE);

		final Boost what;
		final double amount;
		private final Item item;
		private final String says;
		private final ChatFormatting colour;

		Boon(Boost what, double amount, Item item, String says, ChatFormatting colour) {
			this.what = what;
			this.amount = amount;
			this.item = item;
			this.says = says;
			this.colour = colour;
		}

		String key() {
			return "statues: " + name();
		}

		ItemStack stack() {
			var stack = new ItemStack(item);
			stack.set(DataComponents.CUSTOM_NAME, Component.literal(says).withStyle(s -> s.withColor(colour).withItalic(false)));
			var tag = new CompoundTag();
			tag.putString(BOON, name());
			CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
			return stack;
		}
	}

	/** Someone walks over what a statue left: one that makes them stronger counts at once. Whether it was one. */
	static boolean touched(ServerPlayer player, ItemEntity item) {
		var data = item.getItem().get(DataComponents.CUSTOM_DATA);
		String name = data == null ? "" : data.copyTag().getStringOr(BOON, "");
		if (name.isEmpty()) return false;
		if (item.hasPickUpDelay() || player.isSpectator() || !player.isAlive() || HeroMoves.fighter(player) == null) return true;
		for (var boon : Boon.values()) if (boon.name().equals(name)) {
			item.discard();
			double all = Lasting.amount(player, boon.key()) + boon.amount;
			Lasting.set(player, boon.key(), boon.what, all, false);
			if (boon == Boon.HEALTH) Combat.heal(player, boon.amount);
			String sum = boon == Boon.GUN ? Math.round(all * 100) + "%" : Math.round(all) + "";
			player.sendOverlayMessage(Component.literal(boon.says + " (" + sum + " from statues)").withStyle(boon.colour));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6f, 1.8f);
		}
		return true;
	}

	static ItemStack potion() {
		var stack = PotionContents.createItemStack(Items.POTION, Potions.HEALING);
		stack.set(DataComponents.MAX_STACK_SIZE, 16);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("Health Potion").withStyle(s -> s.withItalic(false)));
		return stack;
	}

	/** One of those from their pockets. Whether there was one. */
	static boolean take(ServerPlayer player, Item what) {
		var bag = player.getInventory();
		for (int i = 0; i < bag.getContainerSize(); i++) if (bag.getItem(i).is(what)) {
			bag.removeItem(i, 1);
			return true;
		}
		return false;
	}

	static int count(ServerPlayer player, Item what) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (player.getInventory().getItem(i).is(what)) n += player.getInventory().getItem(i).getCount();
		return n;
	}

	// ---- using them --------------------------------------------------------------------------

	/** The right mouse button, with something in that hand. Whether it's ours to deal with. */
	static boolean used(ServerPlayer player, InteractionHand hand) {
		if (HeroMoves.fighter(player) == null || player.isSpectator()) return false;
		var stack = player.getItemInHand(hand);
		if (hand == InteractionHand.OFF_HAND && Uses.weapon(stack)) Gears.shoot(player);
		else if (Uses.supply(stack)) use(player, stack);
		else return false;
		return true;
	}

	/** Uses one of a stack of theirs. Whether it did. */
	static boolean use(ServerPlayer player, ItemStack stack) {
		var by = Spells.Caster.of(player);
		if (by == null || by.fighter() == null || by.fighter().helpless() || player.getCooldowns().isOnCooldown(stack)) return false;
		if (stack.is(Items.APPLE)) return heals(player, stack, APPLE, EATS);
		if (stack.is(Items.POTION)) return heals(player, stack, POTION, DRINKS);
		var from = Hits.blocks(by.gun());
		if (stack.is(Items.SNOWBALL)) {
			used(player, stack, THROWS);
			player.level().playSound(null, from.x, from.y, from.z, SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.6f, 0.6f);
			Gears.thrown(by, EntityTypes.SNOWBALL, 36, (who, at) -> {
				player.level().sendParticles(ParticleTypes.ITEM_SNOWBALL, at.x, at.y, at.z, 10, 0.15, 0.15, 0.15, 0.1);
				if (!(who instanceof LivingEntity to) || !Spells.may(player, to)) return;
				Combat.damage(to, new Combat.Blow(player, SNOW, Combat.Kind.ABILITY, false, at, from));
				Combat.effect(to, Effect.SLOW, SNOW_SLOWS, SNOW_FOR);
			});
			return true;
		}
		return false;
	}

	private static boolean heals(ServerPlayer player, ItemStack stack, double share, int again) {
		if (Combat.health(player) >= Combat.most(player) - 1) {
			player.sendOverlayMessage(Component.literal("You're not hurt").withStyle(ChatFormatting.GRAY));
			return false;
		}
		used(player, stack, again);
		Combat.heal(player, Combat.most(player) * share);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), share == APPLE ? SoundEvents.GENERIC_EAT.value() : SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.7f, 1);
		player.level().sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.6, player.getZ(), 3, 0.3, 0.2, 0.3, 0);
		return true;
	}

	private static void used(ServerPlayer player, ItemStack stack, int again) {
		player.getCooldowns().addCooldown(stack, again);
		stack.shrink(1);
	}
}
