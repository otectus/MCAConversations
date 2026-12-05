package dev.otectus.mcaconversations.compat;

import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A villager's career as Townstead's public API v1 states it (plan "Careers and production").
 *
 * <p>{@link #progressive()} is false for a profession with no progression track: such a villager
 * never gains XP and never tiers up, so {@link #tier()} and {@link #maxTier()} are zero and content
 * must not promise a promotion. Tiers are one-based and {@link #maxTier()} is the track's own, never
 * an assumed five. {@link #acquiredCareers()} are careers learned but not necessarily practised; only
 * {@link #primaryVocation()} is the trade the villager works now.
 *
 * <p>{@link #known()} is false when the read failed or the capability is not bound, which is not the
 * same as an unemployed villager ({@code known && !employed()}).
 */
public record TownsteadCareerView(
        boolean known,
        String professionId,
        @Nullable Component displayName,
        boolean hidden,
        boolean progressive,
        int tier,
        int maxTier,
        int xp,
        int xpToNextTier,
        List<String> levelNames,
        String primaryVocation,
        Set<String> careerHistory,
        Set<String> acquiredCareers,
        Set<String> learnedSkills,
        Map<String, String> activeBySkillGroup) {

    public static final TownsteadCareerView EMPTY = new TownsteadCareerView(false, "", null, false, false,
            0, 0, 0, 0, List.of(), "", Set.of(), Set.of(), Set.of(), Map.of());

    public TownsteadCareerView {
        professionId = professionId == null ? "" : professionId;
        primaryVocation = primaryVocation == null ? "" : primaryVocation;
        levelNames = levelNames == null ? List.of() : List.copyOf(levelNames);
        careerHistory = careerHistory == null ? Set.of() : Set.copyOf(careerHistory);
        acquiredCareers = acquiredCareers == null ? Set.of() : Set.copyOf(acquiredCareers);
        learnedSkills = learnedSkills == null ? Set.of() : Set.copyOf(learnedSkills);
        activeBySkillGroup = activeBySkillGroup == null ? Map.of() : Map.copyOf(activeBySkillGroup);
    }

    public boolean employed() {
        return known && !professionId.isEmpty();
    }

    public boolean atMaxTier() {
        return progressive && maxTier > 0 && tier >= maxTier;
    }

    /**
     * {@code untracked} (a trade with no progression), {@code mastered} (top of its own track),
     * {@code training} (still climbing), {@code none} (no trade), or empty when unknown.
     */
    public String trainingState() {
        if (!known) {
            return "";
        }
        if (professionId.isEmpty()) {
            return "none";
        }
        if (!progressive) {
            return "untracked";
        }
        return atMaxTier() ? "mastered" : "training";
    }

    /** Townstead's own name for the current tier, when the profession defines one. */
    public String levelName() {
        return progressive && tier >= 1 && tier <= levelNames.size() ? levelNames.get(tier - 1) : "";
    }

    /** True when the villager has ever held a trade other than today's. */
    public boolean changedCareer() {
        return careerHistory.stream().anyMatch(id -> !id.equals(professionId) && !id.isEmpty());
    }
}
