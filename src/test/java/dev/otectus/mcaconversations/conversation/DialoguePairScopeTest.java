package dev.otectus.mcaconversations.conversation;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DialoguePairScopeTest {

    @Test
    void aScopeNamesItsPairOnlyWithinItsOwnTick() {
        AtomicLong clock = new AtomicLong(100L);
        UUID villager = UUID.randomUUID();
        try (DialoguePairScope ignored = DialoguePairScope.openAt(null, villager, clock::get)) {
            assertEquals(villager, DialoguePairScope.villager());
            clock.incrementAndGet();
            assertNull(DialoguePairScope.villager(), "a scope left open past its tick is stale");
        }
        assertNull(DialoguePairScope.villager());
    }

    @Test
    void scopesNestAndCloseInnermostFirst() {
        AtomicLong clock = new AtomicLong(5L);
        UUID outer = UUID.randomUUID();
        UUID inner = UUID.randomUUID();
        try (DialoguePairScope a = DialoguePairScope.openAt(null, outer, clock::get)) {
            try (DialoguePairScope b = DialoguePairScope.openAt(null, inner, clock::get)) {
                assertEquals(inner, DialoguePairScope.villager());
            }
            assertEquals(outer, DialoguePairScope.villager());
        }
        assertNull(DialoguePairScope.villager());
    }

    @Test
    void aStaleScopeLeftByAThrowIsDiscardedByTheNextOpen() {
        AtomicLong clock = new AtomicLong(1L);
        DialoguePairScope.openAt(null, UUID.randomUUID(), clock::get); // never closed, as after a throw
        clock.incrementAndGet();
        UUID fresh = UUID.randomUUID();
        try (DialoguePairScope ignored = DialoguePairScope.openAt(null, fresh, clock::get)) {
            assertEquals(fresh, DialoguePairScope.villager());
        }
        assertNull(DialoguePairScope.villager());
    }
}
