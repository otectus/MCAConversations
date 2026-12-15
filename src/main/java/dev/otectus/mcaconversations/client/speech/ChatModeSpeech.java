package dev.otectus.mcaconversations.client.speech;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.dev.ClientDiagnostics;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionClientSettings;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionProfile;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionSourceResolver;
import dev.otectus.mcaconversations.conversation.UtteranceTag;
import net.minecraft.network.chat.Component;

/**
 * The optional speech for chat-mode lines (feedback remediation WP-B3; {@code [speech]
 * chatModeSpeech}, off by default) and entry point for system-chat bubble interception. Client-only.
 *
 * <p>Chat-mode lines are plain system messages, and nobody speaks them today. With the toggle on, a
 * tagged chat-mode villager line is handed to MCA's own speech once — the same call MCA makes for the
 * lines in its interaction screen, after the same association repair — so it follows MCA's mode
 * exactly: silent with a voice pack, spoken with online TTS. "Once" is keyed by utterance identity,
 * never by text, so a villager may say the same sentence twice and be heard twice.
 *
 * <p>What is never spoken: feedback and options blocks (their tag says so), graphical lines (MCA's own
 * handler already speaks those; their tag names no speaker), untagged lines (nothing to dedupe by),
 * and anything while Townstead's dialogue screen is open, which speaks its own displayed text.
 */
public final class ChatModeSpeech {

    private ChatModeSpeech() {
    }

    /**
     * Vanilla {@code ChatListener.handleSystemMessage} HEAD. Never throws; returns whether the
     * incoming system message should be suppressed from chat or replaced (e.g. leaving interactive
     * options after moving the villager's spoken line into an overhead speech bubble).
     */
    public static VillagerChatInterceptor.Result onSystemMessage(Component message, boolean overlay) {
        ClientDiagnostics.fired(ClientDiagnostics.Hook.CHAT_LISTENER);
        if (overlay || message == null) {
            return VillagerChatInterceptor.Result.PASS;
        }
        try {
            return VillagerChatInterceptor.interceptSystemMessage(message, false);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("chat-mode speech / bubble hand-off failed; leaving chat unchanged", t);
            return VillagerChatInterceptor.Result.PASS;
        }
    }

    /** Formats an incoming system chat message statically so raw emotion markup never reaches chat or narration. */
    public static Component formatIncomingSystemMessage(Component message) {
        if (message == null) {
            return null;
        }
        try {
            return EmotionSourceResolver.formatForChat(
                    message,
                    EmotionClientSettings.chatFormattingEnabled(),
                    EmotionProfile.SurfaceTone.DARK);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("emotion chat formatting failed; leaving message unchanged", t);
            return message;
        }
    }

    /** A chat-mode villager line: a spoken kind, and a tag that names the villager speaking it. */
    static boolean speakable(UtteranceTag.Id id) {
        return id != null && id.kind().speakable() && id.speaker() != null;
    }
}
