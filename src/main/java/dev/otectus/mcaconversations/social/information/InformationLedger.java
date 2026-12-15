package dev.otectus.mcaconversations.social.information;

import dev.otectus.mcaconversations.api.v1.event.CorrectionEvent;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.EpistemicLevel;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import dev.otectus.mcaconversations.api.v1.spi.InformationSourceProvider;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.network.NpcRelationEdge;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Bounded, provenance-tracked information and rumor propagation ledger with strict privacy,
 * single-origin witness deduplication ({@code (originEventId, originWitnessId)}), route-propagated
 * {@link CorrectionEvent} trails, and settlement-boundary enforcement.
 */
public final class InformationLedger {

    private static final ResourceLocation SOURCE = ResourceLocation.tryBuild("mcaconversations", "information");

    private InformationLedger() {
    }

    public static boolean contribute(ServerLevel level, InformationView view) {
        if (level == null || level.getServer() == null || view == null) {
            return false;
        }
        MinecraftServer server = level.getServer();
        long today = SocialClockGovernor.businessDay(server);
        long nowTick = WorldClock.gameTime(server);
        SocialLifeSavedData data = SocialLifeSavedData.get(server);
        if (!contributePure(data, view, Set.of(), today)) {
            return false;
        }
        SocialEventBus.emit(
                SocialEventType.INFORMATION_LEARNED,
                view.originMod(),
                view.immediateSourceId(),
                Optional.empty(),
                view.involvedIds(),
                view.settlementId(),
                today,
                nowTick,
                view.privateRecord() ? SocialEventVisibility.PRIVATE : view.visibilityScope().toEventVisibility(),
                Map.of("info_id", view.infoId().toString(),
                        "origin_event_id", view.originEventId(),
                        "level", view.epistemicLevel().name(),
                        "claim", view.claimKey().toString()));
        return true;
    }

    public static boolean contributePure(
            SocialLifeSavedData data,
            InformationView view,
            Set<UUID> initialHolders,
            long today) {
        if (data == null || view == null || view.infoId() == null
                || view.originMod() == null || view.epistemicLevel() == null || view.claimKey() == null) {
            return false;
        }
        if (Float.isNaN(view.reliability()) || view.reliability() < 0.0F || view.reliability() > 1.0F) {
            return false;
        }
        if (view.expiresGameDay() > 0L && today > view.expiresGameDay()) {
            return false;
        }
        data.putInformation(InformationRecord.fromView(view, initialHolders));
        return true;
    }

    /**
     * Contact-gated secondhand relay (Runecraft II-01): e.g. Nell relays an attributed
     * {@code SECONDHAND} account to Ivo only after a loaded encounter or dispatch handoff, carrying
     * the original {@code (originEventId, originWitnessId)}.
     */
    public static boolean relayBetweenNpcs(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            UUID speakerNpcId,
            UUID listenerNpcId,
            String originEventId,
            long businessDay) {
        if (life == null || speakerNpcId == null || listenerNpcId == null
                || speakerNpcId.equals(listenerNpcId) || originEventId == null || originEventId.isBlank()) {
            return false;
        }
        String normOrigin = originEventId.trim();
        boolean relayed = false;
        for (InformationRecord rec : new ArrayList<>(life.allInformation())) {
            if (!rec.originEventId().equals(normOrigin) || !rec.holdsVillager(speakerNpcId)) {
                continue;
            }
            var speakerKnowledge = rec.knowledgeOf(speakerNpcId);
            if (speakerKnowledge.isPresent() && speakerKnowledge.get().supersededByCorrectionId().isPresent()) {
                continue;
            }
            if (rec.visibilityScope() == VisibilityScope.PRIVATE_CONFIDANT) {
                continue;
            }
            EpistemicLevel transmitted = degradeLevel(speakerKnowledge
                    .map(InformationRecord.HolderKnowledge::level)
                    .orElse(rec.epistemicLevel()));
            float baseRel = speakerKnowledge
                    .map(InformationRecord.HolderKnowledge::confidence)
                    .orElse(rec.reliability());
            float degradedRel = degradeReliability(rec.epistemicLevel(), baseRel);
            int nextHops = speakerKnowledge.map(InformationRecord.HolderKnowledge::routeHops).orElse(rec.routeHops()) + 1;

            InformationRecord updated = rec.withRelayedHolder(listenerNpcId, speakerNpcId, degradedRel, transmitted, businessDay);
            life.putInformation(updated);

            if (memories != null) {
                UUID witnessId = rec.originWitnessId().orElse(speakerNpcId);
                SocialMemoryService.recordSecondhand(
                        memories,
                        listenerNpcId,
                        rec.involvedIds().stream().findFirst(),
                        normOrigin,
                        witnessId,
                        speakerNpcId,
                        nextHops,
                        degradedRel,
                        businessDay,
                        rec.claimKey().getPath(),
                        rec.originMod());
            }
            relayed = true;
        }
        return relayed;
    }

    /**
     * Single-Origin Witness Deduplication (T05 / Runecraft Ch. 08): groups strictly by
     * {@code originWitnessId}, guaranteeing that ten villagers repeating Nell's account count as
     * exactly {@code 1} account rather than manufacturing independent witnesses.
     */
    public static int countDistinctOrigins(
            SocialLifeSavedData life,
            Collection<UUID> speakers,
            String originEventId) {
        if (life == null || speakers == null || speakers.isEmpty() || originEventId == null || originEventId.isBlank()) {
            return 0;
        }
        String normOrigin = originEventId.trim();
        Set<UUID> distinctWitnesses = new LinkedHashSet<>();
        for (InformationRecord rec : life.allInformation()) {
            if (!rec.originEventId().equals(normOrigin)) {
                continue;
            }
            for (UUID speaker : speakers) {
                if (!rec.holdsVillager(speaker)) {
                    continue;
                }
                var hk = rec.knowledgeOf(speaker);
                if (hk.isPresent() && hk.get().supersededByCorrectionId().isPresent()) {
                    continue;
                }
                rec.originWitnessId().or(rec::immediateSourceId).ifPresent(distinctWitnesses::add);
            }
        }
        return distinctWitnesses.size();
    }

    /**
     * Applies an official {@link CorrectionEvent}: local residents inside {@code issuingSettlementId}
     * amend immediately while distant settlements retain their prior account until news reaches them
     * via {@link #deliverCorrectionAlongRoute}.
     */
    public static int applyCorrection(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            CorrectionEvent correction,
            Map<UUID, Integer> villagerSettlements) {
        if (life == null || correction == null || correction.targetOriginEventId().isBlank()) {
            return 0;
        }
        life.recordCorrection(correction);
        Set<UUID> localHolders = new LinkedHashSet<>();
        Optional<Integer> issuingSettlement = correction.issuingSettlementId();
        if (issuingSettlement.isPresent() && villagerSettlements != null) {
            for (Map.Entry<UUID, Integer> e : villagerSettlements.entrySet()) {
                if (issuingSettlement.get().equals(e.getValue())) {
                    localHolders.add(e.getKey());
                }
            }
        }
        int amendedCount = 0;
        for (InformationRecord rec : new ArrayList<>(life.allInformation())) {
            if (!rec.originEventId().equals(correction.targetOriginEventId())) {
                continue;
            }
            if (issuingSettlement.isEmpty()) {
                life.putInformation(rec.withCorrectionForHolders(null, correction.correctionId(), correction.issuedBusinessDay()));
                amendedCount++;
            } else if (!localHolders.isEmpty()) {
                life.putInformation(rec.withCorrectionForHolders(localHolders, correction.correctionId(), correction.issuedBusinessDay()));
                amendedCount++;
            }
        }
        if (memories != null) {
            memories.supersedeByOrigin(
                    issuingSettlement.isEmpty() ? null : localHolders,
                    correction.targetOriginEventId(),
                    correction.correctionId(),
                    correction.issuedBusinessDay());
        }
        return amendedCount;
    }

    /**
     * Propagates an existing {@link CorrectionEvent} to a distant settlement when a carrier, traveler,
     * or letter traverses a valid route.
     */
    public static int deliverCorrectionAlongRoute(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            UUID correctionId,
            Collection<UUID> settlementResidents,
            long arrivalBusinessDay) {
        if (life == null || correctionId == null || settlementResidents == null || settlementResidents.isEmpty()) {
            return 0;
        }
        Optional<CorrectionEvent> corrOpt = life.correction(correctionId);
        if (corrOpt.isEmpty()) {
            return 0;
        }
        CorrectionEvent correction = corrOpt.get();
        int amended = 0;
        for (InformationRecord rec : new ArrayList<>(life.allInformation())) {
            if (rec.originEventId().equals(correction.targetOriginEventId())) {
                life.putInformation(rec.withCorrectionForHolders(settlementResidents, correctionId, arrivalBusinessDay));
                amended++;
            }
        }
        if (memories != null) {
            memories.supersedeByOrigin(
                    settlementResidents,
                    correction.targetOriginEventId(),
                    correctionId,
                    arrivalBusinessDay);
        }
        return amended;
    }

    /**
     * Propagates eligible public/local information across sparse NPC bonds up to the per-sweep
     * budget. Strictly blocks propagation of private records and cross-settlement crime/local leaks
     * unless explicitly permitted by dissemination attributes.
     */
    public static int propagateSweep(
            MinecraftServer server,
            Map<UUID, Integer> knownVillagerSettlements) {
        if (server == null) {
            return 0;
        }
        long today = SocialClockGovernor.businessDay(server);
        long nowTick = WorldClock.gameTime(server);
        List<InformationRecord> propagated = propagateSweepPure(
                SocialLifeSavedData.get(server),
                SocialNetworkSavedData.get(server),
                knownVillagerSettlements,
                today);
        for (InformationRecord rec : propagated) {
            SocialEventBus.emit(
                    SocialEventType.NEWS_COMMUNICATED,
                    SOURCE,
                    rec.immediateSourceId(),
                    Optional.empty(),
                    rec.involvedIds(),
                    rec.settlementId(),
                    today,
                    nowTick,
                    SocialEventVisibility.LOCAL_SETTLEMENT,
                    Map.of("info_id", rec.infoId().toString(),
                            "origin_event_id", rec.originEventId(),
                            "level", rec.epistemicLevel().name(),
                            "claim", rec.claimKey().toString()));
        }
        return propagated.size();
    }

    public static List<InformationRecord> propagateSweepPure(
            SocialLifeSavedData data,
            SocialNetworkSavedData network,
            Map<UUID, Integer> knownVillagerSettlements,
            long today) {
        if (data == null || network == null) {
            return List.of();
        }
        Map<UUID, Integer> settlements = knownVillagerSettlements == null ? Map.of() : knownVillagerSettlements;
        List<InformationRecord> events = new ArrayList<>();
        int budget = SocialBudgets.RUMOR_PROPAGATION_PER_SWEEP;

        for (InformationRecord rec : new ArrayList<>(data.allInformation())) {
            if (budget <= 0) {
                break;
            }
            if (rec.privateRecord()
                    || rec.visibilityScope() == VisibilityScope.PRIVATE_CONFIDANT
                    || rec.visibilityScope() == VisibilityScope.PARTICIPANTS_ONLY
                    || rec.isExpired(today)
                    || rec.holderVillagerIds().size() >= InformationRecord.MAX_HOLDERS_PER_RECORD) {
                continue;
            }
            boolean allowRegional = "regional".equalsIgnoreCase(rec.attributes().get("dissemination"))
                    || "true".equalsIgnoreCase(rec.attributes().get("official_broadcast"));

            for (UUID holder : new ArrayList<>(rec.holderVillagerIds())) {
                if (budget <= 0) {
                    break;
                }
                for (var edgeView : network.relationsOf(holder)) {
                    if (budget <= 0) {
                        break;
                    }
                    UUID target = edgeView.villagerA().equals(holder) ? edgeView.villagerB() : edgeView.villagerA();
                    if (rec.holdsVillager(target) || edgeView.familiarity() < 0.20F) {
                        continue;
                    }
                    Optional<NpcRelationEdge> rawEdge = network.peek(holder, target);
                    if (rawEdge.isPresent() && rawEdge.get().dormant()) {
                        continue;
                    }
                    if (!allowRegional && rec.settlementId().isPresent()) {
                        Integer targetSettlement = settlements.get(target);
                        if (targetSettlement != null && !targetSettlement.equals(rec.settlementId().get())) {
                            continue;
                        }
                    }
                    EpistemicLevel transmittedTier = degradeLevel(rec.epistemicLevel());
                    float degradedReliability = degradeReliability(rec.epistemicLevel(), rec.reliability());
                    InformationRecord updated = rec.withRelayedHolder(target, holder, degradedReliability, transmittedTier, today);
                    data.putInformation(updated);
                    events.add(updated);
                    rec = updated;
                    budget--;
                }
            }
        }
        return List.copyOf(events);
    }

    public static List<InformationView> query(
            ServerLevel level,
            Optional<Integer> settlementId,
            Optional<UUID> holderVillagerId,
            int limit) {
        if (level == null || level.getServer() == null || limit <= 0) {
            return List.of();
        }
        long today = SocialClockGovernor.businessDay(level.getServer());
        Map<UUID, InformationView> merged = new LinkedHashMap<>();
        for (InformationView iv : queryPure(
                SocialLifeSavedData.get(level.getServer()),
                settlementId,
                holderVillagerId,
                today,
                limit)) {
            merged.put(iv.infoId(), iv);
        }
        if (holderVillagerId != null && holderVillagerId.isPresent()) {
            UUID listener = holderVillagerId.get();
            for (InformationSourceProvider provider : SocialExtensionRegistry.instance().informationProviders()) {
                try {
                    List<InformationView> external = provider.collectInformation(
                            level, settlementId == null ? Optional.empty() : settlementId, listener);
                    if (external == null) {
                        continue;
                    }
                    for (InformationView iv : external) {
                        if (iv != null && iv.infoId() != null && (iv.expiresGameDay() <= 0L || today <= iv.expiresGameDay())) {
                            merged.putIfAbsent(iv.infoId(), iv);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return merged.values().stream()
                .sorted(Comparator.comparingLong(InformationView::createdGameDay).reversed()
                        .thenComparingDouble(InformationView::reliability).reversed())
                .limit(limit)
                .toList();
    }

    public static List<InformationView> queryPure(
            SocialLifeSavedData data,
            Optional<Integer> settlementId,
            Optional<UUID> holderVillagerId,
            long today,
            int limit) {
        if (data == null || limit <= 0) {
            return List.of();
        }
        boolean hasHolder = holderVillagerId != null && holderVillagerId.isPresent();
        UUID holder = hasHolder ? holderVillagerId.get() : null;
        return data.allInformation().stream()
                .filter(rec -> !rec.isExpired(today))
                .filter(rec -> {
                    if (hasHolder) {
                        return rec.holdsVillager(holder);
                    }
                    return !rec.privateRecord()
                            && rec.visibilityScope() != VisibilityScope.PRIVATE_CONFIDANT
                            && rec.visibilityScope() != VisibilityScope.PARTICIPANTS_ONLY;
                })
                .filter(rec -> settlementId == null || settlementId.isEmpty()
                        || rec.settlementId().filter(settlementId.get()::equals).isPresent())
                .sorted(Comparator.comparingLong(InformationRecord::createdGameDay).reversed()
                        .thenComparingDouble(InformationRecord::reliability).reversed())
                .limit(limit)
                .map(rec -> hasHolder
                        ? rec.toApiViewForHolder(holder)
                        : (rec.visibilityScope().stripsPrivateActorIds()
                                ? rec.toPublicSummaryView()
                                : rec.toApiView()))
                .toList();
    }

    public static Map<UUID, Integer> collectKnownSettlements(Iterable<UUID> villagerIds, Map<UUID, Integer> lookup) {
        Map<UUID, Integer> out = new HashMap<>();
        if (villagerIds != null && lookup != null) {
            for (UUID id : villagerIds) {
                Integer s = lookup.get(id);
                if (s != null) {
                    out.put(id, s);
                }
            }
        }
        return out;
    }

    private static EpistemicLevel degradeLevel(EpistemicLevel level) {
        return switch (level) {
            case OFFICIAL_ANNOUNCEMENT -> EpistemicLevel.OFFICIAL_ANNOUNCEMENT;
            case PERSONALLY_WITNESSED, DIRECTLY_COMMUNICATED, RELIABLE_REPORT -> EpistemicLevel.SECONDHAND_ACCOUNT;
            case SECONDHAND_ACCOUNT, RUMOR -> EpistemicLevel.RUMOR;
            case PERSONAL_OPINION -> EpistemicLevel.PERSONAL_OPINION;
            case UNCONFIRMED_SUSPICION -> EpistemicLevel.UNCONFIRMED_SUSPICION;
        };
    }

    private static float degradeReliability(EpistemicLevel level, float reliability) {
        float factor = switch (level) {
            case OFFICIAL_ANNOUNCEMENT -> 0.98F;
            case PERSONALLY_WITNESSED, DIRECTLY_COMMUNICATED, RELIABLE_REPORT -> 0.90F;
            default -> 0.85F;
        };
        return Math.max(0.10F, reliability * factor);
    }
}
