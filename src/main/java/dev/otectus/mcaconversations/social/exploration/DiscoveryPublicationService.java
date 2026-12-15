package dev.otectus.mcaconversations.social.exploration;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registers verified firsthand discoveries and coordinates scholarly publication with explicit
 * discoverer credit preservation so bystanders cannot steal authorship (CONV-206).
 */
public final class DiscoveryPublicationService {

    public record DiscoveryRecord(
            String discoveryId,
            UUID originalDiscovererId,
            String discovererName,
            String titleKey,
            Optional<String> settlementId,
            boolean published,
            Optional<UUID> citedByScholarId,
            long businessDay) {
    }

    public record PublicationResult(
            boolean accepted,
            boolean creditProtected,
            Optional<DiscoveryRecord> record,
            String reasonKey) {
    }

    private static final Map<String, DiscoveryRecord> DISCOVERIES = new ConcurrentHashMap<>();

    private DiscoveryPublicationService() {
    }

    public static PublicationResult registerFirsthandDiscovery(
            String discoveryId,
            UUID discovererId,
            String discovererName,
            String titleKey,
            Optional<String> settlementId,
            long businessDay) {
        if (discoveryId == null || discoveryId.isBlank() || discovererId == null) {
            return new PublicationResult(false, false, Optional.empty(), "mcaconversations.discovery.invalid");
        }
        String normId = discoveryId.trim();
        DiscoveryRecord existing = DISCOVERIES.get(normId);
        if (existing != null && !existing.originalDiscovererId().equals(discovererId)) {
            return new PublicationResult(
                    false, true, Optional.of(existing), "mcaconversations.discovery.already_credited");
        }
        DiscoveryRecord rec = new DiscoveryRecord(
                normId, discovererId,
                discovererName == null || discovererName.isBlank() ? "Explorer" : discovererName.trim(),
                titleKey == null ? normId : titleKey.trim(),
                settlementId == null ? Optional.empty() : settlementId,
                existing != null && existing.published(),
                existing == null ? Optional.empty() : existing.citedByScholarId(),
                businessDay);
        DISCOVERIES.put(normId, rec);
        return new PublicationResult(true, true, Optional.of(rec), "mcaconversations.discovery.registered");
    }

    public static PublicationResult publishWithScholar(
            String discoveryId,
            UUID requestingActorId,
            UUID scholarNpcId,
            long businessDay) {
        if (discoveryId == null || discoveryId.isBlank() || requestingActorId == null || scholarNpcId == null) {
            return new PublicationResult(false, false, Optional.empty(), "mcaconversations.discovery.invalid");
        }
        DiscoveryRecord existing = DISCOVERIES.get(discoveryId.trim());
        if (existing == null) {
            return new PublicationResult(false, false, Optional.empty(), "mcaconversations.discovery.unverified");
        }
        if (!existing.originalDiscovererId().equals(requestingActorId)) {
            return new PublicationResult(false, true, Optional.of(existing), "mcaconversations.discovery.credit_theft_blocked");
        }
        DiscoveryRecord published = new DiscoveryRecord(
                existing.discoveryId(),
                existing.originalDiscovererId(),
                existing.discovererName(),
                existing.titleKey(),
                existing.settlementId(),
                true,
                Optional.of(scholarNpcId),
                businessDay);
        DISCOVERIES.put(published.discoveryId(), published);
        return new PublicationResult(true, true, Optional.of(published), "mcaconversations.discovery.published");
    }

    public static Optional<DiscoveryRecord> peek(String discoveryId) {
        return discoveryId == null ? Optional.empty() : Optional.ofNullable(DISCOVERIES.get(discoveryId.trim()));
    }

    public static void reset() {
        DISCOVERIES.clear();
    }
}
