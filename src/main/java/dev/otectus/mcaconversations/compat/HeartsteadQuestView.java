package dev.otectus.mcaconversations.compat;

import java.util.Locale;

/**
 * Normalised Heartstead villager favor/quest (`Misiones`) state relative to a villager and player.
 */
public record HeartsteadQuestView(
        String state,
        String questId,
        int kind,
        String kindKey,
        String title,
        String objectiveText,
        int progress,
        int targetCount,
        int difficulty,
        int emeralds,
        String bonusItem,
        int bonusCount,
        int xp,
        int hearts,
        String giverName,
        String targetName,
        int daysLeft,
        int playerActiveCount,
        int playerCompletedCount,
        boolean known) {

    public static final HeartsteadQuestView EMPTY = new HeartsteadQuestView(
            "none", "", -1, "none", "", "",
            0, 0, 0, 0, "", 0, 0, 0, "", "", 0, 0, 0, false);

    public HeartsteadQuestView {
        state = state == null || state.isBlank() ? "none" : state.toLowerCase(Locale.ROOT);
        questId = questId == null ? "" : questId;
        kindKey = kindKey == null || kindKey.isBlank() ? "none" : kindKey.toLowerCase(Locale.ROOT);
        title = title == null ? "" : title;
        objectiveText = objectiveText == null ? "" : objectiveText;
        bonusItem = bonusItem == null ? "" : bonusItem;
        giverName = giverName == null ? "" : giverName;
        targetName = targetName == null ? "" : targetName;
    }

    public boolean hasOffer() {
        return known && "offer".equals(state);
    }

    public boolean isActive() {
        return known && ("active".equals(state) || "ready".equals(state));
    }

    public boolean isReady() {
        return known && "ready".equals(state);
    }

    public static String kindKeyOf(int tipo) {
        return switch (tipo) {
            case 0 -> "hunt";
            case 1 -> "fetch";
            case 2 -> "delivery";
            case 3 -> "visit";
            default -> "none";
        };
    }
}
