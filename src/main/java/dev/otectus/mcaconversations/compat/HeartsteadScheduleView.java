package dev.otectus.mcaconversations.compat;

import java.util.Locale;

/**
 * Normalised Heartstead daily schedule, current slot, active physical activity, and player orders.
 */
public record HeartsteadScheduleView(
        String agenda24,
        int currentHour,
        String currentSlot,
        String plannedSlot,
        String activeActivity,
        String activeActivityKey,
        boolean inActivity,
        boolean activityInterruptible,
        String partnerName,
        boolean hasPlayerOrder,
        boolean townsteadScheduleActive,
        boolean known) {

    public static final HeartsteadScheduleView EMPTY = new HeartsteadScheduleView(
            "", -1, "unknown", "unknown", "", "idle",
            false, true, "", false, false, false);

    public HeartsteadScheduleView {
        agenda24 = agenda24 == null ? "" : agenda24;
        currentSlot = currentSlot == null || currentSlot.isBlank() ? "unknown" : currentSlot.toLowerCase(Locale.ROOT);
        plannedSlot = plannedSlot == null || plannedSlot.isBlank() ? "unknown" : plannedSlot.toLowerCase(Locale.ROOT);
        activeActivity = activeActivity == null ? "" : activeActivity;
        activeActivityKey = activeActivityKey == null || activeActivityKey.isBlank()
                ? "idle" : activeActivityKey.toLowerCase(Locale.ROOT);
        partnerName = partnerName == null ? "" : partnerName;
    }

    public boolean isSleepingSlot() {
        return "sleep".equals(currentSlot);
    }

    public boolean isWorkSlot() {
        return "work".equals(currentSlot);
    }

    public boolean isMealSlot() {
        return "meal".equals(currentSlot);
    }
}
