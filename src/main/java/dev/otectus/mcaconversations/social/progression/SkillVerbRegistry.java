package dev.otectus.mcaconversations.social.progression;

import dev.otectus.mcaconversations.api.v1.model.SkillVerbDiscipline;
import dev.otectus.mcaconversations.api.v1.spi.SkillVerbSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import net.minecraft.server.level.ServerPlayer;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Aggregates {@link SkillVerbSpi} providers to surface practical discipline capabilities and
 * unlocked dialogue verbs without locking conversations to starting classes (CONV-206).
 */
public final class SkillVerbRegistry {

    private SkillVerbRegistry() {
    }

    public static OptionalInt highestLevel(ServerPlayer player, SkillVerbDiscipline discipline) {
        if (player == null || discipline == null) {
            return OptionalInt.empty();
        }
        int best = -1;
        for (SkillVerbSpi spi : SocialExtensionRegistry.instance().skillVerbProviders()) {
            try {
                OptionalInt val = spi.queryDisciplineLevel(player, discipline);
                if (val.isPresent()) {
                    best = Math.max(best, val.getAsInt());
                }
            } catch (Throwable ignored) {
            }
        }
        return best >= 0 ? OptionalInt.of(best) : OptionalInt.empty();
    }

    public static Map<SkillVerbDiscipline, Integer> collectAllDisciplines(ServerPlayer player) {
        Map<SkillVerbDiscipline, Integer> levels = new LinkedHashMap<>();
        if (player == null) {
            return Map.of();
        }
        for (SkillVerbDiscipline d : SkillVerbDiscipline.values()) {
            highestLevel(player, d).ifPresent(lvl -> levels.put(d, lvl));
        }
        return Map.copyOf(levels);
    }

    public static Set<String> collectUnlockedVerbs(ServerPlayer player) {
        if (player == null) {
            return Set.of();
        }
        Set<String> verbs = new LinkedHashSet<>();
        for (SkillVerbSpi spi : SocialExtensionRegistry.instance().skillVerbProviders()) {
            for (SkillVerbDiscipline d : SkillVerbDiscipline.values()) {
                try {
                    var tags = spi.unlockedVerbTags(player, d);
                    if (tags != null) {
                        verbs.addAll(tags);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return Set.copyOf(verbs);
    }

    public static boolean satisfiesGate(Map<SkillVerbDiscipline, Integer> levels,
                                        SkillVerbDiscipline discipline, int requiredLevel) {
        if (discipline == null || requiredLevel <= 0) {
            return true;
        }
        if (levels == null) {
            return false;
        }
        return levels.getOrDefault(discipline, 0) >= requiredLevel;
    }
}
