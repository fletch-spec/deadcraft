package dev.deadcraft.server;

import dev.deadcraft.fight.Effect;
import dev.deadcraft.fight.Press;
import dev.deadcraft.net.Payloads;
import dev.deadcraft.server.match.Layout.Place;
import dev.deadcraft.server.match.Match;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * The soul urn: once in each of the first three stages of a match it appears somewhere, and whoever brings it to the drop-off far from there gets souls and an item. Whoever
 * carries it can only run, and everyone sees where they are.
 */
final class Urn {
	private static final int[] SOULS = {500, 700, 900};
	/** So long after a stage's boss came; on a map without bosses at these times. */
	static final int AFTER = 45 * Match.SECOND;
	private static final int[] WHEN = {MapLife.minutes(4), MapLife.minutes(8), MapLife.minutes(12)};
	/** Left lying this long, it's back where it appeared. */
	static final int LIES = 30 * Match.SECOND;
	/** Whoever dropped it can't touch it for a moment, or they'd have it again at once. */
	private static final int LET_GO = 25;
	private static final double TOUCH = 1.4, BRINGS = 2.5;
	/** {@link Effect#LADEN} is put on again and again, so it's soon over whatever happens. Seconds. */
	private static final double LADEN = 3;

	private final MapLife life;
	private final List<Place> places;
	private final List<Place> dropoffs;
	private Place last;
	private int n;
	/** Where it appeared, and where it is while nobody has it; null while there's none. */
	private Vec3 home, lies;
	private Place to;
	private ServerPlayer carrier, letGo;
	/** Where the carrier last stood on something: it isn't lost with them over an edge. */
	private Vec3 stood;
	private boolean held;
	private int since;
	private Floating shown;

	Urn(MapLife life, List<Place> places, List<Place> dropoffs) {
		this.life = life;
		this.places = places;
		this.dropoffs = new ArrayList<>(dropoffs);
	}

	void dropoff(Place p) {
		dropoffs.add(p);
		if (home != null) choose();
	}

	void tick() {
		if (n < SOULS.length && (life.stages().count() == 0 ? life.now >= WHEN[n] : life.stages().since(n) >= AFTER)) {
			// One still on somebody's back or lying about is the old one's bad luck; it's simply somewhere else now.
			if (!places.isEmpty() && !dropoffs.isEmpty() && carrier == null) {
				var free = places.stream().filter(p -> p != last || places.size() == 1).toList();
				appear(free.get(life.random.nextInt(free.size())));
			}
			n++;
		}
		if (home == null) return;
		if (carrier != null) carried();
		else lying();
	}

	void appear(Place p) {
		gone();
		last = p;
		home = lies = life.at(p);
		since = life.now;
		choose();
		show();
		life.announce("The Soul Urn has appeared. Bring it to " + name() + ".", ChatFormatting.GOLD, SoundEvents.BELL_BLOCK, 0.7f);
	}

	private void choose() {
		to = dropoffs.stream().max(Comparator.comparingDouble(p -> life.at(p).distanceTo(home))).orElse(null);
	}

	private String name() {
		return to == null ? "the drop-off" : to.more().getOrDefault("name", "the drop-off");
	}

	/** On the ground, or in its carrier's arms, where it goes with them on every screen and leaves their own view free. */
	private void show() {
		if (shown != null) shown.discard();
		shown = life.add(new Floating(life.level, carrier == null ? lies : carrier.position(), new ItemStack(Items.DECORATED_POT), carrier == null ? 1.3 : 0.7, carrier == null ? 0.8 : -0.8));
		shown.setGlowingTag(true);
		shown.setGlowColorOverride(0x4CFFC8);
		if (carrier != null) shown.startRiding(carrier, true, false);
	}

	private void lying() {
		if (!lies.equals(home) && life.now - since > LIES) {
			lies = home;
			show();
			life.announce("The Soul Urn is back where it was.", ChatFormatting.GRAY, SoundEvents.BELL_BLOCK, 0.6f);
		}
		// The chunk it lies in may have been let go of in the meantime.
		if (life.now % 10 == 0) {
			if (shown.isRemoved() && life.near(lies, 64)) show();
			life.level.sendParticles(ParticleTypes.SOUL, lies.x, lies.y + 0.5, lies.z, 2, 0.3, 0.3, 0.3, 0.02);
		}
		if (letGo != null && life.now - since > LET_GO) letGo = null;
		for (var p : life.heroes) {
			if (p == letGo || HeroMoves.fighter(p) == null || Math.hypot(p.getX() - lies.x, p.getZ() - lies.z) > TOUCH || Math.abs(p.getY() - lies.y) > 1.8) continue;
			carrier = p;
			// Held down since before, it isn't let go of at once.
			held = true;
			stood = lies;
			show();
			laden();
			if (!HeroNews.listening(p)) p.sendOverlayMessage(Component.literal("Bring it to " + name() + ". Melee drops it.").withStyle(ChatFormatting.GOLD));
			life.announce(p.getScoreboardName() + " has the Soul Urn.", ChatFormatting.GOLD, SoundEvents.RAID_HORN.value(), 1.3f);
			return;
		}
	}

	private void laden() {
		var f = HeroMoves.fighter(carrier);
		if (f == null || f.left(Effect.LADEN) > LADEN / 2) return;
		f.take(Effect.LADEN);
		Combat.effect(carrier, Effect.LADEN, 1, LADEN);
	}

	private void carried() {
		if (!life.heroes.contains(carrier)) {
			drop(true);
			return;
		}
		laden();
		if (carrier.onGround()) stood = carrier.position();
		if (shown.isRemoved() || shown.getVehicle() != carrier) show();
		if (to == null) return;
		var at = life.at(to);
		if (Math.hypot(carrier.getX() - at.x, carrier.getZ() - at.z) > BRINGS || Math.abs(carrier.getY() - at.y) > 3) return;
		var by = carrier;
		int souls = SOULS[Math.clamp(n - 1, 0, SOULS.length - 1)];
		gone();
		Combat.souls(by, souls);
		life.runner.rolls().offer(by, "The Soul Urn", "urn", () -> Prize.items(Carried.roll(by, dev.deadcraft.server.match.Loot.From.URN, false, life.now / (60.0 * Match.SECOND), life.random)));
		life.announce(by.getScoreboardName() + " has brought in the Soul Urn: " + souls + " souls.", ChatFormatting.GOLD, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.2f);
	}

	/** Every step of theirs: a press of the melee key lets go of it. */
	static void step(ServerPlayer player, Press press) {
		var runner = DhgServer.runner();
		var urn = runner == null ? null : runner.life().urn();
		if (urn == null || urn.carrier != player) return;
		boolean now = (press.pressed() & Press.MELEE) != 0;
		if (now && !urn.held) urn.drop(false);
		urn.held = now;
	}

	private void drop(boolean lost) {
		var by = carrier;
		unload();
		// In the air it falls to where they last stood, if they may never land.
		lies = lost || !by.onGround() ? stood : by.position();
		since = life.now;
		letGo = by;
		show();
		life.announce(by.getScoreboardName() + " has dropped the Soul Urn.", ChatFormatting.GOLD, SoundEvents.DECORATED_POT_HIT, 0.8f);
	}

	private void unload() {
		var f = HeroMoves.fighter(carrier);
		if (f != null) {
			f.take(Effect.LADEN);
			HeroMoves.changed(carrier);
		}
		carrier = null;
	}

	private void gone() {
		if (carrier != null) unload();
		if (shown != null) shown.discard();
		shown = null;
		home = lies = null;
		letGo = null;
	}

	void clear() {
		gone();
	}

	void marks(List<Payloads.Mark> marks) {
		if (home == null) return;
		var at = carrier == null ? lies.add(0, 0.8, 0) : carrier.position().add(0, 2.4, 0);
		marks.add(new Payloads.Mark("urn", carrier == null ? -1 : carrier.getId(), (float) at.x, (float) at.y, (float) at.z, carrier == null ? "Soul Urn" : carrier.getScoreboardName()));
		if (to == null) return;
		var there = life.at(to).add(0, 1, 0);
		marks.add(new Payloads.Mark("dropoff", -1, (float) there.x, (float) there.y, (float) there.z, to.more().getOrDefault("name", "Drop-off")));
	}

	// ---- for tests ---------------------------------------------------------------------------

	ServerPlayer carrier() {
		return carrier;
	}

	/** Where it lies; null while it's carried or there's none. */
	Vec3 lies() {
		return carrier == null ? lies : null;
	}

	Vec3 dropoff() {
		return to == null ? null : life.at(to);
	}
}
