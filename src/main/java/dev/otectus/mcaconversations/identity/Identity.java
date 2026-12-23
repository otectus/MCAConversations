package dev.otectus.mcaconversations.identity;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.FeatureId;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.personality.Personalities;
import dev.otectus.mcaconversations.profession.ProfessionProfile;
import dev.otectus.mcaconversations.profession.ProfessionProfileLoader;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.Optional;
import java.util.UUID;

/**
 * The facade every caller goes through to read or change a villager's stable identity (spec §6).
 *
 * <p>Two rules live here rather than in the store, because they are policy rather than storage:
 *
 * <ol>
 *   <li><b>Generate lazily, once.</b> A profile is created on the first meaningful interaction and
 *       persisted immediately. Villagers who are never spoken to never cost a byte, and a villager who
 *       has been spoken to keeps the same profile through restarts, renames, relocations, catalog
 *       rebalances and every other player.</li>
 *   <li><b>Off means absent, not neutral-by-default.</b> With {@code dynamic.identityEnabled=false}
 *       every read returns empty and nothing is generated or written, so the feature's off state is
 *       byte-identical to a 1.4.0 world rather than "the same code path with blank values"
 *       (spec §22.5).</li>
 * </ol>
 *
 * <p>Everything fails safe: an unreachable server, an empty catalog or any throw at all reads as "this
 * villager has no profile", which every profile condition already treats as a non-match.
 */
public final class Identity {

    private Identity() {
    }

    /** True when identity is switched on. Callers use it to skip work, never to fabricate a default. */
    public static boolean enabled() {
        return McaConversationsConfig.dynamicFeature(FeatureId.IDENTITY, false);
    }

    /**
     * This villager's profile, generating and persisting one on first use.
     *
     * <p>Called on the interaction path, so it is deliberately cheap in the common case: a hit is one
     * map lookup, and generation touches only the token catalog and four already-computed context
     * facts.
     */
    public static Optional<VillagerIdentityRecord> of(Entity villager) {
        if (!enabled() || villager == null) {
            return Optional.empty();
        }
        MinecraftServer server = villager.getServer();
        if (server == null || !McaCompat.isMcaVillager(villager)) {
            return Optional.empty();
        }
        try {
            VillagerIdentitySavedData data = VillagerIdentitySavedData.get(server);
            Optional<VillagerIdentityRecord> existing = data.peek(villager.getUUID());
            if (existing.isPresent()) {
                return existing;
            }
            return generateAndStore(data, server, villager);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("identity read failed for {}; treating as unprofiled",
                    villager.getUUID(), t);
            return Optional.empty();
        }
    }

    /** Read-only lookup that never generates — for reports, commands and the trace. */
    public static Optional<VillagerIdentityRecord> peek(MinecraftServer server, UUID villager) {
        if (server == null || villager == null) {
            return Optional.empty();
        }
        try {
            return VillagerIdentitySavedData.get(server).peek(villager);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** Scores a {@code conversations_profile} condition. Never throws; unprofiled is a non-match. */
    public static boolean matches(Entity villager, ProfileQuery query) {
        if (query == null || !query.isValid()) {
            return false;
        }
        try {
            return query.matches(of(villager).orElse(null));
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Records that this villager's trade changed (spec §6.4, §12.5).
     *
     * <p>Idempotent: recording the same former profession twice is a no-op, so a detector that fires
     * on both a chunk load and an interaction cannot turn one career change into two.
     */
    public static void onProfessionChanged(Entity villager, String previousProfessionId, long day) {
        if (!enabled() || villager == null || previousProfessionId == null) {
            return;
        }
        MinecraftServer server = villager.getServer();
        if (server == null) {
            return;
        }
        try {
            VillagerIdentitySavedData data = VillagerIdentitySavedData.get(server);
            data.peek(villager.getUUID()).ifPresent(profile -> {
                VillagerIdentityRecord updated = profile.withProfessionChange(previousProfessionId, day);
                if (!updated.equals(profile)) {
                    data.replace(villager.getUUID(), updated);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("profession-change identity write failed; ignoring", t);
        }
    }

    /** Records the one active formative-event motif after an observed life event (spec §6.4). */
    public static void onFormativeEvent(Entity villager, String motif, long day) {
        if (!enabled() || villager == null || motif == null || motif.isBlank()) {
            return;
        }
        MinecraftServer server = villager.getServer();
        if (server == null) {
            return;
        }
        try {
            VillagerIdentitySavedData data = VillagerIdentitySavedData.get(server);
            data.peek(villager.getUUID()).ifPresent(profile -> {
                VillagerIdentityRecord updated = profile.withFormativeEvent(motif, day);
                if (!updated.equals(profile)) {
                    data.replace(villager.getUUID(), updated);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("formative-event identity write failed; ignoring", t);
        }
    }

    /**
     * Computes this villager's deterministic 15-dimension personality vector from MCA's canonical
     * personality, stable profile seed (or fallback UUID seed), identity anchors, and overrides.
     */
    public static PersonalityVector personalityVector(Entity villager) {
        if (villager == null) {
            return PersonalityVector.derive("", 0L, null);
        }
        Optional<VillagerIdentityRecord> record = of(villager);
        String mcaPersonality = McaCompat.getPersonality(villager).orElse("");
        long seed = record.map(VillagerIdentityRecord::profileSeed)
                .orElseGet(() -> {
                    MinecraftServer server = villager.getServer();
                    long worldSeed = server != null && server.overworld() != null
                            ? server.overworld().getSeed() : 0L;
                    return VillagerIdentityGenerator.seedFor(worldSeed, villager.getUUID());
                });
        PersonalityVector base = PersonalityVector.derive(mcaPersonality, seed, record.orElse(null));
        return base.withModifiers(dev.otectus.mcaconversations.social.heartstead.HeartsteadPersonalityBridge
                .additiveFacets(villager));
    }

    /** Records a familiar location motif on an existing or newly generated villager profile. */
    public static void recordFamiliarLocation(Entity villager, String locationKey) {
        mutateProfile(villager, profile -> profile.withFamiliarLocation(locationKey));
    }

    public static void setCulturalBackground(Entity villager, String culture) {
        mutateProfile(villager, profile -> profile.withCulturalBackground(culture));
    }

    public static void setReligiousInterest(Entity villager, String religion) {
        mutateProfile(villager, profile -> profile.withReligiousInterest(religion));
    }

    public static void setInstitutionalAttitude(Entity villager, String institutionKey, int score) {
        mutateProfile(villager, profile -> profile.withInstitutionalAttitude(institutionKey, score));
    }

    public static void setPersonalityOverride(Entity villager, String dimensionKey, float delta) {
        mutateProfile(villager, profile -> profile.withPersonalityOverride(dimensionKey, delta));
    }

    private static void mutateProfile(Entity villager,
                                      java.util.function.UnaryOperator<VillagerIdentityRecord> mutator) {
        if (!enabled() || villager == null || mutator == null) {
            return;
        }
        MinecraftServer server = villager.getServer();
        if (server == null) {
            return;
        }
        try {
            of(villager).ifPresent(profile -> {
                VillagerIdentityRecord updated = mutator.apply(profile);
                if (updated != null && !updated.equals(profile)) {
                    VillagerIdentitySavedData.get(server).replace(villager.getUUID(), updated);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("identity mutation failed for {}; ignoring", villager.getUUID(), t);
        }
    }

    /** Drops a dead villager's profile, the same way the progress and disposition stores do. */
    public static void forget(MinecraftServer server, UUID villager) {
        if (server == null || villager == null) {
            return;
        }
        try {
            VillagerIdentitySavedData.get(server).removeVillager(villager);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("identity removal failed for {}; ignoring", villager, t);
        }
    }

    private static Optional<VillagerIdentityRecord> generateAndStore(VillagerIdentitySavedData data,
                                                                     MinecraftServer server,
                                                                     Entity villager) {
        IdentityCatalog catalog = IdentityCatalogLoader.active();
        if (catalog.isEmpty()) {
            return Optional.empty();
        }
        ServerLevel overworld = server.overworld();
        long worldSeed = overworld == null ? 0L : overworld.getSeed();
        long seed = VillagerIdentityGenerator.seedFor(worldSeed, villager.getUUID());

        String age = McaCompat.getAgeGroup(villager).orElse(null);
        String professionId = McaCompat.getProfessionId(villager).orElse(null);
        ProfessionProfile profile = ProfessionProfileLoader.profile(professionId,
                McaCompat.getProfessionText(villager).map(c -> c.getString()).orElse("villager"));
        String personality = Personalities.canonical(McaCompat.getPersonality(villager).orElse(null));

        Optional<VillagerIdentityRecord> generated = VillagerIdentityGenerator.generate(
                catalog, seed, age, professionId, profile.archetype().key(), personality);
        // putIfAbsent rather than put: two interactions in the same tick must agree on one profile,
        // and the one that loses the race must return the profile that was actually persisted.
        return generated.map(record -> data.putIfAbsent(villager.getUUID(), record));
    }
}
