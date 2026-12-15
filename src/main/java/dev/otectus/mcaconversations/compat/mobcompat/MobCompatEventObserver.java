package dev.otectus.mcaconversations.compat.mobcompat;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Process-static, reflection-only listener on {@link MinecraftForge#EVENT_BUS} for
 * {@code MCA: Mob Compatibility}'s 0.4.0 surrender and redemption lifecycle events.
 *
 * <p>Stores all external event class names as dotted strings so {@code mcamobcompat} stays strictly
 * optional on the classpath. Event delivery is gated by {@link #serverActive} and reset cleanly on
 * server stop so stale callbacks never cross server restarts.
 */
public final class MobCompatEventObserver {

    private static final String SURRENDERED_EVENT =
            "dev.otectus.mcamobcompat.api.event.CharacterSurrenderedEvent";
    private static final String SURRENDER_BROKEN_EVENT =
            "dev.otectus.mcamobcompat.api.event.CharacterSurrenderBrokenEvent";
    private static final String REDEEMED_EVENT =
            "dev.otectus.mcamobcompat.api.event.CharacterRedeemedEvent";

    private static final AtomicBoolean LISTENERS_INSTALLED = new AtomicBoolean(false);
    private static volatile boolean bound = false;
    private static volatile boolean serverActive = false;
    private static volatile String statusDetail = "Unchecked";

    // CharacterSurrenderedEvent accessors
    private static Method csGetLevel;
    private static Method csGetActor;
    private static Method csGetIdentity;
    private static Method csGetCause;
    private static Method csGetCharacterUuid;
    private static Method csGetAdapter;
    private static Method csGetActorType;
    private static Method csIsInitialSurrender;
    private static Method csGetTriggerReason;

    // CharacterSurrenderBrokenEvent accessors
    private static Method csbGetLevel;
    private static Method csbGetActor;
    private static Method csbGetIdentity;
    private static Method csbGetCharacterUuid;
    private static Method csbGetAdapter;
    private static Method csbGetActorType;
    private static Method csbGetAggressor;
    private static Method csbGetAggressorPlayer;
    private static Method csbGetBetrayalCount;
    private static Method csbGetRetaliationTicks;
    private static Method csbIsAlreadyRetaliating;

    // CharacterRedeemedEvent accessors
    private static Method crGetLevel;
    private static Method crGetPlayer;
    private static Method crGetFormerActor;
    private static Method crGetRedeemedPerson;
    private static Method crGetCharacterUuid;
    private static Method crGetFormerActorUuid;
    private static Method crGetFormerAdapter;
    private static Method crGetFormerActorType;
    private static Method crGetTransactionId;
    private static Method crGetInitialSurrenderCause;
    private static Method crGetPriorBetrayalCount;
    private static Method crIsFromDialogue;

    private MobCompatEventObserver() {
    }

    /** Activates event forwarding when a server starts and binds listeners once if MobCompat is present. */
    public static void serverStarted(boolean modLoaded) {
        serverActive = modLoaded;
        if (!modLoaded) {
            statusDetail = "Mod not installed";
            return;
        }
        installOnce();
    }

    /** Disarms event forwarding and clears per-world director state when the server stops. */
    public static void serverStopped() {
        serverActive = false;
        MobCompatSurrenderDirector.reset();
    }

    public static boolean isBound() {
        return bound;
    }

    public static boolean isActive() {
        return serverActive && bound;
    }

    public static String statusDetail() {
        return statusDetail;
    }

    private static void installOnce() {
        if (!LISTENERS_INSTALLED.compareAndSet(false, true)) {
            return;
        }
        try {
            ClassLoader loader = MobCompatEventObserver.class.getClassLoader();
            Class<?> csClass = Class.forName(SURRENDERED_EVENT, false, loader);
            csGetLevel = csClass.getMethod("getLevel");
            csGetActor = csClass.getMethod("getActor");
            csGetIdentity = csClass.getMethod("getIdentity");
            csGetCause = csClass.getMethod("getCause");
            csGetCharacterUuid = csClass.getMethod("getCharacterUuid");
            csGetAdapter = csClass.getMethod("getAdapter");
            csGetActorType = csClass.getMethod("getActorType");
            csIsInitialSurrender = csClass.getMethod("isInitialSurrender");
            csGetTriggerReason = csClass.getMethod("getTriggerReason");

            Class<?> csbClass = Class.forName(SURRENDER_BROKEN_EVENT, false, loader);
            csbGetLevel = csbClass.getMethod("getLevel");
            csbGetActor = csbClass.getMethod("getActor");
            csbGetIdentity = csbClass.getMethod("getIdentity");
            csbGetCharacterUuid = csbClass.getMethod("getCharacterUuid");
            csbGetAdapter = csbClass.getMethod("getAdapter");
            csbGetActorType = csbClass.getMethod("getActorType");
            csbGetAggressor = csbClass.getMethod("getAggressor");
            csbGetAggressorPlayer = csbClass.getMethod("getAggressorPlayer");
            csbGetBetrayalCount = csbClass.getMethod("getBetrayalCount");
            csbGetRetaliationTicks = csbClass.getMethod("getRetaliationTicks");
            csbIsAlreadyRetaliating = csbClass.getMethod("isAlreadyRetaliating");

            Class<?> crClass = Class.forName(REDEEMED_EVENT, false, loader);
            crGetLevel = crClass.getMethod("getLevel");
            crGetPlayer = crClass.getMethod("getPlayer");
            crGetFormerActor = crClass.getMethod("getFormerActor");
            crGetRedeemedPerson = crClass.getMethod("getRedeemedPerson");
            crGetCharacterUuid = crClass.getMethod("getCharacterUuid");
            crGetFormerActorUuid = crClass.getMethod("getFormerActorUuid");
            crGetFormerAdapter = crClass.getMethod("getFormerAdapter");
            crGetFormerActorType = crClass.getMethod("getFormerActorType");
            crGetTransactionId = crClass.getMethod("getTransactionId");
            crGetInitialSurrenderCause = optionalMethod(crClass, "getInitialSurrenderCause");
            crGetPriorBetrayalCount = optionalMethod(crClass, "getPriorBetrayalCount");
            crIsFromDialogue = optionalMethod(crClass, "isFromDialogue");

            subscribe(csClass, MobCompatEventObserver::handleSurrendered);
            subscribe(csbClass, MobCompatEventObserver::handleSurrenderBroken);
            subscribe(crClass, MobCompatEventObserver::handleRedeemed);

            bound = true;
            statusDetail = "Bound to CharacterSurrendered/SurrenderBroken/Redeemed events";
        } catch (Throwable t) {
            bound = false;
            statusDetail = "MobCompat 0.4.1+ events absent (" + t.getClass().getSimpleName() + ")";
            McaConversations.LOGGER.debug("MobCompat 0.4.1+ event subscription skipped: {}", t.toString());
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Event> void subscribe(Class<?> rawClass, Consumer<Object> handler) {
        Class<T> eventClass = (Class<T>) rawClass.asSubclass(Event.class);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, eventClass, handler::accept);
    }

    private static void handleSurrendered(Object event) {
        if (!serverActive || event == null) {
            return;
        }
        try {
            ServerLevel level = asServerLevel(csGetLevel.invoke(event));
            Entity actor = asEntity(csGetActor.invoke(event));
            Entity identity = asEntity(csGetIdentity.invoke(event));
            ServerPlayer cause = asServerPlayer(csGetCause.invoke(event));
            UUID characterUuid = asUuid(csGetCharacterUuid.invoke(event));
            String adapter = str(csGetAdapter.invoke(event));
            String actorType = str(csGetActorType.invoke(event));
            boolean initial = Boolean.TRUE.equals(csIsInitialSurrender.invoke(event));
            String triggerReason = str(csGetTriggerReason.invoke(event));
            if (level == null || level.isClientSide()) {
                return;
            }
            MobCompatSurrenderDirector.onSurrendered(
                    level, actor, identity, cause, characterUuid, adapter, actorType, initial, triggerReason);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MobCompat surrender event handling failed; ignoring", t);
        }
    }

    private static void handleSurrenderBroken(Object event) {
        if (!serverActive || event == null) {
            return;
        }
        try {
            ServerLevel level = asServerLevel(csbGetLevel.invoke(event));
            Entity actor = asEntity(csbGetActor.invoke(event));
            Entity identity = asEntity(csbGetIdentity.invoke(event));
            UUID characterUuid = asUuid(csbGetCharacterUuid.invoke(event));
            String adapter = str(csbGetAdapter.invoke(event));
            String actorType = str(csbGetActorType.invoke(event));
            Entity aggressor = asEntity(csbGetAggressor.invoke(event));
            ServerPlayer aggressorPlayer = asServerPlayer(csbGetAggressorPlayer.invoke(event));
            int betrayalCount = asInt(csbGetBetrayalCount.invoke(event), 1);
            int retaliationTicks = asInt(csbGetRetaliationTicks.invoke(event), 0);
            boolean alreadyRetaliating = Boolean.TRUE.equals(csbIsAlreadyRetaliating.invoke(event));
            if (level == null || level.isClientSide()) {
                return;
            }
            MobCompatSurrenderDirector.onSurrenderBroken(
                    level, actor, identity, characterUuid, adapter, actorType,
                    aggressor, aggressorPlayer, betrayalCount, retaliationTicks, alreadyRetaliating);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MobCompat surrender-broken event handling failed; ignoring", t);
        }
    }

    private static void handleRedeemed(Object event) {
        if (!serverActive || event == null) {
            return;
        }
        try {
            ServerLevel level = asServerLevel(crGetLevel.invoke(event));
            ServerPlayer player = asServerPlayer(crGetPlayer.invoke(event));
            Entity formerActor = asEntity(crGetFormerActor.invoke(event));
            Entity redeemedPerson = asEntity(crGetRedeemedPerson.invoke(event));
            UUID characterUuid = asUuid(crGetCharacterUuid.invoke(event));
            UUID formerActorUuid = asUuid(crGetFormerActorUuid.invoke(event));
            String formerAdapter = str(crGetFormerAdapter.invoke(event));
            String formerActorType = str(crGetFormerActorType.invoke(event));
            UUID txId = asUuid(crGetTransactionId.invoke(event));
            String initialCause = crGetInitialSurrenderCause == null
                    ? "" : str(crGetInitialSurrenderCause.invoke(event));
            int priorBetrayals = crGetPriorBetrayalCount == null
                    ? 0 : asInt(crGetPriorBetrayalCount.invoke(event), 0);
            boolean fromDialogue = crIsFromDialogue != null
                    && Boolean.TRUE.equals(crIsFromDialogue.invoke(event));
            if (level == null || level.isClientSide() || player == null || redeemedPerson == null) {
                return;
            }
            MobCompatSurrenderDirector.onRedeemed(
                    level, player, formerActor, redeemedPerson,
                    characterUuid, formerActorUuid, formerAdapter, formerActorType,
                    txId, initialCause, priorBetrayals, fromDialogue);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MobCompat redeemed event handling failed; ignoring", t);
        }
    }

    private static Method optionalMethod(Class<?> cls, String name) {
        try {
            return cls.getMethod(name);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static ServerLevel asServerLevel(Object o) {
        return o instanceof ServerLevel lvl ? lvl : null;
    }

    private static Entity asEntity(Object o) {
        return o instanceof Entity e ? e : null;
    }

    private static ServerPlayer asServerPlayer(Object o) {
        return o instanceof ServerPlayer p ? p : null;
    }

    private static UUID asUuid(Object o) {
        return o instanceof UUID id ? id : null;
    }

    private static int asInt(Object o, int fallback) {
        return o instanceof Integer i ? i : fallback;
    }

    private static String str(Object o) {
        return o == null ? "" : o.toString();
    }
}
