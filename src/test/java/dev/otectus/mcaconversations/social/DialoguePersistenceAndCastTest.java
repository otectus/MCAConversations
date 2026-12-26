package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.institution.*;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DialoguePersistenceAndCastTest {
    @Test void cooldownsAreWorldLocalSurviveChurnAndExpireExactlyOnce() {
        var data = RelationshipSavedData.createEmptyForTest();
        UUID first = new UUID(1, 1);
        UUID player = new UUID(2, 1);
        for (int i = 1; i <= 4100; i++) {
            assertTrue(data.claimDialogue(new UUID(1, i), player, "topic", 9, 3));
            assertTrue(data.claimDialogue(first, new UUID(2, i), "second", 9, 3));
        }
        var loaded = RelationshipSavedData.load(data.save(new CompoundTag()));
        assertFalse(loaded.claimDialogue(first, player, "topic", 10, 3));
        assertEquals(Set.of("topic", "second"), loaded.recentDialogue(first, player, 11));
        assertTrue(RelationshipSavedData.createEmptyForTest().recentDialogue(first, player, 10).isEmpty());
        loaded.expireDialogue(12);
        assertTrue(loaded.recentDialogue(first, player, 12).isEmpty());
        assertTrue(loaded.claimDialogue(first, player, "topic", 12, 0));
        assertFalse(loaded.claimDialogue(first, player, "topic", 12, 0));
        assertTrue(loaded.claimDialogue(first, player, "topic", 13, 0));
    }

    @Test void onlyTheCastForTheCurrentStageCanSpeakForTheLantern() {
        UUID nell = UUID.randomUUID(), tamsin = UUID.randomUUID(), regular = UUID.randomUUID(), other = UUID.randomUUID();
        var sites = SiteInstitutionSavedData.createEmptyForTest();
        sites.putSite(new SiteInstitutionSocialRecord(SuccessionService.LANTERN, Optional.empty(), "inn",
                Optional.of(nell), Optional.of(other), List.of(), "stew", Set.of(regular), Map.of(), Set.of(), 200));
        var ordinary = sites.getSite(SuccessionService.LANTERN).orElseThrow();
        assertTrue(SuccessionService.lanternTopics(ordinary, nell).isEmpty());
        SuccessionService.beginLanternRetirement(sites, nell, tamsin);
        var stage = SiteInstitutionSocialRecord.load(sites.getSite(SuccessionService.LANTERN).orElseThrow().save());
        assertEquals(Set.of("social20_lantern_nell_retirement"), SuccessionService.lanternTopics(stage, nell));
        assertEquals(Set.of("social20_lantern_tamsin_decision"), SuccessionService.lanternTopics(stage, tamsin));
        assertEquals(Set.of("social20_lantern_regular_toast"), SuccessionService.lanternTopics(stage, regular));
        assertTrue(SuccessionService.lanternTopics(stage, other).isEmpty());
        var after = SuccessionService.executeSiteSuccession(sites, null, null, SuccessionService.LANTERN, nell,
                tamsin, "supper", Set.of(), "nell_handover_tamsin_accepted", 9);
        assertTrue(SuccessionService.lanternTopics(after, nell).isEmpty());
        assertTrue(SuccessionService.lanternTopics(after, regular).isEmpty());
        assertEquals(Set.of("social20_lantern_counter_new_lease"), SuccessionService.lanternTopics(after, tamsin));
    }
}
