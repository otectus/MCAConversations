package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.api.v1.model.CouncilDebateView;
import dev.otectus.mcaconversations.api.v1.model.WarfareStatusView;
import dev.otectus.mcaconversations.api.v1.spi.CivicCouncilDebateSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.WarfareStatusSpi;
import dev.otectus.mcaconversations.compat.KingdomAudienceBridge;
import dev.otectus.mcaconversations.compat.KingdomsIdentity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reflection-only ecosystem facade for MCA: Kingdoms 0.6.0+ political, realm, audience, organization,
 * and warfare APIs without creating any static bytecode dependency.
 *
 * <p>Probes each API class independently and distinguishes installed classes from live runtime module
 * capability (so Standalone or Living-Realms-disabled servers never report active Realms).
 */
public final class KingdomsSocialBridge {

    private static volatile Optional<Class<?>> politicsApi = Optional.empty();
    private static volatile Optional<Class<?>> organizationApi = Optional.empty();
    private static volatile Optional<Class<?>> realmsApi = Optional.empty();
    private static volatile Optional<Class<?>> audienceApi = Optional.empty();
    private static volatile Optional<Class<?>> warfareApi = Optional.empty();

    public static final ResourceLocation DEBATES_SPI_ID = ResourceLocation.fromNamespaceAndPath("mcaconversations", "kingdoms_council_debates");
    public static final ResourceLocation WARFARE_SPI_ID = ResourceLocation.fromNamespaceAndPath("mcaconversations", "kingdoms_warfare_status");

    private static final CivicCouncilDebateSpi DEBATE_SPI = new CivicCouncilDebateSpi() {
        @Override
        public ResourceLocation id() {
            return DEBATES_SPI_ID;
        }

        @Override
        public List<CouncilDebateView> activeDebates(ServerLevel level, Optional<String> settlementId) {
            return KingdomAudienceBridge.activeDebates(level, settlementId);
        }
    };

    private static final WarfareStatusSpi WARFARE_SPI = new WarfareStatusSpi() {
        @Override
        public ResourceLocation id() {
            return WARFARE_SPI_ID;
        }

        @Override
        public Optional<WarfareStatusView> inspectWarfareStatus(ServerLevel level, Optional<String> settlementId) {
            return KingdomAudienceBridge.warfareStatus(level, settlementId);
        }
    };

    private KingdomsSocialBridge() {
    }

    public static void ensureSpiProvidersRegistered() {
        SocialExtensionRegistry reg = SocialExtensionRegistry.instance();
        boolean hasDebate = reg.civicCouncilDebateProviders().stream()
                .anyMatch(p -> DEBATES_SPI_ID.equals(p.id()));
        if (!hasDebate) {
            reg.registerCivicCouncilDebateProvider(DEBATE_SPI);
        }
        boolean hasWarfare = reg.warfareStatusProviders().stream()
                .anyMatch(p -> WARFARE_SPI_ID.equals(p.id()));
        if (!hasWarfare) {
            reg.registerWarfareStatusProvider(WARFARE_SPI);
        }
    }

    public static IntegrationRegistry.Entry probe() {
        boolean loaded = IntegrationRegistry.isModLoaded(KingdomsIdentity.MOD_ID)
                || IntegrationRegistry.isModLoaded(KingdomsIdentity.LEGACY_MOD_ID);
        if (!loaded) {
            politicsApi = Optional.empty();
            organizationApi = Optional.empty();
            realmsApi = Optional.empty();
            audienceApi = Optional.empty();
            warfareApi = Optional.empty();
            return new IntegrationRegistry.Entry("mca_kingdoms", "mcakingdoms", "MCA: Kingdoms",
                    IntegrationStatus.ABSENT, "Mod not installed; standalone settlement mode.");
        }
        politicsApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.politics.KingdomsPoliticsApi",
                "dev.otectus.mcakingdoms.api.McaKingdomsApi");
        organizationApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.factions.organization.OrganizationApi",
                "dev.otectus.mcakingdoms.api.factions.organization.OrganizationService");
        realmsApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.realms.KingdomsRealmsApi",
                "dev.otectus.mcakingdoms.api.realms.RealmConversationApi");
        audienceApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.conversation.KingdomAudienceApi");
        warfareApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.warfare.v1.NativeWarfareApi",
                "dev.otectus.mcakingdoms.api.warfare.WarfareApi");

        if (audienceApi.isPresent()) {
            ensureSpiProvidersRegistered();
        }

        int bound = (politicsApi.isPresent() ? 1 : 0)
                + (organizationApi.isPresent() ? 1 : 0)
                + (realmsApi.isPresent() ? 1 : 0)
                + (audienceApi.isPresent() ? 1 : 0)
                + (warfareApi.isPresent() ? 1 : 0);
        if (politicsApi.isPresent() && audienceApi.isPresent()) {
            return new IntegrationRegistry.Entry("mca_kingdoms", "mcakingdoms", "MCA: Kingdoms",
                    IntegrationStatus.ACTIVE,
                    "Kingdoms 0.6+ conversational governance bound reflectively (" + bound + "/5 APIs found; realms="
                            + realmsApi.isPresent() + ", warfare=" + warfareApi.isPresent() + ").");
        }
        if (bound > 0) {
            return new IntegrationRegistry.Entry("mca_kingdoms", "mcakingdoms", "MCA: Kingdoms",
                    IntegrationStatus.DEGRADED, "Partial Kingdoms API binding (" + bound + "/5 APIs found).");
        }
        return new IntegrationRegistry.Entry("mca_kingdoms", "mcakingdoms", "MCA: Kingdoms",
                IntegrationStatus.DEGRADED, "Kingdoms loaded without expected public API classes.");
    }

    public static boolean hasPoliticalApis() {
        return politicsApi.isPresent() || organizationApi.isPresent();
    }

    public static boolean hasAudienceApi() {
        return audienceApi.isPresent() && KingdomAudienceBridge.isAvailable();
    }

    public static boolean hasRealmsApi() {
        return realmsApi.isPresent();
    }

    /** Runtime-verified political climate summary respecting Standalone / disabled-Realms configuration. */
    public static Optional<String> summarizePoliticalClimate(MinecraftServer server) {
        if (!hasPoliticalApis()) {
            return Optional.empty();
        }
        if (server != null && KingdomAudienceBridge.isAvailable()) {
            KingdomAudienceBridge.Capabilities caps = KingdomAudienceBridge.capabilities(server);
            return summarizePoliticalClimatePure(true, true, caps.available(), caps.realms(), caps.warfare());
        }
        return summarizePoliticalClimate();
    }

    public static Optional<String> summarizePoliticalClimate() {
        return summarizePoliticalClimatePure(hasPoliticalApis(), false, false, realmsApi.isPresent(), warfareApi.isPresent());
    }

    /** Pure climate-summary decision shared by live server capability checks and unit tests. */
    public static Optional<String> summarizePoliticalClimatePure(
            boolean hasPoliticalApis,
            boolean runtimeCapabilitiesQueried,
            boolean runtimeAvailable,
            boolean realmsEnabled,
            boolean warfareEnabled) {
        if (!hasPoliticalApis) {
            return Optional.empty();
        }
        if (runtimeCapabilitiesQueried && !runtimeAvailable) {
            return Optional.empty();
        }
        if (realmsEnabled && warfareEnabled) {
            return Optional.of("active_realms_and_warfare");
        }
        if (realmsEnabled) {
            return Optional.of("active_realms");
        }
        return Optional.of(warfareEnabled ? "active_politics_and_warfare" : "active_politics");
    }

    /** Public summary only — viewer-less SPI never exposes private offers, covert roles, or hidden data. */
    public static List<CouncilDebateView> activeCouncilDebates(
            ServerLevel level, Optional<String> settlementId) {
        if (KingdomAudienceBridge.isAvailable()) {
            ensureSpiProvidersRegistered();
        }
        List<CouncilDebateView> out = new ArrayList<>();
        for (CivicCouncilDebateSpi spi : SocialExtensionRegistry.instance().civicCouncilDebateProviders()) {
            try {
                List<CouncilDebateView> entries = spi.activeDebates(level, settlementId);
                if (entries != null) {
                    out.addAll(entries);
                }
            } catch (Throwable ignored) {
            }
        }
        return List.copyOf(out);
    }

    /** Public summary only — viewer-less SPI never exposes covert or private tactical state. */
    public static Optional<WarfareStatusView> currentWarfareStatus(
            ServerLevel level, Optional<String> settlementId) {
        if (KingdomAudienceBridge.isAvailable()) {
            ensureSpiProvidersRegistered();
        }
        for (WarfareStatusSpi spi : SocialExtensionRegistry.instance().warfareStatusProviders()) {
            try {
                Optional<WarfareStatusView> view = spi.inspectWarfareStatus(level, settlementId);
                if (view.isPresent()) {
                    return view;
                }
            } catch (Throwable ignored) {
            }
        }
        return Optional.empty();
    }
}
