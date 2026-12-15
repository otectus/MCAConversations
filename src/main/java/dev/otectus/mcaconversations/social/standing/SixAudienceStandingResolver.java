package dev.otectus.mcaconversations.social.standing;

import dev.otectus.mcaconversations.api.v1.model.AudienceStandingView;
import dev.otectus.mcaconversations.api.v1.model.StandingAudience;
import dev.otectus.mcaconversations.api.v1.spi.AudienceStandingSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.CrimeSocialBridge;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Resolves all six public/institutional {@link StandingAudience} axes independently while
 * preserving confidential personal interpersonal trust so high NPC friendship is never wiped out
 * by public controversies or legal heat (CONV-205, T06).
 */
public final class SixAudienceStandingResolver {

    private SixAudienceStandingResolver() {
    }

    public static Map<StandingAudience, AudienceStandingView> resolveAll(
            ServerLevel level,
            ServerPlayer player,
            Optional<String> settlementId,
            RelationshipRecord personalRel) {
        UUID playerId = player == null ? null : player.getUUID();
        String crimeBand = player == null ? "" : CrimeSocialBridge.legalBand(player).orElse("");
        long heat = player == null ? 0L : CrimeSocialBridge.heatLevel(player);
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
        return resolvePure(overrides, personalRel, crimeBand, heat);
    }

    public static Map<StandingAudience, AudienceStandingView> resolvePure(
            Map<StandingAudience, AudienceStandingView> spiOverrides,
            RelationshipRecord personalRel,
            String officialCrimeBand,
            long crimeHeat) {
        Map<StandingAudience, AudienceStandingView> out = new EnumMap<>(StandingAudience.class);
        boolean trustedPersonally = personalRel != null
                && personalRel.get(RelationshipDimension.TRUST) >= 0.45F;

        for (StandingAudience audience : StandingAudience.values()) {
            AudienceStandingView override = spiOverrides == null ? null : spiOverrides.get(audience);
            if (override != null) {
                out.put(audience, new AudienceStandingView(
                        audience,
                        override.standingBandKey(),
                        override.numericScore(),
                        trustedPersonally || override.confidentialPersonalTrustSeparated(),
                        override.primaryReasonKey()));
                continue;
            }
            if (audience == StandingAudience.GUARD_JUSTICE
                    && (crimeHeat > 0L || (officialCrimeBand != null && !officialCrimeBand.isBlank()
                    && !"clear".equalsIgnoreCase(officialCrimeBand)))) {
                int score = (int) -Math.min(100L, Math.max(20L, crimeHeat * 10L));
                out.put(audience, new AudienceStandingView(
                        audience,
                        officialCrimeBand == null || officialCrimeBand.isBlank() ? "flagged" : officialCrimeBand,
                        score,
                        trustedPersonally,
                        Optional.of("mcaconversations.standing.guard.active_warrant")));
                continue;
            }
            out.put(audience, new AudienceStandingView(
                    audience,
                    "neutral",
                    0,
                    trustedPersonally,
                    Optional.empty()));
        }
        return Map.copyOf(out);
    }
}
