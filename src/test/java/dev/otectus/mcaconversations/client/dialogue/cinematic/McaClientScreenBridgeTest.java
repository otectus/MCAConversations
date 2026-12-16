package dev.otectus.mcaconversations.client.dialogue.cinematic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McaClientScreenBridgeTest {

    /** The 1.21.1 shape of MCA's analysis element. */
    public record RecordElement(boolean positive, String value, String key) {
    }

    /** The 1.20.1 shape. */
    public static final class BeanElement {
        public String getKey() {
            return "interaction.mood";
        }

        public String getValue() {
            return "-5";
        }
    }

    public record LayoutButton(String identifier, boolean notifyServer) {
    }

    @Test
    void analysisLinesAreReadFromEitherShapeOfElement() {
        assertEquals("interaction.base: +10", McaClientScreenBridge.analysisSummand(
                new RecordElement(true, "+10", "interaction.base")));
        assertEquals("interaction.mood: -5", McaClientScreenBridge.analysisSummand(new BeanElement()));
        assertNull(McaClientScreenBridge.analysisSummand(new Object()));
        assertNull(McaClientScreenBridge.analysisSummand(null));
    }

    @Test
    void onlyButtonsThatReachTheServerAskForARefresh() {
        assertTrue(McaClientScreenBridge.notifiesServer(new LayoutButton("gui.button.follow", true)));
        assertFalse(McaClientScreenBridge.notifiesServer(new LayoutButton("gui.button.work", false)));
        assertFalse(McaClientScreenBridge.notifiesServer(new Object()));
        assertFalse(McaClientScreenBridge.notifiesServer(null));
    }
}
