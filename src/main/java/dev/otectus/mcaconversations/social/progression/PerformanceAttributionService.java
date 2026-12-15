package dev.otectus.mcaconversations.social.progression;

import dev.otectus.mcaconversations.compat.ecosystem.EffectiveInstrumentsBridge;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;

import java.util.Optional;
import java.util.UUID;

/**
 * Attributes musical performances cleanly to performers/composers while recording villager tune
 * recognition via {@link EffectiveInstrumentsBridge} (CONV-206).
 */
public final class PerformanceAttributionService {

    public record PerformanceReceipt(
            String tuneId,
            String performerName,
            Optional<String> composerName,
            boolean sharedCampfire,
            String audienceReactionKey) {
    }

    private PerformanceAttributionService() {
    }

    public static Optional<PerformanceReceipt> recordAudiencePerformancePure(
            SocialMemorySavedData memories,
            UUID listenerVillagerId,
            Optional<UUID> performerPlayerId,
            String performerName,
            Optional<String> composerName,
            String tuneId,
            boolean sharedCampfire,
            long businessDay) {
        if (memories == null || listenerVillagerId == null || tuneId == null || tuneId.isBlank()) {
            return Optional.empty();
        }
        EffectiveInstrumentsBridge.recordPerformanceMemoryPure(
                memories, listenerVillagerId, performerPlayerId, tuneId, businessDay, sharedCampfire);
        String reactionKey = sharedCampfire
                ? "mcaconversations.performance.reaction.campfire_warm"
                : "mcaconversations.performance.reaction.appreciated";
        return Optional.of(new PerformanceReceipt(
                tuneId.trim(),
                performerName == null || performerName.isBlank() ? "Musician" : performerName.trim(),
                composerName == null ? Optional.empty() : composerName,
                sharedCampfire,
                reactionKey));
    }
}
