package dev.otectus.mcaconversations.compat;

import java.util.Locale;

/**
 * Normalised Heartstead living house (`HouseInfo`/`Perks`), village rank (`Nation`/`Tier`),
 * and clan (`Clan`) membership summary.
 */
public record HeartsteadSettlementView(
        boolean hasHomeStats,
        int homeLevel,
        String homeKind,
        int homeHappy,
        int homeFood,
        int homeBeds,
        String homeTip,
        String perkSummary,
        int villageId,
        String nationTierId,
        String nationTierTitle,
        int nationStars,
        int missingPop,
        int missingBuildings,
        boolean villageHasClan,
        boolean playerInSameClan,
        boolean known) {

    public static final HeartsteadSettlementView EMPTY = new HeartsteadSettlementView(
            false, 0, "", 0, 0, 0, "", "",
            -1, "", "", 0, 0, 0, false, false, false);

    public HeartsteadSettlementView {
        homeKind = homeKind == null ? "" : homeKind.toLowerCase(Locale.ROOT);
        homeTip = homeTip == null ? "" : homeTip;
        perkSummary = perkSummary == null ? "" : perkSummary;
        nationTierId = nationTierId == null ? "" : nationTierId.toLowerCase(Locale.ROOT);
        nationTierTitle = nationTierTitle == null ? "" : nationTierTitle;
    }
}
