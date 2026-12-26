package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.api.v1.spi.CommerceSocialProvider;
import dev.otectus.mcaconversations.api.v1.spi.GuildSocialProvider;
import dev.otectus.mcaconversations.api.v1.spi.SocialContextProvider;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.CrimeSocialBridge;
import dev.otectus.mcaconversations.compat.ecosystem.ImmersiveCraftingBridge;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationStatus;
import dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge;
import dev.otectus.mcaconversations.compat.ecosystem.QuestsNarrativeBridge;
import dev.otectus.mcaconversations.compat.ecosystem.ReputationSocialBridge;
import dev.otectus.mcaconversations.compat.ecosystem.RunicEcosystemBridge;
import dev.otectus.mcaconversations.social.economy.MarketExplanationService;
import dev.otectus.mcaconversations.social.progression.SkillVerbRegistry;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.standing.SixAudienceStandingResolver;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Exposes optional companion integration status and custom SPI context attributes.
 */
public final class EcosystemContextSource implements ConversationContextSource {

    public static final String ID = "ecosystem";

    // Pre-registered custom context keys so datapack conversations_context conditions resolve them
    // cleanly at reload time before any villager conversation has triggered contribute().
    public static final ContextKey<Boolean> ECO_QUESTS_ELIGIBLE = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_quests_eligible"), Boolean.class);
    public static final ContextKey<String> ECO_POLITICAL_CLIMATE = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_political_climate"), String.class);
    public static final ContextKey<String> ECO_REPUTATION_BAND = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_reputation_band"), String.class);
    public static final ContextKey<String> ECO_CRIME_BAND = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_crime_band"), String.class);
    public static final ContextKey<String> ECO_RUNIC_DEITY = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_runic_deity"), String.class);
    public static final ContextKey<String> ECO_RUNIC_RACE = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_runic_race"), String.class);
    public static final ContextKey<Boolean> ECO_PROVENANCE_AUTHENTIC = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_provenance_authentic"), Boolean.class);
    public static final ContextKey<String> ECO_STANDING_SUMMARY = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_standing_summary"), String.class);
    public static final ContextKey<String> ECO_SKILL_VERBS = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_skill_verbs"), String.class);
    public static final ContextKey<String> ECO_MARKET_CAUSE = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_market_cause"), String.class);
    public static final ContextKey<String> ECO_WARFARE_STATUS = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_warfare_status"), String.class);
    public static final ContextKey<String> ECO_COUNCIL_DEBATE = ContextKey.custom(
            ResourceLocation.tryBuild("mcaconversations", "eco_council_debate"), String.class);

    /** Ensures built-in ecosystem custom keys exist in {@link ContextKey}'s registry before reload parsing. */
    public static void registerBuiltInCustomKeys() {
        // Triggering class initialization registers every static final ContextKey.custom constant above.
    }

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.ECO_ACTIVE_INTEGRATIONS,
            ContextKeys.ECO_PLAYER_GUILD_ROLE,
            ContextKeys.ECO_COMMERCE_LOYALTY,
            ContextKeys.ECO_CRAFT_RECOGNITION);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<ContextKey<?>> declares() {
        return DECLARES;
    }

    @Override
    public boolean isAvailable(ContextRequest request) {
        return request.villager() != null && request.player() != null;
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (request.villager() == null || request.player() == null) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "missing actor");
            return;
        }
        if (request.volatileOnly()) {
            builder.reportCapability(ContextCapabilities.Status.READY, "");
            return;
        }
        ServerLevel level = request.player().serverLevel();
        Set<String> activeIds = new LinkedHashSet<>();
        String guildRole = "";
        String commerceLoyalty = "";
        String craftRecognition = "";

        for (IntegrationRegistry.Entry entry : IntegrationRegistry.all().values()) {
            if (entry.status() == IntegrationStatus.ACTIVE) {
                activeIds.add(entry.id());
            }
        }
        if (QuestsNarrativeBridge.hasEligibleOpportunity(request.player(), request.villager())
                || !QuestsNarrativeBridge.activeOffersForSettlement(level, Optional.empty()).isEmpty()) {
            builder.put(ECO_QUESTS_ELIGIBLE, true);
        }
        KingdomsSocialBridge.summarizePoliticalClimate(level.getServer())
                .ifPresent(climate -> builder.put(ECO_POLITICAL_CLIMATE, climate));
        ReputationSocialBridge.publicBandLabel(request.player(), request.villager())
                .ifPresent(band -> builder.put(ECO_REPUTATION_BAND, band));
        CrimeSocialBridge.legalBand(request.player())
                .ifPresent(band -> builder.put(ECO_CRIME_BAND, band));
        dev.otectus.mcaconversations.compat.ecosystem.CrimeJusticeBridge.WitnessJusticeAssessment justice =
                dev.otectus.mcaconversations.compat.ecosystem.CrimeJusticeBridge
                        .assessForPlayer(request.player(), false, false);
        if (!justice.refusedUnverifiedAccusation() && justice.narrativeKey().isPresent()
                && !CrimeSocialBridge.legalBand(request.player()).isPresent()) {
            builder.put(ECO_CRIME_BAND, justice.narrativeKey().get());
        }
        RunicEcosystemBridge.playerDeityTag(request.player())
                .ifPresent(deity -> builder.put(ECO_RUNIC_DEITY, deity));
        RunicEcosystemBridge.playerRaceTag(request.player())
                .ifPresent(race -> builder.put(ECO_RUNIC_RACE, race));
        var richProv = ImmersiveCraftingBridge.inspectRichProvenance(level, request.player().getMainHandItem());
        if (richProv.isPresent()) {
            var rp = richProv.get();
            var voices = dev.otectus.mcaconversations.social.economy.ThreeVoiceAttributionResolver
                    .resolveFromProvenance(rp);
            craftRecognition = !voices.isEmpty() && voices.get(0).actorName().isPresent()
                    ? rp.qualityTier() + " (" + voices.get(0).voiceRole() + ": " + voices.get(0).actorName().get() + ")"
                    : rp.makerName().map(m -> rp.qualityTier() + " by " + m).orElse(rp.qualityTier());
            builder.put(ECO_PROVENANCE_AUTHENTIC, rp.isAuthenticMasterwork());
        } else {
            var craftProv = ImmersiveCraftingBridge.inspectProvenance(request.player().getMainHandItem());
            if (craftProv.isPresent()) {
                craftRecognition = craftProv.get().makerName()
                        .map(m -> craftProv.get().qualityTier() + " by " + m)
                        .orElse(craftProv.get().qualityTier());
            }
        }
        RelationshipRecord rel = RelationshipSavedData.get(level.getServer())
                .peek(request.villager().getUUID(), request.player().getUUID())
                .orElse(null);
        var standingMap = SixAudienceStandingResolver.resolveAll(level, request.player(), Optional.empty(), rel);
        builder.put(ECO_STANDING_SUMMARY,
                standingMap.values().stream()
                        .map(v -> v.audience().key() + ":" + v.standingBandKey())
                        .collect(java.util.stream.Collectors.joining(",")));
        var unlockedVerbs = SkillVerbRegistry.collectUnlockedVerbs(request.player());
        if (!unlockedVerbs.isEmpty()) {
            builder.put(ECO_SKILL_VERBS, String.join(",", unlockedVerbs));
        }
        String commodity = commodityForVillager(request.villager());
        MarketExplanationService.explainCommodity(level, commodity, Optional.empty())
                .ifPresent(exp -> builder.put(ECO_MARKET_CAUSE, exp.causeTranslationKey()));
        KingdomsSocialBridge.currentWarfareStatus(level, Optional.empty())
                .filter(w -> w.activeHostilities() && w.alertLevelKey() != null && !w.alertLevelKey().isBlank())
                .ifPresent(w -> builder.put(ECO_WARFARE_STATUS, w.alertLevelKey()));
        var debates = KingdomsSocialBridge.activeCouncilDebates(level, Optional.empty());
        if (!debates.isEmpty() && debates.get(0).motionKey() != null && !debates.get(0).motionKey().isBlank()) {
            builder.put(ECO_COUNCIL_DEBATE, debates.get(0).motionKey());
        }

        SocialExtensionRegistry reg = SocialExtensionRegistry.instance();
        for (GuildSocialProvider guildProvider : reg.guildProviders()) {
            try {
                Optional<GuildSocialProvider.GuildContext> ctx =
                        guildProvider.inspectGuilds(level, request.villager().getUUID(), request.player().getUUID());
                if (ctx.isPresent()) {
                    activeIds.add(guildProvider.id().toString());
                    if (guildRole.isEmpty() && !ctx.get().rankId().isBlank()) {
                        guildRole = ctx.get().rankId();
                    }
                }
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Guild SPI inspection failed: {}", guildProvider.id(), t);
            }
        }
        for (CommerceSocialProvider commerceProvider : reg.commerceProviders()) {
            try {
                Optional<CommerceSocialProvider.CommerceContext> ctx =
                        commerceProvider.inspectCommerce(level, request.villager().getUUID(), request.player().getUUID());
                if (ctx.isPresent()) {
                    activeIds.add(commerceProvider.id().toString());
                    if (commerceLoyalty.isEmpty()) {
                        commerceLoyalty = ctx.get().regularCustomer() ? "regular"
                                : ctx.get().activeDispute() ? "disputed" : "casual";
                    }
                }
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Commerce SPI inspection failed: {}", commerceProvider.id(), t);
            }
        }
        for (SocialContextProvider provider : reg.contextProviders()) {
            try {
                Map<String, String> provided = provider.collectContext(
                        level, request.villager().getUUID(), request.player());
                if (provided != null && !provided.isEmpty()) {
                    activeIds.add(provider.id().toString());
                    for (Map.Entry<String, String> entry : provided.entrySet()) {
                        ResourceLocation keyId = ResourceLocation.tryParse(entry.getKey());
                        if (keyId != null && entry.getValue() != null) {
                            builder.put(ContextKey.custom(keyId, String.class), entry.getValue());
                        }
                    }
                }
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Custom context SPI failed: {}", provider.id(), t);
            }
        }

        builder.put(ContextKeys.ECO_ACTIVE_INTEGRATIONS, Set.copyOf(activeIds));
        if (guildRole.isEmpty()) {
            builder.unknown(ContextKeys.ECO_PLAYER_GUILD_ROLE);
        } else {
            builder.put(ContextKeys.ECO_PLAYER_GUILD_ROLE, guildRole);
        }
        if (commerceLoyalty.isEmpty()) {
            builder.unknown(ContextKeys.ECO_COMMERCE_LOYALTY);
        } else {
            builder.put(ContextKeys.ECO_COMMERCE_LOYALTY, commerceLoyalty);
        }
        if (craftRecognition.isEmpty()) {
            builder.unknown(ContextKeys.ECO_CRAFT_RECOGNITION);
        } else {
            builder.put(ContextKeys.ECO_CRAFT_RECOGNITION, craftRecognition);
        }
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }

    public static String commodityForVillager(net.minecraft.world.entity.Entity villager) {
        String prof = dev.otectus.mcaconversations.compat.McaCompat.getProfessionId(villager)
                .orElse("").toLowerCase(java.util.Locale.ROOT);
        if (prof.contains("armorer") || prof.contains("weaponsmith") || prof.contains("toolsmith")) return "iron_ingot";
        if (prof.contains("butcher")) return "beef";
        if (prof.contains("fisherman")) return "cod";
        if (prof.contains("librarian") || prof.contains("cartographer")) return "paper";
        if (prof.contains("leatherworker")) return "leather";
        if (prof.contains("shepherd")) return "wool";
        if (prof.contains("mason")) return "stone";
        if (prof.contains("fletcher")) return "flint";
        if (prof.contains("cleric")) return "redstone";
        return "wheat";
    }
}
