package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.compat.RomanticExpansion;
import dev.otectus.mcaconversations.compat.RomanticExpansionSnapshot;
import dev.otectus.mcaconversations.social.romantic.RomanticExpansionReconciler;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * Exposes confirmed Romantic Expansion state & strictly confidant-scoped disclosures to
 * Conversations context consumers without leaking private partner facts to uninformed villagers.
 */
public final class RomanticExpansionContextSource implements ConversationContextSource {

    public static final String ID = "romantic_expansion";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.ROMANTIC_PRESENT,
            ContextKeys.ROMANTIC_ENGAGED_TO_PLAYER,
            ContextKeys.ROMANTIC_MARRIED_TO_PLAYER,
            ContextKeys.ROMANTIC_SEPARATED_RECENTLY,
            ContextKeys.ROMANTIC_PARTNER_IS_PLAYER,
            ContextKeys.ROMANTIC_IN_SHARED_UMBRELLA,
            ContextKeys.ROMANTIC_CARRYING,
            ContextKeys.ROMANTIC_PREGNANT,
            ContextKeys.ROMANTIC_CONFIDANT_KNOWS_ENGAGEMENT,
            ContextKeys.ROMANTIC_CONFIDANT_KNOWS_UMBRELLA,
            ContextKeys.ROMANTIC_HAD_BOUQUET,
            ContextKeys.ROMANTIC_HAD_SHARED_UMBRELLA,
            ContextKeys.ROMANTIC_CONFIDANT_PREFERS_LISTEN,
            ContextKeys.ROMANTIC_CONFIDANT_CAN_FOLLOW_UP_WEDDING,
            ContextKeys.ROMANTIC_CONFIDANT_UMBRELLA_FOND,
            ContextKeys.ROMANTIC_CONFIDANT_UMBRELLA_MISHAP,
            ContextKeys.ROMANTIC_CONFIDANT_CAN_RECALL_RAINY_UMBRELLA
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
        return request != null && request.player() != null && RomanticExpansion.active();
    }

    @Override
    public boolean hasVolatileFields() {
        return true;
    }

    @Override
    public void contribute(ContextSnapshotBuilder out, ContextRequest request) {
        ServerPlayer player = request.player();
        RomanticExpansionSnapshot snap = RomanticExpansion.snapshot(player);
        if (!snap.known()) {
            out.allUnavailable(DECLARES);
            out.reportCapability(ContextCapabilities.Status.ABSENT, "no player partnership snapshot");
            return;
        }
        out.put(ContextKeys.ROMANTIC_PRESENT, true);
        out.put(ContextKeys.ROMANTIC_ENGAGED_TO_PLAYER,
                RomanticExpansionReconciler.isEngagedToPlayerConfirmed(player));
        out.put(ContextKeys.ROMANTIC_MARRIED_TO_PLAYER, snap.marriedToPlayer());
        out.put(ContextKeys.ROMANTIC_SEPARATED_RECENTLY,
                RomanticExpansionReconciler.isRecentlySeparated(player));
        out.put(ContextKeys.ROMANTIC_PARTNER_IS_PLAYER, snap.partnerIsPlayer());
        out.put(ContextKeys.ROMANTIC_IN_SHARED_UMBRELLA, snap.inSharedUmbrella());
        out.put(ContextKeys.ROMANTIC_CARRYING, snap.carryingOrCarried());
        out.put(ContextKeys.ROMANTIC_PREGNANT, snap.pregnant());
        out.put(ContextKeys.ROMANTIC_CONFIDANT_KNOWS_ENGAGEMENT,
                RomanticExpansionReconciler.evaluateCondition("confidant_knows_engagement", request.villager(), player));
        out.put(ContextKeys.ROMANTIC_CONFIDANT_KNOWS_UMBRELLA,
                RomanticExpansionReconciler.evaluateCondition("confidant_knows_umbrella", request.villager(), player));
        out.put(ContextKeys.ROMANTIC_HAD_BOUQUET,
                RomanticExpansionReconciler.evaluateCondition("had_bouquet", request.villager(), player));
        out.put(ContextKeys.ROMANTIC_HAD_SHARED_UMBRELLA,
                RomanticExpansionReconciler.evaluateCondition("had_shared_umbrella", request.villager(), player));
        out.put(ContextKeys.ROMANTIC_CONFIDANT_PREFERS_LISTEN,
                RomanticExpansionReconciler.evaluateCondition("confidant_prefers_listen", request.villager(), player));
        out.put(ContextKeys.ROMANTIC_CONFIDANT_CAN_FOLLOW_UP_WEDDING,
                RomanticExpansionReconciler.evaluateCondition("confidant_can_follow_up_wedding", request.villager(), player));
        out.put(ContextKeys.ROMANTIC_CONFIDANT_UMBRELLA_FOND,
                RomanticExpansionReconciler.evaluateCondition("confidant_umbrella_fond", request.villager(), player));
        out.put(ContextKeys.ROMANTIC_CONFIDANT_UMBRELLA_MISHAP,
                RomanticExpansionReconciler.evaluateCondition("confidant_umbrella_mishap", request.villager(), player));
        out.put(ContextKeys.ROMANTIC_CONFIDANT_CAN_RECALL_RAINY_UMBRELLA,
                RomanticExpansionReconciler.evaluateCondition("confidant_can_recall_rainy_umbrella", request.villager(), player));
    }
}
