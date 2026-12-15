package dev.otectus.mcaconversations.network;

/**
 * Client-side sink for Protocol 7 social life packets ({@code 15..20}), keeping {@code network/}
 * free of client imports just like {@link ChoicePacketSink} and {@link PresentationPacketSink}.
 */
public interface SocialPacketSink {

    SocialPacketSink NONE = new SocialPacketSink() {
    };

    default void openSocialJournal(OpenSocialJournalS2CPacket message) {
    }

    default void syncSocialJournal(SocialJournalSyncS2CPacket message) {
    }

    default void groupConversationUpdate(GroupConversationUpdateS2CPacket message) {
    }

    default void socialInitiativePrompt(SocialInitiativePromptS2CPacket message) {
    }

    default void socialActivityHud(SocialActivityHudS2CPacket message) {
    }

    default void syncRunecraftSocial(SocialRunecraftSyncS2CPacket message) {
    }
}
