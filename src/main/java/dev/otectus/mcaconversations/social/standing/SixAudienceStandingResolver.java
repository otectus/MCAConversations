package dev.otectus.mcaconversations.social.standing;

import dev.otectus.mcaconversations.api.v1.model.AudienceStandingView;
import dev.otectus.mcaconversations.api.v1.model.StandingAudience;
import dev.otectus.mcaconversations.api.v1.spi.AudienceStandingSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.CivicBridge;
import dev.otectus.mcaconversations.compat.CrimeBridge;
import dev.otectus.mcaconversations.compat.KingdomsIdentity;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.ReputationBridge;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.ecosystem.CrimeSocialBridge;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge;
import dev.otectus.mcaconversations.social.journal.DisclosedNpcNote;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves all six public/institutional {@link StandingAudience} axes independently while
 * preserving confidential personal interpersonal trust so high NPC friendship is never wiped out
 * by public controversies or legal heat (CONV-205, T06).
 *
 * <p>External {@link AudienceStandingSpi} providers always win when present. When none override an
 * audience, deterministic built-in standalone resolvers evaluate authoritative MCA Reborn village
 * reputation, known-villager profession cohorts, {@link ReputationBridge}, {@link CrimeSocialBridge},
 * and {@link KingdomsSocialBridge} without ever forcing chunk loads.
 */
public final class SixAudienceStandingResolver {

    private static final Set<String> MERCHANT_PROFESSIONS = Set.of(
            "farmer", "butcher", "fisherman", "shepherd", "cartographer",
            "wandering_trader", "merchant", "baker", "shopkeeper", "delightchef", "delightcook");
    private static final Set<String> CRAFTER_PROFESSIONS = Set.of(
            "armorer", "weaponsmith", "toolsmith", "mason", "fletcher",
            "leatherworker", "smith", "blacksmith", "engineer", "artisan", "carpenter");
    private static final Set<String> GUARD_PROFESSIONS = Set.of(
            "guard", "archer", "knight", "recruit", "mercenary", "watchman", "sentinel", "paladin");
    private static final Set<String> CIVIC_PROFESSIONS = Set.of(
            "librarian", "scribe", "mayor", "noble", "clerk", "steward", "advisor", "adventurer");
    private static final Set<String> FAITH_PROFESSIONS = Set.of(
            "cleric", "priest", "monk", "druid", "cultist", "healer", "shady_wizard");

    /** Deterministic, server-free snapshot of standalone signals for all six audiences. */
    public record DefaultStandingSignals(
            OptionalInt villageReputation,
            OptionalInt reputationModScore,
            int knownVillagerCount,
            int avgAllHearts,
            int merchantCohortCount,
            int avgMerchantHearts,
            int crafterCohortCount,
            int avgCrafterHearts,
            int guardCohortCount,
            int avgGuardHearts,
            int civicCohortCount,
            int avgCivicHearts,
            int faithCohortCount,
            int avgFaithHearts,
            int familyAndPartnerCount,
            boolean kingdomsActive) {

        public static final DefaultStandingSignals EMPTY = new DefaultStandingSignals(
                OptionalInt.empty(), OptionalInt.empty(),
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);
    }

    /**
     * Snapshot of which optional companion mods or SPI providers are installed to back each
     * mod-dependent institutional standing audience. {@link StandingAudience#SETTLEMENT_COMMONS}
     * is backed directly by core MCA Reborn ({@code Village.getReputation(Player)} + villager hearts);
     * the other five institutional audiences appear in player-facing UI only when their backing mod
     * or an explicit {@link AudienceStandingSpi} provider is active.
     */
    public record AudienceAvailability(
            boolean guardJusticeModPresent,
            boolean civicCouncilModPresent,
            boolean guildCraftersModPresent,
            boolean merchantExchangeModPresent,
            boolean faithTraditionModPresent) {

        public static final AudienceAvailability STANDALONE =
                new AudienceAvailability(false, false, false, false, false);

        public static final AudienceAvailability ALL_ACTIVE =
                new AudienceAvailability(true, true, true, true, true);

        public boolean supports(StandingAudience audience, boolean hasSpiOverride) {
            if (audience == null) {
                return false;
            }
            if (hasSpiOverride) {
                return true;
            }
            return switch (audience) {
                case SETTLEMENT_COMMONS -> true;
                case GUARD_JUSTICE -> guardJusticeModPresent;
                case CIVIC_COUNCIL -> civicCouncilModPresent;
                case GUILD_CRAFTERS -> guildCraftersModPresent;
                case MERCHANT_EXCHANGE -> merchantExchangeModPresent;
                case FAITH_TRADITION -> faithTraditionModPresent;
            };
        }
    }

    /** Probes live optional mod bridges and SPI registries to determine active standing audiences. */
    public static AudienceAvailability detectAvailability() {
        SocialExtensionRegistry reg = SocialExtensionRegistry.instance();
        boolean guardJustice = CrimeBridge.isAvailable()
                || IntegrationRegistry.isModLoaded("mcacrime");
        boolean civicCouncil = KingdomsSocialBridge.hasPoliticalApis()
                || KingdomsSocialBridge.hasAudienceApi()
                || CivicBridge.isAvailable()
                || IntegrationRegistry.isModLoaded(KingdomsIdentity.MOD_ID)
                || IntegrationRegistry.isModLoaded(KingdomsIdentity.LEGACY_MOD_ID)
                || Townstead.politicsEnabled()
                || !reg.civicCouncilDebateProviders().isEmpty();
        boolean guildCrafters = IntegrationRegistry.isModLoaded("mcaguilds")
                || !reg.guildProviders().isEmpty();
        boolean merchantExchange = IntegrationRegistry.isModLoaded("mcacommerce")
                || !reg.commerceProviders().isEmpty()
                || !reg.economicReceiptProviders().isEmpty();
        boolean faithTradition = IntegrationRegistry.isModLoaded("mcatraditions")
                || IntegrationRegistry.isModLoaded("runic_gods")
                || !reg.traditionProviders().isEmpty();
        return new AudienceAvailability(
                guardJustice, civicCouncil, guildCrafters, merchantExchange, faithTradition);
    }

    private SixAudienceStandingResolver() {
    }

    /**
     * Resolves only the standing audiences backed by core MCA Reborn or currently installed
     * companion mods / SPI providers, so player-facing UI never displays sections for absent mods.
     */
    public static Map<StandingAudience, AudienceStandingView> resolveActive(
            ServerLevel level,
            ServerPlayer player,
            Optional<String> settlementId,
            @Nullable RelationshipRecord personalRel) {
        return resolveActive(level, player, settlementId, personalRel, null);
    }

    public static Map<StandingAudience, AudienceStandingView> resolveActive(
            ServerLevel level,
            ServerPlayer player,
            Optional<String> settlementId,
            @Nullable RelationshipRecord personalRel,
            @Nullable Map<UUID, Optional<Entity>> loadedCache) {
        UUID playerId = player == null ? null : player.getUUID();
        String crimeBand = player == null ? "" : CrimeSocialBridge.legalBand(player).orElse("");
        long heat = player == null ? 0L : CrimeSocialBridge.heatLevel(player);
        Map<StandingAudience, AudienceStandingView> overrides = querySpiOverrides(level, playerId, settlementId);
        DefaultStandingSignals signals = collectSignals(level, player, settlementId, loadedCache);
        return resolveActivePure(overrides, personalRel, crimeBand, heat, signals, detectAvailability());
    }

    public static Map<StandingAudience, AudienceStandingView> resolveAll(
            ServerLevel level,
            ServerPlayer player,
            Optional<String> settlementId,
            @Nullable RelationshipRecord personalRel) {
        UUID playerId = player == null ? null : player.getUUID();
        String crimeBand = player == null ? "" : CrimeSocialBridge.legalBand(player).orElse("");
        long heat = player == null ? 0L : CrimeSocialBridge.heatLevel(player);
        Map<StandingAudience, AudienceStandingView> overrides = querySpiOverrides(level, playerId, settlementId);
        DefaultStandingSignals signals = collectSignals(level, player, settlementId, null);
        return resolveWithSignalsPure(overrides, personalRel, crimeBand, heat, signals);
    }

    private static Map<StandingAudience, AudienceStandingView> querySpiOverrides(
            ServerLevel level,
            @Nullable UUID playerId,
            Optional<String> settlementId) {
        Map<StandingAudience, AudienceStandingView> overrides = new EnumMap<>(StandingAudience.class);
        if (playerId != null) {
            for (StandingAudience audience : StandingAudience.values()) {
                for (AudienceStandingSpi spi : SocialExtensionRegistry.instance().audienceStandingProviders()) {
                    try {
                        Optional<AudienceStandingView> queried =
                                spi.queryStanding(level, playerId, audience, settlementId);
                        if (queried.isPresent()) {
                            overrides.put(audience, queried.get());
                            break;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return overrides;
    }

    /** Backwards-compatible pure resolver (used when no standalone MCA signals are supplied). */
    public static Map<StandingAudience, AudienceStandingView> resolvePure(
            Map<StandingAudience, AudienceStandingView> spiOverrides,
            @Nullable RelationshipRecord personalRel,
            String officialCrimeBand,
            long crimeHeat) {
        return resolveWithSignalsPure(spiOverrides, personalRel, officialCrimeBand, crimeHeat, DefaultStandingSignals.EMPTY);
    }

    /** Full deterministic pure resolver combining SPI overrides, crime justice, and MCA signals. */
    public static Map<StandingAudience, AudienceStandingView> resolveWithSignalsPure(
            Map<StandingAudience, AudienceStandingView> spiOverrides,
            @Nullable RelationshipRecord personalRel,
            String officialCrimeBand,
            long crimeHeat,
            DefaultStandingSignals rawSignals) {
        return resolveActivePure(spiOverrides, personalRel, officialCrimeBand, crimeHeat,
                rawSignals, AudienceAvailability.ALL_ACTIVE);
    }

    /** Deterministic pure resolver emitting only audiences supported by {@code availability} or SPI overrides. */
    public static Map<StandingAudience, AudienceStandingView> resolveActivePure(
            Map<StandingAudience, AudienceStandingView> spiOverrides,
            @Nullable RelationshipRecord personalRel,
            String officialCrimeBand,
            long crimeHeat,
            DefaultStandingSignals rawSignals,
            AudienceAvailability rawAvailability) {
        DefaultStandingSignals signals = rawSignals == null ? DefaultStandingSignals.EMPTY : rawSignals;
        AudienceAvailability availability = rawAvailability == null ? AudienceAvailability.STANDALONE : rawAvailability;
        Map<StandingAudience, AudienceStandingView> out = new EnumMap<>(StandingAudience.class);
        boolean trustedPersonally = personalRel != null
                && personalRel.get(RelationshipDimension.TRUST) >= 0.45F;

        for (StandingAudience audience : StandingAudience.values()) {
            AudienceStandingView override = spiOverrides == null ? null : spiOverrides.get(audience);
            if (!availability.supports(audience, override != null)) {
                continue;
            }
            if (override != null) {
                out.put(audience, new AudienceStandingView(
                        audience,
                        override.standingBandKey(),
                        override.numericScore(),
                        trustedPersonally || override.confidentialPersonalTrustSeparated(),
                        override.primaryReasonKey()));
                continue;
            }
            if (audience == StandingAudience.GUARD_JUSTICE) {
                out.put(audience, resolveGuardJustice(officialCrimeBand, crimeHeat, trustedPersonally, signals));
                continue;
            }
            out.put(audience, resolveStandaloneAudience(audience, trustedPersonally, signals));
        }
        return Map.copyOf(out);
    }

    private static AudienceStandingView resolveGuardJustice(
            String officialCrimeBand,
            long crimeHeat,
            boolean trustedPersonally,
            DefaultStandingSignals signals) {
        boolean flaggedBand = isFlaggedCrimeBand(officialCrimeBand);
        if (crimeHeat > 0L || flaggedBand) {
            int score = (int) -Math.min(100L, Math.max(20L, crimeHeat * 10L));
            String band = flaggedBand ? officialCrimeBand.trim().toLowerCase(Locale.ROOT) : "flagged";
            return new AudienceStandingView(
                    StandingAudience.GUARD_JUSTICE,
                    band,
                    score,
                    trustedPersonally,
                    Optional.of("mcaconversations.standing.guard.active_warrant"));
        }
        if ("lawful".equalsIgnoreCase(officialCrimeBand == null ? "" : officialCrimeBand.trim())) {
            int base = 35;
            if (signals.guardCohortCount() > 0) {
                base = clampScore(Math.round(base * 0.6F + signals.avgGuardHearts() * 0.4F));
            }
            return new AudienceStandingView(
                    StandingAudience.GUARD_JUSTICE,
                    bandForScore(base),
                    base,
                    trustedPersonally,
                    Optional.of("mcaconversations.standing.reason.guard_lawful_record"));
        }
        int baseRep = effectiveVillageBase(signals);
        if (signals.guardCohortCount() > 0) {
            int score = signals.villageReputation().isPresent() || signals.reputationModScore().isPresent()
                    ? clampScore(Math.round(signals.avgGuardHearts() * 0.65F + baseRep * 0.35F))
                    : clampScore(signals.avgGuardHearts());
            return new AudienceStandingView(
                    StandingAudience.GUARD_JUSTICE,
                    bandForScore(score),
                    score,
                    trustedPersonally,
                    Optional.of(score >= 20
                            ? "mcaconversations.standing.reason.guard_trusted_watch"
                            : (score <= -15 ? "mcaconversations.standing.reason.commons_tense"
                                    : "mcaconversations.standing.reason.guard_unproven")));
        }
        if (signals.villageReputation().isPresent() || signals.reputationModScore().isPresent()) {
            int score = clampScore(Math.round(baseRep * 0.5F));
            return new AudienceStandingView(
                    StandingAudience.GUARD_JUSTICE,
                    bandForScore(score),
                    score,
                    trustedPersonally,
                    Optional.of(score >= 20
                            ? "mcaconversations.standing.reason.guard_trusted_watch"
                            : (score <= -15 ? "mcaconversations.standing.reason.commons_tense"
                                    : "mcaconversations.standing.reason.guard_unproven")));
        }
        return new AudienceStandingView(
                StandingAudience.GUARD_JUSTICE,
                "neutral",
                0,
                trustedPersonally,
                Optional.of("mcaconversations.standing.reason.guard_unproven"));
    }

    private static AudienceStandingView resolveStandaloneAudience(
            StandingAudience audience,
            boolean trustedPersonally,
            DefaultStandingSignals signals) {
        boolean hasVillageRep = signals.villageReputation().isPresent() || signals.reputationModScore().isPresent();
        int villageBase = effectiveVillageBase(signals);

        return switch (audience) {
            case SETTLEMENT_COMMONS -> {
                int score;
                String reason;
                if (hasVillageRep && signals.knownVillagerCount() > 0) {
                    score = clampScore(Math.round(villageBase * 0.55F + signals.avgAllHearts() * 0.45F));
                    reason = score <= -15 ? "mcaconversations.standing.reason.commons_tense"
                            : (score >= 20 ? "mcaconversations.standing.reason.commons_village_rep"
                                    : "mcaconversations.standing.reason.commons_unproven");
                } else if (hasVillageRep) {
                    score = clampScore(villageBase);
                    reason = score <= -15 ? "mcaconversations.standing.reason.commons_tense"
                            : (score >= 20 ? "mcaconversations.standing.reason.commons_village_rep"
                                    : "mcaconversations.standing.reason.commons_unproven");
                } else if (signals.knownVillagerCount() > 0) {
                    score = clampScore(signals.avgAllHearts());
                    reason = score <= -15 ? "mcaconversations.standing.reason.commons_tense"
                            : (score >= 20 ? "mcaconversations.standing.reason.commons_known_friends"
                                    : "mcaconversations.standing.reason.commons_unproven");
                } else {
                    score = 0;
                    reason = "mcaconversations.standing.reason.commons_unproven";
                }
                yield new AudienceStandingView(audience, bandForScore(score), score, trustedPersonally, Optional.of(reason));
            }
            case MERCHANT_EXCHANGE -> resolveCohortAudience(
                    audience, trustedPersonally, signals.merchantCohortCount(), signals.avgMerchantHearts(),
                    hasVillageRep, villageBase, 0.70F, 0.30F,
                    "mcaconversations.standing.reason.merchant_good_trade",
                    "mcaconversations.standing.reason.merchant_reputation",
                    "mcaconversations.standing.reason.merchant_unproven");
            case GUILD_CRAFTERS -> resolveCohortAudience(
                    audience, trustedPersonally, signals.crafterCohortCount(), signals.avgCrafterHearts(),
                    hasVillageRep, villageBase, 0.75F, 0.25F,
                    "mcaconversations.standing.reason.guild_respected_craft",
                    "mcaconversations.standing.reason.guild_acquainted",
                    "mcaconversations.standing.reason.guild_unproven");
            case CIVIC_COUNCIL -> {
                int familyBonus = Math.min(20, signals.familyAndPartnerCount() * 6);
                int score;
                String reason;
                if (signals.civicCohortCount() > 0) {
                    score = clampScore(Math.round(signals.avgCivicHearts() * 0.55F + villageBase * 0.45F) + familyBonus);
                    reason = signals.kingdomsActive()
                            ? "mcaconversations.standing.reason.civic_kingdom_standing"
                            : "mcaconversations.standing.reason.civic_settlement_standing";
                } else if (hasVillageRep || familyBonus > 0) {
                    score = clampScore(Math.round(villageBase * 0.80F) + familyBonus);
                    reason = score >= 20
                            ? (signals.kingdomsActive()
                                    ? "mcaconversations.standing.reason.civic_kingdom_standing"
                                    : "mcaconversations.standing.reason.civic_settlement_standing")
                            : (score <= -15 ? "mcaconversations.standing.reason.commons_tense"
                                    : "mcaconversations.standing.reason.civic_unproven");
                } else if (signals.knownVillagerCount() >= 3) {
                    score = clampScore(Math.round(signals.avgAllHearts() * 0.50F));
                    reason = score >= 20
                            ? "mcaconversations.standing.reason.civic_settlement_standing"
                            : "mcaconversations.standing.reason.civic_unproven";
                } else {
                    score = 0;
                    reason = "mcaconversations.standing.reason.civic_unproven";
                }
                yield new AudienceStandingView(audience, bandForScore(score), score, trustedPersonally, Optional.of(reason));
            }
            case FAITH_TRADITION -> {
                int familyBonus = Math.min(15, signals.familyAndPartnerCount() * 5);
                if (signals.faithCohortCount() > 0) {
                    int score = clampScore(Math.round(signals.avgFaithHearts() * 0.70F + villageBase * 0.30F) + familyBonus);
                    String reason = score >= 20 ? "mcaconversations.standing.reason.faith_cleric_regard"
                            : (score <= -15 ? "mcaconversations.standing.reason.commons_tense"
                                    : "mcaconversations.standing.reason.faith_unproven");
                    yield new AudienceStandingView(audience, bandForScore(score), score, trustedPersonally, Optional.of(reason));
                }
                if (hasVillageRep || familyBonus > 0) {
                    int score = clampScore(Math.round(villageBase * 0.45F) + familyBonus);
                    String reason = score >= 20 ? "mcaconversations.standing.reason.faith_community_respect"
                            : (score <= -15 ? "mcaconversations.standing.reason.commons_tense"
                                    : "mcaconversations.standing.reason.faith_unproven");
                    yield new AudienceStandingView(audience, bandForScore(score), score, trustedPersonally, Optional.of(reason));
                }
                yield new AudienceStandingView(audience, "neutral", 0, trustedPersonally,
                        Optional.of("mcaconversations.standing.reason.faith_unproven"));
            }
            case GUARD_JUSTICE -> new AudienceStandingView(audience, "neutral", 0, trustedPersonally,
                    Optional.of("mcaconversations.standing.reason.guard_unproven"));
        };
    }

    private static AudienceStandingView resolveCohortAudience(
            StandingAudience audience,
            boolean trustedPersonally,
            int cohortCount,
            int avgCohortHearts,
            boolean hasVillageRep,
            int villageBase,
            float cohortWeight,
            float villageWeight,
            String strongReason,
            String repReason,
            String unprovenReason) {
        if (cohortCount > 0) {
            int score = hasVillageRep
                    ? clampScore(Math.round(avgCohortHearts * cohortWeight + villageBase * villageWeight))
                    : clampScore(avgCohortHearts);
            String reason = score >= 20 ? strongReason
                    : (score <= -15 ? "mcaconversations.standing.reason.commons_tense" : unprovenReason);
            return new AudienceStandingView(audience, bandForScore(score), score, trustedPersonally, Optional.of(reason));
        }
        if (hasVillageRep) {
            int score = clampScore(Math.round(villageBase * 0.55F));
            String reason = score >= 20 ? repReason
                    : (score <= -15 ? "mcaconversations.standing.reason.commons_tense" : unprovenReason);
            return new AudienceStandingView(audience, bandForScore(score), score, trustedPersonally, Optional.of(reason));
        }
        return new AudienceStandingView(audience, "neutral", 0, trustedPersonally, Optional.of(unprovenReason));
    }

    private static DefaultStandingSignals collectSignals(
            @Nullable ServerLevel level,
            @Nullable ServerPlayer player,
            Optional<String> settlementId,
            @Nullable Map<UUID, Optional<Entity>> loadedCache) {
        if (level == null || player == null || level.getServer() == null) {
            return DefaultStandingSignals.EMPTY;
        }
        MinecraftServer server = level.getServer();
        UUID playerId = player.getUUID();
        OptionalInt nearestVillage = McaCompat.findNearestVillageId(level, player.blockPosition(), 96);
        OptionalInt villageRep = nearestVillage.isPresent()
                ? McaCompat.getVillageReputation(level, nearestVillage.getAsInt(), player)
                : OptionalInt.empty();
        OptionalInt repModScore = OptionalInt.empty();
        if (nearestVillage.isPresent() && ReputationBridge.isAvailable()) {
            for (Entity resident : McaCompat.loadedVillageResidents(level, nearestVillage.getAsInt())) {
                OptionalInt local = ReputationBridge.localScore(player, resident);
                if (local.isPresent()) {
                    repModScore = local;
                    break;
                }
            }
        }

        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        RelationshipSavedData relData = RelationshipSavedData.get(server);
        Map<UUID, DisclosedNpcNote> notes = life.journalForPlayer(playerId);

        int allCount = 0;
        long allSum = 0L;
        int merchCount = 0;
        long merchSum = 0L;
        int craftCount = 0;
        long craftSum = 0L;
        int guardCount = 0;
        long guardSum = 0L;
        int civicCount = 0;
        long civicSum = 0L;
        int faithCount = 0;
        long faithSum = 0L;
        int familyCount = 0;

        for (DisclosedNpcNote note : notes.values()) {
            if (note.deceased()) {
                continue;
            }
            UUID npcId = note.villagerId();
            int effectiveScore = estimateNpcAffinityScore(server, level, player, npcId, note, relData, loadedCache);
            allCount++;
            allSum += effectiveScore;

            String rel = note.relationshipLabelKey();
            if ("spouse".equals(rel) || "engaged".equals(rel) || "promised".equals(rel)
                    || "family_member".equals(rel) || "romantic_partner".equals(rel)) {
                familyCount++;
            }

            String prof = normalizeProf(note.knownProfession());
            if (MERCHANT_PROFESSIONS.contains(prof)) {
                merchCount++;
                merchSum += effectiveScore;
            }
            if (CRAFTER_PROFESSIONS.contains(prof)) {
                craftCount++;
                craftSum += effectiveScore;
            }
            if (GUARD_PROFESSIONS.contains(prof)) {
                guardCount++;
                guardSum += effectiveScore;
            }
            if (CIVIC_PROFESSIONS.contains(prof)) {
                civicCount++;
                civicSum += effectiveScore;
            }
            if (FAITH_PROFESSIONS.contains(prof)) {
                faithCount++;
                faithSum += effectiveScore;
            }
        }

        return new DefaultStandingSignals(
                villageRep,
                repModScore,
                allCount, allCount == 0 ? 0 : (int) Math.round((double) allSum / allCount),
                merchCount, merchCount == 0 ? 0 : (int) Math.round((double) merchSum / merchCount),
                craftCount, craftCount == 0 ? 0 : (int) Math.round((double) craftSum / craftCount),
                guardCount, guardCount == 0 ? 0 : (int) Math.round((double) guardSum / guardCount),
                civicCount, civicCount == 0 ? 0 : (int) Math.round((double) civicSum / civicCount),
                faithCount, faithCount == 0 ? 0 : (int) Math.round((double) faithSum / faithCount),
                familyCount,
                KingdomsSocialBridge.hasPoliticalApis());
    }

    private static int estimateNpcAffinityScore(
            MinecraftServer server,
            ServerLevel level,
            ServerPlayer player,
            UUID npcId,
            DisclosedNpcNote note,
            RelationshipSavedData relData,
            @Nullable Map<UUID, Optional<Entity>> loadedCache) {
        Entity loaded;
        if (loadedCache != null && loadedCache.containsKey(npcId)) {
            loaded = loadedCache.get(npcId).orElse(null);
        } else {
            loaded = level.getEntity(npcId);
            if (loaded == null) {
                for (ServerLevel other : server.getAllLevels()) {
                    if (other != level) {
                        loaded = other.getEntity(npcId);
                        if (loaded != null) {
                            break;
                        }
                    }
                }
            }
            if (loadedCache != null) {
                loadedCache.put(npcId, Optional.ofNullable(loaded));
            }
        }
        if (loaded != null && McaCompat.isMcaVillager(loaded)) {
            return clampScore(McaCompat.getHearts(player, loaded));
        }
        Optional<RelationshipRecord> recOpt = relData.peek(npcId, player.getUUID());
        if (recOpt.isPresent()) {
            RelationshipRecord r = recOpt.get();
            float net = (r.get(RelationshipDimension.TRUST) * 40.0F)
                    + (r.get(RelationshipDimension.AFFECTION) * 35.0F)
                    + (r.get(RelationshipDimension.FAMILIARITY) * 20.0F)
                    + (r.get(RelationshipDimension.PROFESSIONAL_CONFIDENCE) * 25.0F)
                    - (r.get(RelationshipDimension.RESENTMENT) * 60.0F)
                    - (r.get(RelationshipDimension.RIVALRY) * 40.0F);
            int derived = clampScore(Math.round(net));
            if (derived != 0) {
                return derived;
            }
        }
        return switch (note.relationshipLabelKey()) {
            case "spouse", "romantic_partner", "confidant" -> 85;
            case "engaged", "promised", "close_friend" -> 68;
            case "family_member", "friend" -> 50;
            case "business_associate", "mentor", "apprentice", "neighbor" -> 30;
            case "rival" -> -25;
            case "adversary" -> -65;
            default -> 12;
        };
    }

    private static String normalizeProf(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        int colon = norm.indexOf(':');
        return colon >= 0 ? norm.substring(colon + 1) : norm;
    }

    private static int effectiveVillageBase(DefaultStandingSignals signals) {
        if (signals.reputationModScore().isPresent() && signals.villageReputation().isPresent()) {
            return clampScore(Math.round(signals.reputationModScore().getAsInt() * 0.6F
                    + signals.villageReputation().getAsInt() * 0.4F));
        }
        if (signals.reputationModScore().isPresent()) {
            return clampScore(signals.reputationModScore().getAsInt());
        }
        return signals.villageReputation().isPresent() ? clampScore(signals.villageReputation().getAsInt()) : 0;
    }

    public static boolean isFlaggedCrimeBand(@Nullable String band) {
        if (band == null || band.isBlank()) {
            return false;
        }
        String norm = band.trim().toLowerCase(Locale.ROOT);
        if ("clear".equals(norm) || "clean".equals(norm) || "lawful".equals(norm)
                || "neutral".equals(norm) || "none".equals(norm) || "citizen".equals(norm)
                || "upstanding".equals(norm) || "good".equals(norm) || "honored".equals(norm)
                || "unflagged".equals(norm)) {
            return false;
        }
        return norm.contains("want") || norm.contains("warrant") || norm.contains("outlaw")
                || norm.contains("flag") || norm.contains("suspect") || norm.contains("crim")
                || norm.contains("fugitive") || norm.contains("notorious") || norm.contains("hostile")
                || norm.contains("bounty") || norm.contains("convict") || norm.contains("felon")
                || norm.contains("ban") || norm.contains("exil") || norm.contains("accus")
                || norm.contains("offend") || norm.contains("menace") || norm.contains("villain")
                || norm.contains("guilty") || norm.contains("trouble") || norm.contains("watch");
    }

    /** True when a standing band reflects adverse public reputation, controversy, or legal heat. */
    public static boolean isAdverseStandingBand(@Nullable String band) {
        if (band == null || band.isBlank()) {
            return false;
        }
        String norm = band.trim().toLowerCase(Locale.ROOT);
        return "wary".equals(norm) || "hostile".equals(norm) || "controversial".equals(norm)
                || "distrusted".equals(norm) || "notorious".equals(norm)
                || "unfriendly".equals(norm) || "reviled".equals(norm)
                || isFlaggedCrimeBand(norm);
    }

    public static String bandForScore(int score) {
        if (score >= 75) return "esteemed";
        if (score >= 45) return "trusted";
        if (score >= 20) return "warm";
        if (score > -15) return "neutral";
        if (score > -45) return "wary";
        return "hostile";
    }

    private static int clampScore(int raw) {
        return Math.max(-100, Math.min(100, raw));
    }
}
