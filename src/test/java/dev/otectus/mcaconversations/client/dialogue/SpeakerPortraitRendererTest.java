package dev.otectus.mcaconversations.client.dialogue;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deterministic framing tests for {@link SpeakerPortraitRenderer}. */
class SpeakerPortraitRendererTest {

    @Test
    void centersEyesAcrossAdultChildDwarfRibbitAndTallSpeakers() {
        int innerX = 20;
        int innerY = 10;
        int innerW = 40;
        int innerH = 40;
        float expectedEyeY = innerY + innerH * 0.52F;

        float[][] cases = {
                {1.95F, 1.62F}, // adult villager
                {0.975F, 0.81F}, // child villager
                {1.25F, 1.04F}, // dwarfism villager
                {0.85F, 0.62F}, // native Ribbit
                {2.40F, 2.05F}, // tall speaker
        };

        for (float[] spec : cases) {
            SpeakerPortraitRenderer.Framing framing =
                    SpeakerPortraitRenderer.computeFraming(innerX, innerY, innerW, innerH, spec[0], spec[1]);
            float projectedEyeY = framing.anchorY() - framing.eyeHeight() * framing.scale();
            assertEquals(expectedEyeY, projectedEyeY, 0.05F,
                    "Speaker height " + spec[0] + " eyes must land centered in portrait rect");
            assertEquals(innerX + innerW * 0.5F, framing.anchorX(), 0.01F);
            assertTrue(framing.scale() >= 8.0F && Float.isFinite(framing.scale()));
            float projectedCrownY = framing.anchorY() - spec[0] * framing.scale();
            assertTrue(projectedCrownY >= innerY - 6.0F && projectedCrownY < projectedEyeY,
                    "Crown should sit above eyes inside or tightly framed by well");
        }
    }

    @Test
    void guardsNonFiniteAndTinyDimensions() {
        SpeakerPortraitRenderer.Framing framing =
                SpeakerPortraitRenderer.computeFraming(0, 0, 32, 32, Float.NaN, -1.0F);
        assertTrue(Float.isFinite(framing.scale()) && framing.scale() > 0.0F);
        assertTrue(Float.isFinite(framing.anchorY()));
    }
}
