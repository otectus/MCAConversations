package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.chat.ChatModeSession;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.TownsteadStoryPolicy;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the player inside the Conversations GUI across native MCA dialogue options and in-GUI
 * interaction commands, routing MCA's chat-bound villager replies back into the open GUI speech
 * display while preserving intentional screen switches and deliberate exits.
 */
public final class NativeGuiIntegration {

    private static final double MAX_COMMAND_DISTANCE_SQR = 625.0D;
    private static final String BUTTON_PREFIX = "gui.button.";

    /**
     * Interaction commands that intentionally hand the player off to another container screen or
     * mount/pick-up state rather than expecting them to stay inside the dialogue GUI.
     */
    private static final Set<String> SCREEN_EXITING_COMMANDS = Set.of(
            "trade",
            "inventory",
            "pick_up",
            "mcamobcompat_other"
    );

    /**
     * Commands whose whole point is that the villager walks away. While MCA counts the player as
     * interacting, its {@code InteractTask} holds the villager in place and drops the walk target the
     * command just set, so keeping the window open would turn the order into a spoken promise and
     * nothing else. MCA ends the interaction itself for these, and this mod lets it.
     */
    private static final Set<String> DEPARTING_COMMANDS = Set.of("gohome");

    private static final ThreadLocal<GuiStayScope> CURRENT_SCOPE = new ThreadLocal<>();
    private static final ThreadLocal<Integer> SIDE_REPLY_DEPTH = ThreadLocal.withInitial(() -> 0);

    private NativeGuiIntegration() {
    }

    /** Thread-confined scope inside which MCA's {@code stopInteracting()} is suppressed for a pair. */
    public static final class GuiStayScope implements AutoCloseable {

        public static final GuiStayScope NOOP = new GuiStayScope();

        private final GuiStayScope parent;
        private final UUID playerId;
        private final UUID villagerId;
        private final boolean returnToMainOnClose;
        private boolean suppressedClose;
        private boolean closed;

        private GuiStayScope() {
            this.parent = null;
            this.playerId = null;
            this.villagerId = null;
            this.returnToMainOnClose = false;
        }

        private GuiStayScope(GuiStayScope parent, UUID playerId, UUID villagerId, boolean returnToMainOnClose) {
            this.parent = parent;
            this.playerId = playerId;
            this.villagerId = villagerId;
            this.returnToMainOnClose = returnToMainOnClose;
        }

        public boolean suppressedClose() {
            return suppressedClose;
        }

        public boolean returnToMainOnClose() {
            return returnToMainOnClose;
        }

        @Override
        public void close() {
            if (this == NOOP || closed) {
                return;
            }
            closed = true;
            if (CURRENT_SCOPE.get() == this) {
                if (parent == null) {
                    CURRENT_SCOPE.remove();
                } else {
                    CURRENT_SCOPE.set(parent);
                }
            }
        }
    }

    /** Normalizes an MCA button id or command token for comparison. */
    public static String normalizeCommand(String raw) {
        if (raw == null) {
            return "";
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith(BUTTON_PREFIX)) {
            normalized = normalized.substring(BUTTON_PREFIX.length());
        }
        return normalized;
    }

    /**
     * Whether dispatching this MCA villager command should keep the Conversations GUI open instead
     * of letting MCA call {@code stopInteracting()}.
     */
    public static boolean shouldStayOpenForCommand(String rawCommand) {
        String normalized = normalizeCommand(rawCommand);
        return !normalized.isEmpty() && !SCREEN_EXITING_COMMANDS.contains(normalized)
                && !isDepartingCommand(normalized);
    }

    /** Whether this command sends the villager away, and so has to end the conversation to work. */
    public static boolean isDepartingCommand(String rawCommand) {
        return DEPARTING_COMMANDS.contains(normalizeCommand(rawCommand));
    }

    /** Opens a stay-in-GUI scope if the integration feature is enabled and both UUIDs are present. */
    public static GuiStayScope openStayScope(ServerPlayer player, UUID villagerId, boolean returnToMainOnClose) {
        if (player == null || villagerId == null || !McaConversationsConfig.keepDialogueGuiOpen()) {
            return GuiStayScope.NOOP;
        }
        return openScope(player.getUUID(), villagerId, returnToMainOnClose);
    }

    /** Pure UUID seam shared with tests. */
    static GuiStayScope openScope(UUID playerId, UUID villagerId, boolean returnToMainOnClose) {
        if (playerId == null || villagerId == null) {
            return GuiStayScope.NOOP;
        }
        GuiStayScope scope = new GuiStayScope(CURRENT_SCOPE.get(), playerId, villagerId, returnToMainOnClose);
        CURRENT_SCOPE.set(scope);
        return scope;
    }

    /**
     * Called from {@code EntityCommandHandler.stopInteracting}. Returns {@code true} when an active
     * stay-in-GUI scope matches this interacting pair so the caller cancels MCA's close.
     */
    public static boolean trySuppressStopInteracting(Player interactingPlayer, Entity entity) {
        if (!McaConversationsConfig.keepDialogueGuiOpen() || interactingPlayer == null || entity == null) {
            return false;
        }
        if (!entity.isAlive() || entity.isRemoved()) {
            return false;
        }
        if (interactingPlayer instanceof ServerPlayer serverPlayer
                && (serverPlayer.hasDisconnected() || !serverPlayer.isAlive())) {
            return false;
        }
        return trySuppress(interactingPlayer.getUUID(), entity.getUUID());
    }

    static boolean trySuppress(UUID playerId, UUID villagerId) {
        if (playerId == null || villagerId == null) {
            return false;
        }
        for (GuiStayScope scope = CURRENT_SCOPE.get(); scope != null; scope = scope.parent) {
            if (playerId.equals(scope.playerId) && villagerId.equals(scope.villagerId)) {
                scope.suppressedClose = true;
                return true;
            }
        }
        return false;
    }

    /** True while sending an out-of-turn untagged side reply to the client's dialogue box. */
    public static boolean isSendingSideReply() {
        return SIDE_REPLY_DEPTH.get() > 0;
    }

    static AutoCloseable openSideReplyScope() {
        SIDE_REPLY_DEPTH.set(SIDE_REPLY_DEPTH.get() + 1);
        return () -> {
            int next = SIDE_REPLY_DEPTH.get() - 1;
            if (next <= 0) {
                SIDE_REPLY_DEPTH.remove();
            } else {
                SIDE_REPLY_DEPTH.set(next);
            }
        };
    }

    /**
     * Handles a native MCA {@code InteractionDialogueMessage} when the player is inside an active
     * GUI session, distinguishing pre-dispatch unavailability ({@link McaHandles.DispatchResult#NOT_DISPATCHED})
     * from post-entry failure ({@link McaHandles.DispatchResult#FAILED_AFTER_ENTRY}) so MCA's native
     * handler is NEVER re-entered after side effects may already have fired (C06).
     */
    public static McaHandles.DispatchResult handleNativeDialogueSubmission(
            ServerPlayer player, UUID villagerId, String question, String answer) {
        if (!McaConversationsConfig.keepDialogueGuiOpen() || player == null || villagerId == null
                || question == null || answer == null) {
            return McaHandles.DispatchResult.NOT_DISPATCHED;
        }
        if (player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
            return McaHandles.DispatchResult.NOT_DISPATCHED;
        }
        Entity villager = resolveOwnedVillager(player, villagerId);
        if (villager == null || !TownsteadStoryPolicy.genericAllowed(villager, player)) {
            return McaHandles.DispatchResult.NOT_DISPATCHED;
        }
        if (!McaHandles.isQuestionPending(villager, player, question).orElse(Boolean.TRUE)) {
            // MCA is not waiting for this answer. Its own handler says so and refuses it.
            return McaHandles.DispatchResult.NOT_DISPATCHED;
        }
        long revBefore = currentOfferRevision(player);
        return executeGuardedNativeSubmission(
                player.getUUID(),
                villagerId,
                () -> {
                    try (DialoguePairScope pair = DialoguePairScope.open(player, villagerId)) {
                        return McaCompat.selectAnswerDetailed(villager, player, question, answer);
                    }
                },
                () -> {
                    Relationships.creditNativeSpokenExchange(villager, player, question, answer);
                    if (MeaningfulExchange.countsNativeReply(question, answer, false)) {
                        dev.otectus.mcaconversations.social.journal.OrganicSocialDirector
                                .onSpokenExchange(villager, player, question, answer);
                    }
                },
                () -> reopenMainIfStillTerminal(player, villager, question, revBefore),
                () -> recoverAfterPostEntryFailure(player, revBefore),
                question,
                answer);
    }

    /** Backwards-compatible boolean facade: true whenever MCA was entered (COMPLETED or FAILED_AFTER_ENTRY). */
    public static boolean tryHandleNativeDialogueSubmission(ServerPlayer player, UUID villagerId,
                                                            String question, String answer) {
        return handleNativeDialogueSubmission(player, villagerId, question, answer).enteredMca();
    }

    /** Pure, testable execution pipeline for C06 failure-injection tests without a live Minecraft server. */
    static McaHandles.DispatchResult executeGuardedNativeSubmission(
            UUID playerId,
            UUID villagerId,
            java.util.function.Supplier<McaHandles.DispatchResult> dispatch,
            Runnable postCredit,
            Runnable postReopenMain,
            Runnable postFailureRecovery,
            String question,
            String answer) {
        try (ContentOperation ignored = ContentOperation.open();
             OfferDispatch.Turn turn = OfferDispatch.openTurn();
             GuiStayScope stay = openScope(playerId, villagerId, true)) {
            McaHandles.DispatchResult result;
            try {
                result = dispatch.get();
            } catch (Throwable t) {
                McaConversations.LOGGER.warn("native dialogue dispatch threw for {}/{}: {}",
                        question, answer, t.toString());
                result = McaHandles.DispatchResult.FAILED_AFTER_ENTRY;
            }
            if (result == null || result == McaHandles.DispatchResult.NOT_DISPATCHED) {
                return McaHandles.DispatchResult.NOT_DISPATCHED;
            }
            if (result == McaHandles.DispatchResult.FAILED_AFTER_ENTRY) {
                try {
                    if (postFailureRecovery != null) {
                        postFailureRecovery.run();
                    }
                } catch (Throwable recoveryErr) {
                    McaConversations.LOGGER.debug("native dialogue failure recovery threw", recoveryErr);
                }
                return McaHandles.DispatchResult.FAILED_AFTER_ENTRY;
            }
            // MCA dispatch completed; isolate post-processing so a throw here can NEVER fall through
            // to MCA or replay effects.
            try {
                if (postCredit != null) {
                    postCredit.run();
                }
            } catch (Throwable creditErr) {
                McaConversations.LOGGER.warn("native dialogue post-credit failed for {}/{}: {}",
                        question, answer, creditErr.toString());
            }
            if (stay.suppressedClose()) {
                try {
                    if (postReopenMain != null) {
                        postReopenMain.run();
                    }
                } catch (Throwable reopenErr) {
                    McaConversations.LOGGER.warn("native dialogue reopen-main failed for {}/{}: {}",
                            question, answer, reopenErr.toString());
                }
            }
            return McaHandles.DispatchResult.COMPLETED;
        }
    }

    /**
     * Handles MCA's {@code InteractionDialogueInitMessage} inside a stay-in-GUI scope with explicit
     * pre/post-entry separation so an exception after entering MCA never triggers a duplicate init (C06).
     */
    public static McaHandles.DispatchResult handleDialogueInit(ServerPlayer player, UUID villagerId) {
        if (!McaConversationsConfig.keepDialogueGuiOpen() || !McaHandles.supportsDialogueInit()
                || player == null || villagerId == null) {
            return McaHandles.DispatchResult.NOT_DISPATCHED;
        }
        if (player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
            return McaHandles.DispatchResult.NOT_DISPATCHED;
        }
        Entity villager = player.serverLevel().getEntity(villagerId);
        if (villager == null || !villager.isAlive() || !McaCompat.isMcaVillager(villager)
                || !TownsteadStoryPolicy.genericAllowed(villager, player)) {
            return McaHandles.DispatchResult.NOT_DISPATCHED;
        }
        return executeGuardedDialogueInit(
                player.getUUID(),
                villagerId,
                () -> {
                    try (DialoguePairScope pair = DialoguePairScope.open(player, villagerId)) {
                        return McaHandles.initRootDialogueDetailed(villager, player);
                    }
                });
    }

    /** Backwards-compatible boolean facade: true whenever MCA init was entered. */
    public static boolean tryHandleDialogueInit(ServerPlayer player, UUID villagerId) {
        return handleDialogueInit(player, villagerId).enteredMca();
    }

    /** Pure, testable execution pipeline for C06 init failure-injection tests. */
    static McaHandles.DispatchResult executeGuardedDialogueInit(
            UUID playerId,
            UUID villagerId,
            java.util.function.Supplier<McaHandles.DispatchResult> dispatch) {
        try (ContentOperation ignored = ContentOperation.open();
             OfferDispatch.Turn turn = OfferDispatch.openTurn();
             GuiStayScope stay = openScope(playerId, villagerId, false)) {
            try {
                McaHandles.DispatchResult result = dispatch.get();
                return result == null ? McaHandles.DispatchResult.NOT_DISPATCHED : result;
            } catch (Throwable t) {
                McaConversations.LOGGER.warn("native dialogue init threw after entry: {}", t.toString());
                return McaHandles.DispatchResult.FAILED_AFTER_ENTRY;
            }
        }
    }

    private static void recoverAfterPostEntryFailure(ServerPlayer player, long revBefore) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        if (revBefore >= 0L) {
            ConversationSessions.raw(player.getUUID()).ifPresent(session -> {
                var cur = session.currentOffer().orElse(null);
                if (cur != null && cur.revision() == revBefore) {
                    session.clearOffer();
                    dev.otectus.mcaconversations.network.ConversationsNetwork.clearOffer(
                            player, revBefore, dev.otectus.mcaconversations.network.ChoiceClearS2C.Reason.EXECUTION_FAILED);
                }
            });
        }
    }

    /** Package-private test inspection helper confirming all thread-local stay scopes are closed. */
    static boolean hasActiveStayScopeForTest() {
        return CURRENT_SCOPE.get() != null;
    }

    /**
     * Handles MCA's {@code InteractionVillagerMessage} for in-GUI actions/chores without closing
     * the interaction container, while letting screen-switching commands ({@code trade},
     * {@code inventory}, {@code pick_up}) execute natively. A departing command ({@code gohome}) also
     * runs natively, but only after this player's own discussion has been ended, so that nothing is
     * left holding the villager and the spoken reply goes to chat instead of a closing window.
     */
    public static boolean tryHandleVillagerCommand(ServerPlayer player, UUID villagerId, String command) {
        if (player == null || villagerId == null) {
            return false;
        }
        // Our own hold on the villager is there whether or not the window is kept open.
        boolean departing = isDepartingCommand(command);
        if (!departing && (!McaConversationsConfig.keepDialogueGuiOpen()
                || !McaHandles.supportsVillagerCommand() || !shouldStayOpenForCommand(command))) {
            return false;
        }
        if (player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        Entity villager = player.serverLevel().getEntity(villagerId);
        if (villager == null || !villager.isAlive() || !McaHandles.isVillagerLike(villager)
                || player.distanceToSqr(villager) > MAX_COMMAND_DISTANCE_SQR
                || McaCompat.isInteractingWith(villager).filter(player.getUUID()::equals).isEmpty()) {
            return false;
        }
        if (McaCompat.isMcaVillager(villager) && !TownsteadStoryPolicy.genericAllowed(villager, player)) {
            return false;
        }
        if (departing) {
            ConversationPresence.ofPlayer(player.getUUID())
                    .filter(handle -> villagerId.equals(handle.villagerId()))
                    .ifPresent(handle -> ConversationLifecycle.terminate(handle, CloseReason.COMPLETED));
            return false;
        }
        try (GuiStayScope stay = openStayScope(player, villagerId, false)) {
            McaHandles.handleVillagerCommand(villager, player, command);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("in-GUI villager command '{}' failed", command, t);
            return false;
        }
    }

    /**
     * Returns the player to a fresh constraint-filtered {@code "main"} menu if a native MCA
     * dialogue action finished terminally (its close was suppressed) and did not mint a newer
     * successor question.
     */
    public static boolean reopenMainIfStillTerminal(ServerPlayer player, Entity villager,
                                                    String questionId, long revisionBefore) {
        if (player == null || villager == null || player.hasDisconnected() || !villager.isAlive()
                || ConversationGuard.isOurQuestion(questionId)) {
            return false;
        }
        long currentRev = currentOfferRevision(player);
        if (currentRev > revisionBefore) {
            return false;
        }
        return returnToMainMenu(villager, player);
    }

    /** Re-sends MCA's constraint-filtered {@code "main"} menu to keep the GUI populated. */
    public static boolean returnToMainMenu(Entity villager, ServerPlayer player) {
        if (player == null || villager == null || player.hasDisconnected() || !villager.isAlive()
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        if (McaCompat.isInteractingWith(villager).filter(player.getUUID()::equals).isEmpty()) {
            return false;
        }
        return McaCompat.sendDialogueMenu(villager, player, "main");
    }

    /**
     * Converts an outgoing MCA {@code VillagerMessage} destined for a player currently in a GUI
     * interaction with that exact villager into an {@code InteractionDialogueQuestionResponse}, so the
     * line appears in the Conversations GUI instead of dumping to HUD chat and getting missed.
     */
    public static boolean redirectVillagerMessageToGui(ServerPlayer player, Object villagerMessage) {
        if (!McaConversationsConfig.keepDialogueGuiOpen() || player == null || player.hasDisconnected()
                || villagerMessage == null || ChatModeSession.activeFor(player)) {
            return false;
        }
        UUID senderId = McaHandles.villagerMessageUuid(villagerMessage);
        if (senderId == null) {
            return false;
        }
        MinecraftServer server = player.getServer();
        boolean sameThread = server == null || server.isSameThread();
        if (!isActiveGuiPartner(player, senderId, sameThread)) {
            return false;
        }
        MutableComponent content = McaHandles.villagerMessageContent(villagerMessage);
        if (content == null || content.getString().isBlank()) {
            return false;
        }
        if (!sameThread) {
            server.execute(() -> deliverAsyncSideReply(player, senderId, content));
            return true;
        }
        Entity villager = player.serverLevel().getEntity(senderId);
        if (OfferDispatch.inTurn()) {
            Component stamped = UtteranceStamp.stamp(player, content,
                    UtteranceTag.Kind.NPC_LINE, ConversationSession.Frontend.GUI, null);
            if (!McaHandles.sendDialogueLine(player, stamped, false)) {
                return false;
            }
            if (villager != null) {
                DeliveryReceipts.guiDelivered(villager, player, stamped, DeliveryIntent.NONE);
            }
            return true;
        }
        return sendUntaggedSideReply(player, content);
    }

    private static void deliverAsyncSideReply(ServerPlayer player, UUID senderId, MutableComponent content) {
        if (player.hasDisconnected()) {
            return;
        }
        if (isActiveGuiPartner(player, senderId, true)) {
            sendUntaggedSideReply(player, content);
            return;
        }
        // Player closed the screen before MCA's background rumor worker completed: preserve the reply in chat.
        Entity villager = player.serverLevel().getEntity(senderId);
        if (villager != null) {
            Component stamped = UtteranceStamp.stamp(player, content,
                    UtteranceTag.Kind.NPC_LINE, ConversationSession.Frontend.CHAT, senderId);
            player.sendSystemMessage(Component.empty().append(villager.getDisplayName()).append(": ").append(stamped));
        }
    }

    private static boolean sendUntaggedSideReply(ServerPlayer player, MutableComponent content) {
        try (AutoCloseable ignored = openSideReplyScope()) {
            return McaHandles.sendDialogueLine(player, content, false);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("failed to send GUI side reply", t);
            return false;
        }
    }

    /** Shows a line about Talk itself in the dialogue window: on screen, but not spoken or echoed to chat. */
    static void sendTalkNotice(ServerPlayer player, Component notice) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        try (AutoCloseable ignored = openSideReplyScope()) {
            McaHandles.sendDialogueLine(player, notice, true);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("failed to send a Talk notice", t);
        }
    }

    private static boolean isActiveGuiPartner(ServerPlayer player, UUID villagerId, boolean canReadWorld) {
        UUID playerId = player.getUUID();
        for (GuiStayScope scope = CURRENT_SCOPE.get(); scope != null; scope = scope.parent) {
            if (playerId.equals(scope.playerId) && villagerId.equals(scope.villagerId)) {
                return true;
            }
        }
        ConversationHandle handle = ConversationPresence.ofPlayer(playerId).orElse(null);
        if (handle != null && handle.frontend() == ConversationSession.Frontend.GUI
                && villagerId.equals(handle.villagerId())) {
            return true;
        }
        if (!canReadWorld) {
            return false;
        }
        Entity entity = player.serverLevel().getEntity(villagerId);
        return entity != null && entity.isAlive()
                && McaHandles.isVillagerLike(entity)
                && McaCompat.isInteractingWith(entity).filter(playerId::equals).isPresent()
                && (!McaCompat.isMcaVillager(entity) || TownsteadStoryPolicy.genericAllowed(entity, player));
    }

    private static Entity resolveOwnedVillager(ServerPlayer player, UUID villagerId) {
        Entity villager = player.serverLevel().getEntity(villagerId);
        if (villager == null || !villager.isAlive() || !McaCompat.isMcaVillager(villager)) {
            return null;
        }
        if (McaCompat.isInteractingWith(villager).filter(player.getUUID()::equals).isEmpty()) {
            return null;
        }
        return villager;
    }

    private static long currentOfferRevision(ServerPlayer player) {
        return ConversationSessions.raw(player.getUUID())
                .flatMap(ConversationSession::currentOffer)
                .map(ConversationSession.ChoiceOffer::revision)
                .orElse(-1L);
    }
}
