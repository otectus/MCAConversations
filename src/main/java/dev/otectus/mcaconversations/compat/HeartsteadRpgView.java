package dev.otectus.mcaconversations.compat;

import java.util.List;
import java.util.Locale;

/**
 * Normalised Heartstead RPG class, skill tree progress, and squad/troop order state.
 */
public record HeartsteadRpgView(
        boolean isCombatant,
        String rpgClass,
        int level,
        int xp,
        int unspentPoints,
        boolean soldier,
        String order,
        List<String> unlockedNodes,
        boolean known) {

    public static final HeartsteadRpgView EMPTY = new HeartsteadRpgView(
            false, "", 0, 0, 0, false, "", List.of(), false);

    public HeartsteadRpgView {
        rpgClass = rpgClass == null ? "" : rpgClass.toLowerCase(Locale.ROOT);
        order = order == null ? "" : order.toLowerCase(Locale.ROOT);
        unlockedNodes = unlockedNodes == null ? List.of() : List.copyOf(unlockedNodes);
    }

    public boolean hasOrder() {
        return !order.isEmpty();
    }
}
