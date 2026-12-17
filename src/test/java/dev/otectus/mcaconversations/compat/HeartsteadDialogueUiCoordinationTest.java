package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit coverage for Heartstead GUI, speech-bubble, and animation ownership configuration
 * contracts as well as {@link HeartsteadChatCoordination}.
 */
class HeartsteadDialogueUiCoordinationTest {

    @Test
    void ownershipEnumsExposeAllExpectedModes() {
        assertEquals(4, McaConversationsConfig.HeartsteadInteractionOwnership.values().length);
        assertEquals(McaConversationsConfig.HeartsteadInteractionOwnership.UNIFIED_CONVERSATIONS,
                McaConversationsConfig.HeartsteadInteractionOwnership.valueOf("UNIFIED_CONVERSATIONS"));
        assertNotEquals(McaConversationsConfig.HeartsteadInteractionOwnership.HEARTSTEAD_NATIVE,
                McaConversationsConfig.HeartsteadInteractionOwnership.SEPARATE_MENUS);

        assertEquals(3, McaConversationsConfig.HeartsteadSpeechBubbleOwner.values().length);
        assertEquals(McaConversationsConfig.HeartsteadSpeechBubbleOwner.COEXIST_STACKED,
                McaConversationsConfig.HeartsteadSpeechBubbleOwner.valueOf("COEXIST_STACKED"));

        assertEquals(3, McaConversationsConfig.HeartsteadAnimationOwner.values().length);
        assertEquals(McaConversationsConfig.HeartsteadAnimationOwner.COORDINATED,
                McaConversationsConfig.HeartsteadAnimationOwner.valueOf("COORDINATED"));
        assertEquals(McaConversationsConfig.HeartsteadAnimationOwner.HEARTSTEAD_PRIORITY,
                McaConversationsConfig.HeartsteadAnimationOwner.valueOf("HEARTSTEAD_PRIORITY"));
    }

    @Test
    void chatAndGiftCoordinationSafelyHandlesNullInputsAndReset() {
        HeartsteadChatCoordination.reset();
        HeartsteadChatCoordination.markChatHandledByConversations(null, "hello");
        HeartsteadChatCoordination.recordGiftFromHeartstead(null, null, "minecraft:cake");
        assertTrue(!HeartsteadChatCoordination.shouldSuppressHeartsteadChat(null, "hello"));
        assertTrue(!HeartsteadChatCoordination.wasRecentlyHandledByHeartsteadGift(null, null));
        HeartsteadChatCoordination.reset();
    }
}
