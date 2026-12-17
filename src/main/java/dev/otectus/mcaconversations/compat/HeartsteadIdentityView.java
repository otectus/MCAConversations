package dev.otectus.mcaconversations.compat;

import java.util.Locale;
import java.util.Map;

/**
 * Normalised Heartstead villager identity facets: tastes (`Tastes.Profile`), life skills (`Skills`),
 * and inferred chronotype without altering Conversations' deterministic UUID personality seed.
 */
public record HeartsteadIdentityView(
        String favTaste1,
        String favTaste2,
        String hateTaste,
        String topSkillId,
        int topSkillLevel,
        Map<String, Integer> skillLevels,
        Map<String, Integer> skillXp,
        String chronotype,
        boolean known) {

    public static final HeartsteadIdentityView EMPTY = new HeartsteadIdentityView(
            "", "", "", "", 0, Map.of(), Map.of(), "balanced", false);

    public HeartsteadIdentityView {
        favTaste1 = favTaste1 == null ? "" : favTaste1.toLowerCase(Locale.ROOT);
        favTaste2 = favTaste2 == null ? "" : favTaste2.toLowerCase(Locale.ROOT);
        hateTaste = hateTaste == null ? "" : hateTaste.toLowerCase(Locale.ROOT);
        topSkillId = topSkillId == null ? "" : topSkillId.toLowerCase(Locale.ROOT);
        skillLevels = skillLevels == null ? Map.of() : Map.copyOf(skillLevels);
        skillXp = skillXp == null ? Map.of() : Map.copyOf(skillXp);
        chronotype = chronotype == null || chronotype.isBlank() ? "balanced" : chronotype.toLowerCase(Locale.ROOT);
    }

    public boolean lovesTaste(String cat) {
        if (cat == null || cat.isBlank()) {
            return false;
        }
        String norm = cat.trim().toLowerCase(Locale.ROOT);
        return norm.equals(favTaste1) || norm.equals(favTaste2);
    }

    public boolean hatesTaste(String cat) {
        return cat != null && !cat.isBlank() && cat.trim().toLowerCase(Locale.ROOT).equals(hateTaste);
    }

    public int skillLevel(String skillId) {
        if (skillId == null || skillId.isBlank()) {
            return 0;
        }
        return skillLevels.getOrDefault(skillId.trim().toLowerCase(Locale.ROOT), 0);
    }
}
