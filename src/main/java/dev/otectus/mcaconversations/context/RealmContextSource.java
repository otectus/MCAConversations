package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.compat.RealmBridge;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Viewer-filtered realm facts supplied only by MCA: Kingdoms' political conversation contract (1.8.4). */
public final class RealmContextSource implements ConversationContextSource {
    public static final String ID = "realm";
    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.REALM_CONTACT, ContextKeys.REALM_NAME, ContextKeys.REALM_ROLE, ContextKeys.REALM_RESIDENT,
            ContextKeys.REALM_CAN_PETITION, ContextKeys.REALM_CAN_AUDIENCE, ContextKeys.REALM_CAN_FAVOUR, ContextKeys.REALM_CAN_WORK);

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
        return RealmBridge.isAvailable() && request.player() != null && request.villager() != null;
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (!isAvailable(request)) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "MCA: Kingdoms political conversation contract unavailable");
            return;
        }
        Optional<Map<String, Object>> context = RealmBridge.context(request.player(), request.villager());
        contribute(builder, context.orElse(null));
        builder.reportCapability(ContextCapabilities.Status.READY, context.isEmpty() ? "speaker serves no realm" : "");
    }

    static void contribute(ContextSnapshotBuilder builder, Map<String, Object> context) {
        if (context == null) {
            builder.put(ContextKeys.REALM_CONTACT, false);
            for (ContextKey<?> key : DECLARES) if (key != ContextKeys.REALM_CONTACT) builder.unknown(key);
            return;
        }
        boolean outlaw = Boolean.TRUE.equals(context.get("outlaw"));
        List<?> actions = context.get("actions") instanceof List<?> list ? list : List.of();
        builder.put(ContextKeys.REALM_CONTACT, !outlaw);
        builder.put(ContextKeys.REALM_NAME, dev.otectus.mcaconversations.compat.RealmBridge.str(context.get("realmName"), ""));
        builder.put(ContextKeys.REALM_ROLE, dev.otectus.mcaconversations.compat.RealmBridge.str(context.get("speakerRole"), "resident"));
        builder.put(ContextKeys.REALM_RESIDENT, Boolean.TRUE.equals(context.get("resident")));
        builder.put(ContextKeys.REALM_CAN_PETITION, actions.contains("petition:relief") || actions.contains("petition:lower_tax"));
        builder.put(ContextKeys.REALM_CAN_AUDIENCE, actions.contains("audience"));
        builder.put(ContextKeys.REALM_CAN_FAVOUR, actions.stream().anyMatch(a -> String.valueOf(a).startsWith("redeem_favor:")));
        builder.put(ContextKeys.REALM_CAN_WORK, actions.contains("accept_job"));
    }
}
