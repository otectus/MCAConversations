package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.PublicRecordRef;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.Optional;

/**
 * Resolves live authoritative state for {@link PublicRecordRef} pointers without duplicating prose
 * truth inside conversation memory stores.
 */
public interface PublicRecordResolverSpi {

    ResourceLocation domainOwner();

    Optional<ResolvedPublicRecord> resolve(ServerLevel level, PublicRecordRef ref);

    record ResolvedPublicRecord(
            String recordId,
            int liveRevision,
            String summaryKey,
            Map<String, String> fields,
            boolean amended) {

        public ResolvedPublicRecord {
            recordId = recordId == null ? "" : recordId;
            liveRevision = Math.max(0, liveRevision);
            summaryKey = summaryKey == null ? "" : summaryKey;
            fields = fields == null ? Map.of() : Map.copyOf(fields);
        }
    }
}
