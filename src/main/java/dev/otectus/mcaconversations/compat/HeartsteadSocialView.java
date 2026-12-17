package dev.otectus.mcaconversations.compat;

import java.util.List;
import java.util.UUID;

/**
 * Normalised Heartstead interpersonal graph, requests, and decoded villager-side memories.
 */
public record HeartsteadSocialView(
        String requestItemId,
        String requestItemName,
        boolean requestActive,
        long requestUntil,
        boolean flowersForCrush,
        List<String> memories,
        List<NpcTie> notableTies,
        boolean hasPartner,
        boolean hasCrush,
        boolean hasRival,
        String bestFriendName,
        String rivalName,
        String crushName,
        String partnerName,
        int totalFights,
        boolean known) {

    public record NpcTie(
            UUID otherUuid,
            String otherName,
            String relationId,
            String relationLabel,
            float affinity,
            float familiarity,
            int colorRgb,
            int fights,
            long lastFightDay,
            boolean romantic,
            boolean friendly,
            boolean hostile) {
        public NpcTie {
            otherName = otherName == null ? "" : otherName;
            relationId = relationId == null ? "unknown" : relationId;
            relationLabel = relationLabel == null ? "" : relationLabel;
        }
    }

    public static final HeartsteadSocialView EMPTY = new HeartsteadSocialView(
            "", "", false, 0L, false, List.of(), List.of(),
            false, false, false, "", "", "", "", 0, false);

    public HeartsteadSocialView {
        requestItemId = requestItemId == null ? "" : requestItemId;
        requestItemName = requestItemName == null ? "" : requestItemName;
        memories = memories == null ? List.of() : List.copyOf(memories);
        notableTies = notableTies == null ? List.of() : List.copyOf(notableTies);
        bestFriendName = bestFriendName == null ? "" : bestFriendName;
        rivalName = rivalName == null ? "" : rivalName;
        crushName = crushName == null ? "" : crushName;
        partnerName = partnerName == null ? "" : partnerName;
    }
}
