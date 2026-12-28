package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.net.Payloads.Struck;
import dev.deadcraft.server.match.Loot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The doors everything that happens to a hero goes through: {@link #damage}, {@link #heal}, {@link #effect}, {@link #souls}, {@link #item}
 * and {@link #casts}. Guns and melee come by {@link Hits}; abilities, creatures and items are to use the same.
 *
 * <p>A hero has Deadlock's health, kept here. Minecraft's own is a share of it, for whatever in Minecraft looks at that; and whatever in
 * Minecraft changes it (a sword, a fall, the border, an apple) changes the hero's by the same share.
 */
public final class Combat {
	public enum Kind { BULLET, MELEE, ABILITY }

	/** {@code from}: null for nobody; {@code at}: where it hits, {@code origin}: where it comes from, blocks. */
	public record Blow(ServerPlayer from, double amount, Kind kind, boolean head, Vec3 at, Vec3 origin) {}

	/** Minecraft's creatures have a tenth of a hero's health or less: what a hero's damage is to them. */
	private static final double TO_CREATURES = 0.1;
	/** Minecraft hears of a hero's health in steps this big. */
	private static final float STEP = 0.2f;
	/** Nothing wakes a sleeper sooner than that, and then it takes them this long, seconds. */
	private static final double MIN_SLEEP = 0.2, WAKES_UP = 0.1;
	/** Everyone hears everyone's health again after this many ticks, whether or not it's changed. */
	private static final int AGAIN = 40;
	/** Being pushed off something counts for whoever hurt them, for this many ticks. */
	private static final int CREDIT = 100;

	private static final class Life {
		final ServerPlayer player;
		final Arms arms;
		double health, most;
		int souls, level = 1;
		/** The level that {@code most} was reckoned with. */
		int counted = 1;
		/** What stands before their health, each until its time. */
		final List<double[]> barriers = new ArrayList<>();
		double slept = -99;
		/** Minecraft's health, as last seen or set here. */
		float shown;
		Payloads.Vitals told;

		Life(ServerPlayer player, Arms arms) {
			this.player = player;
			this.arms = arms;
		}
	}

	/** Told together at the end of the tick, or Abrams would be told of nine pellets one by one. */
	private record Pair(UUID to, int about, boolean victim) {}

	private static final class Sum {
		double damage;
		int how;
		Vec3 at;
	}

	private static final Map<UUID, Life> lives = new HashMap<>();
	private static final Map<String, Spell[]> casts = new HashMap<>();
	private static final Random random = new Random();
	private static final Map<Pair, Sum> news = new LinkedHashMap<>();

	/** For tests: every blow that counted, and what it did. */
	static java.util.function.BiConsumer<Blow, Double> watch = (blow, amount) -> {};
	/** And whom it was. */
	static LivingEntity struck;

	private Combat() {}

	static void clear() {
		for (var id : lives.keySet()) for (var spells : casts.values()) for (var s : spells) if (s != null) s.forget(id);
		lives.clear();
		news.clear();
		Carried.clear();
	}

	static void left(ServerPlayer player) {
		lives.remove(player.getUUID());
		Carried.left(player);
		drop(player);
	}

	/** Theirs; null for whoever isn't a hero. */
	private static Life life(ServerPlayer player) {
		var hero = HeroMoves.on() ? HeroMoves.hero(player) : null;
		if (hero == null || player.isCreative()) {
			lives.remove(player.getUUID());
			return null;
		}
		var life = lives.get(player.getUUID());
		if (life == null || life.player != player || !life.arms.hero().equals(hero.fileName())) {
			var before = life;
			life = new Life(player, Arms.of(hero.fileName()));
			if (before != null) life.souls = before.souls;
			life.level = Arms.level(life.souls);
			life.counted = life.level;
			life.most = most(life);
			// Another hero in the middle of it all is as hurt as the one before.
			life.health = life.most * (player.isAlive() ? player.getHealth() / player.getMaxHealth() : 1);
			life.shown = player.getHealth();
			lives.put(player.getUUID(), life);
		}
		read(life);
		return life;
	}

	private static double most(Life l) {
		var f = HeroMoves.fighter(l.player);
		double most = l.arms.health(l.level);
		return f == null ? most : most * (1 + f.boost(Boost.HEALTH)) + f.boost(Boost.MORE_HEALTH);
	}

	/** Their level or what adds to their health has changed. What a level adds they have at once; with an item they're as hurt as before, or taking it out and back would heal. */
	private static void grow(Life l) {
		double most = most(l), more = Math.max(0, l.arms.health(l.level) - l.arms.health(l.counted));
		l.counted = l.level;
		if (most == l.most) return;
		l.health = Math.clamp(l.health * (most - more) / l.most + more, Math.min(1, l.health), most);
		l.most = most;
		show(l);
	}

	/** Whatever Minecraft has done to its health in the meantime. */
	private static void read(Life l) {
		float now = l.player.getHealth();
		if (now == l.shown) return;
		l.health = now <= 0 ? 0 : Math.clamp(l.health + (now - l.shown) / l.player.getMaxHealth() * l.most, 1, l.most);
		if (now >= l.player.getMaxHealth()) l.health = l.most;
		l.shown = now;
	}

	private static void show(Life l) {
		if (!l.player.isAlive()) return;
		float most = l.player.getMaxHealth(), share = (float) (l.health / l.most) * most;
		float to = l.health >= l.most ? most : Math.clamp((float) Math.ceil(share / STEP) * STEP, STEP, most);
		if (to != l.player.getHealth()) l.player.setHealth(to);
		l.shown = l.player.getHealth();
	}

	public static double health(ServerPlayer player) {
		var l = life(player);
		return l == null ? player.getHealth() : l.health;
	}

	public static double most(ServerPlayer player) {
		var l = life(player);
		return l == null ? player.getMaxHealth() : l.most;
	}

	public static int level(ServerPlayer player) {
		var l = life(player);
		return l == null ? 1 : l.level;
	}

	static int souls(ServerPlayer player) {
		var l = life(player);
		return l == null ? 0 : l.souls;
	}

	/** Whatever they were doing is over, and what their abilities had begun: they're another hero from here on, or begin again, or are gone. */
	static void drop(ServerPlayer player) {
		Spells.forget(player);
		for (var spells : casts.values()) for (var s : spells) if (s != null) s.forget(player.getUUID());
		var fighter = HeroMoves.fighter(player);
		var hero = HeroMoves.move(player);
		if (fighter != null && hero != null) fighter.stop(hero);
	}

	/** Back from a fall: as {@link #fresh}, but with the souls they have. */
	static void again(ServerPlayer player) {
		int souls = souls(player);
		begin(player);
		souls(player, souls);
		heal(player, 1e9);
	}

	/** Back to how a match begins: no souls, all their health, nothing put on them. */
	static void fresh(ServerPlayer player) {
		Lasting.left(player);
		begin(player);
	}

	private static void begin(ServerPlayer player) {
		player.setHealth(player.getMaxHealth());
		lives.remove(player.getUUID());
		life(player);
		drop(player);
		var fighter = HeroMoves.fighter(player);
		if (fighter == null) return;
		fighter.fresh();
		fighter.level(shownLevel(lives.get(player.getUUID())));
		HeroMoves.changed(player);
	}

	// ---- the doors ---------------------------------------------------------------------------

	/** Hurts them, if the match and Minecraft allow it. How much it was in the end; 0 for not at all. */
	public static double damage(LivingEntity target, Blow blow) {
		if (!target.isAlive() || !(target.level() instanceof ServerLevel level)) return 0;
		var source = blow.from == null ? level.damageSources().generic() : level.damageSources().playerAttack(blow.from);
		if (!(target instanceof ServerPlayer player)) {
			var by = by(blow, target);
			double amount = blow.amount + adds(by, target, blow);
			// Minecraft lets nothing be hurt again for half a second: a gun would hit twice a second.
			target.damageCooldownTime = 0;
			if (!target.hurtServer(level, source, (float) (amount * TO_CREATURES))) return 0;
			tell(blow, target, amount, target.isAlive() ? 0 : Struck.KILLED);
			counted(by, target, blow, amount);
			return amount;
		}
		if (player.isSpectator() || player.isCreative() || player.isInvulnerable() || blow.from != null && blow.from != player && !blow.from.canHarmPlayer(player)) return 0;
		var runner = DhgServer.runner();
		if (runner != null && !runner.allowDamage(player, source)) return 0;
		var l = life(player);
		if (l == null) return 0;
		var fighter = HeroMoves.fighter(player);
		boolean ability = blow.kind == Kind.ABILITY;
		if (fighter != null && blow.kind == Kind.BULLET && random.nextDouble() < fighter.amount(Effect.EVASION)) return 0;
		var by = by(blow, player);
		double amount = blow.amount + adds(by, player, blow);
		if (fighter != null) amount *= (1 + fighter.amount(Effect.WEAK)) * (1 + fighter.amount(ability ? Effect.ABILITY_WEAK : Effect.BULLET_WEAK)) * (1 - fighter.amount(ability ? Effect.ABILITY_GUARD : Effect.BULLET_GUARD))
			* (1 - Math.min(0.9, fighter.boost(ability ? Boost.ABILITY_ARMOUR : Boost.BULLET_ARMOUR))) * (blow.kind == Kind.MELEE ? 1 - Math.min(0.9, fighter.boost(Boost.MELEE_ARMOUR)) : 1);
		if (by != null && runner != null && runner.match().rules().staged()) amount *= dev.deadcraft.server.match.Balance.of(by.fighter().arms.hero(), ability, l.arms.hero());
		if (!(amount > 0)) return 0;
		if (blow.from != null && blow.from != player) player.setLastHurtByPlayer(blow.from, CREDIT);
		double now = HeroMoves.now(), left = amount;
		for (var b : l.barriers) {
			double takes = b[1] > now ? Math.min(b[0], left) : 0;
			b[0] -= takes;
			left -= takes;
		}
		l.health -= left;
		if (fighter != null && fighter.has(Effect.SLEEP) && now - l.slept > MIN_SLEEP) {
			fighter.take(Effect.SLEEP);
			fighter.put(Effect.STUN, 1, WAKES_UP);
			HeroMoves.changed(player);
		}
		Stealth.hurt(player);
		if (l.health > 0) {
			show(l);
			tell(blow, player, amount, 0);
			counted(by, player, blow, amount);
			var on = Spells.Caster.of(player);
			if (on != null) for (var s : spells(on.fighter())) s.hurt(on, blow, amount);
			return amount;
		}
		// Minecraft does the dying, and the match hears of it as of any other.
		l.health = 1;
		tell(blow, player, amount, Struck.KILLED);
		player.damageCooldownTime = 0;
		player.hurtServer(level, source, Float.MAX_VALUE);
		counted(by, player, blow, amount);
		return amount;
	}

	/** Whoever's blow it is, for their abilities; null for nobody's, or one's own. */
	private static Spells.Caster by(Blow blow, LivingEntity to) {
		return blow.from == null || blow.from == to ? null : Spells.Caster.of(blow.from);
	}

	private static double adds(Spells.Caster by, LivingEntity to, Blow blow) {
		double more = 0;
		if (by != null) for (var s : spells(by.fighter())) more += s.adds(by, to, blow);
		return more;
	}

	/** What a blow that counted does for whoever's it is. */
	private static void counted(Spells.Caster by, LivingEntity to, Blow blow, double amount) {
		if (by == null) return;
		var f = by.fighter();
		if (blow.kind == Kind.BULLET) heal(by.player(), amount * (f.sum(Effect.LIFESTEAL) + f.boost(Boost.LIFESTEAL)));
		if (blow.kind == Kind.MELEE) heal(by.player(), amount * f.boost(Boost.MELEE_LIFESTEAL));
		if (blow.kind == Kind.ABILITY) heal(by.player(), amount * f.boost(Boost.ABILITY_LIFESTEAL));
		for (var s : spells(f)) s.hit(by, to, blow, amount);
	}

	/** What they can do now, by {@link Fighter#tier}. */
	private static List<Spell> spells(Fighter f) {
		var four = casts.get(f.arms.hero());
		if (four == null) return List.of();
		var there = new ArrayList<Spell>();
		for (int i = 0; i < four.length; i++) if (four[i] != null && f.tier(i) >= 0) there.add(four[i]);
		return there;
	}

	/** Takes the next damage in place of their health. */
	public static void barrier(ServerPlayer player, double amount, double seconds) {
		var l = life(player);
		if (l != null && amount > 0) l.barriers.add(new double[] {amount, HeroMoves.now() + seconds});
	}

	/** What's left of all of those. */
	public static double barrier(ServerPlayer player) {
		var l = life(player);
		double now = HeroMoves.now();
		return l == null ? 0 : l.barriers.stream().filter(b -> b[1] > now).mapToDouble(b -> b[0]).sum();
	}

	public static void heal(ServerPlayer player, double amount) {
		var l = life(player);
		if (l == null || !player.isAlive()) return;
		var fighter = HeroMoves.fighter(player);
		if (fighter != null) amount *= 1 - fighter.amount(Effect.UNHEALING);
		if (!(amount > 0)) return;
		l.health = Math.min(l.most, l.health + amount);
		show(l);
	}

	/** Puts something on them for a while. */
	public static void effect(ServerPlayer player, Effect effect, double amount, double seconds) {
		var fighter = HeroMoves.fighter(player);
		if (fighter == null) return;
		fighter.put(effect, amount, seconds);
		var l = life(player);
		if (l != null && effect == Effect.SLEEP) l.slept = HeroMoves.now();
		HeroMoves.changed(player);
	}

	/** On whoever it is. Of Minecraft's creatures, those that aren't {@link #steady} are slowed, or stopped, by Minecraft's own slowness. */
	public static void effect(LivingEntity target, Effect effect, double amount, double seconds) {
		if (target instanceof ServerPlayer player) {
			effect(player, effect, amount, seconds);
			return;
		}
		if (steady.test(target)) return;
		int ticks = (int) Math.ceil(seconds * 20);
		switch (effect) {
			case SLOW -> target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, Math.clamp(Math.round(amount / 0.15) - 1, 0, 5), false, false));
			case STUN, SLEEP, LIFTED -> {
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 9, false, false));
				target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 9, false, false));
			}
			default -> {}
		}
	}

	/** Creatures nothing slows or stops: bosses. */
	static java.util.function.Predicate<LivingEntity> steady = e -> false;

	/** Souls make levels, and those health and damage. What a new level adds to their health they have at once. */
	public static void souls(ServerPlayer player, int souls) {
		var l = life(player);
		if (l == null) return;
		l.souls = Math.max(0, l.souls + souls);
		l.level = Arms.level(l.souls);
		learn(l);
		grow(l);
		Todo.level(player, l.level);
	}

	/** What their level is for their abilities. In the lobby, and where there's no match at all, everyone has everything, to try it. */
	private static int shownLevel(Life l) {
		var runner = DhgServer.runner();
		boolean trying = runner == null || runner.match().phase() == dev.deadcraft.server.match.Match.Phase.LOBBY;
		return l == null ? 1 : trying && l.souls == 0 ? Arms.LEVEL_MOST : l.level;
	}

	private static void learn(Life l) {
		var f = HeroMoves.fighter(l.player);
		int level = shownLevel(l);
		if (f == null || f.level() == level) return;
		f.level(level);
		HeroMoves.changed(l.player);
	}

	/** A Deadlock item, into their pockets. */
	public static void item(ServerPlayer player, Loot.Item item) {
		Carried.give(player, new Loot.Had(item, false));
	}

	/** What a hero's four abilities do on the server; null for those that do nothing there. */
	static void casts(String hero, Spell... four) {
		casts.put(hero, four);
	}

	/** After each of their steps. */
	static void cast(ServerPlayer player, Fighter fighter) {
		var four = casts.get(fighter.arms.hero());
		if (four == null) return;
		Spells.Caster by = null;
		for (int i = 0; i < four.length; i++) {
			if (four[i] == null) continue;
			int happened = fighter.happened >> i & (Fighter.BEGAN | Fighter.CAST | Fighter.ENDED);
			if (happened == 0 && !fighter.casting(i)) continue;
			if (by == null) by = Spells.Caster.of(player);
			if ((happened & Fighter.BEGAN) != 0) four[i].begins(by);
			if ((happened & Fighter.CAST) != 0) four[i].cast(by);
			if (fighter.casting(i)) four[i].step(by);
			if ((happened & Fighter.ENDED) != 0) four[i].over(by);
		}
	}

	/** Their melee ran into someone's parry. */
	static void parried(ServerPlayer by, ServerPlayer target, Vec3 at, Vec3 origin) {
		effect(by, Effect.STUN, 1, Arms.PARRY_STUN);
		effect(by, Effect.WEAK, Arms.PARRY_WEAK, Arms.PARRY_STUN);
		HeroMoves.fighter(target).parryWon();
		HeroMoves.changed(target);
		tell(new Blow(by, 0, Kind.MELEE, false, at, origin), target, 0, Struck.PARRIED);
	}

	// ---- telling -----------------------------------------------------------------------------

	private static void tell(Blow blow, LivingEntity target, double amount, int also) {
		struck = target;
		watch.accept(blow, amount);
		int how = also | (blow.head ? Struck.HEAD : 0) | (blow.kind == Kind.MELEE ? Struck.MELEE : blow.kind == Kind.ABILITY ? Struck.ABILITY : 0);
		if (blow.from != null) add(new Pair(blow.from.getUUID(), target.getId(), false), amount, how, blow.at);
		if (target instanceof ServerPlayer p) add(new Pair(p.getUUID(), blow.from == null ? -1 : blow.from.getId(), true), amount, how, blow.origin);
	}

	private static void add(Pair pair, double amount, int how, Vec3 at) {
		var sum = news.computeIfAbsent(pair, p -> new Sum());
		sum.damage += amount;
		sum.how |= how;
		sum.at = at;
	}

	static void tick(MinecraftServer server) {
		var players = server.getPlayerList().getPlayers();
		news.forEach((pair, sum) -> {
			var to = server.getPlayerList().getPlayer(pair.to);
			if (to == null) return;
			float x = (float) sum.at.x, y = (float) sum.at.y, z = (float) sum.at.z;
			HeroNews.send(to, pair.victim ? new Payloads.Harmed((float) sum.damage, sum.how, x, y, z) : new Struck(pair.about, (float) sum.damage, sum.how, x, y, z));
		});
		news.clear();
		Carried.tick(server);
		for (ServerPlayer player : players) {
			var l = life(player);
			if (l == null) continue;
			learn(l);
			grow(l);
			double clock = HeroMoves.now();
			l.barriers.removeIf(b -> b[1] <= clock || b[0] <= 0);
			var fighter = HeroMoves.fighter(player);
			if (player.isAlive() && !player.isSpectator()) {
				if (l.health < l.most) heal(player, (l.arms.regen() * (1 + (fighter == null ? 0 : fighter.boost(Boost.REGEN))) + (fighter == null ? 0 : fighter.boost(Boost.MORE_REGEN))) / 20);
				var on = fighter == null ? null : Spells.Caster.of(player);
				if (on != null) for (var s : spells(fighter)) s.tick(on);
			}
			var now = new Payloads.Vitals(player.getId(), Math.round(l.health * 10) / 10f, (float) l.most, Math.round(barrier(player)), l.level, l.souls);
			if (now.equals(l.told) && (server.getTickCount() + player.getId()) % AGAIN != 0) continue;
			l.told = now;
			for (ServerPlayer to : players) if (to.level() == player.level()) HeroNews.send(to, now);
		}
	}
}
