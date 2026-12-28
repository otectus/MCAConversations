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

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Physical client receiver for social life packets ({@code 15..21}) with request correlation,
 * monotonic timing, and connection-scoped caching (J02).
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class ClientSocialSink implements SocialPacketSink {

    public static final ClientSocialSink INSTANCE = new ClientSocialSink();

    private static final AtomicLong NEXT_REQUEST_ID = new AtomicLong();

    @Nullable private static Object activeConnection;
    @Nullable private static SocialJournalSyncS2CPacket latestSync;
    @Nullable private static SocialRunecraftSyncS2CPacket latestRunecraftSync;
    @Nullable private static GroupConversationUpdateS2CPacket activeGroup;
    @Nullable private static SocialActivityHudS2CPacket activeActivity;
    private static final java.util.Map<java.util.UUID, SocialJournalSyncS2CPacket.NoteEntry> CACHED_NOTES_BY_ID =
            new java.util.HashMap<>();

    private static long activeRequestId;
    private static long requestSentNanos;
    private static long lastSyncArrivedNanos;
    private static long lastRunecraftSyncArrivedNanos;
    private static boolean awaitingRequest;
    private static boolean awaitingRunecraftSync;
    private static int requestedNotesPage;
    private static int requestedInvitesPage;
    private static int requestedLettersPage;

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

    /** Looks up a villager's latest known journal note across visited pages for dialogue drawers. */
    public static Optional<SocialJournalSyncS2CPacket.NoteEntry> findCachedNote(@Nullable java.util.UUID villagerId) {
        if (villagerId == null) {
            return Optional.empty();
        }
        if (latestSync != null) {
            for (SocialJournalSyncS2CPacket.NoteEntry n : latestSync.notes()) {
                if (villagerId.equals(n.villagerId())) {
                    return Optional.of(n);
                }
            }
        }
        return Optional.ofNullable(CACHED_NOTES_BY_ID.get(villagerId));
    }

    public static long beginSyncRequest(int notesPage, int invitesPage, int lettersPage) {
        return beginSyncRequestInternal(currentConnection(), notesPage, invitesPage, lettersPage);
    }

    static long beginSyncRequestForTest(@Nullable Object connection, int notesPage, int invitesPage, int lettersPage) {
        return beginSyncRequestInternal(connection, notesPage, invitesPage, lettersPage);
    }

    private static long beginSyncRequestInternal(
            @Nullable Object connection, int notesPage, int invitesPage, int lettersPage) {
        syncConnectionIdentity(connection);
        long id = NEXT_REQUEST_ID.incrementAndGet();
        activeRequestId = id;
        requestedNotesPage = Math.max(0, notesPage);
        requestedInvitesPage = Math.max(0, invitesPage);
        requestedLettersPage = Math.max(0, lettersPage);
        requestSentNanos = System.nanoTime();
        awaitingRequest = true;
        awaitingRunecraftSync = true;
        return id;
    }

    public static void markSyncRequested(int page) {
        beginSyncRequest(page, requestedInvitesPage, requestedLettersPage);
    }

    public static long activeRequestId() {
        return activeRequestId;
    }

    public static long requestSentNanos() {
        return requestSentNanos;
    }

    public static long lastSyncArrivedNanos() {
        return lastSyncArrivedNanos;
    }

    public static int requestedPage() {
        return requestedNotesPage;
    }

    public static int requestedNotesPage() {
        return requestedNotesPage;
    }

    public static int requestedInvitesPage() {
        return requestedInvitesPage;
    }

    public static int requestedLettersPage() {
        return requestedLettersPage;
    }

    public static boolean isAwaitingSync() {
        return awaitingRequest;
    }

    public static boolean isAwaitingRunecraftSync() {
        return awaitingRunecraftSync;
    }

    public static boolean isSyncTimedOut(long timeoutNanos) {
        return awaitingRequest && requestSentNanos != 0L
                && (System.nanoTime() - requestSentNanos) >= Math.max(0L, timeoutNanos);
    }

    public static boolean isRunecraftSyncTimedOut(long timeoutNanos) {
        return awaitingRunecraftSync && requestSentNanos != 0L
                && (System.nanoTime() - requestSentNanos) >= Math.max(0L, timeoutNanos);
    }

    public static boolean shouldAcceptSync(
            @Nullable SocialJournalSyncS2CPacket current,
            @Nullable SocialJournalSyncS2CPacket incoming) {
        return shouldAcceptSync(current, incoming, awaitingRequest, activeRequestId,
                requestedNotesPage, requestedInvitesPage, requestedLettersPage);
    }

    public static boolean shouldAcceptSync(
            @Nullable SocialJournalSyncS2CPacket current,
            @Nullable SocialJournalSyncS2CPacket incoming,
            boolean awaiting,
            long expectedRequestId,
            int reqNotesPage,
            int reqInvitesPage,
            int reqLettersPage) {
        if (incoming == null) {
            return false;
        }
        if (incoming.requestId() > 0L && expectedRequestId > 0L
                && incoming.requestId() < expectedRequestId) {
            return false;
        }
        if (current != null && incoming.syncRevision() < current.syncRevision()) {
            return false;
        }
        if (awaiting && incoming.requestId() == 0L) {
            boolean matchesRequestedPages =
                    incoming.pageIndex() == Math.min(reqNotesPage, Math.max(0, incoming.pageCount() - 1))
                    && incoming.invitesPageIndex() == Math.min(reqInvitesPage, Math.max(0, incoming.invitesPageCount() - 1))
                    && incoming.lettersPageIndex() == Math.min(reqLettersPage, Math.max(0, incoming.lettersPageCount() - 1));
            if (!matchesRequestedPages) {
                return false;
            }
        }
        return true;
    }

    static boolean applySyncForTest(@Nullable Object connection, @Nullable SocialJournalSyncS2CPacket message) {
        syncConnectionIdentity(connection);
        if (!shouldAcceptSync(latestSync, message)) {
            return false;
        }
        latestSync = message;
        for (SocialJournalSyncS2CPacket.NoteEntry n : message.notes()) {
            if (CACHED_NOTES_BY_ID.size() > 512) {
                CACHED_NOTES_BY_ID.clear();
            }
            CACHED_NOTES_BY_ID.put(n.villagerId(), n);
        }
        lastSyncArrivedNanos = System.nanoTime();
        if (message.requestId() > 0L) {
            if (message.requestId() >= activeRequestId) {
                activeRequestId = message.requestId();
                awaitingRequest = false;
            }
        } else if (awaitingRequest) {
            // An accepted unsolicited push already verified page alignment in shouldAcceptSync;
            // clear awaitingRequest so "Switching page..." never stalls to a spurious timeout.
            awaitingRequest = false;
        }
        return true;
    }

    static void applyRunecraftSyncForTest(@Nullable Object connection, @Nullable SocialRunecraftSyncS2CPacket message) {
        syncConnectionIdentity(connection);
        latestRunecraftSync = message;
        lastRunecraftSyncArrivedNanos = System.nanoTime();
        awaitingRunecraftSync = false;
    }

    private static void syncConnectionIdentity(@Nullable Object connection) {
        if (!Objects.equals(activeConnection, connection)) {
            clearAll();
            activeConnection = connection;
        }
    }

    @Nullable
    private static Object currentConnection() {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc == null ? null : mc.getConnection();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void clearAll() {
        activeConnection = null;
        latestSync = null;
        latestRunecraftSync = null;
        activeGroup = null;
        activeActivity = null;
        CACHED_NOTES_BY_ID.clear();
        activeRequestId = 0L;
        requestSentNanos = 0L;
        lastSyncArrivedNanos = 0L;
        lastRunecraftSyncArrivedNanos = 0L;
        awaitingRequest = false;
        awaitingRunecraftSync = false;
        requestedNotesPage = 0;
        requestedInvitesPage = 0;
        requestedLettersPage = 0;
    }

    @Override
    public void openSocialJournal(OpenSocialJournalS2CPacket message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && dev.otectus.mcaconversations.McaConversationsConfig.socialJournalEnabled()) {
            syncConnectionIdentity(mc.getConnection());
            if (!UnifiedSocialBridge.tryInterceptJournalOpen(message.initialTab())) {
                mc.setScreen(new SocialJournalScreen(message.initialTab()));
            }
        }
    }

    @Override
    public void syncSocialJournal(SocialJournalSyncS2CPacket message) {
        Minecraft mc = Minecraft.getInstance();
        syncConnectionIdentity(mc != null ? mc.getConnection() : null);
        if (!shouldAcceptSync(latestSync, message)) {
            return;
        }
        latestSync = message;
        for (SocialJournalSyncS2CPacket.NoteEntry n : message.notes()) {
            if (CACHED_NOTES_BY_ID.size() > 512) {
                CACHED_NOTES_BY_ID.clear();
            }
            CACHED_NOTES_BY_ID.put(n.villagerId(), n);
        }
        lastSyncArrivedNanos = System.nanoTime();
        if (message.requestId() > 0L) {
            if (message.requestId() >= activeRequestId) {
                activeRequestId = message.requestId();
                awaitingRequest = false;
            }
        } else if (awaitingRequest) {
            awaitingRequest = false;
        }
        if (mc != null && mc.screen instanceof SocialJournalScreen screen) {
            screen.refreshFromSync();
        }
    }

    @Override
    public void groupConversationUpdate(GroupConversationUpdateS2CPacket message) {
        Minecraft mc = Minecraft.getInstance();
        syncConnectionIdentity(mc != null ? mc.getConnection() : null);
        activeGroup = message.participantVillagerIds().isEmpty() ? null : message;
    }

    @Override
    public void socialInitiativePrompt(SocialInitiativePromptS2CPacket message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && !message.promptTranslationKey().isBlank()) {
            Component text = Component.translatable(message.promptTranslationKey());
            if (!UnifiedSocialBridge.tryInterceptInitiativePrompt(text.getString())) {
                mc.player.displayClientMessage(text, true);
            }
        }
    }

    @Override
    public void socialActivityHud(SocialActivityHudS2CPacket message) {
        Minecraft mc = Minecraft.getInstance();
        syncConnectionIdentity(mc != null ? mc.getConnection() : null);
        String lifecycle = message.lifecycleKey();
        if ("active".equals(lifecycle)) {
            activeActivity = message;
        } else if (activeActivity != null && activeActivity.sessionId().equals(message.sessionId())) {
            activeActivity = null;
        }
    }

    @Override
    public void syncRunecraftSocial(SocialRunecraftSyncS2CPacket message) {
        Minecraft mc = Minecraft.getInstance();
        syncConnectionIdentity(mc != null ? mc.getConnection() : null);
        latestRunecraftSync = message;
        lastRunecraftSyncArrivedNanos = System.nanoTime();
        awaitingRunecraftSync = false;
        if (mc != null && mc.screen instanceof SocialJournalScreen screen) {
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
