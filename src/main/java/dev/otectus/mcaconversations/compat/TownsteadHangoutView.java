package dev.otectus.mcaconversations.compat;

import java.util.Locale;

/**
 * A villager's hangout visit (Townstead {@code HangoutsApi.visit}), plan "Hangouts and conversation
 * pacing". {@link #phase()} is {@code traveling}, {@code present}, {@code complete} or
 * {@code interrupted}, so a villager still on the way never claims to be seated with friends.
 *
 * <p>A visit is not a conversation and grants no control of Townstead's hangout engine: Conversations
 * reads it for wording and pacing only and never moves, seats or releases the villager.
 */
public record TownsteadHangoutView(boolean known, boolean visiting, String venue, String phase, String posture,
                                   String exitReason) {

    public static final TownsteadHangoutView EMPTY = new TownsteadHangoutView(false, false, "", "", "", "");
    public static final TownsteadHangoutView NONE = new TownsteadHangoutView(true, false, "", "", "", "");

    public TownsteadHangoutView {
        venue = venue == null ? "" : venue;
        phase = phase == null ? "" : phase.toLowerCase(Locale.ROOT);
        posture = posture == null ? "" : posture;
        exitReason = exitReason == null ? "" : exitReason;
    }

    /** {@code none} when known and not visiting, the phase while visiting, empty when unknown. */
    public String state() {
        if (!known) {
            return "";
        }
        return visiting ? phase : "none";
    }

    /** The venue's path ({@code tavern}) for wording; empty when not visiting. */
    public String venuePath() {
        return venue.substring(venue.indexOf(':') + 1);
    }
}
