package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.api.v1.model.CouncilDebateView;
import dev.otectus.mcaconversations.api.v1.model.WarfareStatusView;
import dev.otectus.mcaconversations.api.v1.spi.CivicCouncilDebateSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.WarfareStatusSpi;
import dev.otectus.mcaconversations.compat.KingdomsIdentity;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reflection-only ecosystem facade for MCA: Kingdoms 0.5.0+ political, realm, warfare, and
 * settlement economics APIs without creating any static bytecode dependency.
 */
public final class KingdomsSocialBridge {

    private static volatile Optional<Class<?>> politicsApi = Optional.empty();
    private static volatile Optional<Class<?>> organizationApi = Optional.empty();
    private static volatile Optional<Class<?>> realmsApi = Optional.empty();
    private static volatile Optional<Class<?>> warfareApi = Optional.empty();

    private KingdomsSocialBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        boolean loaded = IntegrationRegistry.isModLoaded(KingdomsIdentity.MOD_ID)
                || IntegrationRegistry.isModLoaded(KingdomsIdentity.LEGACY_MOD_ID);
        if (!loaded) {
            politicsApi = Optional.empty();
            organizationApi = Optional.empty();
            realmsApi = Optional.empty();
            warfareApi = Optional.empty();
            return new IntegrationRegistry.Entry("mca_kingdoms", "mcakingdoms", "MCA: Kingdoms",
                    IntegrationStatus.ABSENT, "Mod not installed; standalone settlement mode.");
        }
        politicsApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.McaKingdomsApi",
                "dev.otectus.mcakingdoms.api.KingdomsService");
        organizationApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.factions.organization.OrganizationApi",
                "dev.otectus.mcakingdoms.api.factions.organization.OrganizationService");
        realmsApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.factions.KingdomsFactionsApi",
                "dev.otectus.mcakingdoms.api.factions.KingdomsFactionsService");
        warfareApi = IntegrationRegistry.findClass(
                "dev.otectus.mcakingdoms.api.warfare.v1.NativeWarfareApi",
                "dev.otectus.mcakingdoms.api.warfare.WarfareApi");

        int bound = (politicsApi.isPresent() ? 1 : 0) + (organizationApi.isPresent() ? 1 : 0)
                + (realmsApi.isPresent() ? 1 : 0) + (warfareApi.isPresent() ? 1 : 0);
        if (bound == 4) {
            return new IntegrationRegistry.Entry("mca_kingdoms", "mcakingdoms", "MCA: Kingdoms",
                    IntegrationStatus.ACTIVE, "All 4 Kingdoms APIs (Politics, Organization, Realms, Warfare) bound reflectively.");
        }
        if (bound > 0) {
            return new IntegrationRegistry.Entry("mca_kingdoms", "mcakingdoms", "MCA: Kingdoms",
                    IntegrationStatus.DEGRADED, "Partial Kingdoms API binding (" + bound + "/4 APIs found).");
        }
        return new IntegrationRegistry.Entry("mca_kingdoms", "mcakingdoms", "MCA: Kingdoms",
                IntegrationStatus.DEGRADED, "Kingdoms loaded without expected v1 API classes.");
    }

    public static boolean hasPoliticalApis() {
        return politicsApi.isPresent() || organizationApi.isPresent();
    }

    public static Optional<String> summarizePoliticalClimate() {
        if (!hasPoliticalApis()) {
            return Optional.empty();
        }
        return Optional.of(warfareApi.isPresent() ? "active_realms_and_warfare" : "active_realms");
    }

    public static List<CouncilDebateView> activeCouncilDebates(
            ServerLevel level, Optional<String> settlementId) {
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

    public static Optional<WarfareStatusView> currentWarfareStatus(
            ServerLevel level, Optional<String> settlementId) {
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
