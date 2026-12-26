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

    @Test
    void higherDecayMultiplierAcceleratesHalfLifeDecayAndCauseTracksWinningEmotion() {
        EmotionCause griefCause = new EmotionCause(
                ResourceLocation.tryBuild("mcaconversations", "loss_event"),
                "bereavement", 0L, 0.90F, Optional.empty());
        EmotionCause worryCause = new EmotionCause(
                ResourceLocation.tryBuild("mcaconversations", "storm_alert"),
                "weather", 0L, 0.50F, Optional.empty());

        EmotionRecord.Entry entry = new EmotionRecord.Entry(0.80F, 0L, griefCause);
        long elapsed = (long) EmotionalState.GRIEF.halfLifeTicks();
        float slow = entry.decayedIntensity(EmotionalState.GRIEF, elapsed, 0.5D);
        float normal = entry.decayedIntensity(EmotionalState.GRIEF, elapsed, 1.0D);
        float fast = entry.decayedIntensity(EmotionalState.GRIEF, elapsed, 2.0D);
        assertTrue(slow > normal && normal > fast,
                "Higher decay multiplier must decay faster: slow=" + slow + " normal=" + normal + " fast=" + fast);

        EmotionRecord record = new EmotionRecord();
        record.record(EmotionalState.CONCERN, 0.45F, worryCause, 100L);
        record.record(EmotionalState.GRIEF, 0.85F, griefCause, 100L);
        assertEquals(EmotionalState.GRIEF, record.dominantAt(200L));
        assertEquals("mcaconversations:loss_event", record.causeKeyFor(EmotionalState.GRIEF, 200L));
        assertEquals("mcaconversations:storm_alert", record.causeKeyFor(EmotionalState.CONCERN, 200L));
    }
}
