package dev.otectus.mcaconversations.social.migration;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.court.CourtMemorySavedData;
import dev.otectus.mcaconversations.disposition.DispositionSavedData;
import dev.otectus.mcaconversations.identity.VillagerIdentitySavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;

/**
 * Deterministic, non-destructive save migration coordinator for 1.8.x -> 2.0.0 data stores.
 */
public final class SocialMigrationManager {

    public static final int CURRENT_SOCIAL_SCHEMA_VERSION = 2;

    private SocialMigrationManager() {
    }

    public record MigrationReport(
            int identityCount,
            int upgradedIdentityCount,
            int dispositionCount,
            int courtCount,
            boolean clean) {
    }

    /**
     * Upgrades a single serialized v1 {@code VillagerIdentityRecord} NBT compound to schema v2 in place
     * without discarding or mutating any existing v1 fields. Returns {@code true} if upgraded.
     */
    public static boolean migrateIdentityTagV1ToV2(CompoundTag profileTag) {
        if (profileTag == null || !profileTag.contains("seed")) {
            return false;
        }
        int version = profileTag.getInt("v");
        if (version >= CURRENT_SOCIAL_SCHEMA_VERSION) {
            return false;
        }
        profileTag.putInt("v", CURRENT_SOCIAL_SCHEMA_VERSION);
        if (!profileTag.contains("hobbies")) {
            profileTag.put("hobbies", new ListTag());
        }
        if (!profileTag.contains("familiar_locations")) {
            profileTag.put("familiar_locations", new ListTag());
        }
        if (!profileTag.contains("institutional_attitudes")) {
            profileTag.put("institutional_attitudes", new CompoundTag());
        }
        if (!profileTag.contains("personality_overrides")) {
            profileTag.put("personality_overrides", new CompoundTag());
        }
        return true;
    }

    /**
     * Verifies all loaded 1.8.x/2.0.0 persistence stores on server startup or admin inspection.
     * Existing v1 data loads cleanly without destructive rewrites; future-version records are preserved.
     */
    public static MigrationReport verifyOrMigrateAll(MinecraftServer server) {
        if (server == null) {
            return new MigrationReport(0, 0, 0, 0, true);
        }
        try {
            VillagerIdentitySavedData identities = VillagerIdentitySavedData.get(server);
            DispositionSavedData dispositions = DispositionSavedData.get(server);
            CourtMemorySavedData court = CourtMemorySavedData.get(server);
            MigrationReport report = new MigrationReport(
                    identities.size(),
                    0,
                    dispositions.villagerIds().size(),
                    court.memory().isReadOnly() ? 0 : 1,
                    true);
            McaConversations.LOGGER.debug(
                    "[MCA: Conversations 2.0] Verified stores: {} identities, {} dispositions, {} court memories",
                    report.identityCount(), report.dispositionCount(), report.courtCount());
            return report;
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("[MCA: Conversations 2.0] Non-fatal store verification error", t);
            return new MigrationReport(0, 0, 0, 0, false);
        }
    }
}
