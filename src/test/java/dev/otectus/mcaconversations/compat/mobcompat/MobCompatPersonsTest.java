package dev.otectus.mcaconversations.compat.mobcompat;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the scoreboard tag MCA: Mob Compatibility puts on a hostile character's hidden person, and that it alone keeps
 * a person out of conversation (see {@link MobCompatPersons}).
 */
class MobCompatPersonsTest {

    @Test
    void theTagIsMobCompatibilitysOwn() {
        // A contract with MCA: Mob Compatibility, whose GuardProxy.TAG_HOSTILE writes it: a rename on either side
        // would let raiders greet players again, silently.
        assertEquals("mcamobcompat_hostile", MobCompatPersons.HOSTILE_TAG);
    }

    @Test
    void onlyTheHostileTagKeepsAPersonOutOfConversation() {
        assertTrue(MobCompatPersons.hostile(Set.of("mcamobcompat_proxy", "mcamobcompat_hostile")),
                "a raider's person is never picked to talk");
        assertFalse(MobCompatPersons.hostile(Set.of("mcamobcompat_proxy")),
                "a guard's or a recruit's person talks like anyone in the village");
        assertFalse(MobCompatPersons.hostile(Set.of()), "an ordinary villager talks");
        assertFalse(MobCompatPersons.hostile(null));
    }
}
