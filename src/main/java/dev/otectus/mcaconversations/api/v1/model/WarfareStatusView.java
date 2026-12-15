package dev.otectus.mcaconversations.api.v1.model;

import java.util.List;
import java.util.Optional;

/**
 * Authoritative regional warfare/route-threat state supplied by companion realm mods.
 */
public record WarfareStatusView(
        Optional<String> settlementId,
        boolean activeHostilities,
        String alertLevelKey,
        List<String> contestedRoutes,
        long updatedBusinessDay) {

    public WarfareStatusView {
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        alertLevelKey = alertLevelKey == null || alertLevelKey.isBlank() ? "calm" : alertLevelKey.trim();
        contestedRoutes = contestedRoutes == null ? List.of() : List.copyOf(contestedRoutes);
        updatedBusinessDay = Math.max(0L, updatedBusinessDay);
    }
}
