package dev.deadcraft.client;

import dev.deadcraft.client.hero.HeroData;
import dev.deadcraft.client.hero.HeroRenderer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

/**
 * The hero's bullets hurting Minecraft's mobs. Shots are traced through Minecraft's world on the client
 * ({@code Follow.fired}); a bullet that meets a living entity hurts it when the drawn bullet gets there, through the
 * singleplayer server (the hero's player as the attacker, so kills and aggro count as theirs). Multiplayer needs a
 * packet to a server mod and the server's own check of the shot: not yet.
 *
 * <p>Deadlock's damage ({@link HeroData.Weapon}; Celeste's: about 18 a bullet, falling off from 866 to 2362 units to a tenth;
 * no headshot bonus against NPCs) is scaled for Minecraft's health ({@code /deadcraft damage <scale>}, saved in
 * {@code config/deadcraft-combat.properties}): Deadlock heroes have hundreds of health, a zombie 20.
 */
public final class MobDamage {
	/** Minecraft health per point of Deadlock damage: 18 is 4.5 (about a stone sword's hit; a zombie in five shots). */
	public static final float DEFAULT_SCALE = 0.25f, MAX_SCALE = 5;
	private static float scale = DEFAULT_SCALE;
	private static Path file;
	private static int hits, reported;
	private static float dealt;

	private record Pending(int entity, float health, long due) {}

	private static final List<Pending> pending = new ArrayList<>();

	private MobDamage() {
	}

	/** Minecraft health one of the gun's bullets takes, after {@code blocks} of flight. */
	static float health(HeroData.Weapon gun, double blocks) {
		return gun.damage() * gun.falloff(blocks) * scale;
	}

	/** A bullet ({@code share} of its damage) meets {@code entityId} after {@code blocks} of flight; it hurts it in {@code delayS} seconds. */
	static void hit(int entityId, HeroData.Weapon gun, float share, double blocks, double delayS) {
		float h = health(gun, blocks) * share;
		if (h <= 0) return;
		pending.add(new Pending(entityId, h, System.nanoTime() + (long) (delayS * 1e9)));
	}

	/** Every frame: hurts what the bullets that have arrived hit. */
	static void tick(Minecraft mc) {
		if (pending.isEmpty()) return;
		var server = mc.getSingleplayerServer();
		if (server == null || mc.player == null || mc.level == null) {
			if (reported++ == 0) Follow.LOG.info("Deadcraft: bullets don't hurt mobs here (not singleplayer)");
			pending.clear();
			return;
		}
		long now = System.nanoTime();
		var dimension = mc.level.dimension();
		var uuid = mc.player.getUUID();
		for (Iterator<Pending> it = pending.iterator(); it.hasNext();) {
			Pending p = it.next();
			if (p.due() > now) continue;
			it.remove();
			server.execute(() -> {
				var level = server.getLevel(dimension);
				var attacker = server.getPlayerList().getPlayer(uuid);
				if (level == null || attacker == null) return;
				if (level.getEntity(p.entity()) instanceof LivingEntity target && target.isAlive()) {
					target.hurtServer(level, target.damageSources().playerAttack(attacker), p.health());
				}
			});
			hits++;
			dealt += p.health();
		}
	}

	/** For the 10 s log line. */
	static String stats() {
		String s = String.format(Locale.ROOT, "mob hits %d (%.1f health)", hits, dealt);
		hits = 0;
		dealt = 0;
		return s;
	}

	static void load(Path from) {
		file = from;
		Properties p = new Properties();
		try (var in = Files.newBufferedReader(from)) {
			p.load(in);
			scale = Math.max(0, Math.min(MAX_SCALE, Float.parseFloat(p.getProperty("damageScale", "" + DEFAULT_SCALE))));
		} catch (IOException | NumberFormatException e) {
			// none saved yet
		}
	}

	static String setScale(float s) {
		scale = Math.max(0, Math.min(MAX_SCALE, s));
		if (file != null) {
			Properties p = new Properties();
			p.setProperty("damageScale", Float.toString(scale));
			try (var out = Files.newBufferedWriter(file)) {
				p.store(out, "Deadcraft: combat settings (/deadcraft damage)");
			} catch (IOException e) {
				Follow.LOG.warn("Deadcraft: couldn't save {}: {}", file, e.toString());
			}
		}
		return status();
	}

	static String status() {
		var gun = HeroRenderer.data().weapon();
		double far = gun.falloffEnd() / 64;
		return String.format(Locale.ROOT, "Damage scale %.2f: a bullet takes %.1f health close up (%.1f hearts), %.1f at %.0f blocks or more.", scale,
			health(gun, 0), health(gun, 0) / 2, health(gun, far), far);
	}
}
