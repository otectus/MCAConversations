package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.compat.SocialExpansion;
import dev.otectus.mcaconversations.compat.SocialExpansionSnapshot;

import java.util.List;

/**
 * Exposes confirmed MCA Social Expansion pair facts without auto-registering forgotten contacts
 * or exposing undiscovered gift preferences.
 */
public final class SocialExpansionContextSource implements ConversationContextSource {

    public static final String ID = "social_expansion";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.SOCIAL_EXP_IS_CONTACT,
            ContextKeys.SOCIAL_EXP_CHANNEL,
            ContextKeys.SOCIAL_EXP_COMPLETED_EXCHANGE,
            ContextKeys.SOCIAL_EXP_TENSION,
            ContextKeys.SOCIAL_EXP_CAN_APOLOGIZE,
            ContextKeys.SOCIAL_EXP_CAN_RECONCILE,
            ContextKeys.SOCIAL_EXP_APOLOGY_ACCEPTED,
            ContextKeys.SOCIAL_EXP_RECONCILED_CHECKIN_READY,
            ContextKeys.SOCIAL_EXP_HAS_REUNION,
            ContextKeys.SOCIAL_EXP_DISCOVERED_FAVORITE
    );

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<ContextKey<?>> declares() {
        return DECLARES;
    }

    @Override
    public boolean isAvailable(ContextRequest request) {
        return request != null && request.player() != null && request.villager() != null && SocialExpansion.active();
    }

    @Override
    public boolean hasVolatileFields() {
        return true;
    }

    @Override
    public void contribute(ContextSnapshotBuilder out, ContextRequest request) {
        SocialExpansionSnapshot snap = SocialExpansion.snapshot(request.player(), request.villager());
        if (!snap.known()) {
            out.allUnavailable(DECLARES);
            out.reportCapability(ContextCapabilities.Status.ABSENT, "no social expansion snapshot");
            return;
        }
        out.put(ContextKeys.SOCIAL_EXP_IS_CONTACT, snap.hasContact() && !snap.deceased());
        if (!snap.hasContact() || snap.deceased()) {
            out.put(ContextKeys.SOCIAL_EXP_CHANNEL, "");
            out.put(ContextKeys.SOCIAL_EXP_COMPLETED_EXCHANGE, false);
            out.put(ContextKeys.SOCIAL_EXP_TENSION, 0);
            out.put(ContextKeys.SOCIAL_EXP_CAN_APOLOGIZE, false);
            out.put(ContextKeys.SOCIAL_EXP_CAN_RECONCILE, false);
            out.put(ContextKeys.SOCIAL_EXP_APOLOGY_ACCEPTED, false);
            out.put(ContextKeys.SOCIAL_EXP_RECONCILED_CHECKIN_READY, false);
            out.put(ContextKeys.SOCIAL_EXP_HAS_REUNION, false);
            out.put(ContextKeys.SOCIAL_EXP_DISCOVERED_FAVORITE, "");
            return;
        }
        out.put(ContextKeys.SOCIAL_EXP_CHANNEL, snap.channelName());
        out.put(ContextKeys.SOCIAL_EXP_COMPLETED_EXCHANGE,
                dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest
                        .evaluateCondition("has_completed_exchange", request.villager(), request.player()));
        out.put(ContextKeys.SOCIAL_EXP_TENSION, snap.tension());
        out.put(ContextKeys.SOCIAL_EXP_CAN_APOLOGIZE, snap.canApologizeNow());
        out.put(ContextKeys.SOCIAL_EXP_CAN_RECONCILE, snap.canReconcileNow());
        out.put(ContextKeys.SOCIAL_EXP_APOLOGY_ACCEPTED,
                dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest
                        .evaluateCondition("apology_accepted", request.villager(), request.player()));
        out.put(ContextKeys.SOCIAL_EXP_RECONCILED_CHECKIN_READY,
                dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest
                        .evaluateCondition("reconciled_checkin_ready", request.villager(), request.player()));
        out.put(ContextKeys.SOCIAL_EXP_HAS_REUNION,
                dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest
                        .evaluateCondition("has_reunion_moment", request.villager(), request.player()));
        out.put(ContextKeys.SOCIAL_EXP_DISCOVERED_FAVORITE, snap.discoveredFavoriteCategory());
    }
}
