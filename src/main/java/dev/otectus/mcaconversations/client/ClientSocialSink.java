package dev.otectus.mcaconversations.client;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.journal.SocialJournalScreen;
import dev.otectus.mcaconversations.network.GroupConversationUpdateS2CPacket;
import dev.otectus.mcaconversations.network.OpenSocialJournalS2CPacket;
import dev.otectus.mcaconversations.network.SocialActivityHudS2CPacket;
import dev.otectus.mcaconversations.network.SocialInitiativePromptS2CPacket;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.network.SocialPacketSink;
import dev.otectus.mcaconversations.network.SocialRunecraftSyncS2CPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;

/**
 * Physical client receiver for social life packets ({@code 15..21}).
 *
 * <p>Tracks monotonic {@code syncRevision} and page state so delayed, duplicate, or out-of-order
 * responses cannot overwrite newer journal data, and clears all cached state on logout/clone so
 * one server's journal never leaks into another.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class ClientSocialSink implements SocialPacketSink {

    public static final ClientSocialSink INSTANCE = new ClientSocialSink();

    private static SocialJournalSyncS2CPacket latestSync;
    private static SocialRunecraftSyncS2CPacket latestRunecraftSync;
    private static GroupConversationUpdateS2CPacket activeGroup;
    private static SocialActivityHudS2CPacket activeActivity;
    private static long syncRequestedAtMs;
    private static long lastSyncArrivedAtMs;
    private static int requestedPage;

    private ClientSocialSink() {
    }

    public static Optional<SocialJournalSyncS2CPacket> latestSync() {
        return Optional.ofNullable(latestSync);
    }

    public static Optional<SocialRunecraftSyncS2CPacket> latestRunecraftSync() {
        return Optional.ofNullable(latestRunecraftSync);
    }

    public static Optional<GroupConversationUpdateS2CPacket> activeGroup() {
        return Optional.ofNullable(activeGroup);
    }

    public static Optional<SocialActivityHudS2CPacket> activeActivity() {
        return Optional.ofNullable(activeActivity);
    }

    public static void markSyncRequested(int page) {
        requestedPage = Math.max(0, page);
        syncRequestedAtMs = System.currentTimeMillis();
    }

    public static long syncRequestedAtMs() {
        return syncRequestedAtMs;
    }

    public static long lastSyncArrivedAtMs() {
        return lastSyncArrivedAtMs;
    }

    public static int requestedPage() {
        return requestedPage;
    }

    /** True when a sync request is currently in flight and no response has arrived since. */
    public static boolean isAwaitingSync() {
        return syncRequestedAtMs > 0L && lastSyncArrivedAtMs < syncRequestedAtMs;
    }

    /** Pure acceptance check: rejects strictly older revisions (same revision allowed for page switches). */
    public static boolean shouldAcceptSync(SocialJournalSyncS2CPacket current, SocialJournalSyncS2CPacket incoming) {
        if (incoming == null) {
            return false;
        }
        if (current == null) {
            return true;
        }
        return incoming.syncRevision() >= current.syncRevision();
    }

    public static void clearAll() {
        latestSync = null;
        latestRunecraftSync = null;
        activeGroup = null;
        activeActivity = null;
        syncRequestedAtMs = 0L;
        lastSyncArrivedAtMs = 0L;
        requestedPage = 0;
    }

    @Override
    public void openSocialJournal(OpenSocialJournalS2CPacket message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.setScreen(new SocialJournalScreen(message.initialTab()));
        }
    }

    @Override
    public void syncSocialJournal(SocialJournalSyncS2CPacket message) {
        if (!shouldAcceptSync(latestSync, message)) {
            return;
        }
        latestSync = message;
        lastSyncArrivedAtMs = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SocialJournalScreen screen) {
            screen.refreshFromSync();
        }
    }

    @Override
    public void groupConversationUpdate(GroupConversationUpdateS2CPacket message) {
        activeGroup = message.participantVillagerIds().isEmpty() ? null : message;
    }

    @Override
    public void socialInitiativePrompt(SocialInitiativePromptS2CPacket message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && !message.promptTranslationKey().isBlank()) {
            mc.player.displayClientMessage(Component.translatable(message.promptTranslationKey()), true);
        }
    }

    @Override
    public void socialActivityHud(SocialActivityHudS2CPacket message) {
        activeActivity = "completed".equals(message.stateKey()) || "cancelled".equals(message.stateKey())
                ? null : message;
    }

    @Override
    public void syncRunecraftSocial(SocialRunecraftSyncS2CPacket message) {
        latestRunecraftSync = message;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SocialJournalScreen screen) {
            screen.refreshFromSync();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clearAll();
    }
}
