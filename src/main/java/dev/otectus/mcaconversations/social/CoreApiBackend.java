package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.McaConversationsApi;
import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.api.v1.model.InvitationView;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.api.v1.model.NpcRelationView;
import dev.otectus.mcaconversations.api.v1.model.PersonalityVectorView;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.api.v1.model.SocialIdentityView;
import dev.otectus.mcaconversations.api.v1.model.SocialJournalSummaryView;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.identity.VillagerIdentitySavedData;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.emotion.EmotionEngine;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.information.InformationLedger;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Core backend implementation powering {@link McaConversationsApi}.
 */
public final class CoreApiBackend implements McaConversationsApi.Backend {

    public static final CoreApiBackend INSTANCE = new CoreApiBackend();

    private CoreApiBackend() {
    }

    @Override
    public Optional<SocialIdentityView> queryIdentity(ServerLevel level, UUID villagerId) {
        if (level == null || villagerId == null || level.getServer() == null) {
            return Optional.empty();
        }
        Optional<VillagerIdentityRecord> opt = VillagerIdentitySavedData.get(level.getServer()).peek(villagerId);
        if (opt.isEmpty()) {
            return Optional.empty();
        }
        VillagerIdentityRecord r = opt.get();
        Entity entity = level.getEntity(villagerId);
        String mcaPersonality = entity == null ? "" :
                dev.otectus.mcaconversations.compat.McaCompat.getPersonality(entity).orElse("");
        PersonalityVector vector = PersonalityVector.derive(mcaPersonality, r.profileSeed(), r);
        return Optional.of(new SocialIdentityView(
                villagerId,
                r.schemaVersion(),
                r.profileSeed(),
                r.interests(),
                r.values(),
                r.comfort(),
                r.aversion(),
                r.workStyle(),
                r.socialStyle(),
                r.disclosureStyle(),
                r.originMotif(),
                r.formativeEvent(),
                r.formerProfession(),
                r.lastLifeChangeDay(),
                r.hobbies(),
                dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver.profileOf(entity)
                        .map(dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile::cultureId)
                        .or(r::culturalBackground),
                r.religiousInterest(),
                r.institutionalAttitudes(),
                r.familiarLocations(),
                vector.toApiView()));
    }

    @Override
    public Optional<EmotionalStateView> queryEmotion(ServerLevel level, UUID villagerId) {
        if (level == null || villagerId == null || level.getServer() == null) {
            return Optional.empty();
        }
        return Optional.of(EmotionEngine.evaluateById(level.getServer(), villagerId));
    }

    @Override
    public Optional<RelationshipView> queryRelationship(ServerLevel level, UUID villagerId, UUID playerId) {
        return RelationshipService.inspectById(level, villagerId, playerId);
    }

    @Override
    public List<MemoryView> queryMemories(ServerLevel level, UUID villagerId, Optional<UUID> playerId, int limit) {
        if (level == null || level.getServer() == null) {
            return List.of();
        }
        return SocialMemoryService.query(level, villagerId, playerId, limit);
    }

    @Override
    public List<NpcRelationView> queryNpcRelations(ServerLevel level, UUID villagerId) {
        if (level == null || villagerId == null || level.getServer() == null) {
            return List.of();
        }
        return SocialNetworkSavedData.get(level.getServer()).relationsOf(villagerId);
    }

    @Override
    public List<InvitationView> queryInvitations(ServerLevel level, UUID playerId) {
        return InvitationManager.invitationsForPlayer(level, playerId);
    }

    @Override
    public Optional<ActivitySessionView> queryActivitySession(ServerLevel level, UUID sessionId) {
        return SocialActivityOrchestrator.getSession(sessionId);
    }

    @Override
    public List<InformationView> queryInformation(
            ServerLevel level,
            Optional<Integer> settlementId,
            Optional<UUID> holderVillagerId,
            int limit) {
        return InformationLedger.query(level, settlementId, holderVillagerId, limit);
    }

    @Override
    public Optional<SocialJournalSummaryView> queryJournalSummary(ServerLevel level, UUID playerId) {
        if (level == null || playerId == null || level.getServer() == null) {
            return Optional.empty();
        }
        return Optional.of(SocialJournalService.summarize(level, playerId));
    }

    @Override
    public boolean publishExternalEvent(MinecraftServer server, SocialEventView event) {
        return SocialEventBus.publish(event);
    }

    @Override
    public boolean contributeExternalMemory(ServerLevel level, MemoryView memory) {
        return SocialMemoryService.acceptExternal(level, memory);
    }

    @Override
    public boolean contributeInformation(ServerLevel level, InformationView info) {
        return InformationLedger.contribute(level, info);
    }
}
