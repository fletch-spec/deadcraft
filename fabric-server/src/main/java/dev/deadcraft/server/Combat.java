package dev.deadcraft.server;

import dev.deadcraft.fight.Arms;
import dev.deadcraft.fight.Boost;
import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Press;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.net.Payloads.Struck;
import dev.deadcraft.server.match.Loot;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

	/** What an ability does on the server when it's cast. */
	public interface Cast {
		void cast(ServerPlayer by, Fighter fighter, Press press);
	}

	/** Minecraft's creatures have a tenth of a hero's health or less: what a hero's damage is to them. */
	private static final double TO_CREATURES = 0.1;
	/** Minecraft hears of a hero's health in steps this big. */
	private static final float STEP = 0.2f;
	/** Everyone hears everyone's health again after this many ticks, whether or not it's changed. */
	private static final int AGAIN = 40;
	/** Being pushed off something counts for whoever hurt them, for this many ticks. */
	private static final int CREDIT = 100;

	private static final class Life {
		final ServerPlayer player;
		final Arms arms;
		double health, most;
		int souls, level = 1;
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
	private static final Map<String, Cast[]> casts = new HashMap<>();
	private static final Map<Pair, Sum> news = new LinkedHashMap<>();

	/** For tests: every blow that counted, and what it did. */
	static java.util.function.BiConsumer<Blow, Double> watch = (blow, amount) -> {};

	private Combat() {}

	static void clear() {
		lives.clear();
		news.clear();
	}

	static void left(ServerPlayer player) {
		lives.remove(player.getUUID());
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
			life.most = life.arms.health(life.level);
			// Another hero in the middle of it all is as hurt as the one before.
			life.health = life.most * (player.isAlive() ? player.getHealth() / player.getMaxHealth() : 1);
			life.shown = player.getHealth();
			lives.put(player.getUUID(), life);
		}
		read(life);
		return life;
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

	/** Back to how a match begins: no souls, all their health, nothing put on them. */
	static void fresh(ServerPlayer player) {
		player.setHealth(player.getMaxHealth());
		lives.remove(player.getUUID());
		life(player);
		var fighter = HeroMoves.fighter(player);
		if (fighter == null) return;
		fighter.fresh();
		HeroMoves.changed(player);
	}

	// ---- the doors ---------------------------------------------------------------------------

	/** Hurts them, if the match and Minecraft allow it. How much it was in the end; 0 for not at all. */
	public static double damage(LivingEntity target, Blow blow) {
		if (!target.isAlive() || !(target.level() instanceof ServerLevel level)) return 0;
		var source = blow.from == null ? level.damageSources().generic() : level.damageSources().playerAttack(blow.from);
		if (!(target instanceof ServerPlayer player)) {
			target.setInvulnerableTime(0);
			if (!target.hurtServer(level, source, (float) (blow.amount * TO_CREATURES))) return 0;
			tell(blow, target, blow.amount, target.isAlive() ? 0 : Struck.KILLED);
			return blow.amount;
		}
		if (player.isSpectator() || player.isCreative() || player.isInvulnerable() || blow.from != null && blow.from != player && !blow.from.canHarmPlayer(player)) return 0;
		var runner = DhgServer.runner();
		if (runner != null && !runner.allowDamage(player, source)) return 0;
		var l = life(player);
		if (l == null) return 0;
		var fighter = HeroMoves.fighter(player);
		double amount = blow.amount;
		if (fighter != null) amount *= (1 + fighter.amount(Effect.WEAK)) * (1 - Math.min(0.9, fighter.boost(blow.kind == Kind.ABILITY ? Boost.ABILITY_ARMOUR : Boost.BULLET_ARMOUR)));
		if (!(amount > 0)) return 0;
		if (blow.from != null && blow.from != player) player.setLastHurtByPlayer(blow.from, CREDIT);
		l.health -= amount;
		if (l.health > 0) {
			show(l);
			tell(blow, player, amount, 0);
			return amount;
		}
		// Minecraft does the dying, and the match hears of it as of any other.
		l.health = 1;
		tell(blow, player, amount, Struck.KILLED);
		player.setInvulnerableTime(0);
		player.hurtServer(level, source, Float.MAX_VALUE);
		return amount;
	}

	public static void heal(ServerPlayer player, double amount) {
		var l = life(player);
		if (l == null || !player.isAlive() || !(amount > 0)) return;
		l.health = Math.min(l.most, l.health + amount);
		show(l);
	}

	/** Puts something on them for a while. */
	public static void effect(ServerPlayer player, Effect effect, double amount, double seconds) {
		var fighter = HeroMoves.fighter(player);
		if (fighter == null) return;
		fighter.put(effect, amount, seconds);
		HeroMoves.changed(player);
	}

	/** Souls make levels, and those health and damage. What a new level adds to their health they have at once. */
	public static void souls(ServerPlayer player, int souls) {
		var l = life(player);
		if (l == null) return;
		l.souls = Math.max(0, l.souls + souls);
		l.level = Arms.level(l.souls);
		double most = l.arms.health(l.level);
		l.health = Math.clamp(l.health + most - l.most, 1, most);
		l.most = most;
		show(l);
	}

	/** A Deadlock item, into their pockets or at their feet. */
	public static void item(ServerPlayer player, Loot.Item item) {
		var stack = DeadlockItems.stack(item);
		if (player.getInventory().add(stack)) return;
		var at = player.position();
		player.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(player.level(), at.x, at.y, at.z, stack));
	}

	/** What a hero's four abilities do on the server; null for those there aren't yet. */
	public static void casts(String hero, Cast... four) {
		casts.put(hero, four);
	}

	static void cast(ServerPlayer by, Fighter fighter, Press press) {
		var four = casts.get(fighter.arms.hero());
		if (four == null) return;
		for (int i = 0; i < four.length; i++) if (four[i] != null && (fighter.happened & Fighter.CAST << i) != 0) four[i].cast(by, fighter, press);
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
		for (ServerPlayer player : players) {
			var l = life(player);
			if (l == null) continue;
			if (player.isAlive() && !player.isSpectator() && l.health < l.most) {
				var fighter = HeroMoves.fighter(player);
				l.health = Math.min(l.most, l.health + l.arms.regen() * (1 + (fighter == null ? 0 : fighter.boost(Boost.REGEN))) / 20);
				show(l);
			}
			var now = new Payloads.Vitals(player.getId(), Math.round(l.health * 10) / 10f, (float) l.most, l.level, l.souls);
			if (now.equals(l.told) && (server.getTickCount() + player.getId()) % AGAIN != 0) continue;
			l.told = now;
			for (ServerPlayer to : players) if (to.level() == player.level()) HeroNews.send(to, now);
		}
	}
}
