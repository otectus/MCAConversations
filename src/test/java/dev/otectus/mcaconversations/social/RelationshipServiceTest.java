package dev.otectus.mcaconversations.social;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.social.relationship.CourtshipStage;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipRole;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RelationshipServiceTest {

    @Test
    void supportsDistinctDimensionsCoexistingRolesAndAntiGrindScaling() {
        RelationshipRecord rec = new RelationshipRecord();
        rec.set(RelationshipDimension.FAMILIARITY, 0.70F);
        rec.set(RelationshipDimension.RESPECT, 0.80F);
        rec.set(RelationshipDimension.PROFESSIONAL_CONFIDENCE, 0.65F);
        rec.set(RelationshipDimension.AFFECTION, 0.10F);
        rec.set(RelationshipDimension.TRUST, 0.78F);

        RelationshipService.syncAuthoritativeRoles(rec, 15, false, false, false, false);
        assertTrue(rec.roles().contains(RelationshipRole.ACQUAINTANCE));
        assertTrue(rec.roles().contains(RelationshipRole.BUSINESS_ASSOCIATE));
        assertTrue(rec.roles().contains(RelationshipRole.CONFIDANT));
        assertFalse(rec.roles().contains(RelationshipRole.ROMANTIC_PARTNER),
                "High friendship/respect must never auto-convert to romance");
        assertEquals(CourtshipStage.NONE, rec.courtshipStage());

        // Anti-grind variety multiplier: new category beats repeated identical clicking
        float fresh = rec.computeGainMultiplier("fishing", 5L);
        assertTrue(fresh > 1.0F);
        rec.recordInteractionMetadata("fishing", 5L, 100L, true);
        float repeated = rec.computeGainMultiplier("fishing", 5L);
        assertTrue(repeated < 0.5F, "Immediate repetition of the same category must diminish strongly");

        // Condition parsing for dialogue JSON
        var dimCond = RelationshipService.DimensionCondition.fromJson(
                JsonParser.parseString("{\"min\": {\"respect\": 0.7, \"trust\": 0.5}}"));
        var roleCond = RelationshipService.RoleCondition.fromJson(
                JsonParser.parseString("{\"any_of\": [\"business_associate\"], \"not\": [\"adversary\"]}"));
        var view = rec.toApiView(UUID.randomUUID(), UUID.randomUUID(), 15, "single");
        assertTrue(dimCond.matches(view));
        assertTrue(roleCond.matches(view));
    }

    @Test
    void savedDataRoundTripsNbtWithoutLosingRolesOrStage() {
        RelationshipSavedData data = RelationshipSavedData.load(new CompoundTag());
        UUID v = UUID.randomUUID();
        UUID p = UUID.randomUUID();
        RelationshipRecord rec = data.getOrCreate(v, p);
        rec.set(RelationshipDimension.AFFECTION, 0.55F);
        rec.set(RelationshipDimension.FAMILIARITY, 0.60F);
        rec.addRole(RelationshipRole.FRIEND);
        rec.addRole(RelationshipRole.MENTOR);
        rec.setCourtshipStage(CourtshipStage.COURTING);

        RelationshipSavedData reloaded = RelationshipSavedData.load(data.save(new CompoundTag()));
        RelationshipRecord read = reloaded.peek(v, p).orElseThrow();
        assertEquals(0.55F, read.get(RelationshipDimension.AFFECTION), 0.001F);
        assertEquals(Set.of(RelationshipRole.FRIEND, RelationshipRole.MENTOR), read.roles());
        assertEquals(CourtshipStage.COURTING, read.courtshipStage());
        assertTrue(reloaded.villagerIdsForPlayer(p).contains(v),
                "villagerIdsForPlayer must index persisted pairs for Journal Recovery v2");
    }

    @Test
    void authoritativeRolesAdvanceThroughPositiveTiersAndDemoteIntoRivalOrAdversary() {
        RelationshipRecord rec = new RelationshipRecord();
        rec.set(RelationshipDimension.FAMILIARITY, 0.50F);

        // Positive progression from MCA hearts
        RelationshipService.syncAuthoritativeRoles(rec, 48, false, false, false, false);
        assertTrue(rec.roles().contains(RelationshipRole.FRIEND));
        assertFalse(rec.roles().contains(RelationshipRole.CLOSE_FRIEND));

        RelationshipService.syncAuthoritativeRoles(rec, 68, false, false, false, false);
        assertTrue(rec.roles().contains(RelationshipRole.CLOSE_FRIEND));

        RelationshipService.syncAuthoritativeRoles(rec, 85, false, false, false, false);
        assertTrue(rec.roles().contains(RelationshipRole.CONFIDANT));

        // Falling into negative hearts must demote friendship roles and assign RIVAL -> ADVERSARY
        RelationshipService.syncAuthoritativeRoles(rec, -25, false, false, false, false);
        assertTrue(rec.roles().contains(RelationshipRole.RIVAL));
        assertFalse(rec.roles().contains(RelationshipRole.FRIEND));
        assertFalse(rec.roles().contains(RelationshipRole.CLOSE_FRIEND));
        assertFalse(rec.roles().contains(RelationshipRole.CONFIDANT));
        assertFalse(rec.roles().contains(RelationshipRole.ADVERSARY));

        RelationshipService.syncAuthoritativeRoles(rec, -60, false, false, false, false);
        assertTrue(rec.roles().contains(RelationshipRole.ADVERSARY));
        assertFalse(rec.roles().contains(RelationshipRole.RIVAL));
    }
}
