package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.client.dialogue.ConfirmationArming;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicMenuModel;
import dev.otectus.mcaconversations.client.dialogue.dev.DialogueTraceLog;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite for C01 (single Talk/route ownership authority across modern 0.8.x and legacy
 * 0.7.x Townstead) and C04 (no first-frame flash while pending/Townstead-RPG, non-clickable
 * loading state, localized retry, held opening input release).
 */
class TalkOwnershipCoordinatorTest {

    private static final ResourceLocation OVERWORLD = ResourceLocation.tryParse("minecraft:overworld");

    @AfterEach
    void tearDown() {
        TalkOwnershipCoordinator.resetForTest();
        TownsteadSpecialActionsClient.resetForTest();
        DialogueTraceLog.clear();
        DialogueTraceLog.setEnabled(false);
    }

    @Test
    void resolvesEffectiveOwnerAcrossRoutesAndPreferences() {
        // Townstead absent: Conversations always owns immediately.
        assertEquals(TalkOwnershipCoordinator.EffectiveOwner.CONVERSATIONS,
                TalkOwnershipCoordinator.resolveOwner(
                        TalkOwnershipCoordinator.RouteStatus.NOT_NEEDED,
                        DialogueMenuResolver.Choice.CONVERSATIONS));

        // While route is pending: NEVER claim Conversations presentation (prevents C04 first-frame flash).
        assertEquals(TalkOwnershipCoordinator.EffectiveOwner.UNRESOLVED,
                TalkOwnershipCoordinator.resolveOwner(
                        TalkOwnershipCoordinator.RouteStatus.PENDING,
                        DialogueMenuResolver.Choice.CONVERSATIONS));

        // Generic route respects resolved preference cleanly.
        assertEquals(TalkOwnershipCoordinator.EffectiveOwner.CONVERSATIONS,
                TalkOwnershipCoordinator.resolveOwner(
                        TalkOwnershipCoordinator.RouteStatus.GENERIC,
                        DialogueMenuResolver.Choice.CONVERSATIONS));
        assertEquals(TalkOwnershipCoordinator.EffectiveOwner.TOWNSTEAD_RPG,
                TalkOwnershipCoordinator.resolveOwner(
                        TalkOwnershipCoordinator.RouteStatus.GENERIC,
                        DialogueMenuResolver.Choice.TOWNSTEAD_RPG));

        // Native (Persona/story/costume), Silent (werewolf), Deferred, or Timed-Out always stay native.
        for (TalkOwnershipCoordinator.RouteStatus nonGeneric : List.of(
                TalkOwnershipCoordinator.RouteStatus.NATIVE,
                TalkOwnershipCoordinator.RouteStatus.SILENT,
                TalkOwnershipCoordinator.RouteStatus.DEFERRED,
                TalkOwnershipCoordinator.RouteStatus.TIMED_OUT)) {
            assertEquals(TalkOwnershipCoordinator.EffectiveOwner.NATIVE_PASSTHROUGH,
                    TalkOwnershipCoordinator.resolveOwner(nonGeneric, DialogueMenuResolver.Choice.CONVERSATIONS),
                    "Non-generic route " + nonGeneric + " must remain native passthrough");
        }
    }

    @Test
    void selectsExactSingleTalkDispatchPlanForModernLegacyAndAbsentTownstead() {
        // Pending or silent never dispatches.
        assertEquals(TalkOwnershipCoordinator.TalkDispatchPlan.NONE,
                TalkOwnershipCoordinator.decideTalkDispatch(
                        TalkOwnershipCoordinator.EffectiveOwner.UNRESOLVED,
                        TalkOwnershipCoordinator.RouteStatus.PENDING, true, false, true));
        assertEquals(TalkOwnershipCoordinator.TalkDispatchPlan.NONE,
                TalkOwnershipCoordinator.decideTalkDispatch(
                        TalkOwnershipCoordinator.EffectiveOwner.NATIVE_PASSTHROUGH,
                        TalkOwnershipCoordinator.RouteStatus.SILENT, true, false, true));

        // Modern 0.8.2 + Conversations preference -> MCA Talk button with scoped config override.
        assertEquals(TalkOwnershipCoordinator.TalkDispatchPlan.MCA_BUTTON_WITH_SCOPED_OVERRIDE,
                TalkOwnershipCoordinator.decideTalkDispatch(
                        TalkOwnershipCoordinator.EffectiveOwner.CONVERSATIONS,
                        TalkOwnershipCoordinator.RouteStatus.GENERIC, true, false, true));

        // Legacy 0.7.6 + Conversations preference -> priority-900 direct init before Townstead 1000 mixin.
        assertEquals(TalkOwnershipCoordinator.TalkDispatchPlan.LEGACY_DIRECT_INIT,
                TalkOwnershipCoordinator.decideTalkDispatch(
                        TalkOwnershipCoordinator.EffectiveOwner.CONVERSATIONS,
                        TalkOwnershipCoordinator.RouteStatus.GENERIC, true, true, true));
        assertEquals(TalkOwnershipCoordinator.TalkDispatchPlan.NONE,
                TalkOwnershipCoordinator.decideTalkDispatch(
                        TalkOwnershipCoordinator.EffectiveOwner.CONVERSATIONS,
                        TalkOwnershipCoordinator.RouteStatus.GENERIC, true, true, false),
                "Legacy direct init must fail closed if init network handle is unresolved");

        // User prefers Townstead RPG or native villager -> native button without overriding Townstead.
        assertEquals(TalkOwnershipCoordinator.TalkDispatchPlan.NATIVE_TOWNSTEAD_BUTTON,
                TalkOwnershipCoordinator.decideTalkDispatch(
                        TalkOwnershipCoordinator.EffectiveOwner.TOWNSTEAD_RPG,
                        TalkOwnershipCoordinator.RouteStatus.GENERIC, true, false, true));
        assertEquals(TalkOwnershipCoordinator.TalkDispatchPlan.NATIVE_TOWNSTEAD_BUTTON,
                TalkOwnershipCoordinator.decideTalkDispatch(
                        TalkOwnershipCoordinator.EffectiveOwner.NATIVE_PASSTHROUGH,
                        TalkOwnershipCoordinator.RouteStatus.NATIVE, true, false, true));
    }

    @Test
    void pendingHostBlocksConversationsPresentationUntilGenericRouteReplyAndDropsOnRevocation() {
        Object host = new Object();
        Object conn = new Object();
        UUID villager = UUID.randomUUID();
        var ctx = TalkOwnershipCoordinator.createForTest(
                host, conn, OVERWORLD, villager, 42,
                true, false, DialogueMenuResolver.Choice.CONVERSATIONS, 100L);

        assertTrue(ctx.isRoutePending());
        assertFalse(ctx.allowsConversationsPresentation(),
                "C04: must not activate Cinematic presentation while route is pending");

        // Generic reply resolves ownership to CONVERSATIONS.
        TalkOwnershipCoordinator.onRouteReply(ctx.openToken(), InteractionPolicy.Route.GENERIC, 1L);
        assertTrue(ctx.allowsConversationsPresentation());
        assertEquals(TalkOwnershipCoordinator.TalkUiState.LOADING, ctx.talkUiState(true, false));

        // Unsolicited revocation immediately withdraws Conversations ownership.
        TalkOwnershipCoordinator.onRouteRevoked(villager, 42, 2L);
        assertFalse(ctx.allowsConversationsPresentation());
        assertEquals(TalkOwnershipCoordinator.EffectiveOwner.NATIVE_PASSTHROUGH, ctx.effectiveOwner());

        // Stale route reply for an old open token cannot re-claim a newer host.
        Object nextHost = new Object();
        var nextCtx = TalkOwnershipCoordinator.createForTest(
                nextHost, conn, OVERWORLD, villager, 42,
                true, false, DialogueMenuResolver.Choice.CONVERSATIONS, 105L);
        TalkOwnershipCoordinator.onRouteReply(ctx.openToken(), InteractionPolicy.Route.GENERIC, 3L);
        assertTrue(nextCtx.isRoutePending(), "Stale openToken reply must not affect newer host");
    }

    @Test
    void townsteadRpgPreferenceNeverAllowsConversationsPresentationOnGenericRoute() {
        Object host = new Object();
        Object conn = new Object();
        UUID villager = UUID.randomUUID();
        var ctx = TalkOwnershipCoordinator.createForTest(
                host, conn, OVERWORLD, villager, 7,
                true, false, DialogueMenuResolver.Choice.TOWNSTEAD_RPG, 10L);

        TalkOwnershipCoordinator.onRouteReply(ctx.openToken(), InteractionPolicy.Route.GENERIC, 1L);
        assertEquals(TalkOwnershipCoordinator.EffectiveOwner.TOWNSTEAD_RPG, ctx.effectiveOwner());
        assertFalse(ctx.allowsConversationsPresentation(),
                "C04: Conversations presentation/HUD/camera must stay inactive when Townstead RPG is preferred");
    }

    @Test
    void loadingPlaceholderIsNonInteractiveAndRetryIsActionable() {
        UUID villager = UUID.randomUUID();
        CinematicMenuModel.Snapshot loadingSnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villager, Component.literal("Nora"), "main", "", List.of(), null, null,
                Set.of(), "", "", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null,
                null, null, null, false, false, null, false, false, null, false, null,
                TalkOwnershipCoordinator.TalkUiState.LOADING));
        List<CinematicMenuModel.OptionEntry> loadingOpts = loadingSnap.optionsFor(CinematicMenuModel.CAT_CONVERSATIONS);
        assertEquals(1, loadingOpts.size());
        assertFalse(loadingOpts.get(0).enabled(), "C04: loading placeholder must NEVER be clickable");
        assertTrue(loadingOpts.get(0).informational());
        assertEquals(0, loadingOpts.get(0).shortcutNumber(), "Loading placeholder must not receive shortcut 1");

        CinematicMenuModel.Snapshot retrySnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villager, Component.literal("Nora"), "main", "", List.of(), null, null,
                Set.of(), "", "", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null,
                null, null, null, false, false, null, false, false, null, false, null,
                TalkOwnershipCoordinator.TalkUiState.RETRY));
        List<CinematicMenuModel.OptionEntry> retryOpts = retrySnap.optionsFor(CinematicMenuModel.CAT_CONVERSATIONS);
        assertEquals(2, retryOpts.size());
        assertTrue(retryOpts.get(0).informational(), "Retry must say why it is offered");
        assertEquals(0, retryOpts.get(0).shortcutNumber());
        assertTrue(retryOpts.get(1).enabled(), "Retry row must be explicitly clickable");
        assertEquals(CinematicMenuModel.ActionKind.START_TALK, retryOpts.get(1).actionKind());
        assertEquals(1, retryOpts.get(1).shortcutNumber());
    }

    /** MCA's "I'm busy" and "go away" are answers. The reported bug drew them as a failed request. */
    @Test
    void aLineWithoutAQuestionIsAnAnswerAndNeverARetry() {
        Object host = new Object();
        var ctx = ownHost(host);
        send();
        TalkOwnershipCoordinator.noteLineSpoken(host);
        assertEquals(TalkOwnershipCoordinator.TalkState.AWAITING_RESPONSE, ctx.talkState());
        assertFalse(TalkOwnershipCoordinator.settleWithoutQuestion(ctx), "a question may still be behind the line");

        TalkOwnershipCoordinator.setTickForTest(100L + TalkOwnershipCoordinator.SPOKEN_SETTLE_TICKS);
        assertTrue(TalkOwnershipCoordinator.settleWithoutQuestion(ctx));
        assertEquals(TalkOwnershipCoordinator.TalkState.SPOKEN, ctx.talkState());
        assertEquals(TalkOwnershipCoordinator.TalkUiState.SPOKEN, ctx.talkUiState(true, false));

        TalkOwnershipCoordinator.setTickForTest(100L + 10L * TalkOwnershipCoordinator.TALK_RESPONSE_TIMEOUT_TICKS);
        assertFalse(TalkOwnershipCoordinator.settleWithoutQuestion(ctx), "it stays answered");
        assertEquals(TalkOwnershipCoordinator.TalkUiState.SPOKEN, ctx.talkUiState(true, false));

        List<CinematicMenuModel.OptionEntry> rows = rows(TalkOwnershipCoordinator.TalkUiState.SPOKEN);
        assertEquals(List.of(CinematicMenuModel.ActionKind.START_TALK, CinematicMenuModel.ActionKind.LAPSE_CLOSE),
                rows.stream().map(CinematicMenuModel.OptionEntry::actionKind).toList());
        assertTrue(rows.get(0).label().getString().contains("talk_again"), rows.get(0).label().getString());
    }

    @Test
    void aLineFollowedByItsQuestionIsAnOpenConversation() {
        Object host = new Object();
        var ctx = ownHost(host);
        send();
        TalkOwnershipCoordinator.noteLineSpoken(host);
        TalkOwnershipCoordinator.noteDialogueActive(host, UUID.randomUUID());
        TalkOwnershipCoordinator.setTickForTest(1000L);
        assertFalse(TalkOwnershipCoordinator.settleWithoutQuestion(ctx));
        assertEquals(TalkOwnershipCoordinator.TalkState.ACTIVE, ctx.talkState());
        assertEquals(1, ctx.initSentCount());
    }

    @Test
    void aLateAnswerEndsTheRetryWhateverCameBefore() {
        for (var failure : List.of(TalkOwnershipCoordinator.TalkState.TIMED_OUT,
                TalkOwnershipCoordinator.TalkState.FAILED_PRE_SEND, TalkOwnershipCoordinator.TalkState.SPOKEN)) {
            Object host = new Object();
            var ctx = ownHost(host);
            send();
            TalkOwnershipCoordinator.noteLineSpoken(host);
            switch (failure) {
                case FAILED_PRE_SEND -> TalkOwnershipCoordinator.failForTest(ctx,
                        TalkOwnershipCoordinator.PreSendFailure.PRESS_INTERCEPTED);
                case SPOKEN -> {
                    TalkOwnershipCoordinator.setTickForTest(100L + TalkOwnershipCoordinator.SPOKEN_SETTLE_TICKS);
                    assertTrue(TalkOwnershipCoordinator.settleWithoutQuestion(ctx));
                }
                default -> {
                    ctx = ownHost(host);
                    send();
                    TalkOwnershipCoordinator.setTickForTest(100L);
                    assertFalse(TalkOwnershipCoordinator.settleWithoutQuestion(ctx));
                    TalkOwnershipCoordinator.noteDialogueActive(new Object(), null);
                }
            }
            if (failure == TalkOwnershipCoordinator.TalkState.TIMED_OUT) {
                // The request is noticed on the host's next look; from there the wait is bounded.
                TalkOwnershipCoordinator.pickUpSentForTest(ctx);
                TalkOwnershipCoordinator.setTickForTest(100L + TalkOwnershipCoordinator.TALK_RESPONSE_TIMEOUT_TICKS);
                assertTrue(TalkOwnershipCoordinator.settleWithoutQuestion(ctx));
            }
            assertEquals(failure, ctx.talkState());
            TalkOwnershipCoordinator.noteDialogueActive(host, null);
            assertEquals(TalkOwnershipCoordinator.TalkState.ACTIVE, ctx.talkState(), "after " + failure);
            assertEquals(TalkOwnershipCoordinator.TalkUiState.IDLE, ctx.talkUiState(true, false));
            assertEquals(TalkOwnershipCoordinator.PreSendFailure.NONE, ctx.preSendFailure());
        }
    }

    @Test
    void anAnswerForAnotherWindowDoesNotTouchThisOne() {
        Object host = new Object();
        var ctx = ownHost(host);
        send();
        TalkOwnershipCoordinator.pickUpSentForTest(ctx);
        TalkOwnershipCoordinator.noteDialogueActive(new Object(), UUID.randomUUID());
        TalkOwnershipCoordinator.noteLineSpoken(new Object());
        assertEquals(TalkOwnershipCoordinator.TalkState.AWAITING_RESPONSE, ctx.talkState());
        TalkOwnershipCoordinator.setTickForTest(100L + TalkOwnershipCoordinator.TALK_RESPONSE_TIMEOUT_TICKS);
        assertTrue(TalkOwnershipCoordinator.settleWithoutQuestion(ctx));
        assertEquals(TalkOwnershipCoordinator.TalkState.TIMED_OUT, ctx.talkState());
    }

    /** A press that raised no error is not a request. Only MCA handing its message to the network is. */
    @Test
    void aPressThatSendsNothingIsNotWaitedFor() {
        var button = TalkOwnershipCoordinator.TalkDispatchPlan.MCA_BUTTON_WITH_SCOPED_OVERRIDE;
        assertTrue(TalkOwnershipCoordinator.pressWasIntercepted(button, true, 0));
        assertFalse(TalkOwnershipCoordinator.pressWasIntercepted(button, true, 1));
        assertFalse(TalkOwnershipCoordinator.pressWasIntercepted(button, false, 0),
                "without the hook the count proves nothing");
        assertFalse(TalkOwnershipCoordinator.pressWasIntercepted(
                TalkOwnershipCoordinator.TalkDispatchPlan.NATIVE_TOWNSTEAD_BUTTON, true, 0),
                "Townstead opens its own screen instead");

        Object host = new Object();
        var ctx = ownHost(host);
        TalkOwnershipCoordinator.failForTest(ctx, TalkOwnershipCoordinator.PreSendFailure.PRESS_INTERCEPTED);
        assertEquals(TalkOwnershipCoordinator.TalkUiState.NOT_SENT, ctx.talkUiState(true, false));
        TalkOwnershipCoordinator.failForTest(ctx, TalkOwnershipCoordinator.PreSendFailure.NO_BUTTON);
        assertEquals(TalkOwnershipCoordinator.TalkUiState.NO_TALK_BUTTON, ctx.talkUiState(true, false));
        assertEquals(0, ctx.initSentCount());
    }

    @Test
    void autoTalkWaitsForItsButtonButNotForever() {
        assertTrue(TalkOwnershipCoordinator.shouldAutoTalkNow(true, 0L));
        assertFalse(TalkOwnershipCoordinator.shouldAutoTalkNow(false, 0L));
        assertFalse(TalkOwnershipCoordinator.shouldAutoTalkNow(false,
                TalkOwnershipCoordinator.BUTTON_READY_TIMEOUT_TICKS - 1L));
        assertTrue(TalkOwnershipCoordinator.shouldAutoTalkNow(false,
                TalkOwnershipCoordinator.BUTTON_READY_TIMEOUT_TICKS));
    }

    /** Every waiting state says what happened, and the failures are told apart. */
    @Test
    void eachStateHasItsOwnWords() {
        java.util.Set<String> notices = new java.util.HashSet<>();
        for (var state : List.of(TalkOwnershipCoordinator.TalkUiState.RETRY,
                TalkOwnershipCoordinator.TalkUiState.NOT_SENT, TalkOwnershipCoordinator.TalkUiState.NO_TALK_BUTTON)) {
            List<CinematicMenuModel.OptionEntry> rows = rows(state);
            assertEquals(2, rows.size(), state.name());
            assertTrue(rows.get(0).informational(), state.name());
            assertTrue(notices.add(rows.get(0).id()), state.name());
            assertEquals(CinematicMenuModel.ActionKind.START_TALK, rows.get(1).actionKind(), state.name());
        }
    }

    private static TalkOwnershipCoordinator.HostContext ownHost(Object host) {
        return TalkOwnershipCoordinator.createForTest(host, new Object(), OVERWORLD, UUID.randomUUID(), 7,
                false, false, DialogueMenuResolver.Choice.CONVERSATIONS, 100L);
    }

    /** What MCA's network does when Talk is pressed. */
    private static void send() {
        final class InteractionDialogueInitMessage {
        }
        dev.otectus.mcaconversations.conversation.TalkInitDispatch.onSendToServer(new InteractionDialogueInitMessage());
    }

    private static List<CinematicMenuModel.OptionEntry> rows(TalkOwnershipCoordinator.TalkUiState state) {
        return CinematicMenuModel.build(new CinematicMenuModel.Input(
                UUID.randomUUID(), Component.literal("Nora"), "main", "", List.of(), null, null,
                Set.of(), "", "", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null,
                null, null, null, false, false, null, false, false, null, false, null,
                state)).optionsFor(CinematicMenuModel.CAT_CONVERSATIONS);
    }

    @Test
    void heldOpeningInputsBlockConfirmationUntilPhysicallyReleased() {
        ConfirmationArming arming = new ConfirmationArming();
        // Simulate right-click + Shift held at the moment the screen opens.
        arming.captureOpeningHeld(
                c -> c == ConfirmationArming.POINTER_RIGHT || c == GLFW.GLFW_KEY_LEFT_SHIFT,
                ConfirmationArming.POINTER, ConfirmationArming.POINTER_RIGHT,
                GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_ENTER);
        assertTrue(arming.hasHeldOpeningInput());
        assertFalse(arming.press(ConfirmationArming.POINTER),
                "Left click must not confirm while opening right-click/Shift remain held");
        assertFalse(arming.press(GLFW.GLFW_KEY_SPACE));

        // Releasing only right-click still blocks while Shift is held.
        arming.release(ConfirmationArming.POINTER_RIGHT);
        assertTrue(arming.hasHeldOpeningInput());
        assertFalse(arming.press(GLFW.GLFW_KEY_ENTER));

        // Sync sees everything released -> fresh confirmation succeeds.
        arming.sync(c -> false);
        assertFalse(arming.hasHeldOpeningInput());
        assertTrue(arming.press(GLFW.GLFW_KEY_SPACE));
    }

    @Test
    void dialogueTraceLogIsOptInBoundedAndSanitized() {
        DialogueTraceLog.clear();
        DialogueTraceLog.setEnabled(false);
        DialogueTraceLog.record(1L, "ignored", "must not record while off");
        assertEquals(0, DialogueTraceLog.size());

        DialogueTraceLog.setEnabled(true);
        for (int i = 0; i < DialogueTraceLog.CAPACITY + 25; i++) {
            DialogueTraceLog.record(i, "evt", "line\nwith\rbreaks " + i);
        }
        assertEquals(DialogueTraceLog.CAPACITY, DialogueTraceLog.size());
        for (String line : DialogueTraceLog.recent(10)) {
            assertFalse(line.contains("\n"));
            assertFalse(line.contains("\r"));
        }
    }
}
