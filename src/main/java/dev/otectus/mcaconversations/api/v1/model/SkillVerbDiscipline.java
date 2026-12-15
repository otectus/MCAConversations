package dev.otectus.mcaconversations.api.v1.model;

import java.util.Locale;

/**
 * Practical skill-verb disciplines recognized softly in social dialogue without class lock-in.
 */
public enum SkillVerbDiscipline {
    SMITHING,
    ALCHEMY_BREWING,
    MEDICINE,
    DIPLOMACY,
    TRACKING_SURVEY,
    PERFORMANCE,
    SCHOLARSHIP,
    CRAFT_ARTISAN;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static SkillVerbDiscipline fromKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return CRAFT_ARTISAN;
        }
        for (SkillVerbDiscipline discipline : values()) {
            if (discipline.name().equalsIgnoreCase(raw.trim())) {
                return discipline;
            }
        }
        return CRAFT_ARTISAN;
    }
}
