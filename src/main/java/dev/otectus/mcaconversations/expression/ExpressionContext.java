package dev.otectus.mcaconversations.expression;

import java.util.Optional;
import java.util.UUID;

/**
 * The settled facts one occurrence is matched against, frozen before it is judged (handoff §4.1).
 *
 * <p>Everything here was decided by something else first — the reply settled, the relationship band
 * was read, the server's intensity policy was configured — so selecting a gesture never re-runs a
 * check, re-reads a mutable "last topic", or looks at a sentence.
 *
 * @param trigger          what happened
 * @param semantic         the settled semantic key, when there is one
 * @param explicitProfile  a profile named directly by content (beat metadata or a directive), which
 *                         is the strongest information and bypasses rule matching but not the gates
 * @param succeeded        whether the submission behind it succeeded (true for non-replies)
 * @param band             the relationship band key between this villager and the player
 * @param romanticEligible adult, partner and no rupture; anything unknown is false
 * @param expressivePolicy whether the server opted into the stronger variants
 * @param personality      the villager's canonical personality id, or empty
 * @param observedEmote    for {@link ExpressionTrigger#PLAYER_EMOTE_OBSERVED} only: the UUID of the
 *                         Emotecraft emote the player played, as Emotecraft's server reported it
 */
public record ExpressionContext(ExpressionTrigger trigger, Optional<String> semantic, Optional<String> explicitProfile,
                                boolean succeeded, String band, boolean romanticEligible, boolean expressivePolicy,
                                String personality, Optional<UUID> observedEmote) {

    public ExpressionContext {
        semantic = semantic == null ? Optional.empty() : semantic;
        explicitProfile = explicitProfile == null ? Optional.empty() : explicitProfile;
        band = band == null ? "stranger" : band;
        personality = personality == null ? "" : personality;
        observedEmote = observedEmote == null ? Optional.empty() : observedEmote;
    }

    /** Every occurrence except an observed player emote: there is no emote to match. */
    public ExpressionContext(ExpressionTrigger trigger, Optional<String> semantic, Optional<String> explicitProfile,
                             boolean succeeded, String band, boolean romanticEligible, boolean expressivePolicy,
                             String personality) {
        this(trigger, semantic, explicitProfile, succeeded, band, romanticEligible, expressivePolicy, personality,
                Optional.empty());
    }
}
