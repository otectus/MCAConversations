package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.emotion.EmotionCause;
import dev.otectus.mcaconversations.social.emotion.EmotionRecord;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmotionEngineTest {

    @Test
    void mundaneDayEvaluatesCalmlyAndRejectsUncausedEmotions() {
        EmotionRecord record = new EmotionRecord();
        assertEquals(EmotionalState.CONTENTMENT, record.dominantAt(10_000L));
        assertTrue(record.evaluateAt(10_000L).isEmpty());

        EmotionCause invalidCause = new EmotionCause(null, "", 0L, 0.9F, Optional.empty());
        assertFalse(invalidCause.isValid());
        record.record(EmotionalState.GRIEF, 0.9F, invalidCause, 0L);
        assertEquals(EmotionalState.CONTENTMENT, record.dominantAt(10L),
                "Emotions without plausible causes must never inject extreme states");
    }

    @Test
    void halfLifeDecayWorksLazilyWithoutMutationAndSurvivesNbtRoundTrip() {
        EmotionRecord record = new EmotionRecord();
        EmotionCause feast = new EmotionCause(
                ResourceLocation.tryBuild("mcaconversations", "harvest_feast"),
                "celebration",
                0L,
                0.80F,
                Optional.empty());
        record.record(EmotionalState.EXCITEMENT, 0.80F, feast, 0L);

        assertEquals(EmotionalState.EXCITEMENT, record.dominantAt(1_000L));
        float atOneHalfLife = record.evaluateAt((long) EmotionalState.EXCITEMENT.halfLifeTicks())
                .getOrDefault(EmotionalState.EXCITEMENT, 0.0F);
        assertTrue(Math.abs(atOneHalfLife - 0.40F) < 0.03F,
                "Excitement should halve over one half-life: actual=" + atOneHalfLife);

        CompoundTag saved = record.save(1_000L);
        EmotionRecord reloaded = EmotionRecord.load(saved);
        assertEquals(EmotionalState.EXCITEMENT, reloaded.dominantAt(1_000L));

        // After several days, excitement decays back into ordinary contentment.
        long farLater = 24_000L * 6L;
        assertEquals(EmotionalState.CONTENTMENT, reloaded.dominantAt(farLater));
    }
}
