package dev.otectus.mcaconversations.compat.romantic;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.RomanticExpansion;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Reflection-only {@link MinecraftForge#EVENT_BUS} listener for Romantic Expansion lifecycle
 * events, running at {@link EventPriority#LOWEST} with {@code receiveCanceled = false} so external
 * cancellations prevent false confirmations and mutations defer to authoritative MCA re-reads.
 */
public final class RomanticExpansionEventObserver {

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);
    private static volatile boolean serverActive = false;

    private static Method propRespResponder;
    private static Method propRespProposer;
    private static Method propRespAccepted;

    private static Method marPlayerA;
    private static Method marPlayerB;
    private static Method marChangeType;

    private static Method affOwner;
    private static Method affTarget;
    private static Method affOld;
    private static Method affNew;
    private static Method affReason;

    private static Method romPlayer;
    private static Method romPartner;
    private static Method romEventId;

    private static Method umbPlayerA;
    private static Method umbPlayerB;

    private RomanticExpansionEventObserver() {
    }

    public static void serverStarted(boolean bridgeAvailable) {
        serverActive = bridgeAvailable;
        if (bridgeAvailable) {
            installOnce();
        }
    }

    public static void serverStopped() {
        serverActive = false;
    }

    private static void installOnce() {
        if (!INSTALLED.compareAndSet(false, true)) {
            return;
        }
        try {
            ClassLoader loader = RomanticExpansionEventObserver.class.getClassLoader();

            Class<?> cPropResp = Class.forName(RomanticExpansionBinding.C_EVT_PROPOSAL_RESP, false, loader);
            propRespResponder = cPropResp.getMethod("getResponder");
            propRespProposer = cPropResp.getMethod("getProposer");
            propRespAccepted = cPropResp.getMethod("isAccepted");

            Class<?> cMar = Class.forName(RomanticExpansionBinding.C_EVT_MARRIAGE_CHANGED, false, loader);
            marPlayerA = cMar.getMethod("getPlayerA");
            marPlayerB = cMar.getMethod("getPlayerB");
            marChangeType = cMar.getMethod("getChangeType");

            Class<?> cAff = Class.forName(RomanticExpansionBinding.C_EVT_AFFECTION_CHANGED, false, loader);
            affOwner = cAff.getMethod("getAffectionOwner");
            affTarget = cAff.getMethod("getTarget");
            affOld = cAff.getMethod("getOldValue");
            affNew = cAff.getMethod("getNewValue");
            affReason = cAff.getMethod("getReason");

            Class<?> cRom = Class.forName(RomanticExpansionBinding.C_EVT_ROMANTIC_EVENT, false, loader);
            romPlayer = cRom.getMethod("getPlayer");
            romPartner = cRom.getMethod("getPartner");
            romEventId = cRom.getMethod("getEventId");

            Class<?> cUmb = Class.forName(RomanticExpansionBinding.C_EVT_UMBRELLA_EST, false, loader);
            umbPlayerA = cUmb.getMethod("getPlayerA");
            umbPlayerB = cUmb.getMethod("getPlayerB");

            subscribeLowest(cPropResp, RomanticExpansionEventObserver::onProposalResponded);
            subscribeLowest(cMar, RomanticExpansionEventObserver::onMarriageChanged);
            subscribeLowest(cAff, RomanticExpansionEventObserver::onAffectionChanged);
            subscribeLowest(cRom, RomanticExpansionEventObserver::onRomanticEvent);
            subscribeLowest(cUmb, RomanticExpansionEventObserver::onUmbrellaEstablished);
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("Romantic Expansion event subscription failed; observer inactive", t);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Event> void subscribeLowest(Class<?> rawClass, Consumer<Object> handler) {
        Class<T> eventClass = (Class<T>) rawClass.asSubclass(Event.class);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, eventClass, handler::accept);
    }

    private static void onProposalResponded(Object event) {
        if (!serverActive || event == null) {
            return;
        }
        try {
            if (propRespResponder.invoke(event) instanceof ServerPlayer responder
                    && propRespProposer.invoke(event) instanceof ServerPlayer proposer) {
                boolean accepted = Boolean.TRUE.equals(propRespAccepted.invoke(event));
                RomanticExpansion.onProposalResponded(responder, proposer.getUUID(), accepted);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void onMarriageChanged(Object event) {
        if (!serverActive || event == null) {
            return;
        }
        try {
            if (marPlayerA.invoke(event) instanceof ServerPlayer a
                    && marPlayerB.invoke(event) instanceof ServerPlayer b) {
                Object typeObj = marChangeType.invoke(event);
                String type = typeObj instanceof Enum<?> e ? e.name() : String.valueOf(typeObj);
                RomanticExpansion.onMarriageChanged(a, b.getUUID(), type);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void onAffectionChanged(Object event) {
        if (!serverActive || event == null) {
            return;
        }
        try {
            if (affOwner.invoke(event) instanceof ServerPlayer owner
                    && affTarget.invoke(event) instanceof ServerPlayer target) {
                int oldV = ((Number) affOld.invoke(event)).intValue();
                int newV = ((Number) affNew.invoke(event)).intValue();
                Object reasonObj = affReason.invoke(event);
                String reason = reasonObj instanceof Enum<?> e ? e.name() : String.valueOf(reasonObj);
                RomanticExpansion.onAffectionChanged(owner, target.getUUID(), oldV, newV, reason);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void onRomanticEvent(Object event) {
        if (!serverActive || event == null) {
            return;
        }
        try {
            if (romPlayer.invoke(event) instanceof ServerPlayer player
                    && romPartner.invoke(event) instanceof ServerPlayer partner) {
                String eventId = String.valueOf(romEventId.invoke(event));
                RomanticExpansion.onRomanticEventTriggered(player, partner.getUUID(), eventId);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void onUmbrellaEstablished(Object event) {
        if (!serverActive || event == null) {
            return;
        }
        try {
            if (umbPlayerA.invoke(event) instanceof ServerPlayer a
                    && umbPlayerB.invoke(event) instanceof ServerPlayer b) {
                RomanticExpansion.onSharedUmbrellaEstablished(a, b.getUUID());
            }
        } catch (Throwable ignored) {
        }
    }
}
