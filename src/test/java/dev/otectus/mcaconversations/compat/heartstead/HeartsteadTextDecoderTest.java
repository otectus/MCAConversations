package dev.otectus.mcaconversations.compat.heartstead;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartsteadTextDecoderTest {

    @Test
    void decodesControlTemplatesAndItemTokensCleanly() {
        String encoded = "\u0001%s me regaló ⟪minecraft:sweet_berries⟫ en el \u0005pv.place.bakery\u0006\u0002Elena\u0003";
        assertTrue(HeartsteadTextDecoder.containsControlMarkers(encoded));

        String decoded = HeartsteadTextDecoder.decodePureJava(encoded);
        assertEquals("Elena me regaló sweet berries en el bakery", decoded);
        assertFalse(HeartsteadTextDecoder.containsControlMarkers(decoded));
    }

    @Test
    void decodesPositionalPlaceholdersAndPreservesPlainText() {
        String encoded = "\u0001%1$s y %2$s son mejores amigos\u0002Ana\u0002Mateo\u0003";
        assertEquals("Ana y Mateo son mejores amigos", HeartsteadTextDecoder.decodePureJava(encoded));
        assertEquals("Just plain prose", HeartsteadTextDecoder.decodePureJava("Just plain prose"));
        assertEquals("", HeartsteadTextDecoder.decodePureJava(null));
    }
}
