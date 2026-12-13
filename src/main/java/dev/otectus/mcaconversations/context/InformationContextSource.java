package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.api.v1.McaConversationsApi;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Exposes local settlement and villager-held information with explicit epistemic tiers.
 */
public final class InformationContextSource implements ConversationContextSource {

    public static final String ID = "information";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.INFO_HAS_LOCAL_NEWS,
            ContextKeys.INFO_TOP_CLAIM,
            ContextKeys.INFO_EPISTEMIC_TIER);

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
        OptionalInt villageId = McaCompat.getHomeVillageId(request.villager());
        List<InformationView> items = McaConversationsApi.queryInformation(
                level,
                villageId.isPresent() ? Optional.of(villageId.getAsInt()) : Optional.empty(),
                Optional.of(request.villager().getUUID()),
                8);
        if (items.isEmpty()) {
            builder.put(ContextKeys.INFO_HAS_LOCAL_NEWS, false);
            builder.unknown(ContextKeys.INFO_TOP_CLAIM);
            builder.unknown(ContextKeys.INFO_EPISTEMIC_TIER);
        } else {
            InformationView top = items.get(0);
            builder.put(ContextKeys.INFO_HAS_LOCAL_NEWS, true);
            builder.put(ContextKeys.INFO_TOP_CLAIM, top.claimKey() == null ? "" : top.claimKey().toString());
            builder.put(ContextKeys.INFO_EPISTEMIC_TIER,
                    top.epistemicLevel() == null ? "rumor" : top.epistemicLevel().name().toLowerCase(Locale.ROOT));
        }
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }
}
