package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver;

import java.util.List;
import java.util.Optional;

/**
 * Exposes {@code MCA: Mob Compatibility} species, role, standing, and trait tokens to the living
 * conversation context snapshot.
 *
 * <p>Only registered source allowed to write {@code mobcompat.*} keys (one field, one owner).
 */
public final class MobCompatContextSource implements ConversationContextSource {

    public static final String ID = "mobcompat";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.MOBCOMPAT_PRESENT,
            ContextKeys.MOBCOMPAT_SPECIES,
            ContextKeys.MOBCOMPAT_SUBROLE,
            ContextKeys.MOBCOMPAT_STANDING,
            ContextKeys.MOBCOMPAT_HOSTILE_ROLE,
            ContextKeys.MOBCOMPAT_NATIVE_TRADER,
            ContextKeys.MOBCOMPAT_AQUATIC,
            ContextKeys.MOBCOMPAT_SUBTERRANEAN,
            ContextKeys.MOBCOMPAT_ADAPTER,
            ContextKeys.MOBCOMPAT_SURRENDER_STAGE,
            ContextKeys.MOBCOMPAT_SURRENDER_CAUSE,
            ContextKeys.MOBCOMPAT_EVER_SURRENDERED,
            ContextKeys.MOBCOMPAT_BETRAYAL_COUNT,
            ContextKeys.MOBCOMPAT_REDEEMED,
            ContextKeys.MOBCOMPAT_TRIGGER_PLAYER);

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
        return McaConversationsConfig.mobCompatEnabled()
                && MobCompatBridge.isLoaded()
                && request.villager() != null;
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (!isAvailable(request)) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "mcamobcompat absent or disabled");
            return;
        }
        Optional<MobCompatProfile> opt = MobCompatResolver.profileOf(request.villager());
        java.util.UUID playerUuid = request.player() == null ? null : request.player().getUUID();
        if (request.volatileOnly()) {
            writeVolatileKeys(builder, opt, playerUuid);
            builder.reportCapability(ContextCapabilities.Status.READY, "");
            return;
        }
        if (opt.isEmpty()) {
            builder.put(ContextKeys.MOBCOMPAT_PRESENT, false);
            builder.unknown(ContextKeys.MOBCOMPAT_SPECIES);
            builder.unknown(ContextKeys.MOBCOMPAT_SUBROLE);
            builder.unknown(ContextKeys.MOBCOMPAT_STANDING);
            builder.unknown(ContextKeys.MOBCOMPAT_HOSTILE_ROLE);
            builder.unknown(ContextKeys.MOBCOMPAT_NATIVE_TRADER);
            builder.unknown(ContextKeys.MOBCOMPAT_AQUATIC);
            builder.unknown(ContextKeys.MOBCOMPAT_SUBTERRANEAN);
            builder.unknown(ContextKeys.MOBCOMPAT_ADAPTER);
            builder.put(ContextKeys.MOBCOMPAT_SURRENDER_STAGE, "none");
            builder.unknown(ContextKeys.MOBCOMPAT_SURRENDER_CAUSE);
            builder.put(ContextKeys.MOBCOMPAT_EVER_SURRENDERED, false);
            builder.put(ContextKeys.MOBCOMPAT_BETRAYAL_COUNT, 0);
            builder.put(ContextKeys.MOBCOMPAT_REDEEMED, false);
            builder.put(ContextKeys.MOBCOMPAT_TRIGGER_PLAYER, false);
            builder.reportCapability(ContextCapabilities.Status.READY, "");
            return;
        }
        MobCompatProfile p = opt.get();
        builder.put(ContextKeys.MOBCOMPAT_PRESENT, true);
        builder.put(ContextKeys.MOBCOMPAT_SPECIES, p.species().id());
        builder.put(ContextKeys.MOBCOMPAT_SUBROLE, p.subRole().id());
        builder.put(ContextKeys.MOBCOMPAT_HOSTILE_ROLE, p.hostileRole());
        builder.put(ContextKeys.MOBCOMPAT_NATIVE_TRADER, p.nativeTrader());
        builder.put(ContextKeys.MOBCOMPAT_AQUATIC, p.isAquatic());
        builder.put(ContextKeys.MOBCOMPAT_SUBTERRANEAN, p.isSubterranean());
        if (p.adapter() == null || p.adapter().isBlank()) {
            builder.unknown(ContextKeys.MOBCOMPAT_ADAPTER);
        } else {
            builder.put(ContextKeys.MOBCOMPAT_ADAPTER, p.adapter());
        }
        String effectiveCause = p.surrenderCause().isBlank() ? p.initialSurrenderCause() : p.surrenderCause();
        if (effectiveCause.isBlank()) {
            builder.unknown(ContextKeys.MOBCOMPAT_SURRENDER_CAUSE);
        } else {
            builder.put(ContextKeys.MOBCOMPAT_SURRENDER_CAUSE, effectiveCause);
        }
        builder.put(ContextKeys.MOBCOMPAT_EVER_SURRENDERED, p.hasSurrenderHistory());
        writeVolatileKeys(builder, opt, playerUuid);
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }

    private static void writeVolatileKeys(
            ContextSnapshotBuilder builder,
            Optional<MobCompatProfile> opt,
            java.util.UUID playerUuid) {
        if (opt.isEmpty()) {
            builder.unknown(ContextKeys.MOBCOMPAT_STANDING);
            builder.put(ContextKeys.MOBCOMPAT_SURRENDER_STAGE, "none");
            builder.put(ContextKeys.MOBCOMPAT_BETRAYAL_COUNT, 0);
            builder.put(ContextKeys.MOBCOMPAT_REDEEMED, false);
            builder.put(ContextKeys.MOBCOMPAT_TRIGGER_PLAYER, false);
            return;
        }
        MobCompatProfile p = opt.get();
        String standing = p.standing();
        if (standing == null || standing.isBlank()) {
            builder.unknown(ContextKeys.MOBCOMPAT_STANDING);
        } else {
            builder.put(ContextKeys.MOBCOMPAT_STANDING, standing);
        }
        builder.put(ContextKeys.MOBCOMPAT_SURRENDER_STAGE, p.surrenderStage());
        builder.put(ContextKeys.MOBCOMPAT_BETRAYAL_COUNT, p.betrayalCount());
        builder.put(ContextKeys.MOBCOMPAT_REDEEMED, p.isRedeemedResident());
        builder.put(ContextKeys.MOBCOMPAT_TRIGGER_PLAYER, p.triggeredBy(playerUuid));
    }
}
