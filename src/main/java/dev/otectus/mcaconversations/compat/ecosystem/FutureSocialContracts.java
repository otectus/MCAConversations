package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.api.v1.spi.SocialActivityAdapter;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.SocialGameAdapter;

import java.util.List;
import java.util.stream.Stream;

/**
 * Tracks future companion integration contracts ({@code mca_activities}, {@code mca_commerce},
 * {@code mca_guilds}, {@code mca_traditions}, {@code runic_chronicles}, {@code runecraft_core}).
 * Reports {@link IntegrationStatus#CONTRACT_ONLY} honestly until a concrete provider registers
 * through {@link SocialExtensionRegistry}.
 */
public final class FutureSocialContracts {

    private FutureSocialContracts() {
    }

    public static List<IntegrationRegistry.Entry> probeAll() {
        SocialExtensionRegistry reg = SocialExtensionRegistry.instance();
        // Every adapter this mod registers, its Heartstead outings included, carries its own namespace.
        boolean hasExternalActivity = Stream.concat(
                        reg.activityAdapters().stream().map(SocialActivityAdapter::activityId),
                        reg.gameAdapters().stream().map(SocialGameAdapter::activityId))
                .anyMatch(id -> id != null && !McaConversations.MOD_ID.equals(id.getNamespace()));
        return List.of(
                contractOrActive("mca_activities", "mcaactivities", "MCA: Activities", hasExternalActivity,
                        "SocialActivityAdapter & SocialGameAdapter SPI"),
                contractOrActive("mca_commerce", "mcacommerce", "MCA: Commerce", !reg.commerceProviders().isEmpty(),
                        "CommerceSocialProvider SPI"),
                contractOrActive("mca_guilds", "mcaguilds", "MCA: Guilds", !reg.guildProviders().isEmpty(),
                        "GuildSocialProvider SPI"),
                contractOrActive("mca_traditions", "mcatraditions", "MCA: Traditions", !reg.traditionProviders().isEmpty(),
                        "TraditionSocialProvider SPI"),
                contractOrActive("runic_chronicles", "runicchronicles", "Runic Chronicles", !reg.worldChronicleBridges().isEmpty(),
                        "WorldChronicleBridge SPI"),
                contractOrActive("runecraft_core", "runecraftcore", "Runecraft Core", !reg.packPolicyProviders().isEmpty(),
                        "PackPolicyProvider SPI"));
    }

    private static IntegrationRegistry.Entry contractOrActive(
            String id, String modId, String displayName, boolean hasProvider, String spiName) {
        if (hasProvider) {
            return new IntegrationRegistry.Entry(id, modId, displayName, IntegrationStatus.ACTIVE,
                    spiName + " registered by external provider.");
        }
        return new IntegrationRegistry.Entry(id, modId, displayName, IntegrationStatus.CONTRACT_ONLY,
                "Awaiting companion mod via tested " + spiName + ".");
    }
}
