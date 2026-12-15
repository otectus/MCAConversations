package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Lightweight live-dereferenced pointer for {@link MemoryArchetype#PUBLIC_REF} entries.
 * Stores zero duplicated prose truth so official amendments update dialogue automatically.
 */
public record PublicRecordRef(
        ResourceLocation domainOwner,
        String recordId,
        Optional<String> settlementId,
        int lastKnownRevision) {

    public PublicRecordRef {
        recordId = recordId == null ? "" : recordId.trim();
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        lastKnownRevision = Math.max(0, lastKnownRevision);
    }
}
