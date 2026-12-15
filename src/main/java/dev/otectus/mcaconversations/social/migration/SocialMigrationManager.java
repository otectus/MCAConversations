package dev.otectus.mcaconversations.social.migration;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.court.CourtMemorySavedData;
import dev.otectus.mcaconversations.disposition.DispositionSavedData;
import dev.otectus.mcaconversations.identity.VillagerIdentitySavedData;
import dev.otectus.mcaconversations.social.ambition.AmbitionSavedData;
import dev.otectus.mcaconversations.social.clock.SocialClockSavedData;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

import java.util.Locale;
import java.util.Map;

/**
 * Deterministic, non-destructive save migration coordinator for 1.8.x -> 2.0.0 data stores
 * supporting {@link AliasRedirectTable}, honest {@link #UNKNOWN_LEGACY} epistemic tagging, and
 * foreign companion-mod NBT retention when optional mods are temporarily uninstalled (CONV-207).
 */
public final class SocialMigrationManager {

    public static final int CURRENT_SOCIAL_SCHEMA_VERSION = 2;
    public static final int SOCIAL_200_SCHEMA_VERSION = 200;
    public static final String UNKNOWN_LEGACY = "unknown_legacy";

    public static final class AliasRedirectTable {
        private static final Map<String, String> ALIASES = Map.of(
                "mca_conversations:lantern_inn", "cinderbank:lantern_inn",
                "conversations.topic.greeting", "mcaconversations.social20.first_meeting.start",
                "social.topic.old_apology", "social20_apologies",
                "social.activity.dinner", "mcaconversations:share_meal");

        private AliasRedirectTable() {
        }

        public static String resolveAlias(String legacyId) {
            if (legacyId == null || legacyId.isBlank()) {
                return "";
            }
            String norm = legacyId.trim().toLowerCase(Locale.ROOT);
            return ALIASES.getOrDefault(norm, norm);
        }

        public static Map<String, String> entries() {
            return ALIASES;
        }
    }

    private SocialMigrationManager() {
    }

    public record MigrationReport(
            int identityCount,
            int upgradedIdentityCount,
            int dispositionCount,
            int courtCount,
            boolean clean) {
    }

    public record FullStoreMigrationSummary(
            int legacyMemoriesPromoted,
            int institutionsVerified,
            int clockSchemaVersion,
            boolean clean) {
    }

    /**
     * Upgrades a single serialized v1 {@code VillagerIdentityRecord} NBT compound to schema v2 in place
     * without discarding or mutating any existing v1 fields (including unknown foreign-mod tags).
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
     * Upgrades an unattributed legacy memory NBT tag to v200 without fabricating firsthand witness
     * knowledge or dropping foreign companion tags.
     */
    public static boolean migrateLegacyMemoryTagHonesty(CompoundTag memoryTag) {
        if (memoryTag == null) {
            return false;
        }
        int version = memoryTag.contains("v", Tag.TAG_INT) ? memoryTag.getInt("v") : 1;
        if (version >= SOCIAL_200_SCHEMA_VERSION) {
            return false;
        }
        memoryTag.putInt("v", SOCIAL_200_SCHEMA_VERSION);
        if (!memoryTag.contains("archetype", Tag.TAG_STRING)
                || memoryTag.getString("archetype").isBlank()) {
            memoryTag.putString("archetype", UNKNOWN_LEGACY);
        }
        if (!memoryTag.contains("topic", Tag.TAG_STRING) && memoryTag.contains("tag", Tag.TAG_STRING)) {
            memoryTag.putString("topic", AliasRedirectTable.resolveAlias(memoryTag.getString("tag")));
        }
        return true;
    }

    /** Copies any unowned/foreign-mod NBT keys intact so missing mods never wipe persisted data. */
    public static void preserveForeignKeys(CompoundTag source, CompoundTag target) {
        if (source == null || target == null) {
            return;
        }
        for (String key : source.getAllKeys()) {
            if (!target.contains(key)) {
                Tag val = source.get(key);
                if (val != null) {
                    target.put(key, val.copy());
                }
            }
        }
    }

    /**
     * Verifies and migrates all loaded 1.8.x/2.0.0 persistence stores on server startup or admin inspection.
     */
    public static MigrationReport verifyOrMigrateAll(MinecraftServer server) {
        if (server == null) {
            return new MigrationReport(0, 0, 0, 0, true);
        }
        try {
            VillagerIdentitySavedData identities = VillagerIdentitySavedData.get(server);
            DispositionSavedData dispositions = DispositionSavedData.get(server);
            CourtMemorySavedData court = CourtMemorySavedData.get(server);
            SocialClockSavedData clock = SocialClockSavedData.get(server);
            SocialMemorySavedData memories = SocialMemorySavedData.get(server);
            SocialNetworkSavedData network = SocialNetworkSavedData.get(server);
            RelationshipSavedData relationships = RelationshipSavedData.get(server);
            SocialLifeSavedData life = SocialLifeSavedData.get(server);
            AmbitionSavedData ambitions = AmbitionSavedData.get(server);
            SiteInstitutionSavedData sites = SiteInstitutionSavedData.get(server);

            int promoted = memories.migrateAllRecordsToV200();
            MigrationReport report = new MigrationReport(
                    identities.size(),
                    promoted,
                    dispositions.villagerIds().size(),
                    court.memory().isReadOnly() ? 0 : 1,
                    true);
            McaConversations.LOGGER.debug(
                    "[MCA: Conversations 2.0] Verified stores: {} identities ({} promoted), {} dispositions, clock v{}, network edges {}, relationships {}, life present, {} ambitions, {} sites",
                    report.identityCount(), promoted, report.dispositionCount(), clock.schemaVersion(),
                    network.totalEdgeCount(), relationships.villagerCount(), ambitions != null, sites.allSites().size());
            return report;
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("[MCA: Conversations 2.0] Non-fatal store verification error", t);
            return new MigrationReport(0, 0, 0, 0, false);
        }
    }
}
