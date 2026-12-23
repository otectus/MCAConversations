package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.api.v1.McaConversationsApi;
import dev.otectus.mcaconversations.api.v1.model.InvitationView;
import dev.otectus.mcaconversations.api.v1.model.SocialJournalSummaryView;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;

/**
 * Exposes invitations, shared activity participation, correspondence, and personal ambitions.
 */
public final class SocialLifeContextSource implements ConversationContextSource {

    public static final String ID = "social_life";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.SOCIAL_LIFE_PENDING_INVITATIONS,
            ContextKeys.SOCIAL_LIFE_ACTIVE_AMBITION,
            ContextKeys.SOCIAL_LIFE_IN_ACTIVITY,
            ContextKeys.SOCIAL_LIFE_UNREAD_LETTERS);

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
        return request.villager() != null && request.player() != null;
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (request.villager() == null || request.player() == null) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "missing actor");
            return;
        }
        ServerLevel level = request.player().serverLevel();
        List<InvitationView> invites = McaConversationsApi.queryInvitations(level, request.player().getUUID());
        int forVillager = 0;
        for (InvitationView inv : invites) {
            String st = inv.state();
            boolean open = "pending".equalsIgnoreCase(st)
                    || "postponed".equalsIgnoreCase(st)
                    || "accepted".equalsIgnoreCase(st);
            if (open && request.villager().getUUID().equals(inv.issuerVillagerId())) {
                forVillager++;
            }
        }
        builder.put(ContextKeys.SOCIAL_LIFE_PENDING_INVITATIONS, forVillager);
        if (!request.volatileOnly()) {
            var ambition = dev.otectus.mcaconversations.social.ambition.AmbitionManager
                    .getOrAssign(level.getServer(), request.villager());
            if (ambition.isPresent()) {
                builder.put(ContextKeys.SOCIAL_LIFE_ACTIVE_AMBITION, ambition.get().kind().key());
            } else {
                builder.unknown(ContextKeys.SOCIAL_LIFE_ACTIVE_AMBITION);
            }
        }
        boolean inActivity = dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                .isInActiveSession(request.player().getUUID())
                || dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                .isInActiveSession(request.villager().getUUID());
        builder.put(ContextKeys.SOCIAL_LIFE_IN_ACTIVITY, inActivity);
        Optional<SocialJournalSummaryView> summary =
                McaConversationsApi.queryJournalSummary(level, request.player().getUUID());
        builder.put(ContextKeys.SOCIAL_LIFE_UNREAD_LETTERS,
                summary.map(SocialJournalSummaryView::unreadLettersCount).orElse(0));
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }
}
