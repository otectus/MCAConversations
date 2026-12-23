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
        assertEquals(1, retryOpts.size());
        assertTrue(retryOpts.get(0).enabled(), "Retry row must be explicitly clickable");
        assertEquals(CinematicMenuModel.ActionKind.START_TALK, retryOpts.get(0).actionKind());
        assertEquals(1, retryOpts.get(0).shortcutNumber());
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
