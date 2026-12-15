package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Reflection-only ecosystem facade for Effective Instruments musical performance reactions and
 * favorite-tune social memory recognition.
 */
public final class EffectiveInstrumentsBridge {

    private static final ResourceLocation SOURCE = ResourceLocation.tryBuild("mcaconversations", "music");
    private static volatile Optional<Class<?>> apiClass = Optional.empty();

    private EffectiveInstrumentsBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        if (!IntegrationRegistry.isModLoaded("effectiveinstruments")) {
            apiClass = Optional.empty();
            return new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                    "Effective Instruments", IntegrationStatus.ABSENT, "Mod not installed.");
        }
        apiClass = IntegrationRegistry.findClass(
                "com.crims.effectiveinstruments.api.EffectiveInstrumentsAPI");
        return apiClass.map(c -> new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                        "Effective Instruments", IntegrationStatus.ACTIVE,
                        "Reflectively bound " + c.getSimpleName() + "."))
                .orElseGet(() -> new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                        "Effective Instruments", IntegrationStatus.DEGRADED,
                        "Mod present; EffectiveInstrumentsAPI class not located."));
    }

    public static boolean isAvailable() {
        return apiClass.isPresent();
    }

    /**
     * Records a heard or campfire-shared musical performance on {@code villagerId} so the NPC
     * remembers favorite tunes and shared instrument sessions without static mod linkage.
     */
    public static Optional<SocialMemoryRecord> recordPerformanceMemoryPure(
            SocialMemorySavedData memories,
            UUID villagerId,
            Optional<UUID> performerPlayerId,
            String tuneId,
            long businessDay,
            boolean sharedCampfire) {
        if (memories == null || villagerId == null || tuneId == null || tuneId.isBlank()) {
            return Optional.empty();
        }
        String normTune = tuneId.trim().toLowerCase(Locale.ROOT);
        String prefix = sharedCampfire ? "campfire_tune:" : "heard_tune:";
        SocialMemoryRecord rec = new SocialMemoryRecord(
                UUID.randomUUID(),
                villagerId,
                performerPlayerId == null ? Optional.empty() : performerPlayerId,
                Optional.empty(),
                Optional.empty(),
                businessDay,
                MemoryCategory.SHARED_ACTIVITY,
                sharedCampfire ? MemoryTier.LONG_TERM : MemoryTier.SHORT_TERM,
                sharedCampfire ? 0.55F : 0.30F,
                sharedCampfire ? 0.50F : 0.25F,
                "tune:" + normTune,
                SOURCE,
                prefix + normTune,
                1,
                false,
                Optional.empty(),
                SocialMemoryRecord.SCHEMA_VERSION,
                sharedCampfire ? MemoryArchetype.TURNING_POINT : MemoryArchetype.IMPRESSION,
                VisibilityScope.PUBLIC_SUMMARY,
                businessDay,
                Optional.empty(),
                Optional.of(villagerId),
                Optional.empty(),
                0,
                0.95F,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                1.0F);
        memories.putOrConsolidate(rec);
        return Optional.of(rec);
    }

    public static boolean isTuneRecognized(SocialMemorySavedData memories, UUID villagerId, String tuneId) {
        if (memories == null || villagerId == null || tuneId == null || tuneId.isBlank()) {
            return false;
        }
        String normTune = tuneId.trim().toLowerCase(Locale.ROOT);
        for (SocialMemoryRecord rec : memories.rawMemories(villagerId)) {
            if (("tune:" + normTune).equalsIgnoreCase(rec.provenance())
                    || rec.topicOrTag().equalsIgnoreCase("campfire_tune:" + normTune)
                    || rec.topicOrTag().equalsIgnoreCase("heard_tune:" + normTune)) {
                return true;
            }
        }
        return false;
    }

    public static Optional<String> favoriteTuneForVillager(SocialMemorySavedData memories, UUID villagerId) {
        if (memories == null || villagerId == null) {
            return Optional.empty();
        }
        Map<String, Float> scores = new LinkedHashMap<>();
        for (SocialMemoryRecord rec : memories.rawMemories(villagerId)) {
            if (rec.provenance().startsWith("tune:")) {
                String tuneId = rec.provenance().substring("tune:".length());
                if (!tuneId.isBlank()) {
                    float score = rec.emotionalSignificance() * Math.max(1, rec.recurrenceCount());
                    scores.merge(tuneId, score, Float::sum);
                }
            }
        }
        return scores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey);
    }
}
