package dev.otectus.mcaconversations.social.tradition;

import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.TraditionSocialProvider;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Prototype coordinator for seasonal observances, lantern suppers, and civic traditions delegating
 * to {@link TraditionSocialProvider} when present while offering grounded standalone defaults (CONV-206).
 */
public final class TraditionsService {

    public record ObservanceSummary(
            String observanceId,
            String displayKey,
            boolean activeToday,
            boolean externalProviderBacked) {
    }

    private TraditionsService() {
    }

    public static List<ObservanceSummary> upcomingObservances(
            ServerLevel level, OptionalInt settlementId, long businessDay) {
        List<ObservanceSummary> list = new ArrayList<>();
        int sid = settlementId != null && settlementId.isPresent() ? settlementId.getAsInt() : 0;
        for (TraditionSocialProvider provider : SocialExtensionRegistry.instance().traditionProviders()) {
            try {
                Optional<TraditionSocialProvider.TraditionContext> ctx = provider.inspectTraditions(level, sid);
                if (ctx.isPresent()) {
                    TraditionSocialProvider.TraditionContext c = ctx.get();
                    for (String celebration : c.activeCelebrations()) {
                        if (celebration != null && !celebration.isBlank()) {
                            list.add(new ObservanceSummary(
                                    celebration, "mcaconversations.tradition." + celebration, true, true));
                        }
                    }
                    c.upcomingCeremonyKey().ifPresent(key -> {
                        if (!key.isBlank()) {
                            list.add(new ObservanceSummary(
                                    key, "mcaconversations.tradition." + key, false, true));
                        }
                    });
                }
            } catch (Throwable ignored) {
            }
        }
        if (list.isEmpty()) {
            boolean hearthNight = Math.floorMod(businessDay, 7L) == 6L;
            list.add(new ObservanceSummary(
                    "lantern_hearth_supper",
                    "mcaconversations.tradition.lantern_hearth_supper",
                    hearthNight,
                    false));
        }
        return List.copyOf(list);
    }

    public static List<ObservanceSummary> upcomingObservances(ServerLevel level, long businessDay) {
        return upcomingObservances(level, OptionalInt.empty(), businessDay);
    }
}
