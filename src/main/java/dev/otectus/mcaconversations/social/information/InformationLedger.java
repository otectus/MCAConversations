package dev.otectus.mcaconversations.social.information;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.EpistemicLevel;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.network.NpcRelationEdge;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Bounded, provenance-tracked information and rumor propagation ledger with strict privacy and
 * settlement-boundary enforcement.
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
        long today = WorldClock.gameDay(server);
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
                view.privateRecord() ? SocialEventVisibility.PRIVATE : SocialEventVisibility.LOCAL_SETTLEMENT,
                Map.of("info_id", view.infoId().toString(),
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
        long today = WorldClock.gameDay(server);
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
            if (rec.privateRecord() || rec.isExpired(today)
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
                    InformationRecord updated = rec.withAdditionalHolder(target, degradedReliability, transmittedTier);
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
        return queryPure(
                SocialLifeSavedData.get(level.getServer()),
                settlementId,
                holderVillagerId,
                WorldClock.gameDay(level.getServer()),
                limit);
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
        return data.allInformation().stream()
                .filter(rec -> !rec.isExpired(today))
                .filter(rec -> {
                    if (holderVillagerId != null && holderVillagerId.isPresent()) {
                        return rec.holdsVillager(holderVillagerId.get());
                    }
                    return !rec.privateRecord();
                })
                .filter(rec -> settlementId == null || settlementId.isEmpty()
                        || rec.settlementId().filter(settlementId.get()::equals).isPresent())
                .sorted(Comparator.comparingLong(InformationRecord::createdGameDay).reversed()
                        .thenComparingDouble(InformationRecord::reliability).reversed())
                .limit(limit)
                .map(InformationRecord::toApiView)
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
