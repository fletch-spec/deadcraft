package dev.deadcraft.fight;

/**
 * What items and abilities add to a hero, each as a share of their own: 0.2 is a fifth more. The last four are plain amounts: points of
 * spirit, health, health a second, and the share by which whatever enemies put on them is over sooner. LIFESTEAL and MELEE_LIFESTEAL heal
 * by the share of what their bullets and melee do.
 */
public enum Boost {
	BULLET_DAMAGE, FIRE_RATE, MAGAZINE, RELOAD, MELEE_DAMAGE, SPEED, HEALTH, REGEN, COOLDOWN, ABILITY_DAMAGE, BULLET_ARMOUR, ABILITY_ARMOUR, LIFESTEAL, MELEE_LIFESTEAL,
	SPIRIT, MORE_HEALTH, MORE_REGEN, STEADY
}
