package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.api.v1.McaConversationsApi;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Exposes multidimensional relationship dimensions, coexisting roles, and active conflict status.
 */
public final class RelationshipContextSource implements ConversationContextSource {

    public static final String ID = "relationship_v2";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.REL_V2_TRUST_BAND,
            ContextKeys.REL_V2_RESPECT_BAND,
            ContextKeys.REL_V2_FAMILIARITY_BAND,
            ContextKeys.REL_V2_AFFECTION_BAND,
            ContextKeys.REL_V2_ROLES,
            ContextKeys.REL_V2_HAS_CONFLICT);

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
        Optional<RelationshipView> opt = McaConversationsApi.queryRelationship(
                level, request.villager().getUUID(), request.player().getUUID());
        if (opt.isEmpty()) {
            if (!request.volatileOnly()) {
                builder.put(ContextKeys.REL_V2_TRUST_BAND, "neutral");
                builder.put(ContextKeys.REL_V2_RESPECT_BAND, "neutral");
                builder.put(ContextKeys.REL_V2_FAMILIARITY_BAND, "low");
                builder.put(ContextKeys.REL_V2_AFFECTION_BAND, "neutral");
                builder.put(ContextKeys.REL_V2_ROLES, Set.of());
            }
            builder.put(ContextKeys.REL_V2_HAS_CONFLICT, false);
            builder.reportCapability(ContextCapabilities.Status.READY, "");
            return;
        }
        RelationshipView rel = opt.get();
        if (!request.volatileOnly()) {
            builder.put(ContextKeys.REL_V2_TRUST_BAND, band(rel.trust()));
            builder.put(ContextKeys.REL_V2_RESPECT_BAND, band(rel.respect()));
            builder.put(ContextKeys.REL_V2_FAMILIARITY_BAND, band(rel.familiarity()));
            builder.put(ContextKeys.REL_V2_AFFECTION_BAND, band(rel.affection()));
            builder.put(ContextKeys.REL_V2_ROLES, rel.activeRoles());
        }
        builder.put(ContextKeys.REL_V2_HAS_CONFLICT, rel.resentment() >= 0.35F);
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }

    private static String band(float value) {
        if (value >= 0.75F) {
            return "deep";
        }
        if (value >= 0.45F) {
            return "high";
        }
        if (value >= 0.20F) {
            return "moderate";
        }
        return "low";
    }
}
