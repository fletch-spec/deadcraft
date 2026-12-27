package dev.deadcraft.server;

import dev.deadcraft.fight.Fighter;
import dev.deadcraft.fight.Skill;
import dev.deadcraft.server.Spells.Caster;
import java.util.UUID;
import net.minecraft.world.entity.LivingEntity;

/**
 * What an ability does to others, on the server; the {@link Skill} of the same slot is what it does to whoever casts it. One of each for
 * everyone: what it remembers, it remembers by player, and forgets in {@link #forget}. {@link Spells} has the doors to use.
 */
abstract class Spell {
	/** It has begun, before its delay. */
	void begins(Caster by) {}

	/** It takes effect. */
	void cast(Caster by) {}

	/** Every step while it goes on, after the hero has moved. */
	void step(Caster by) {}

	/** It's over: its time was up, or something ended it. */
	void over(Caster by) {}

	/** Every tick, as long as they have the ability, cast or not. */
	void tick(Caster by) {}

	/** What one of their blows does to someone besides, before any of it counts. Asked of every ability they have. */
	double adds(Caster by, LivingEntity to, Combat.Blow blow) {
		return 0;
	}

	/** One of their blows counted, by that much. */
	void hit(Caster by, LivingEntity to, Combat.Blow blow, double amount) {}

	/** They've been hurt themselves, by that much. */
	void hurt(Caster on, Combat.Blow blow, double amount) {}

	/** A new life: nothing of the last one counts. */
	void forget(UUID player) {}

	/** The ability as this hero has it. */
	@SuppressWarnings("unchecked")
	static <T extends Skill> T skill(Fighter f, Class<T> kind) {
		for (var s : f.skills) if (kind.isInstance(s)) return (T) s;
		throw new IllegalStateException(f.arms.hero() + " has no " + kind.getSimpleName());
	}
}
