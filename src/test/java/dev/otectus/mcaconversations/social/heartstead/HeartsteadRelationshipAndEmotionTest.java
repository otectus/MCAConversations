package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadIdentityView;
import dev.otectus.mcaconversations.compat.HeartsteadNeedsView;
import dev.otectus.mcaconversations.compat.HeartsteadPetZooView;
import dev.otectus.mcaconversations.compat.HeartsteadRpgView;
import dev.otectus.mcaconversations.compat.HeartsteadSnapshot;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartsteadRelationshipAndEmotionTest {

    @Test
    void emotionMappingCoversNeedsCrisisAndMoodStates() {
        HeartsteadNeedsView starved = new HeartsteadNeedsView(
                10.0F, 80.0F, 80.0F, 80.0F, 80.0F, -10, "sad", false, "hunger", 10.0F,
                List.of(), false, true);
        assertEquals(EmotionalState.FATIGUE, HeartsteadEmotionSync.mapEmotion(starved));

        HeartsteadNeedsView joyful = new HeartsteadNeedsView(
                80.0F, 80.0F, 80.0F, 80.0F, 80.0F, 15, "joy", true, "none", 80.0F,
                List.of(), false, true);
        assertEquals(EmotionalState.HAPPINESS, HeartsteadEmotionSync.mapEmotion(joyful));
    }

    @Test
    void personalityFacetsAreDeterministicBoundedAndNonDestructive() {
        HeartsteadSnapshot s = new HeartsteadSnapshot(
                UUID.randomUUID(), "Tom", HeartsteadNeedsView.EMPTY, null,
                new HeartsteadIdentityView("books", "social", "dirt", "comedia", 4,
                        Map.of("comedia", 4, "carisma", 4), Map.of(), "night", true),
                null, null,
                new HeartsteadPetZooView(true, "Rex", "dog", "calm", 50, "", 0, false, 0, 0, 0, 0, 0, 0, true),
                null, null,
                new HeartsteadRpgView(true, "knight", 5, 100, 0, true, "", List.of(), true),
                true);

        Map<PersonalityDimension, Float> mods = HeartsteadPersonalityBridge.additiveFacetsFromSnapshot(s);
        assertTrue(mods.getOrDefault(PersonalityDimension.HUMOR, 0.0F) > 0.0F);
        assertTrue(mods.getOrDefault(PersonalityDimension.CONFIDENCE, 0.0F) > 0.0F);
        assertTrue(mods.getOrDefault(PersonalityDimension.EMPATHY, 0.0F) > 0.0F);

        PersonalityVector base = PersonalityVector.derive("friendly", 123456L, null);
        PersonalityVector modulated = base.withModifiers(mods);
        assertEquals(base.get(PersonalityDimension.FORMALITY), modulated.get(PersonalityDimension.FORMALITY), 0.0001F);
        assertEquals(mods, HeartsteadPersonalityBridge.additiveFacetsFromSnapshot(s));
    }
}
