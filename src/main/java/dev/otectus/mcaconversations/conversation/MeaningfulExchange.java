package dev.otectus.mcaconversations.conversation;

/**
 * Which executed replies count as having actually talked (Stability spec §8.5).
 *
 * <p>Navigation is not conversation. Opening the hub, picking a category and pressing "back" move
 * the player around a menu; they earn no contact day. A reply on one of this mod's own questions, or
 * a catalog starter wherever it is merged, does — the villager answered something the player chose to
 * say. Everything that is not an executed reply (a heartbeat, a greeting, reading a card) never
 * reaches this test at all.
 */
public final class MeaningfulExchange {

    private MeaningfulExchange() {
    }

    public static boolean counts(String question, String answer) {
        if (question == null || answer == null) {
            return false;
        }
        if ("conversations".equals(question) || "main".equals(question) || "back".equals(answer)) {
            return false;
        }
        return ConversationGuard.isOurQuestion(question) || TopicGate.isCatalogStarter(question, answer);
    }

    /**
     * True for a genuine spoken native MCA dialogue reply (such as {@code main/chat}, {@code main/joke},
     * {@code main/story}, {@code main/flirt}, {@code main/greet}) excluding menu navigation, exits,
     * screen-switching actions, or root auto-init.
     */
    public static boolean countsNativeReply(String question, String answer) {
        if (question == null || answer == null) {
            return false;
        }
        String q = question.trim().toLowerCase(java.util.Locale.ROOT);
        String a = answer.trim().toLowerCase(java.util.Locale.ROOT);
        if (q.isEmpty() || a.isEmpty() || "root".equals(q)) {
            return false;
        }
        if ("conversations".equals(a) || "back".equals(a) || "close".equals(a) || "cancel".equals(a)
                || "next".equals(a) || "more".equals(a) || "exit".equals(a) || "leave".equals(a)
                || "trade".equals(a) || "inventory".equals(a) || "pick_up".equals(a) || "gohome".equals(a)
                || "mcamobcompat_other".equals(a)) {
            return false;
        }
        return true;
    }
}
