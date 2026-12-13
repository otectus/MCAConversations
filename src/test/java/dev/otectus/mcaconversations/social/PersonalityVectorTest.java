package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonalityVectorTest {

    @Test
    void distinctSeedsProduceDistinctIndividualsWithIdenticalMcaPersonality() {
        VillagerIdentityRecord firstId = new VillagerIdentityRecord(
                2, 1001L, Set.of("mechanisms", "building"), Set.of("precision", "duty"),
                "orderly_tools", "waste", "methodical", "listener", "gradual", "village_born",
                Optional.empty(), Optional.empty(), 0L);
        VillagerIdentityRecord secondId = new VillagerIdentityRecord(
                2, 999983L, Set.of("exploration", "stories"), Set.of("curiosity", "hospitality"),
                "familiar_route", "boasting", "improvising", "storyteller", "direct", "traveller_settled",
                Optional.empty(), Optional.empty(), 0L);

        PersonalityVector first = PersonalityVector.derive("friendly", firstId.profileSeed(), firstId);
        PersonalityVector second = PersonalityVector.derive("friendly", secondId.profileSeed(), secondId);

        int differences = 0;
        for (PersonalityDimension dim : PersonalityDimension.values()) {
            float a = first.get(dim);
            float b = second.get(dim);
            assertTrue(a >= -1.0F && a <= 1.0F);
            assertTrue(b >= -1.0F && b <= 1.0F);
            if (Math.abs(a - b) > 0.05F) {
                differences++;
            }
        }
        assertTrue(differences >= 5, "Expected distinct seed & identity vectors across identical MCA traits");
        assertEquals(first.asMap(), PersonalityVector.derive("friendly", firstId.profileSeed(), firstId).asMap());
    }

    @Test
    void behavioralCurvesReflectReservedVsOutgoingPersonalitiesAndClampOverrides() {
        VillagerIdentityRecord overridden = new VillagerIdentityRecord(
                2, 42L, Set.of(), Set.of(), "", "", "", "", "", "",
                Optional.empty(), Optional.empty(), 0L, Set.of("fishing"),
                Optional.empty(), Optional.empty(), Map.of(), Set.of(),
                Map.of("sociability", 5.0F, "reservedness", -5.0F));
        PersonalityVector outgoing = PersonalityVector.derive("extroverted", 42L, overridden);
        PersonalityVector reserved = PersonalityVector.derive("introverted", 42L, null);

        assertEquals(1.0F, outgoing.get(PersonalityDimension.SOCIABILITY));
        assertTrue(outgoing.greetingWillingness() > reserved.greetingWillingness());
        assertTrue(outgoing.disclosurePacing() > reserved.disclosurePacing());
    }
}
