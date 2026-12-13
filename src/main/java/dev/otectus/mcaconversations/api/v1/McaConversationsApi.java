package dev.otectus.mcaconversations.api.v1;

import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.api.v1.model.InvitationView;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.api.v1.model.NpcRelationView;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.api.v1.model.SocialIdentityView;
import dev.otectus.mcaconversations.api.v1.model.SocialJournalSummaryView;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Stable public version 1 API for MCA: Conversations 2.0+.
 *
 * <p>External mods should interact strictly through this class, {@link SocialExtensionRegistry}, and
 * types under {@code dev.otectus.mcaconversations.api.v1.*}. No MCA or internal Conversations classes
 * are exposed on any signature here.
 */
public final class McaConversationsApi {

    public static final int API_VERSION = 1;

    private static volatile Backend backend = NoopBackend.INSTANCE;

    private McaConversationsApi() {
    }

    public static int apiVersion() {
        return API_VERSION;
    }

    public static boolean isAvailable() {
        return backend != NoopBackend.INSTANCE;
    }

    public static SocialExtensionRegistry extensions() {
        return SocialExtensionRegistry.instance();
    }

    /** Installs the runtime backend. Intended solely for core Conversations bootstrap and tests. */
    public static void installBackend(Backend implementation) {
        backend = implementation == null ? NoopBackend.INSTANCE : implementation;
    }

    public static Optional<SocialIdentityView> queryIdentity(ServerLevel level, UUID villagerId) {
        return backend.queryIdentity(level, villagerId);
    }

    public static Optional<EmotionalStateView> queryEmotion(ServerLevel level, UUID villagerId) {
        return backend.queryEmotion(level, villagerId);
    }

    public static Optional<RelationshipView> queryRelationship(ServerLevel level, UUID villagerId, UUID playerId) {
        return backend.queryRelationship(level, villagerId, playerId);
    }

    public static List<MemoryView> queryMemories(ServerLevel level, UUID villagerId, Optional<UUID> playerId, int limit) {
        return backend.queryMemories(level, villagerId, playerId == null ? Optional.empty() : playerId, Math.max(0, limit));
    }

    public static List<NpcRelationView> queryNpcRelations(ServerLevel level, UUID villagerId) {
        return backend.queryNpcRelations(level, villagerId);
    }

    public static List<InvitationView> queryInvitations(ServerLevel level, UUID playerId) {
        return backend.queryInvitations(level, playerId);
    }

    public static Optional<ActivitySessionView> queryActivitySession(ServerLevel level, UUID sessionId) {
        return backend.queryActivitySession(level, sessionId);
    }

    public static List<InformationView> queryInformation(
            ServerLevel level,
            Optional<Integer> settlementId,
            Optional<UUID> holderVillagerId,
            int limit) {
        return backend.queryInformation(
                level,
                settlementId == null ? Optional.empty() : settlementId,
                holderVillagerId == null ? Optional.empty() : holderVillagerId,
                Math.max(0, limit));
    }

    public static Optional<SocialJournalSummaryView> queryJournalSummary(ServerLevel level, UUID playerId) {
        return backend.queryJournalSummary(level, playerId);
    }

    /** Enqueues a social event onto Conversations' bounded server event bus. */
    public static boolean publishExternalEvent(MinecraftServer server, SocialEventView event) {
        return backend.publishExternalEvent(server, event);
    }

    /** Records an external provenance-backed personal memory, rejecting fabricated/invalid entries. */
    public static boolean contributeExternalMemory(ServerLevel level, MemoryView memory) {
        return backend.contributeExternalMemory(level, memory);
    }

    /** Publishes provenance-tracked local/world information with explicit epistemic tier & visibility. */
    public static boolean contributeInformation(ServerLevel level, InformationView info) {
        return backend.contributeInformation(level, info);
    }

    /**
     * Internal service bridge contract implemented by MCA: Conversations core.
     */
    public interface Backend {
        Optional<SocialIdentityView> queryIdentity(ServerLevel level, UUID villagerId);

        Optional<EmotionalStateView> queryEmotion(ServerLevel level, UUID villagerId);

        Optional<RelationshipView> queryRelationship(ServerLevel level, UUID villagerId, UUID playerId);

        List<MemoryView> queryMemories(ServerLevel level, UUID villagerId, Optional<UUID> playerId, int limit);

        List<NpcRelationView> queryNpcRelations(ServerLevel level, UUID villagerId);

        List<InvitationView> queryInvitations(ServerLevel level, UUID playerId);

        Optional<ActivitySessionView> queryActivitySession(ServerLevel level, UUID sessionId);

        List<InformationView> queryInformation(
                ServerLevel level,
                Optional<Integer> settlementId,
                Optional<UUID> holderVillagerId,
                int limit);

        Optional<SocialJournalSummaryView> queryJournalSummary(ServerLevel level, UUID playerId);

        boolean publishExternalEvent(MinecraftServer server, SocialEventView event);

        boolean contributeExternalMemory(ServerLevel level, MemoryView memory);

        boolean contributeInformation(ServerLevel level, InformationView info);
    }

    private enum NoopBackend implements Backend {
        INSTANCE;

        @Override
        public Optional<SocialIdentityView> queryIdentity(ServerLevel level, UUID villagerId) {
            return Optional.empty();
        }

        @Override
        public Optional<EmotionalStateView> queryEmotion(ServerLevel level, UUID villagerId) {
            return Optional.empty();
        }

        @Override
        public Optional<RelationshipView> queryRelationship(ServerLevel level, UUID villagerId, UUID playerId) {
            return Optional.empty();
        }

        @Override
        public List<MemoryView> queryMemories(ServerLevel level, UUID villagerId, Optional<UUID> playerId, int limit) {
            return List.of();
        }

        @Override
        public List<NpcRelationView> queryNpcRelations(ServerLevel level, UUID villagerId) {
            return List.of();
        }

        @Override
        public List<InvitationView> queryInvitations(ServerLevel level, UUID playerId) {
            return List.of();
        }

        @Override
        public Optional<ActivitySessionView> queryActivitySession(ServerLevel level, UUID sessionId) {
            return Optional.empty();
        }

        @Override
        public List<InformationView> queryInformation(
                ServerLevel level,
                Optional<Integer> settlementId,
                Optional<UUID> holderVillagerId,
                int limit) {
            return List.of();
        }

        @Override
        public Optional<SocialJournalSummaryView> queryJournalSummary(ServerLevel level, UUID playerId) {
            return Optional.empty();
        }

        @Override
        public boolean publishExternalEvent(MinecraftServer server, SocialEventView event) {
            return false;
        }

        @Override
        public boolean contributeExternalMemory(ServerLevel level, MemoryView memory) {
            return false;
        }

        @Override
        public boolean contributeInformation(ServerLevel level, InformationView info) {
            return false;
        }
    }
}
