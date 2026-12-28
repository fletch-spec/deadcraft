package dev.deadcraft.fight;

/**
 * What items and abilities add to a hero, each as a share of their own: 0.2 is a fifth more. SPIRIT, MORE_HEALTH, MORE_REGEN, STAMINA, MOVE
 * and SPRINT are plain amounts: points, health, health a second, how much stamina they have, and metres a second, with SPRINT's only while
 * they sprint. STEADY is the share by which whatever enemies put on them is over sooner. The three kinds of LIFESTEAL heal by the share of
 * what their bullets, melee and abilities do. CLOSE_DAMAGE and FAR_DAMAGE add to bullets that hit nearer and further than {@link Arms#CLOSE}.
 */
public enum Boost {
	BULLET_DAMAGE, FIRE_RATE, MAGAZINE, RELOAD, MELEE_DAMAGE, SPEED, HEALTH, REGEN, COOLDOWN, ABILITY_DAMAGE, BULLET_ARMOUR, ABILITY_ARMOUR, LIFESTEAL, MELEE_LIFESTEAL,
	SPIRIT, MORE_HEALTH, MORE_REGEN, STEADY, HEAD_DAMAGE, CLOSE_DAMAGE, FAR_DAMAGE, MELEE_ARMOUR, ABILITY_LIFESTEAL, STAMINA, STAMINA_REGEN, MOVE, SPRINT;

	/** Whether it's an amount and not a share. */
	public boolean plain() {
		return switch (this) {
			case SPIRIT, MORE_HEALTH, MORE_REGEN, STAMINA, MOVE, SPRINT -> true;
			default -> false;
		};
	}
}
