package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.conversation.CloseReason;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.network.ChoiceClearS2C;
import dev.otectus.mcaconversations.network.ChoiceOfferS2C;
import dev.otectus.mcaconversations.network.ChoicePacketSink;
import dev.otectus.mcaconversations.network.ConversationClosedS2C;
import dev.otectus.mcaconversations.network.ConversationOpenedS2C;
import dev.otectus.mcaconversations.network.ConversationRef;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Physical-client packet sink, installed by client setup and never named by common code.
 *
 * <p>It also keeps the one thing an incoming offer cannot say for itself: which villager this client
 * is looking at. The offer packet carries no identity, so the open interaction screen supplies it,
 * and everything the offer leaves behind is named after that villager rather than after nobody.
 *
 * <p>Since protocol 4 it additionally keeps the <em>handle</em> the server named when it accepted the
 * discussion. That is what every outgoing packet quotes back, and what lets an incoming one be
 * recognised as belonging to a conversation this client has already left. The small ring of
 * {@linkplain #CLOSED dismissed handles} completes it: a delayed open or offer for a window the
 * player has already closed is dropped rather than resurrecting it (spec §7).
 */
public final class ClientChoiceMessages implements ChoicePacketSink {

    public static final ClientChoiceMessages INSTANCE = new ClientChoiceMessages();

    private static final ClientChoiceState STATE = new ClientChoiceState();
    private static Object connection;
    private static Object screen;
    private static UUID screenVillagerId;
    private static UUID lastVillagerId;
    private static boolean screenShown;
    private static Object childScreen;
    private static UUID childVillagerId;
    private static boolean childShown;

    /**
     * How many dismissed discussions to remember. Bounded on purpose: this only has to outlive the
     * packets already in flight for a window that has just closed, and an unbounded set would grow
     * for as long as a connection lasts.
     */
    private static final int REMEMBERED_CLOSES = 32;
    private static final Set<UUID> CLOSED = new LinkedHashSet<>();

    private static UUID handleSessionId;
    private static UUID handleVillagerId;
    private static boolean retiredByServer;

    private ClientChoiceMessages() {
    }

    public static ClientChoiceState state() {
        synchronizeConnection();
        synchronizeScreen();
        return STATE;
    }

    /**
     * Claims the graphical frontend for the villager an interaction screen was opened for.
     *
     * <p>Called from the screen's own constructor, so the claim is in place before the first offer
     * for it can arrive. A new screen inherits nothing: whatever the previous one left behind
     * belonged to the conversation that ended with it, and is dropped here rather than lingering to
     * be shown to whoever is spoken to next.
     */
    public static void screenOpened(Object owner, UUID villagerId) {
        screenOpened(owner, villagerId, false);
    }

    /**
     * Claims the graphical frontend for the villager an interaction screen was opened for.
     *
     * <p>When {@code preserveSameVillagerLedger} is {@code true} and the previous claim belonged
     * to the exact same villager (e.g. pending-to-generic binding or approved RPG transfer), any
     * valid in-flight offer and utterance ledger for that villager are preserved instead of wiped
     * twice (C03).
     */
    public static void screenOpened(Object owner, UUID villagerId, boolean preserveSameVillagerLedger) {
        if (owner == null) {
            return;
        }
        boolean sameVillager = preserveSameVillagerLedger
                && villagerId != null
                && villagerId.equals(screenVillagerId != null ? screenVillagerId : lastVillagerId);
        if (screen != owner && !sameVillager) {
            STATE.clearLocal(ConversationSession.Frontend.GUI);
            ClientUtteranceLedger.get().screenOpened();
        }
        clearChildScreen();
        screen = owner;
        screenVillagerId = villagerId;
        lastVillagerId = villagerId;
        screenShown = false;
    }

    /** Releases the claim when that screen closes. A screen may only release its own. */
    public static void screenClosed(Object owner) {
        if (owner != null && screen != owner) {
            return;
        }
        clearChildScreen();
        screen = null;
        screenVillagerId = null;
        screenShown = false;
    }

    /**
     * Parks the active conversation claim beneath a companion child screen (such as a villager's
     * quest or crime screen) so the presence heartbeat stays alive while the player browses it.
     */
    public static void registerChildScreen(Object child, UUID villagerId) {
        if (child == null || screen == null) {
            return;
        }
        if (villagerId != null && screenVillagerId != null && !villagerId.equals(screenVillagerId)) {
            return;
        }
        childScreen = child;
        childVillagerId = villagerId != null ? villagerId : screenVillagerId;
        childShown = false;
    }

    /** Clears a previously registered companion child screen if it is still the active child. */
    public static void unregisterChildScreen(Object child) {
        if (child == null || childScreen == child) {
            clearChildScreen();
        }
    }

    private static void clearChildScreen() {
        childScreen = null;
        childVillagerId = null;
        childShown = false;
    }

    /**
     * The name to put on an outgoing packet about {@code villagerId}.
     *
     * <p>The session travels only when the handle this client holds is actually for that villager.
     * Quoting a handle at the wrong villager would be a claim the server has to refuse, and the
     * honest alternative — naming the villager alone — is exactly what an unmanaged frontend sends.
     */
    public static ConversationRef refFor(UUID villagerId) {
        // A handle belongs to the connection that announced it: never quote one on the next server.
        synchronizeConnection();
        UUID session = handleSessionId;
        if (session != null && (villagerId == null || villagerId.equals(handleVillagerId))) {
            return new ConversationRef(session, handleVillagerId != null ? handleVillagerId : villagerId);
        }
        return ConversationRef.ofVillager(villagerId);
    }

    /** The discussion this client is in, or {@link ConversationRef#NONE} when it is in none. */
    public static ConversationRef currentRef() {
        // Asked every tick by the presence heartbeat, often before anything else has touched state()
        // on a new connection; without this it went on quoting the previous server's discussion.
        synchronizeConnection();
        UUID session = handleSessionId;
        return session == null ? ConversationRef.NONE : new ConversationRef(session, handleVillagerId);
    }

    /**
     * Forgets the current handle because this client has just asked for it to end.
     *
     * <p>Called from the screen teardown that sends the close, so the heartbeat stops with the
     * window rather than one round trip later, and so a delayed offer for the dismissed discussion
     * has something to be recognised against before the server's own terminal packet arrives.
     */
    public static void forgetHandle() {
        remember(handleSessionId);
        handleSessionId = null;
        handleVillagerId = null;
    }

    private static void remember(UUID sessionId) {
        if (sessionId == null) {
            return;
        }
        CLOSED.add(sessionId);
        while (CLOSED.size() > REMEMBERED_CLOSES) {
            java.util.Iterator<UUID> oldest = CLOSED.iterator();
            oldest.next();
            oldest.remove();
        }
    }

    /**
     * Whether a packet naming {@code ref} is still this client's business.
     *
     * <p>Three answers collapse into one: a packet that names no discussion is judged the way it was
     * before handles existed; one that names a dismissed discussion is dropped; one that names a
     * discussion other than the live one is dropped. A client that somehow has no handle yet accepts
     * the packet and adopts what it says, because the alternative is a screen that never updates.
     */
    private static boolean addressedToUs(ConversationRef ref) {
        if (ref == null || !ref.identified()) {
            return true;
        }
        if (CLOSED.contains(ref.sessionId())) {
            return false;
        }
        return handleSessionId == null || handleSessionId.equals(ref.sessionId());
    }

    static Object claimedScreenForTest() {
        return screen;
    }

    static UUID claimedVillagerForTest() {
        return screenVillagerId;
    }

    static Object claimedChildScreenForTest() {
        return childScreen;
    }

    static boolean isClaimedOwnerForTest(Object candidateScreen) {
        return candidateScreen != null && screen != null && candidateScreen == screen;
    }

    static boolean isPresenceHeldForTest(Object candidateScreen) {
        if (candidateScreen == null) {
            return false;
        }
        if (screen != null && (candidateScreen == screen || candidateScreen == childScreen)) {
            return true;
        }
        return candidateScreen instanceof net.minecraft.client.gui.screens.ChatScreen
                && STATE.activeFor(ConversationSession.Frontend.CHAT);
    }

    /** True when {@code sessionId} is in this connection's recently closed/retired ring. */
    public static boolean isSessionClosed(UUID sessionId) {
        synchronizeConnection();
        return sessionId != null && CLOSED.contains(sessionId);
    }

    /** True when this client holds an active, matching host or child screen for {@code villagerId}. */
    public static boolean hasAuthorizedHostFor(UUID villagerId) {
        synchronizeConnection();
        synchronizeScreen();
        if (villagerId == null) {
            return false;
        }
        return (screen != null && villagerId.equals(screenVillagerId))
                || (childScreen != null && villagerId.equals(childVillagerId));
    }

    /** The villager whose interaction screen is open on this client, or null if none is. */
    public static UUID screenVillagerId() {
        synchronizeScreen();
        return screenVillagerId;
    }

    /** The villager whose interaction screen was opened last on this connection, open or not. */
    public static UUID lastVillagerId() {
        synchronizeConnection();
        return lastVillagerId;
    }

    /** True when {@code candidateScreen} is an active GUI or chat dialogue owned by Conversations. */
    public static boolean isOwnedDialogueScreen(Object candidateScreen) {
        synchronizeConnection();
        synchronizeScreen();
        if (candidateScreen == null) {
            return false;
        }
        if (screen != null && candidateScreen == screen) {
            return true;
        }
        return candidateScreen instanceof net.minecraft.client.gui.screens.ChatScreen
                && STATE.activeFor(ConversationSession.Frontend.CHAT);
    }

    /** True when {@code candidateScreen} is a companion child screen parked over an active dialogue screen. */
    public static boolean isChildDialogueScreen(Object candidateScreen) {
        synchronizeConnection();
        synchronizeScreen();
        return candidateScreen != null && childScreen != null && candidateScreen == childScreen;
    }

    /**
     * True while {@code candidateScreen} should keep the GUI presence heartbeat alive: either the
     * owned dialogue host screen itself, or a registered companion child screen parked over it.
     */
    public static boolean isPresenceHeldScreen(Object candidateScreen) {
        synchronizeConnection();
        synchronizeScreen();
        return isPresenceHeldForTest(candidateScreen);
    }

    /**
     * Reconciles the claim against the window.
     *
     * <p>A screen that is swapped out rather than closed — MCA's family tree button, a disconnect
     * dialog — never runs its close path, so the claim is also checked against what is actually
     * displayed. The {@code screenShown} latch is what makes that safe during construction: a screen
     * claims before {@code setScreen} installs it, and a claim that has never been displayed is not
     * yet evidence of anything. A companion screen registered via {@link #registerChildScreen}
     * follows the same latch while temporarily parked over the host screen.
     */
    private static void synchronizeScreen() {
        if (screen == null) {
            clearChildScreen();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        reconcileScreen(mc.screen);
    }

    static void reconcileScreen(Object current) {
        if (screen == null) {
            clearChildScreen();
            return;
        }
        if (current == screen) {
            screenShown = true;
            if (childShown) {
                clearChildScreen();
            }
            return;
        }
        if (childScreen != null) {
            if (current == childScreen) {
                childShown = true;
                return;
            }
            if (!childShown) {
                return;
            }
            clearChildScreen();
        } else if (!screenShown) {
            return;
        }
        screen = null;
        screenVillagerId = null;
        screenShown = false;
        STATE.clearLocal(ConversationSession.Frontend.GUI);
    }

    /** Explicit disconnect/world-change cleanup so no screen, connection, or villager leaks on title screen. */
    public static void onDisconnected() {
        STATE.resetConnection();
        ClientDialogueHistory.clear();
        ClientUtteranceLedger.get().clear();
        clearChildScreen();
        screen = null;
        screenVillagerId = null;
        lastVillagerId = null;
        screenShown = false;
        handleSessionId = null;
        handleVillagerId = null;
        lapseLoggedFor = -1L;
        CLOSED.clear();
        connection = null;
        dev.otectus.mcaconversations.conversation.TalkInitDispatch.reset();
        dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.clear();
        dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.clearAll();
        dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride.clearSessionState();
        dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient.clear();
    }

    private static void synchronizeConnection() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        Object current = mc.getConnection();
        if (connection != current) {
            STATE.resetConnection();
            // A new connection is a new sequence of revisions and a new set of conversations, so the
            // delivered history goes with the old one. This is also the disconnect and world-change
            // path: leaving a world leaves nothing behind in memory to be re-read later.
            ClientDialogueHistory.clear();
            ClientUtteranceLedger.get().clear();
            clearChildScreen();
            screen = null;
            screenVillagerId = null;
            lastVillagerId = null;
            screenShown = false;
            handleSessionId = null;
            handleVillagerId = null;
            lapseLoggedFor = -1L;
            // Handles are minted per server lifetime, so a new connection's cannot collide with the
            // old one's and there is nothing left to recognise.
            CLOSED.clear();
            connection = current;
            dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.clear();
            dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.clearAll();
            dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride.clearSessionState();
        }
    }

    @Override
    public void offer(ChoiceOfferS2C message) {
        accept(message);
    }

    @Override
    public void clear(ChoiceClearS2C message) {
        applyClear(message);
    }

    @Override
    public void opened(ConversationOpenedS2C message) {
        synchronizeConnection();
        if (!message.handle().identified() || CLOSED.contains(message.handle().sessionId())) {
            // A delayed acceptance of a window the player already dismissed. Adopting it would give
            // the client a live handle for a conversation that is over.
            return;
        }
        handleSessionId = message.handle().sessionId();
        handleVillagerId = message.handle().villagerId();
        dev.otectus.mcaconversations.client.dialogue.dev.DialogueTraceLog.record(
                dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient.currentClientTick(),
                "session.open",
                "session=" + dev.otectus.mcaconversations.client.dialogue.dev.DialogueTraceLog.shortUuid(handleSessionId)
                        + " villager=" + dev.otectus.mcaconversations.client.dialogue.dev.DialogueTraceLog.shortUuid(handleVillagerId));
        dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.onSessionOpened(message.handle());
    }

    @Override
    public void townsteadActions(dev.otectus.mcaconversations.network.TownsteadSpecialActionsS2C message) {
        synchronizeConnection();
        dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient.accept(message);
    }

    @Override
    public void nativeDialogueOpen(dev.otectus.mcaconversations.network.NativeNpcDialogueOpenS2C message) {
        synchronizeConnection();
        NativeNpcDialogueScreen.handleOpen(message);
    }

    @Override
    public void nativeDialogueClose(dev.otectus.mcaconversations.network.NativeNpcDialogueCloseS2C message) {
        synchronizeConnection();
        NativeNpcDialogueScreen.handleClose(message);
    }

    @Override
    public void closed(ConversationClosedS2C message) {
        synchronizeConnection();
        UUID session = message.handle().sessionId();
        remember(session);
        if (session == null || !session.equals(handleSessionId)) {
            // A close for a discussion this client has already replaced. Retiring anything here
            // would close the window the player is looking at because the previous one ended.
            return;
        }
        UUID villager = handleVillagerId;
        handleSessionId = null;
        handleVillagerId = null;
        if (villager == null || villager.equals(screenVillagerId())) {
            clearChildScreen();
            STATE.clearLocal(ConversationSession.Frontend.GUI);
            explain(message.reason());
            closeHostScreen();
            if (screen != null && Minecraft.getInstance().screen != screen) {
                screen = null;
                screenVillagerId = null;
                screenShown = false;
            }
        }
        STATE.clearLocal(ConversationSession.Frontend.CHAT);
    }

    /**
     * Says why the conversation ended, where a refused answer would have said why it lapsed.
     *
     * <p>The same action-bar line and the same sentences: an ending the player can see the cause of —
     * they walked too far, the villager cannot carry on — reads better than a window that simply
     * vanishes. Endings the player caused themselves say nothing at all; being told "you closed this"
     * for closing it is noise.
     */
    private static void explain(CloseReason reason) {
        String key = explanationOf(reason);
        Minecraft minecraft = Minecraft.getInstance();
        if (key != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.translatable(key), true);
        }
    }

    /**
     * The translation key an ending is explained with, or null for one said in silence.
     *
     * <p>Mostly a reuse rather than a new set of strings: the player does not need one wording for
     * "you are too far apart to go on" when an answer is refused and another when the window closes a
     * second later. Reasons with nothing useful to say — the player closed it, they turned to
     * somebody else, the conversation simply finished — map to null.
     *
     * <p>Being taken over is the one ending that gets a sentence of its own. "They can't carry on the
     * conversation right now" is true of a villager who is dead, gone or fleeing and is exactly wrong
     * here: the villager is standing right there, carrying on the conversation, with somebody else.
     *
     * <p>Pure: a reason in, a key out, no client state touched, so the mapping can be asserted
     * against the shipped language files.
     */
    static String explanationOf(CloseReason reason) {
        if (reason == null) {
            return null;
        }
        if (reason == CloseReason.TAKEN_OVER) {
            return "gui.mcaconversations.responses.taken_over";
        }
        ChoiceClearS2C.Reason spoken = switch (reason) {
            case OUT_OF_RANGE, DIMENSION_CHANGED -> ChoiceClearS2C.Reason.OUT_OF_RANGE;
            case SPEAKER_DEAD, SPEAKER_UNAVAILABLE, ENTITY_UNLOADED, ATTACKED, DANGER ->
                    ChoiceClearS2C.Reason.SPEAKER_UNAVAILABLE;
            case CONTENT_RELOADED -> ChoiceClearS2C.Reason.CONTENT_RELOADED;
            case CONTAINED_ERROR -> ChoiceClearS2C.Reason.EXECUTION_FAILED;
            default -> null;
        };
        return spoken == null ? null : explanationKey(spoken);
    }

    /**
     * Closes the window the ended discussion was being read in (spec §4.6).
     *
     * <p>Through the screen's own close path, not {@code setScreen(null)}: MCA's interaction screen
     * ends its own interaction from there, and skipping it would leave MCA believing the player is
     * still standing in a conversation that no longer exists. The re-entrant teardown that follows is
     * exactly the ordinary one, minus the outbound close — {@link #retiredByServer()} is what tells
     * it not to send the server a close for a discussion the server has just ended.
     *
     * <p>Only the claimed interaction screen, and only while it is the window actually on top. A
     * terminal packet must never be able to dismiss a screen this mod does not own.
     */
    private static void closeHostScreen() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(screen instanceof net.minecraft.client.gui.screens.Screen host) || minecraft.screen != host) {
            return;
        }
        closeHost(host);
    }

    static void closeHost(net.minecraft.client.gui.screens.Screen host) {
        if (host == null) {
            return;
        }
        retiredByServer = true;
        try {
            if (host instanceof DialogueHostScreen closeable) {
                closeable.mcaconversations$closeFromServer();
            } else {
                host.onClose();
            }
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER
                    .debug("could not close the window of an ended conversation", t);
        } finally {
            retiredByServer = false;
        }
    }

    /**
     * True while a window is closing because the server said the discussion is over.
     *
     * <p>The teardown in that window then skips the close it would otherwise send. Not merely
     * redundant: that close names a handle the server has already retired, and the honest client
     * behaviour for an ending it was told about is to acknowledge nothing.
     */
    public static boolean retiredByServer() {
        return retiredByServer;
    }

    public static void accept(ChoiceOfferS2C message) {
        synchronizeConnection();
        if (!addressedToUs(message.handle())) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        long tick = minecraft.player == null ? 0L : minecraft.player.tickCount;
        // Only the graphical frontend has a screen, and a graphical offer belongs to the villager
        // that screen was opened for. A chat offer names no villager here; nothing on this client
        // claims one.
        UUID owner = message.frontend() == ConversationSession.Frontend.GUI ? screenVillagerId() : null;
        STATE.accept(new ClientChoiceState.ClientChoiceOffer(message.revision(), owner,
                message.questionId(), message.answerIds(), message.frontend(), tick,
                message.handle().sessionId(), message.utteranceSeq()));
    }

    /** Offers already reported as having waited out their grace, so each is logged once. */
    private static long lapseLoggedFor = -1L;

    /**
     * Whether the graphical card may be answered now (feedback remediation §2.1).
     *
     * <p>Asked by the screen every frame and before every selection. A superseded offer is retired
     * here exactly as a {@code SUPERSEDED} clear would retire it; a lapsed one is answerable and
     * names both identities in one debug line, so a correlation bug shows up in a log instead of as a
     * frozen card.
     */
    public static UtteranceAgreement.Verdict agreement() {
        ClientChoiceState.ClientChoiceOffer offer = STATE.offer().orElse(null);
        if (offer == null || offer.frontend() != ConversationSession.Frontend.GUI) {
            return UtteranceAgreement.Verdict.ACTIONABLE;
        }
        Minecraft minecraft = Minecraft.getInstance();
        long tick = minecraft.player == null ? offer.receivedClientTick() : minecraft.player.tickCount;
        UtteranceAgreement.Displayed displayed = ClientUtteranceLedger.get().lastDisplayed().orElse(null);
        UtteranceAgreement.Verdict verdict = UtteranceAgreement.decide(offer.utteranceSeq(), offer.identity(),
                displayed, Math.max(0L, tick - offer.receivedClientTick()), UtteranceAgreement.GRACE_TICKS);
        if (verdict == UtteranceAgreement.Verdict.SUPERSEDED) {
            STATE.clear(offer.revision(), ChoiceClearS2C.Reason.SUPERSEDED);
        } else if (verdict == UtteranceAgreement.Verdict.LAPSED && lapseLoggedFor != offer.revision()) {
            lapseLoggedFor = offer.revision();
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "offer {} named line {}/{} but the screen shows {}; answering anyway after {} ticks",
                    offer.revision(), offer.identity(), offer.utteranceSeq(), displayed,
                    UtteranceAgreement.GRACE_TICKS);
        }
        return verdict;
    }

    public static void applyClear(ChoiceClearS2C message) {
        synchronizeConnection();
        if (!addressedToUs(message.handle())) {
            // A refusal addressed to a conversation this client has left. The revision watermark
            // alone could not tell it from a refusal of the card on screen.
            return;
        }
        // Read before the clear, because the state that knows which frontend lapsed is the state
        // about to be emptied.
        ConversationSession.Frontend frontend = STATE.offer()
                .map(ClientChoiceState.ClientChoiceOffer::frontend)
                .orElseGet(() -> STATE.lapse().map(ClientChoiceState.Lapse::frontend).orElse(null));
        boolean changed = STATE.clear(message.revision(), message.reason());
        // The outcome the player was told, recorded against the reply it answers, before anything
        // else acts on the clear.
        ClientDialogueHistory.resolved(message.revision(), message.reason());
        Minecraft minecraft = Minecraft.getInstance();
        if (changed && message.reason().explained() && minecraft.player != null) {
            minecraft.player.displayClientMessage(explanation(message.reason()), true);
            // Under MCA_ORIGINAL the graphical menu is MCA's, and narrating over it would announce
            // the same lapse twice. A chat offer is a separate frontend that Conversations owns
            // whatever the dialogue style is, so it still narrates.
            if (ClientChoiceController.conversationsDialogueEnabled()
                    || frontend == ConversationSession.Frontend.CHAT) {
                DialogueChoiceNarrator.lapsed(message.reason());
            }
        }
    }

    /** The sentence a refused answer is explained with. One per reason; never a generic lapse. */
    public static Component explanation(ChoiceClearS2C.Reason reason) {
        return Component.translatable(explanationKey(reason));
    }

    /** The translation key behind {@link #explanation}, so an ending can reuse it by name. */
    static String explanationKey(ChoiceClearS2C.Reason reason) {
        return switch (reason) {
            case CONTENT_RELOADED -> "gui.mcaconversations.responses.content_reloaded";
            case SPEAKER_UNAVAILABLE -> "gui.mcaconversations.responses.speaker_unavailable";
            case OUT_OF_RANGE -> "gui.mcaconversations.responses.out_of_range";
            case REQUIREMENTS_CHANGED -> "gui.mcaconversations.responses.requirements_changed";
            case EXECUTION_FAILED -> "gui.mcaconversations.responses.execution_failed";
            default -> "gui.mcaconversations.responses.expired";
        };
    }

    /** The one action a lapse shell offers: a revalidated way back, or simply out. */
    public static Component action(ClientChoiceState.Lapse lapse) {
        return Component.translatable(lapse.backToTopics()
                ? "gui.mcaconversations.responses.back_to_topics"
                : "gui.mcaconversations.responses.close");
    }
}
