package dev.deadcraft.server.match;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.deadcraft.fight.Boost;
import org.junit.jupiter.api.Test;

class JoinTest {
	@Test
	void resistancesShareWhatIsLeftAndAllElseAddsUp() {
		assertEquals(0.36, Loot.join(Boost.BULLET_ARMOUR, 0.2, 0.2), 1e-9);
		assertEquals(0.4, Loot.join(Boost.BULLET_DAMAGE, 0.2, 0.2), 1e-9);
		assertEquals(0.2, Loot.join(Boost.MELEE_ARMOUR, 0.2, 0), 1e-9);
	}
}
