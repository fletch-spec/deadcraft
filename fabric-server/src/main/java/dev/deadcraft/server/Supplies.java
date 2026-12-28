package dev.deadcraft.server;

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
	private static final int EATS = 30, DRINKS = 160, THROWS = 8, BLOWS = 14;
	private static final double SNOW = 14, SNOW_SLOWS = 0.3, SNOW_FOR = 1.5;
	/** A wind charge throws whoever is this near, its owner too: so fast from it and up, blocks a second. */
	private static final double WIND = 3.5, WIND_HURTS = 18, AWAY = 9, UP = 11;

	private Supplies() {}

	// ---- from a statue -----------------------------------------------------------------------

	/** Something hovers where it stood; arrows sooner for someone who can shoot them. */
	static ItemEntity leave(ServerPlayer for_, Vec3 at, Random random) {
		var weapon = Gears.worn(for_, Gear.Place.HAND);
		int arrows = weapon != null && weapon.sort().arrows() ? 45 : 12, n = random.nextInt(88 + arrows);
		var stack = n < 28 ? new ItemStack(Items.APPLE, 2) : n < 48 ? potion() : n < 68 ? new ItemStack(Items.SNOWBALL, 5) : n < 88 ? new ItemStack(Items.WIND_CHARGE, 3) : new ItemStack(Items.ARROW, 8);
		var level = for_.level();
		var item = new ItemEntity(level, at.x, at.y + 0.5, at.z, stack, random.nextGaussian() * 0.04, 0.2, random.nextGaussian() * 0.04);
		item.setPickUpDelay(10);
		level.addFreshEntity(item);
		return item;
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
		if (!stack.is(Items.WIND_CHARGE)) return false;
		used(player, stack, BLOWS);
		player.level().playSound(null, from.x, from.y, from.z, SoundEvents.WIND_CHARGE_THROW, SoundSource.PLAYERS, 0.6f, 0.7f);
		Gears.thrown(by, EntityTypes.WIND_CHARGE, 40, (who, at) -> burst(player, at));
		return true;
	}

	/** Like Minecraft's, but for heroes, and it moves no block. */
	private static void burst(ServerPlayer by, Vec3 at) {
		by.level().sendParticles(ParticleTypes.GUST_EMITTER_SMALL, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		by.level().playSound(null, at.x, at.y, at.z, SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1, 1);
		for (var e : Spells.around(by, at, WIND, true)) {
			Combat.damage(e, new Combat.Blow(by, WIND_HURTS, Combat.Kind.ABILITY, false, at, at));
			if (!Combat.steady.test(e)) push(e, at);
		}
		if (Spells.far(by, at) <= WIND && by.isAlive() && !by.isSpectator()) push(by, at);
	}

	private static void push(LivingEntity e, Vec3 from) {
		var away = Spells.middle(e).subtract(from);
		double share = 1 - 0.5 * Math.min(1, away.length() / WIND);
		var flat = new Vec3(away.x, 0, away.z);
		flat = flat.length() < 0.1 ? Vec3.ZERO : flat.normalize().scale(AWAY * share);
		Spells.push(e, flat.add(0, UP * share, 0));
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
