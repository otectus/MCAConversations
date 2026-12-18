package dev.otectus.mcaconversations.village;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.FeatureId;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The read surface for village culture: what this village is like, and what this resident makes of it
 * (spec §17.3).
 *
 * <p>Everything here answers empty rather than throwing. It is called from dialogue conditions and
 * from the context snapshot, both of which run inside MCA's selection loop, and a village that cannot
 * be identified is an ordinary situation rather than an error — a wanderer genuinely has no culture,
 * and the plan says to treat that as unknown rather than inventing one.
 *
 * <p>Generation happens on first ask and is then persisted. A village is not rerolled because a
 * datapack grew, and two players arriving from opposite directions find the same place.
 */
public final class VillageCulture {

    private VillageCulture() {
    }

    public static boolean enabled() {
        return McaConversationsConfig.dynamicFeature(FeatureId.VILLAGE_CULTURE, false);
    }

    /**
     * The culture of this villager's home village, generating it the first time it is asked for.
     *
     * <p>Empty for an unhoused wanderer, for a villager whose server is not available, and on any
     * install whose datapacks cannot fill all six families.
     */
    public static Optional<VillageCultureRecord> of(Entity villager) {
        if (!enabled() || villager == null) {
            return Optional.empty();
        }
        MinecraftServer server = villager.getServer();
        if (server == null) {
            return Optional.empty();
        }
        OptionalInt villageId = McaCompat.getHomeVillageId(villager);
        if (villageId.isEmpty()) {
            return Optional.empty();
        }
        String dimension = villager.level().dimension().location().toString();
        return forVillage(server, dimension, villageId.getAsInt(), dayOf(server), townsteadCulture(villager));
    }

    /**
     * The registered Townstead culture of this villager's settlement, when Townstead's culture system
     * runs and its culture topics are on; empty otherwise. The settlement's, never the villager's own.
     */
    static String townsteadCulture(Entity villager) {
        try {
            return dev.otectus.mcaconversations.compat.Townstead.cultureTopicsEnabled()
                    ? dev.otectus.mcaconversations.compat.Townstead.village(villager).knownCulture() : "";
        } catch (Throwable t) {
            return "";
        }
    }

    /** The culture in force for one Overworld village id, generating it if this is the first time. */
    public static Optional<VillageCultureRecord> forVillage(MinecraftServer server, int villageId,
                                                            long day) {
        return forVillage(server, VillageCultureRecord.DEFAULT_DIMENSION, villageId, day, "");
    }

    /** As above, drawing Townstead-culture-mapped tokens only for a settlement of that culture. */
    public static Optional<VillageCultureRecord> forVillage(MinecraftServer server, int villageId,
                                                            long day, String townsteadCulture) {
        return forVillage(server, VillageCultureRecord.DEFAULT_DIMENSION, villageId, day, townsteadCulture);
    }

    /** Dimension-scoped village culture lookup/generation. */
    public static Optional<VillageCultureRecord> forVillage(MinecraftServer server, String dimension,
                                                            int villageId, long day,
                                                            String townsteadCulture) {
        if (!enabled() || server == null) {
            return Optional.empty();
        }
        String normDim = VillageCultureRecord.normalizeDimension(dimension);
        try {
            VillageCultureSavedData data = VillageCultureSavedData.get(server);
            Optional<VillageCultureRecord> existing = data.peek(normDim, villageId);
            if (existing.isPresent()) {
                return existing;
            }
            ServerLevel overworld = server.overworld();
            long worldSeed = overworld == null ? 0L : overworld.getSeed();
            return VillageCultureGenerator.generate(
                            VillageCultureCatalogLoader.active(),
                            VillageCultureGenerator.seedFor(normDim, worldSeed, villageId),
                            normDim, villageId, day, VillageCulture::modPresent,
                            townsteadCulture == null ? "" : townsteadCulture)
                    // putIfAbsent rather than put: two conversations in the same tick must agree on
                    // one culture, and the one that loses the race takes what was persisted.
                    .map(data::putIfAbsent);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("village culture lookup failed; ignoring", t);
            return Optional.empty();
        }
    }

    /**
     * The token ids of this villager's village, for the context snapshot. Empty for a wanderer. A
     * stored token mapped to Townstead cultures the settlement no longer has is hidden, not replaced.
     */
    public static Set<String> tokensOf(Entity villager) {
        String culture = townsteadCulture(villager);
        return of(villager).map(VillageCultureRecord::tokenIds).orElse(Set.of()).stream()
                .filter(id -> VillageCultureCatalogLoader.active().token(id)
                        .map(token -> token.suitsTownsteadCulture(culture)).orElse(true))
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    /**
     * What this resident makes of their village's token in one family.
     *
     * <p>{@link CultureStance#IGNORE} for a villager with no identity profile, which is the honest
     * answer: without knowing who somebody is there is no basis for saying they hold a view, and
     * guessing one would be exactly the "specificity without a source" the plan forbids.
     */
    public static CultureStance stanceOf(Entity villager, CultureFamily family) {
        String culture = townsteadCulture(villager);
        Optional<CultureToken> token = of(villager)
                .flatMap(record -> record.token(family))
                .flatMap(id -> VillageCultureCatalogLoader.active().token(id))
                .filter(candidate -> candidate.suitsTownsteadCulture(culture));
        if (token.isEmpty()) {
            return CultureStance.IGNORE;
        }
        return token.get().stanceFor(identityTokens(villager));
    }

    /**
     * Records that {@code absorbedId} has been taken into {@code survivingId} (spec §17.3).
     *
     * <p>Called when a merge is actually observed. The surviving village keeps its own culture and
     * remembers the merge, so the absorbed id keeps resolving for residents who came across.
     */
    public static boolean merge(MinecraftServer server, int absorbedId, int survivingId) {
        return merge(server, VillageCultureRecord.DEFAULT_DIMENSION, absorbedId, survivingId);
    }

    /** Dimension-scoped merge of two village cultures. */
    public static boolean merge(MinecraftServer server, String dimension, int absorbedId, int survivingId) {
        if (!enabled() || server == null) {
            return false;
        }
        try {
            return VillageCultureSavedData.get(server).merge(dimension, absorbedId, survivingId);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("village culture merge failed; ignoring", t);
            return false;
        }
    }

    /** A villager's identity tokens as bare ids, which is what a culture token's lists name. */
    static Set<String> identityTokens(Entity villager) {
        Optional<VillagerIdentityRecord> identity = Identity.of(villager);
        if (identity.isEmpty()) {
            return Set.of();
        }
        VillagerIdentityRecord record = identity.get();
        Set<String> tokens = new LinkedHashSet<>(record.interests());
        tokens.addAll(record.values());
        addIfPresent(tokens, record.comfort());
        addIfPresent(tokens, record.aversion());
        addIfPresent(tokens, record.workStyle());
        addIfPresent(tokens, record.socialStyle());
        addIfPresent(tokens, record.disclosureStyle());
        addIfPresent(tokens, record.originMotif());
        return Set.copyOf(tokens);
    }

    private static void addIfPresent(Set<String> into, String token) {
        if (token != null && !token.isBlank()) {
            into.add(token);
        }
    }

    private static long dayOf(MinecraftServer server) {
        return dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
    }

    private static boolean modPresent(String modId) {
        try {
            if ("vampirism".equals(modId)) {
                return dev.otectus.mcaconversations.compat.vampirism.VampirismCompat.isActive();
            }
            if ("werewolves".equals(modId)) {
                return dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat.isActive();
            }
            return modId != null && dev.otectus.mcaconversations.compat.KingdomsIdentity.isLoaded(modId);
        } catch (Throwable t) {
            return false;
        }
    }
}
