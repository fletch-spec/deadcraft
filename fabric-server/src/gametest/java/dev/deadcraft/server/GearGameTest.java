package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Press;
import dev.deadcraft.move.HeroMove;
import dev.deadcraft.server.match.Gear;
import dev.deadcraft.server.match.Gear.Place;
import dev.deadcraft.server.match.Gear.Sort;
import dev.deadcraft.server.match.Hero;
import dev.deadcraft.server.match.Loot;
import dev.deadcraft.server.match.Match;
import dev.deadcraft.server.match.Match.Phase;
import java.util.List;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Minecraft's weapons, armour and things to use up, on heroes. */
final class GearGameTest {
	private static final Match.Rules RULES = new Match.Rules(2, 0, 90_000, 90_000, 95_000, 5, 90_000, 30, 0, 96_000, 97_000);

	private final GameTestHelper test;
	private final MinecraftServer server;
	private MatchRunner runner;
	private ServerPlayer a, b;
	private int ticks, before;
	private double health, first, most;

	GearGameTest(GameTestHelper test) {
		this.test = test;
		server = test.getLevel().getServer();
	}

	private void check(boolean ok, String what) {
		test.assertTrue(ok, what);
	}

	private Vec3 at(double x, double z) {
		var o = runner.arena().origin();
		return new Vec3(o.getX() + 20.5 + x, o.getY(), o.getZ() + 20.5 + z);
	}

	private void stand(ServerPlayer p, Vec3 at) {
		HeroMoves.change(p, h -> h.vx = h.vy = h.vz = 0);
		p.connection.teleport(at.x, at.y, at.z, p.getYRot(), 0);
	}

	/** Some steps with those keys, looking at the other one. */
	private void steps(ServerPlayer p, int n, int keys) {
		var to = (p == a ? b : a).position().subtract(p.position());
		// What they shoot or throw starts to the right of them.
		float yaw = (float) (Math.toDegrees(Math.atan2(-to.x, to.z)) - Math.toDegrees(Math.atan2(35, to.horizontalDistance() * 64)));
		HeroMoves.drive(p, n, List.of(), r -> new Press(yaw, keys, yaw, 6));
	}

	private List<ItemEntity> lying(double near) {
		return a.level().getEntitiesOfClass(ItemEntity.class, new AABB(a.position(), a.position()).inflate(near));
	}

	private void use(ServerPlayer p, InteractionHand hand) {
		p.gameMode.useItem(p, p.level(), p.getItemInHand(hand), hand);
	}

	private void hold(ServerPlayer p, ItemStack stack) {
		p.getInventory().setSelectedSlot(0);
		p.getInventory().setItem(0, stack);
		p.getCooldowns().removeCooldown(p.getCooldowns().getCooldownGroup(stack));
	}

	void gear(GameTestSequence play) {
		play.thenExecute(() -> {
			HeroMoves.clock = () -> ticks / 20.0;
			EachTick.run(() -> ticks++);
			var arena = ArenaWorld.own(server) == null ? ArenaWorld.load(server) : ArenaWorld.own(server);
			try {
				if (arena == null) arena = ArenaWorld.build(server, new net.minecraft.core.BlockPos(0, 100, 0), true);
			} catch (ArenaWorld.CantBuild e) {
				throw new IllegalStateException(e);
			}
			runner = DhgServer.use(server, arena, RULES);
			runner.play(false);
			Bots.paused = true;
			check(Bots.set(server, 2) == null, "two bots");
			a = server.getPlayerList().getPlayerByName("Bot1");
			b = server.getPlayerList().getPlayerByName("Bot2");
		}).thenIdle(3).thenExecute(() -> check(runner.pick(a, Hero.HAZE) == null && runner.pick(b, Hero.ABRAMS) == null && runner.start() == null, "begins"))
			.thenWaitUntil(() -> check(runner.match().phase() == Phase.RUNNING && HeroMoves.moves(a) && HeroMoves.moves(b), "begun")).thenIdle(2);
		play.thenExecute(() -> {
			stand(a, at(0, 0));
			stand(b, at(0, 6));
			// Worn at once; two alike make the next better.
			Gears.give(a, new Gear(Sort.SWORD, 1, 1));
			Gears.give(a, new Gear(Sort.SWORD, 1, 1));
			check(a.getOffhandItem().is(Items.GOLDEN_SWORD) && Gears.worn(a, Place.HAND).equals(new Gear(Sort.SWORD, 2, 2)), "two iron swords are a gold one: " + a.getOffhandItem());
			check(a.getOffhandItem().has(net.minecraft.core.component.DataComponents.UNBREAKABLE), "for ever");
			Gears.give(b, new Gear(Sort.CHESTPLATE, 4, 4));
			check(b.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE), "worn");
		}).thenIdle(2).thenExecute(() -> {
			double off = 1 - new Gear(Sort.CHESTPLATE, 4, 4).adds(dev.deadcraft.fight.Boost.BULLET_ARMOUR);
			for (var kind : Combat.Kind.values()) {
				double did = Combat.damage(b, new Combat.Blow(a, 100, kind, false, b.position(), a.position()));
				check(Math.abs(did - 100 * off) < 0.01 && off < 0.9, "armour against " + kind + ": " + did);
			}
			check(Math.abs(HeroMoves.fighter(a).boost(dev.deadcraft.fight.Boost.MELEE_DAMAGE) - new Gear(Sort.SWORD, 2, 2).adds(dev.deadcraft.fight.Boost.MELEE_DAMAGE)) < 1e-9, "a sword makes blows stronger");
			// Another weapon in its place, and the old one hovers there.
			Gears.give(a, new Gear(Sort.AXE, 1, 0));
			check(a.getOffhandItem().is(Items.IRON_AXE) && lying(3).size() == 1 && lying(3).getFirst().getItem().is(Items.GOLDEN_SWORD), "the one before lies there: " + a.getOffhandItem() + lying(6).stream().map(i -> i.getItem() + " " + i.position()).toList() + a.position());
			lying(9).forEach(ItemEntity::discard);
			// Put into a pocket it goes back; a second one can't be kept.
			a.getInventory().setItem(20, a.getOffhandItem().copy());
			a.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			a.getInventory().setItem(5, Gears.stack(new Gear(Sort.SWORD, 1, 0)));
		}).thenIdle(2).thenExecute(() -> {
			check(Gears.worn(a, Place.HAND) != null && a.getInventory().getItem(5).isEmpty() && a.getInventory().getItem(20).isEmpty(), "one weapon at a time");
			check(lying(3).size() == 1, "the other on the ground: " + lying(3).size());
			lying(9).forEach(ItemEntity::discard);
			Gears.remove(a, Gears.worn(a, Place.HAND));
			Gears.give(a, new Gear(Sort.AXE, 3, 0));
			stand(b, at(0, 1.6));
			health = Combat.health(b);
			// The melee key is the fists', the right mouse button the weapon's.
			double adds = Gears.worn(a, Place.HAND).adds(dev.deadcraft.fight.Boost.MELEE_DAMAGE);
			check(adds > 0 && Gears.sheathed(a) == adds, "fists: nothing more for an axe on the back");
			Gears.blade(a);
			check(Gears.sheathed(a) == 0, "with the axe");
			Gears.fists(a);
			check(Gears.sheathed(a) == adds, "fists again");
			Gears.blade(a);
			steps(a, 2, 0);
			steps(a, 1, Press.MELEE);
		}).thenIdle(1).thenExecute(() -> steps(a, 40, 0)).thenIdle(2).thenExecute(() -> {
			check(Combat.health(b) < health && HeroMoves.fighter(b).has(Effect.BULLET_WEAK), "a blow with an axe leaves them open to bullets: " + health + " " + Combat.health(b));
			// Or they would take it.
			stand(b, at(0, 6));
			// What lies about: better of the same kind is taken as one goes, something else isn't by accident, worse never.
			Gears.drop(a.level(), a.position(), new Gear(Sort.AXE, 1, 0)).setNoPickUpDelay();
		}).thenIdle(12).thenExecute(() -> {
			check(lying(6).size() == 1 && Gears.worn(a, Place.HAND).quality() == 3, "a worse one stays there: " + lying(9) + " " + a.position() + Gears.worn(a, Place.HAND));
			lying(9).forEach(ItemEntity::discard);
			Gears.drop(a.level(), a.position(), new Gear(Sort.AXE, 3, 0)).setNoPickUpDelay();
		}).thenIdle(12).thenExecute(() -> {
			check(lying(3).isEmpty() && Gears.worn(a, Place.HAND).equals(new Gear(Sort.AXE, 4, 0)), "an equal one makes it better");
			Gears.drop(a.level(), a.position(), new Gear(Sort.BOW, 1, 2)).setNoPickUpDelay();
		}).thenIdle(12).thenExecute(() -> {
			check(lying(3).size() == 1 && Gears.worn(a, Place.HAND).sort() == Sort.AXE, "another kind stays there");
			Gears.take(a);
			check(Gears.worn(a, Place.HAND).equals(new Gear(Sort.BOW, 1, 2)) && lying(3).size() == 1 && lying(3).getFirst().getItem().is(Items.NETHERITE_AXE), "until the key is pressed: then they change places");
			lying(9).forEach(ItemEntity::discard);
			stand(b, at(0, 6));
			health = Combat.health(b);
			use(a, InteractionHand.OFF_HAND);
		}).thenIdle(12).thenExecute(() -> {
			check(Combat.health(b) >= health, "no arrows, no shot");
			a.getInventory().setItem(3, new ItemStack(Items.ARROW, 5));
			steps(a, 2, 0);
			health = Combat.health(b);
			use(a, InteractionHand.OFF_HAND);
			use(a, InteractionHand.OFF_HAND);
			check(Supplies.count(a, Items.ARROW) == 4, "one arrow, and then it has to be drawn again: " + Supplies.count(a, Items.ARROW));
		}).thenIdle(14).thenExecute(() -> {
			double off = 1 - new Gear(Sort.CHESTPLATE, 4, 4).adds(dev.deadcraft.fight.Boost.BULLET_ARMOUR), did = new Gear(Sort.BOW, 1, 2).damage(1) * off * (1 + HeroMoves.fighter(b).amount(Effect.BULLET_WEAK));
			check(Math.abs(health - Combat.health(b) - did) < 3, "an arrow hits: " + (health - Combat.health(b)) + ", not " + did);
			check(a.level().getEntities((net.minecraft.world.entity.Entity) null, new AABB(a.position(), a.position()).inflate(40), e -> e instanceof Bolt).isEmpty(), "and is gone");
			// With the melee key: drawn for a second it does twice that.
			first = health - Combat.health(b);
			Combat.heal(b, 9999);
			Gears.loose(a);
			check(Supplies.count(a, Items.ARROW) == 4, "not drawn, not shot");
			a.getCooldowns().removeCooldown(a.getCooldowns().getCooldownGroup(a.getOffhandItem()));
			Gears.draw(a);
			health = Combat.health(b);
		}).thenIdle(21).thenExecute(() -> {
			Gears.loose(a);
			check(Supplies.count(a, Items.ARROW) == 3, "shot when let go");
		}).thenIdle(14).thenExecute(() -> {
			double did = health - Combat.health(b);
			check(did > first * 1.6 && did < first * 2.2, "a drawn one does about twice as much: " + did + " after " + first);
			Combat.heal(b, 9999);
			hold(a, new ItemStack(Items.SNOWBALL, 5));
			use(a, InteractionHand.MAIN_HAND);
			check(a.getMainHandItem().getCount() == 4, "one snowball thrown");
		}).thenIdle(12).thenExecute(() -> {
			check(Combat.health(b) < Combat.most(b) && HeroMoves.fighter(b).has(Effect.SLOW), "it slows them");
			// What a statue leaves to make one stronger counts at once, adds up, and is kept.
			most = Combat.most(a);
			for (int i = 0; i < 2; i++) for (var boon : Supplies.Boon.values()) {
				var lies = new ItemEntity(a.level(), a.getX(), a.getY(), a.getZ(), boon.stack());
				check(Supplies.touched(a, lies) && lies.isRemoved(), "taken: " + boon);
			}
			Lasting.fell(a);
		}).thenIdle(2).thenExecute(() -> {
			check(Combat.most(a) == most + 40 && Lasting.sum(a, dev.deadcraft.fight.Boost.SPIRIT) == 4 && Math.abs(Lasting.sum(a, dev.deadcraft.fight.Boost.BULLET_DAMAGE) - 0.04) < 1e-9, "two of each: " + most + " " + Combat.most(a));
			check(!Supplies.touched(a, new ItemEntity(a.level(), a.getX(), a.getY(), a.getZ(), new ItemStack(Items.APPLE))), "an apple is for the pockets");
			Combat.damage(a, new Combat.Blow(b, 400, Combat.Kind.ABILITY, false, a.position(), b.position()));
			health = Combat.health(a);
			hold(a, Supplies.potion());
			use(a, InteractionHand.MAIN_HAND);
			check(Combat.health(a) > health + 0.3 * Combat.most(a) && a.getMainHandItem().isEmpty(), "a potion heals: " + health + " " + Combat.health(a));
			hold(a, new ItemStack(Items.APPLE, 2));
			health = Combat.health(a);
			use(a, InteractionHand.MAIN_HAND);
			check(Combat.health(a) > health && a.getMainHandItem().getCount() == 1, "so does an apple");
			Combat.heal(a, 9999);
			hold(a, new ItemStack(Items.APPLE, 2));
			use(a, InteractionHand.MAIN_HAND);
			check(a.getMainHandItem().getCount() == 2, "nobody eats for nothing");
			// Statues: broken by a blow and by a shot, and they leave something.
			before = runner.props().standing();
		}).thenWaitUntil(() -> check(runner.props().box(false) != null, "a statue near")).thenExecute(() -> {
			int souls = Combat.souls(a);
			var box = runner.props().box(false);
			var where = box.position();
			runner.punched(a, box);
			check(runner.props().standing() == before - 1 && runner.rolls().open(a.getUUID()) == 0, "a blow breaks a statue, and there's no roll for it");
			check(Combat.souls(a) == souls + MatchRunner.STATUE_SOULS, "souls for it");
			var left = a.level().getEntitiesOfClass(ItemEntity.class, new AABB(where, where).inflate(3));
			check(left.size() == 1 && (dev.deadcraft.net.Uses.supply(left.getFirst().getItem()) || left.getFirst().getItem().is(Items.ARROW) || left.getFirst().hasCustomName()), "something lies there: " + left);
			// Machines: one of three, all of them enhanced, of both kinds.
			var random = new java.util.Random(4);
			int gear = 0, items = 0;
			for (int i = 0; i < 300; i++) {
				var three = Prize.roll(a, Loot.From.MACHINE, true, i / 20.0, random);
				check(three.size() == 3 && three.stream().allMatch(Prize::enhanced), "three enhanced ones");
				check(three.stream().map(Prize::name).distinct().count() == 3, "all different: " + three);
				gear += (int) three.stream().filter(p -> p instanceof Gears.Offered).count();
				items += (int) three.stream().filter(p -> p instanceof Prize.Item).count();
				check(three.stream().anyMatch(p -> p instanceof Prize.Item), "never only Minecraft's");
			}
			check(gear > 240 && gear < 450 && gear + items == 900, "mixed: " + gear + " and " + items);
			// Whoever takes them out gets one of theirs, and they come back without it.
			a.getInventory().clearContent();
			b.getInventory().clearContent();
			Gears.give(b, new Gear(Sort.HELMET, 2, 1));
			Carried.give(b, new Loot.Had(Loot.of("upgrade_health"), false));
			Carried.give(b, new Loot.Had(Loot.of("upgrade_chonky"), true));
			check(b.getInventory().getItem(9).is(Items.SLIME_BALL) && b.getInventory().getItem(0).isEmpty(), "the hotbar stays free for what's used up");
			Combat.damage(b, new Combat.Blow(a, 99_999, Combat.Kind.BULLET, false, b.position(), a.position()));
			var choices = runner.rolls().choices(a);
			check(b.isSpectator() && choices.size() == 3 && choices.stream().allMatch(p -> p instanceof Prize.Taken), "three of theirs: " + choices);
			int helmet = choices.stream().map(Prize::name).toList().indexOf("Gold Helmet");
			check(helmet >= 0 && runner.take(a, 0, helmet) == null, "the helmet");
			check(new Gear(Sort.HELMET, 2, 1).equals(Gears.worn(a, Place.HEAD)) && Gears.worn(b, Place.HEAD) == null && Carried.of(b).size() == 2, "is theirs now, and the rest isn't");
		}).thenWaitUntil(() -> check(runner.match().isAlive(b.getUUID()) && !b.isSpectator(), "back")).thenExecute(() -> {
			check(Carried.of(b).size() == 2 && Gears.worn(b, Place.HEAD) == null, "with the rest: " + Carried.of(b) + " " + Gears.worn(b) + " " + runner.match().phase());
			runner.match().stop();
		}).thenWaitUntil(() -> check(runner.match().phase() == Phase.LOBBY, "over")).thenExecute(() -> {
			check(Gears.worn(a).isEmpty(), "nothing carried over");
			Bots.set(server, 0);
			Bots.paused = false;
			HeroMoves.clock = () -> System.nanoTime() / 1e9;
		});
	}
}
