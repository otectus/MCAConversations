package dev.otectus.mcaconversations.social.memory;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.api.v1.model.PromiseState;
import dev.otectus.mcaconversations.api.v1.model.PublicRecordRef;
import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import dev.otectus.mcaconversations.api.v1.spi.MemoryContributor;
import dev.otectus.mcaconversations.api.v1.spi.PublicRecordResolverSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Provenance-strict service for recording, consolidating, querying, and retaining personal memories
 * across all 5 Runecraft archetypes ({@link MemoryArchetype}).
 */
public final class SocialMemoryService {

    private SocialMemoryService() {
    }

    /** Records an authoritative internal experience after strict provenance validation. */
    public static Optional<MemoryView> recordVerified(
            ServerLevel level,
            UUID ownerVillagerId,
            Optional<UUID> otherParticipantId,
            Optional<BlockPos> location,
            MemoryCategory category,
            float emotionalSignificance,
            float relationshipRelevance,
            String provenance,
            ResourceLocation sourceMod,
            String topicOrTag,
            boolean privateToParticipants,
            Optional<ResourceLocation> externalReference) {
        if (level == null || level.getServer() == null) {
            return Optional.empty();
        }
        long today = SocialClockGovernor.businessDay(level.getServer());
        long nowTick = WorldClock.gameTime(level.getServer());
        MemoryTier tier = determineInitialTier(category, emotionalSignificance);
        MemoryArchetype archetype = MemoryArchetype.fromLegacy(tier, category);
        VisibilityScope scope = privateToParticipants
                ? VisibilityScope.PARTICIPANTS_ONLY
                : VisibilityScope.LOCAL_WITNESSES;
        SocialMemoryRecord candidate = new SocialMemoryRecord(
                UUID.randomUUID(),
                ownerVillagerId,
                otherParticipantId,
                Optional.ofNullable(level.dimension().location()),
                location,
                today,
                category,
                tier,
                emotionalSignificance,
                relationshipRelevance,
                provenance,
                sourceMod,
                topicOrTag,
                1,
                privateToParticipants,
                externalReference,
                SocialMemoryRecord.SCHEMA_VERSION,
                archetype,
                scope,
                today,
                Optional.of(UUID.randomUUID().toString()),
                Optional.of(ownerVillagerId),
                Optional.empty(),
                0,
                1.0F,
                Optional.empty(),
                Optional.empty(),
                category == MemoryCategory.PROMISE ? Optional.of(PromiseState.ACTIVE) : Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Math.max(0.15F, emotionalSignificance));
        if (!isValidProvenance(candidate)) {
            return Optional.empty();
        }
        SocialMemorySavedData.get(level.getServer()).putOrConsolidate(candidate);
        if (tier == MemoryTier.LONG_TERM || archetype == MemoryArchetype.TURNING_POINT) {
            Set<UUID> participants = otherParticipantId
                    .map(id -> Set.of(ownerVillagerId, id))
                    .orElse(Set.of(ownerVillagerId));
            SocialEventBus.emit(
                    SocialEventType.PERSONAL_MEMORY_RECORDED,
                    sourceMod,
                    Optional.of(ownerVillagerId),
                    otherParticipantId,
                    participants,
                    Optional.empty(),
                    today,
                    nowTick,
                    scope.toEventVisibility(),
                    Map.of("category", category.name().toLowerCase(Locale.ROOT),
                            "archetype", archetype.name().toLowerCase(Locale.ROOT),
                            "provenance", provenance));
        }
        return Optional.of(candidate.toApiView());
    }

    /** Records a permanent {@link MemoryArchetype#TURNING_POINT} (capped at 16 per pair). */
    public static Optional<MemoryView> recordTurningPoint(
            SocialMemorySavedData data,
            UUID ownerVillagerId,
            UUID playerId,
            Optional<ResourceLocation> dimension,
            Optional<BlockPos> location,
            long calendarDay,
            MemoryCategory category,
            String eventId,
            String outcomeTag,
            ResourceLocation sourceMod,
            float emotionalSignificance,
            boolean privateToParticipants) {
        if (data == null || ownerVillagerId == null || playerId == null) {
            return Optional.empty();
        }
        SocialMemoryRecord rec = new SocialMemoryRecord(
                UUID.randomUUID(),
                ownerVillagerId,
                Optional.of(playerId),
                dimension,
                location,
                calendarDay,
                category == null ? MemoryCategory.PERSONAL_ACHIEVEMENT : category,
                MemoryTier.LONG_TERM,
                Math.max(0.65F, emotionalSignificance),
                0.85F,
                "turning_point:" + outcomeTag,
                sourceMod,
                outcomeTag,
                1,
                privateToParticipants,
                Optional.empty(),
                SocialMemoryRecord.SCHEMA_VERSION,
                MemoryArchetype.TURNING_POINT,
                privateToParticipants ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES,
                calendarDay,
                Optional.ofNullable(eventId),
                Optional.of(ownerVillagerId),
                Optional.empty(),
                0,
                1.0F,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                1.0F);
        if (!isValidProvenance(rec)) {
            return Optional.empty();
        }
        data.putOrConsolidate(rec);
        return Optional.of(rec.toApiView());
    }

    /**
     * Records a structured {@link MemoryArchetype#PROMISE}.
     * Zero-Obligation Decline Invariant: declined invitations or honest non-commitments MUST call
     * {@link #recordDeclinedInvitation} (which returns empty and writes zero promise obligations).
     */
    public static Optional<MemoryView> recordPromise(
            SocialMemorySavedData data,
            UUID ownerVillagerId,
            UUID playerId,
            long createdDay,
            long dueWindowStart,
            long dueWindowEnd,
            long graceEndDay,
            String termsKey,
            String observableCondition,
            ResourceLocation sourceMod) {
        if (data == null || ownerVillagerId == null || playerId == null || termsKey == null || termsKey.isBlank()) {
            return Optional.empty();
        }
        SocialMemoryRecord rec = new SocialMemoryRecord(
                UUID.randomUUID(),
                ownerVillagerId,
                Optional.of(playerId),
                Optional.empty(),
                Optional.empty(),
                createdDay,
                MemoryCategory.PROMISE,
                MemoryTier.RECURRING,
                0.60F,
                0.70F,
                observableCondition == null || observableCondition.isBlank() ? termsKey : observableCondition,
                sourceMod,
                termsKey,
                1,
                true,
                Optional.empty(),
                SocialMemoryRecord.SCHEMA_VERSION,
                MemoryArchetype.PROMISE,
                VisibilityScope.PARTICIPANTS_ONLY,
                createdDay,
                Optional.empty(),
                Optional.of(ownerVillagerId),
                Optional.empty(),
                0,
                1.0F,
                Optional.empty(),
                Optional.empty(),
                Optional.of(PromiseState.ACTIVE),
                Optional.of(dueWindowStart),
                Optional.of(dueWindowEnd),
                Optional.of(graceEndDay),
                Optional.empty(),
                0.80F);
        if (!isValidProvenance(rec)) {
            return Optional.empty();
        }
        data.putOrConsolidate(rec);
        return Optional.of(rec.toApiView());
    }

    /**
     * Zero-Obligation Decline Invariant (Runecraft Ch. 06): declining an invitation or offering
     * honest non-commitment creates ZERO {@link MemoryArchetype#PROMISE} record and zero penalty.
     */
    public static Optional<MemoryView> recordDeclinedInvitation(
            SocialMemorySavedData data,
            UUID ownerVillagerId,
            UUID playerId,
            String topicOrTag,
            long day) {
        return Optional.empty();
    }

    /** Records an attributed {@link MemoryArchetype#SECONDHAND} account (never firsthand). */
    public static Optional<MemoryView> recordSecondhand(
            SocialMemorySavedData data,
            UUID listenerNpcId,
            Optional<UUID> subjectPlayerId,
            String originEventId,
            UUID originWitnessId,
            UUID immediateSpeakerId,
            int routeHops,
            float confidence,
            long learnedDay,
            String topicOrTag,
            ResourceLocation sourceMod) {
        if (data == null || listenerNpcId == null || originEventId == null || originEventId.isBlank()
                || (originWitnessId == null && immediateSpeakerId == null)) {
            return Optional.empty();
        }
        SocialMemoryRecord rec = new SocialMemoryRecord(
                UUID.randomUUID(),
                listenerNpcId,
                subjectPlayerId,
                Optional.empty(),
                Optional.empty(),
                learnedDay,
                MemoryCategory.MEANINGFUL_CONVERSATION,
                MemoryTier.RECURRING,
                0.45F * Math.max(0.2F, confidence),
                0.40F,
                "secondhand:" + originEventId,
                sourceMod,
                topicOrTag,
                1,
                false,
                Optional.empty(),
                SocialMemoryRecord.SCHEMA_VERSION,
                MemoryArchetype.SECONDHAND,
                VisibilityScope.LOCAL_WITNESSES,
                learnedDay,
                Optional.of(originEventId),
                Optional.ofNullable(originWitnessId),
                Optional.ofNullable(immediateSpeakerId),
                Math.max(1, routeHops),
                confidence,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                confidence);
        if (!isValidProvenance(rec)) {
            return Optional.empty();
        }
        data.putOrConsolidate(rec);
        return Optional.of(rec.toApiView());
    }

    /** Records a lightweight {@link MemoryArchetype#PUBLIC_REF} pointer (zero duplicated prose). */
    public static Optional<MemoryView> recordPublicRef(
            SocialMemorySavedData data,
            UUID listenerNpcId,
            PublicRecordRef ref,
            String originEventId,
            long learnedDay,
            String topicOrTag,
            ResourceLocation sourceMod) {
        if (data == null || listenerNpcId == null || ref == null || ref.domainOwner() == null
                || ref.recordId().isBlank()) {
            return Optional.empty();
        }
        SocialMemoryRecord rec = new SocialMemoryRecord(
                UUID.randomUUID(),
                listenerNpcId,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                learnedDay,
                MemoryCategory.DISCOVERY,
                MemoryTier.RECURRING,
                0.50F,
                0.40F,
                "public_ref:" + ref.domainOwner() + "/" + ref.recordId(),
                sourceMod,
                topicOrTag,
                1,
                false,
                Optional.empty(),
                SocialMemoryRecord.SCHEMA_VERSION,
                MemoryArchetype.PUBLIC_REF,
                VisibilityScope.PUBLIC_SUMMARY,
                learnedDay,
                Optional.ofNullable(originEventId),
                Optional.empty(),
                Optional.empty(),
                0,
                1.0F,
                Optional.empty(),
                Optional.of(ref),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0.75F);
        if (!isValidProvenance(rec)) {
            return Optional.empty();
        }
        data.putOrConsolidate(rec);
        return Optional.of(rec.toApiView());
    }

    /**
     * Mandatory Attribution renderer for {@link MemoryArchetype#SECONDHAND} accounts:
     * requires a named {@code immediateSpeakerId} or {@code originWitnessId}; returns empty if
     * superseded or unattributed.
     */
    public static Optional<String> renderAttributedSecondhandLine(
            SocialMemoryRecord record,
            Function<UUID, String> nameLookup) {
        if (record == null || record.archetype() != MemoryArchetype.SECONDHAND
                || record.supersededByCorrectionId().isPresent()) {
            return Optional.empty();
        }
        Optional<UUID> sourceUuid = record.immediateSpeakerId().or(record::originWitnessId);
        if (sourceUuid.isEmpty()) {
            return Optional.empty();
        }
        String speakerName = nameLookup == null ? sourceUuid.get().toString() : nameLookup.apply(sourceUuid.get());
        if (speakerName == null || speakerName.isBlank()) {
            speakerName = "someone nearby";
        }
        return Optional.of(speakerName + " mentioned " + record.topicOrTag());
    }

    /** Dereferences a {@link MemoryArchetype#PUBLIC_REF} against registered live resolvers. */
    public static Optional<PublicRecordResolverSpi.ResolvedPublicRecord> dereferencePublicRecord(
            ServerLevel level,
            SocialMemoryRecord record) {
        if (record == null || record.archetype() != MemoryArchetype.PUBLIC_REF
                || record.publicRecordRef().isEmpty()) {
            return Optional.empty();
        }
        PublicRecordRef ref = record.publicRecordRef().get();
        Optional<PublicRecordResolverSpi> spi = SocialExtensionRegistry.instance().publicRecordResolver(ref.domainOwner());
        if (spi.isEmpty()) {
            return Optional.empty();
        }
        return spi.get().resolve(level, ref);
    }

    /** External API entry point rejecting fabricated, unattributed, or blank-provenance memories. */
    public static boolean acceptExternal(ServerLevel level, MemoryView view) {
        if (level == null || level.getServer() == null || view == null) {
            return false;
        }
        long today = SocialClockGovernor.businessDay(level.getServer());
        MemoryView normalized = view.recordedGameDay() > 0L ? view : new MemoryView(
                view.memoryId(), view.ownerVillagerId(), view.otherParticipantId(), view.dimension(),
                view.location(), today, view.category(), view.tier(), view.emotionalSignificance(),
                view.relationshipRelevance(), view.provenance(), view.sourceMod(), view.topicOrTag(),
                view.recurrenceCount(), view.privateToParticipants(), view.externalReference(),
                view.archetype(), view.visibilityScope(), view.originEventId(), view.originWitnessId(),
                view.immediateSpeakerId(), view.routeHops(), view.confidence(), view.supersededByCorrectionId(),
                view.publicRecordRef(), view.promiseState(), view.dueWindowStart(), view.dueWindowEnd(),
                view.graceEndDay(), view.excuseOrResolution(), view.decayedWeight());
        SocialMemoryRecord rec = SocialMemoryRecord.fromApiView(normalized);
        if (!isValidProvenance(rec)) {
            return false;
        }
        SocialMemorySavedData.get(level.getServer()).putOrConsolidate(rec);
        return true;
    }

    public static List<MemoryView> query(MinecraftServer server, UUID villagerId,
                                         Optional<UUID> filterParticipantId, int limit) {
        return query((ServerLevel) null, server, villagerId, filterParticipantId, limit);
    }

    public static List<MemoryView> query(ServerLevel level, UUID villagerId,
                                         Optional<UUID> filterParticipantId, int limit) {
        if (level == null || level.getServer() == null) {
            return List.of();
        }
        return query(level, level.getServer(), villagerId, filterParticipantId, limit);
    }

    private static List<MemoryView> query(ServerLevel level, MinecraftServer server, UUID villagerId,
                                          Optional<UUID> filterParticipantId, int limit) {
        if (server == null || villagerId == null || limit <= 0) {
            return List.of();
        }
        List<SocialMemoryRecord> raw = SocialMemorySavedData.get(server).rawMemories(villagerId);
        List<SocialMemoryRecord> memorials = SocialMemorySavedData.get(server).memorialsFor(villagerId);
        Map<UUID, SocialMemoryRecord> merged = new LinkedHashMap<>();
        List<SocialMemoryRecord> base = raw.isEmpty() && !memorials.isEmpty() ? memorials : raw;
        for (SocialMemoryRecord rec : base) {
            merged.put(rec.memoryId(), rec);
        }
        if (level != null && filterParticipantId != null && filterParticipantId.isPresent()) {
            UUID target = filterParticipantId.get();
            for (MemoryContributor contributor : SocialExtensionRegistry.instance().memoryContributors()) {
                try {
                    List<MemoryView> external = contributor.contributeMemories(level, villagerId, target);
                    if (external == null) {
                        continue;
                    }
                    for (MemoryView mv : external) {
                        if (mv == null) {
                            continue;
                        }
                        SocialMemoryRecord extRec = SocialMemoryRecord.fromApiView(mv);
                        if (isValidProvenance(extRec)) {
                            merged.putIfAbsent(extRec.memoryId(), extRec);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return merged.values().stream()
                .filter(rec -> filterParticipantId == null || filterParticipantId.isEmpty()
                        || rec.otherParticipantId().filter(filterParticipantId.get()::equals).isPresent()
                        || (!rec.privateToParticipants() && rec.otherParticipantId().isEmpty()))
                .sorted(Comparator.comparingInt((SocialMemoryRecord r) -> r.tier().ordinal()).reversed()
                        .thenComparingDouble(SocialMemoryRecord::emotionalSignificance).reversed()
                        .thenComparingLong(SocialMemoryRecord::recordedGameDay).reversed())
                .limit(limit)
                .map(SocialMemoryRecord::toApiView)
                .toList();
    }

    public static boolean isValidProvenance(SocialMemoryRecord rec) {
        if (rec == null || rec.memoryId() == null || rec.ownerVillagerId() == null
                || rec.category() == null || rec.tier() == null || rec.sourceMod() == null) {
            return false;
        }
        if (rec.provenance().isBlank() || "fabricated".equalsIgnoreCase(rec.provenance())) {
            return false;
        }
        if (rec.category() == MemoryCategory.SHARED_ACTIVITY && rec.otherParticipantId().isEmpty()) {
            return false;
        }
        if (rec.category() == MemoryCategory.QUEST_OUTCOME && rec.externalReference().isEmpty() && rec.topicOrTag().isEmpty()) {
            return false;
        }
        if (rec.archetype() == MemoryArchetype.SECONDHAND
                && (rec.originEventId().isEmpty()
                || (rec.immediateSpeakerId().isEmpty() && rec.originWitnessId().isEmpty()))) {
            return false;
        }
        if (rec.archetype() == MemoryArchetype.PUBLIC_REF && rec.publicRecordRef().isEmpty()) {
            return false;
        }
        return true;
    }

    private static MemoryTier determineInitialTier(MemoryCategory category, float significance) {
        if (significance >= 0.70F) {
            return MemoryTier.LONG_TERM;
        }
        if (category == MemoryCategory.FAMILY_MILESTONE || category == MemoryCategory.BETRAYAL
                || category == MemoryCategory.APOLOGY || category == MemoryCategory.PERSONAL_ACHIEVEMENT) {
            return MemoryTier.LONG_TERM;
        }
        if (category == MemoryCategory.SHARED_ACTIVITY || category == MemoryCategory.ASSISTANCE
                || category == MemoryCategory.COMMISSION || category == MemoryCategory.QUEST_OUTCOME) {
            return significance >= 0.55F ? MemoryTier.LONG_TERM : MemoryTier.RECURRING;
        }
        return MemoryTier.SHORT_TERM;
    }
}
