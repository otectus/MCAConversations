package dev.otectus.mcaconversations.api.v1.model;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable public view of a villager's persistent social identity (schema v2).
 */
public record SocialIdentityView(
        UUID villagerId,
        int schemaVersion,
        long profileSeed,
        Set<String> interests,
        Set<String> values,
        String comfort,
        String aversion,
        String workStyle,
        String socialStyle,
        String disclosureStyle,
        String originMotif,
        Optional<String> formativeEvent,
        Optional<String> formerProfession,
        long lastLifeChangeDay,
        Set<String> hobbies,
        Optional<String> culturalBackground,
        Optional<String> religiousInterest,
        Map<String, Integer> institutionalAttitudes,
        Set<String> familiarLocations,
        PersonalityVectorView personality) {

    public SocialIdentityView {
        interests = interests == null ? Set.of() : Set.copyOf(interests);
        values = values == null ? Set.of() : Set.copyOf(values);
        comfort = comfort == null ? "" : comfort;
        aversion = aversion == null ? "" : aversion;
        workStyle = workStyle == null ? "" : workStyle;
        socialStyle = socialStyle == null ? "" : socialStyle;
        disclosureStyle = disclosureStyle == null ? "" : disclosureStyle;
        originMotif = originMotif == null ? "" : originMotif;
        formativeEvent = formativeEvent == null ? Optional.empty() : formativeEvent;
        formerProfession = formerProfession == null ? Optional.empty() : formerProfession;
        hobbies = hobbies == null ? Set.of() : Set.copyOf(hobbies);
        culturalBackground = culturalBackground == null ? Optional.empty() : culturalBackground;
        religiousInterest = religiousInterest == null ? Optional.empty() : religiousInterest;
        institutionalAttitudes = institutionalAttitudes == null ? Map.of() : Map.copyOf(institutionalAttitudes);
        familiarLocations = familiarLocations == null ? Set.of() : Set.copyOf(familiarLocations);
        personality = personality == null ? new PersonalityVectorView(Map.of()) : personality;
    }
}
