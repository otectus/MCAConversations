package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.Set;

/**
 * Future integration contract for festival, ceremony, and tradition companion mods (e.g. MCA: Traditions).
 */
public interface TraditionSocialProvider {

    record TraditionContext(
            Set<String> activeCelebrations,
            Set<String> seasonalRites,
            Optional<String> upcomingCeremonyKey) {
        public TraditionContext {
            activeCelebrations = activeCelebrations == null ? Set.of() : Set.copyOf(activeCelebrations);
            seasonalRites = seasonalRites == null ? Set.of() : Set.copyOf(seasonalRites);
            upcomingCeremonyKey = upcomingCeremonyKey == null ? Optional.empty() : upcomingCeremonyKey;
        }
    }

    ResourceLocation id();

    Optional<TraditionContext> inspectTraditions(ServerLevel level, int settlementId);
}
