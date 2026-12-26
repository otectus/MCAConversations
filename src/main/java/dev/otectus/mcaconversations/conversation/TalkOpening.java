package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.TownsteadStoryPolicy;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The server's side of opening Talk, and the promise that a request always gets an answer.
 *
 * <p>MCA answers a Talk request by sending a line, a question, or both. When it sends neither (the
 * character refuses, the villager is gone, the dialogue data is missing, something threw) the client
 * can only wait, time out and offer to try again, forever. So whatever ends here without a word from
 * MCA is explained with one: a line in the same window, through the same MCA packet, and never a menu
 * nobody offered.
 */
public final class TalkOpening {

    /** What became of one Talk request. */
    public enum Outcome {
        /** MCA said something, asked something, or both. */
        ANSWERED,
        /** Left to MCA or to the mod that owns this character, which answers in its own way. */
        NATIVE,
        /** The character will not talk now (a hostile or busy one bridged from another mod). */
        REFUSED("gui.mcaconversations.talk.refused"),
        /** No such entity is loaded near the player any more. */
        GONE("gui.mcaconversations.talk.gone"),
        /** The entity shows an MCA window but MCA has no dialogue for its kind. */
        NOT_TALKATIVE("gui.mcaconversations.talk.not_talkative"),
        /** MCA's opening question is not in the loaded data. */
        NO_CONTENT("gui.mcaconversations.talk.no_content"),
        /** MCA handled the request and sent nothing. */
        NOTHING_SAID("gui.mcaconversations.talk.nothing_said"),
        /** Something threw after MCA had begun. */
        FAILED("gui.mcaconversations.talk.failed");

        @Nullable private final String messageKey;

        Outcome() {
            this(null);
        }

        Outcome(@Nullable String messageKey) {
            this.messageKey = messageKey;
        }

        /** The line that explains it, or null when the player has already been answered. */
        @Nullable
        public String messageKey() {
            return messageKey;
        }

        /** Worth a line in the server log: a pack or mod is at fault, not the situation. */
        boolean isFault() {
            return this == NO_CONTENT || this == NOTHING_SAID || this == FAILED;
        }
    }

    private static final long WARN_INTERVAL_MS = 60_000L;

    /** Dialogue packets this thread has sent, counted so that silence can be told from an answer. */
    private static final ThreadLocal<int[]> SENT = ThreadLocal.withInitial(() -> new int[1]);

    private static final Map<Outcome, Integer> COUNTS = new EnumMap<>(Outcome.class);
    private static final Map<Outcome, Long> WARNED_AT = new EnumMap<>(Outcome.class);
    @Nullable private static Outcome last;

    private TalkOpening() {
    }

    /** Called for each dialogue line, question or villager message on its way to a player. */
    public static void noteSent() {
        SENT.get()[0]++;
    }

    static int sentCount() {
        return SENT.get()[0];
    }

    /**
     * Handles MCA's Talk request ahead of MCA. True when the request is dealt with and MCA must not
     * see it; false leaves it to MCA, after which {@link #afterMca} has to run.
     */
    public static boolean handle(@Nullable ServerPlayer player, @Nullable UUID villagerId) {
        if (player == null || villagerId == null) {
            return false;
        }
        Entity entity = player.serverLevel().getEntity(villagerId);
        if (entity != null && !MobCompatBridge.mayDialogue(entity, player)) {
            finish(Outcome.REFUSED, player, entity);
            return true;
        }
        if (entity != null && entity.isAlive() && McaCompat.isMcaVillager(entity)
                && !McaHandles.hasValidOpening()
                && TownsteadStoryPolicy.genericAllowed(entity, player)) {
            // MCA dereferences its opening question without a check, so its own handler would throw.
            finish(Outcome.NO_CONTENT, player, entity);
            return true;
        }
        int before = sentCount();
        McaHandles.DispatchResult result = NativeGuiIntegration.handleDialogueInit(player, villagerId);
        if (!result.enteredMca()) {
            return false;
        }
        finish(outcomeOf(result, sentCount() > before), player, entity);
        return true;
    }

    /** Runs once MCA's own handler has returned: explains a request it had no answer for. */
    public static void afterMca(@Nullable ServerPlayer player, @Nullable UUID villagerId, int sentBefore) {
        if (player == null || villagerId == null || player.hasDisconnected()) {
            return;
        }
        Entity entity = player.serverLevel().getEntity(villagerId);
        boolean answered = sentCount() > sentBefore;
        if (answered) {
            finish(Outcome.ANSWERED, player, entity);
        } else if (entity == null) {
            finish(Outcome.GONE, player, null);
        } else if (!McaCompat.isMcaVillager(entity)) {
            finish(Outcome.NOT_TALKATIVE, player, entity);
        } else {
            // A villager another mod speaks for may be answered by a screen or packet of its own.
            finish(TownsteadStoryPolicy.genericAllowed(entity, player)
                    ? Outcome.NOTHING_SAID : Outcome.NATIVE, player, entity);
        }
    }

    /** The count to hand back to {@link #afterMca}. */
    public static int mark() {
        return sentCount();
    }

    /** Pure mapping from how the dispatch ended and whether anything was sent. */
    static Outcome outcomeOf(McaHandles.DispatchResult result, boolean sentAnything) {
        if (result == null || !result.enteredMca()) {
            return Outcome.NATIVE;
        }
        if (sentAnything) {
            return Outcome.ANSWERED;
        }
        return result == McaHandles.DispatchResult.FAILED_AFTER_ENTRY ? Outcome.FAILED : Outcome.NOTHING_SAID;
    }

    /** Tells the player that this character will not go on, for an answer that was turned away. */
    public static void refuse(ServerPlayer player, Entity villager) {
        finish(Outcome.REFUSED, player, villager);
    }

    private static void finish(Outcome outcome, ServerPlayer player, @Nullable Entity villager) {
        synchronized (COUNTS) {
            COUNTS.merge(outcome, 1, Integer::sum);
            last = outcome;
        }
        if (outcome.messageKey() == null) {
            return;
        }
        if (outcome.isFault() && mayWarn(outcome, System.currentTimeMillis())) {
            McaConversations.LOGGER.warn("Talk with {} ended without an answer from MCA ({}). "
                            + "'/conversations talk status' shows what is loaded.",
                    villager == null ? "a villager" : villager.getType().toShortString(),
                    outcome.name().toLowerCase(Locale.ROOT));
        }
        NativeGuiIntegration.sendTalkNotice(player, villager == null
                ? Component.translatable(outcome.messageKey())
                : Component.translatable(outcome.messageKey(), villager.getDisplayName()));
    }

    /** One warning per kind and minute: a player clicking again must not fill the log. */
    static boolean mayWarn(Outcome outcome, long nowMs) {
        synchronized (COUNTS) {
            Long at = WARNED_AT.get(outcome);
            if (at != null && nowMs - at < WARN_INTERVAL_MS) {
                return false;
            }
            WARNED_AT.put(outcome, nowMs);
            return true;
        }
    }

    /** Counts since the server started, for the admin report. No player or villager is named. */
    public static String summary() {
        synchronized (COUNTS) {
            return "last=" + (last == null ? "none" : last.name().toLowerCase(Locale.ROOT)) + " counts=" + COUNTS;
        }
    }

    public static void reset() {
        synchronized (COUNTS) {
            COUNTS.clear();
            WARNED_AT.clear();
            last = null;
        }
        SENT.remove();
    }
}
