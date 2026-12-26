package dev.otectus.mcaconversations.social.personality;

import dev.otectus.mcaconversations.api.v1.model.PersonalityVectorView;
import dev.otectus.mcaconversations.identity.IdentityFamily;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.personality.Personalities;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Individualized 15-dimension personality profile derived from MCA's canonical personality, the
 * villager's deterministic profile seed, identity anchors, and persisted life overrides.
 */
public final class PersonalityVector {

    private final Map<PersonalityDimension, Float> values;

    private PersonalityVector(EnumMap<PersonalityDimension, Float> values) {
        this.values = Collections.unmodifiableMap(values);
    }

    public float get(PersonalityDimension dimension) {
        return dimension == null ? 0.0F : values.getOrDefault(dimension, 0.0F);
    }

    public Map<PersonalityDimension, Float> asMap() {
        return values;
    }

    public PersonalityVectorView toApiView() {
        Map<String, Float> out = new LinkedHashMap<>();
        for (PersonalityDimension dim : PersonalityDimension.values()) {
            out.put(dim.key(), get(dim));
        }
        return new PersonalityVectorView(out);
    }

    /** Normalized [0..1] readiness to initiate an unprompted greeting or small talk. */
    public float greetingWillingness() {
        return clamp01(0.50F
                + 0.35F * get(PersonalityDimension.SOCIABILITY)
                - 0.30F * get(PersonalityDimension.RESERVEDNESS)
                - 0.20F * get(PersonalityDimension.SUSPICION));
    }

    /** Normalized [0..1] rate at which unfamiliar/close trust unlocks personal sharing. */
    public float disclosurePacing() {
        return clamp01(0.50F
                + 0.35F * get(PersonalityDimension.EXPRESSIVENESS)
                - 0.35F * get(PersonalityDimension.RESERVEDNESS)
                - 0.15F * get(PersonalityDimension.SUSPICION));
    }

    /** Normalized [0..1] tendency to accept sincere apologies and cool down conflicts. */
    public float conflictDeescalation() {
        return clamp01(0.50F
                + 0.35F * get(PersonalityDimension.EMPATHY)
                + 0.30F * get(PersonalityDimension.PATIENCE)
                - 0.25F * get(PersonalityDimension.SUSPICION));
    }

    /** Normalized [0..1] appreciation of lighthearted jokes and casual teasing. */
    public float humorReceptivity() {
        return clamp01(0.50F
                + 0.45F * get(PersonalityDimension.HUMOR)
                - 0.20F * get(PersonalityDimension.FORMALITY));
    }

    /** Normalized [0..1] preference for polite structure vs casual warmth. */
    public float formalityBias() {
        return clamp01(0.50F
                + 0.45F * get(PersonalityDimension.FORMALITY)
                + 0.15F * get(PersonalityDimension.TRADITIONALISM)
                - 0.20F * get(PersonalityDimension.EXPRESSIVENESS));
    }

    /**
     * Deterministically derives a vector combining MCA personality baseline, seed individuality (so
     * same-trade/same-MCA-personality villagers differ meaningfully), and stable identity anchors.
     */
    public static PersonalityVector derive(String rawMcaPersonality, long seed, VillagerIdentityRecord identity) {
        EnumMap<PersonalityDimension, Float> vec = new EnumMap<>(PersonalityDimension.class);
        for (PersonalityDimension dim : PersonalityDimension.values()) {
            vec.put(dim, seedJitter(seed, dim));
        }

        String mca = Personalities.canonical(rawMcaPersonality);
        applyMcaBaseline(vec, mca);

        try {
            Map<PersonalityDimension, Float> customVec = dev.otectus.mcaconversations.interiority.Interiority
                    .profile(rawMcaPersonality).personalityVector();
            if (!customVec.isEmpty()) {
                customVec.forEach((dim, val) -> add(vec, dim, val == null ? 0.0F : val));
            }
        } catch (Throwable ignored) {
            // Content bundle unavailable in isolated unit tests.
        }

        if (identity != null) {
            applyIdentityModulation(vec, identity);
            identity.personalityOverrides().forEach((key, val) ->
                    PersonalityDimension.byKey(key).ifPresent(dim ->
                            add(vec, dim, val == null ? 0.0F : val)));
        }

        for (PersonalityDimension dim : PersonalityDimension.values()) {
            vec.put(dim, clamp11(vec.get(dim)));
        }
        return new PersonalityVector(vec);
    }

    /** Returns a copy modulated by bounded transient integration modifiers without mutating disk records. */
    public PersonalityVector withModifiers(Map<PersonalityDimension, Float> modifiers) {
        if (modifiers == null || modifiers.isEmpty()) {
            return this;
        }
        EnumMap<PersonalityDimension, Float> next = new EnumMap<>(PersonalityDimension.class);
        for (PersonalityDimension dim : PersonalityDimension.values()) {
            next.put(dim, clamp11(get(dim) + modifiers.getOrDefault(dim, 0.0F)));
        }
        return new PersonalityVector(next);
    }

    private static void applyMcaBaseline(EnumMap<PersonalityDimension, Float> vec, String mca) {
        switch (mca) {
            case "extroverted", "social" -> {
                add(vec, PersonalityDimension.SOCIABILITY, 0.45F);
                add(vec, PersonalityDimension.EXPRESSIVENESS, 0.30F);
                add(vec, PersonalityDimension.RESERVEDNESS, -0.35F);
            }
            case "introverted", "shy" -> {
                add(vec, PersonalityDimension.RESERVEDNESS, 0.45F);
                add(vec, PersonalityDimension.PATIENCE, 0.20F);
                add(vec, PersonalityDimension.SOCIABILITY, -0.35F);
            }
            case "odd", "quirky" -> {
                add(vec, PersonalityDimension.CURIOSITY, 0.45F);
                add(vec, PersonalityDimension.RISK_TOLERANCE, 0.25F);
                add(vec, PersonalityDimension.TRADITIONALISM, -0.25F);
            }
            case "crabby", "grumpy" -> {
                add(vec, PersonalityDimension.SUSPICION, 0.35F);
                add(vec, PersonalityDimension.PATIENCE, -0.35F);
                add(vec, PersonalityDimension.GENEROSITY, -0.15F);
            }
            case "relaxed", "lazy" -> {
                add(vec, PersonalityDimension.PATIENCE, 0.40F);
                add(vec, PersonalityDimension.HUMOR, 0.20F);
                add(vec, PersonalityDimension.AMBITION, -0.25F);
            }
            case "anxious", "nervous" -> {
                add(vec, PersonalityDimension.SUSPICION, 0.30F);
                add(vec, PersonalityDimension.RESERVEDNESS, 0.25F);
                add(vec, PersonalityDimension.CONFIDENCE, -0.35F);
            }
            case "confident", "athletic" -> {
                add(vec, PersonalityDimension.CONFIDENCE, 0.45F);
                add(vec, PersonalityDimension.AMBITION, 0.25F);
                add(vec, PersonalityDimension.RISK_TOLERANCE, 0.25F);
            }
            case "playful", "peppy", "upbeat", "witty" -> {
                add(vec, PersonalityDimension.HUMOR, 0.40F);
                add(vec, PersonalityDimension.SOCIABILITY, 0.30F);
                add(vec, PersonalityDimension.EXPRESSIVENESS, 0.25F);
            }
            case "friendly", "generous" -> {
                add(vec, PersonalityDimension.EMPATHY, 0.40F);
                add(vec, PersonalityDimension.GENEROSITY, 0.35F);
                add(vec, PersonalityDimension.LOYALTY, 0.30F);
            }
            case "peaceful" -> {
                add(vec, PersonalityDimension.PATIENCE, 0.35F);
                add(vec, PersonalityDimension.EMPATHY, 0.25F);
                add(vec, PersonalityDimension.SUSPICION, -0.25F);
                add(vec, PersonalityDimension.RISK_TOLERANCE, -0.15F);
            }
            case "sensitive" -> {
                add(vec, PersonalityDimension.EMPATHY, 0.40F);
                add(vec, PersonalityDimension.RESERVEDNESS, 0.20F);
                add(vec, PersonalityDimension.CONFIDENCE, -0.15F);
            }
            case "gloomy" -> {
                add(vec, PersonalityDimension.RESERVEDNESS, 0.30F);
                add(vec, PersonalityDimension.CONFIDENCE, -0.35F);
                add(vec, PersonalityDimension.HUMOR, -0.25F);
                add(vec, PersonalityDimension.PATIENCE, 0.10F);
            }
            case "flirty" -> {
                add(vec, PersonalityDimension.SOCIABILITY, 0.35F);
                add(vec, PersonalityDimension.EXPRESSIVENESS, 0.35F);
                add(vec, PersonalityDimension.FORMALITY, -0.25F);
            }
            case "greedy" -> {
                add(vec, PersonalityDimension.AMBITION, 0.40F);
                add(vec, PersonalityDimension.SUSPICION, 0.30F);
                add(vec, PersonalityDimension.GENEROSITY, -0.40F);
                add(vec, PersonalityDimension.FORMALITY, 0.10F);
            }
            case "serious" -> {
                add(vec, PersonalityDimension.FORMALITY, 0.35F);
                add(vec, PersonalityDimension.AMBITION, 0.30F);
                add(vec, PersonalityDimension.HUMOR, -0.25F);
            }
            default -> {
                // Neutral MCA personality keeps purely seed-individualized spread.
            }
        }
    }

    private static void applyIdentityModulation(EnumMap<PersonalityDimension, Float> vec,
                                                VillagerIdentityRecord identity) {
        if (identity.has(IdentityFamily.WORK_STYLE, "methodical")
                || identity.has(IdentityFamily.WORK_STYLE, "perfectionist")) {
            add(vec, PersonalityDimension.PATIENCE, 0.20F);
            add(vec, PersonalityDimension.FORMALITY, 0.15F);
        }
        if (identity.has(IdentityFamily.WORK_STYLE, "collaborative")
                || identity.has(IdentityFamily.SOCIAL_STYLE, "host")) {
            add(vec, PersonalityDimension.SOCIABILITY, 0.20F);
            add(vec, PersonalityDimension.GENEROSITY, 0.10F);
        }
        if (identity.has(IdentityFamily.SOCIAL_STYLE, "observer")
                || identity.has(IdentityFamily.SOCIAL_STYLE, "listener")
                || identity.has(IdentityFamily.DISCLOSURE_STYLE, "reluctant")
                || identity.has(IdentityFamily.DISCLOSURE_STYLE, "gradual")
                || identity.has(IdentityFamily.VALUE, "privacy")) {
            add(vec, PersonalityDimension.RESERVEDNESS, 0.25F);
            add(vec, PersonalityDimension.LOYALTY, 0.15F);
        }
        if (identity.has(IdentityFamily.DISCLOSURE_STYLE, "direct")
                || identity.has(IdentityFamily.DISCLOSURE_STYLE, "humorous")) {
            add(vec, PersonalityDimension.EXPRESSIVENESS, 0.20F);
        }
        if (identity.has(IdentityFamily.VALUE, "tradition")
                || identity.has(IdentityFamily.VALUE, "duty")) {
            add(vec, PersonalityDimension.TRADITIONALISM, 0.25F);
            add(vec, PersonalityDimension.LOYALTY, 0.20F);
        }
        if (identity.has(IdentityFamily.VALUE, "mercy")
                || identity.has(IdentityFamily.VALUE, "fairness")
                || identity.has(IdentityFamily.VALUE, "hospitality")) {
            add(vec, PersonalityDimension.EMPATHY, 0.20F);
            add(vec, PersonalityDimension.GENEROSITY, 0.20F);
        }
        if (identity.has(IdentityFamily.VALUE, "curiosity")
                || identity.has(IdentityFamily.INTEREST, "exploration")) {
            add(vec, PersonalityDimension.CURIOSITY, 0.25F);
            add(vec, PersonalityDimension.RISK_TOLERANCE, 0.15F);
        }
        if (identity.has(IdentityFamily.VALUE, "ambition")) {
            add(vec, PersonalityDimension.AMBITION, 0.25F);
        }
    }

    private static float seedJitter(long seed, PersonalityDimension dim) {
        long z = seed + (0x9E3779B97F4A7C15L * (dim.ordinal() + 1L));
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        float unit = ((z >>> 40) & 0xFFFFFF) / (float) 0xFFFFFF; // [0, 1]
        return (unit * 0.70F) - 0.35F; // [-0.35, +0.35]
    }

    private static void add(EnumMap<PersonalityDimension, Float> vec, PersonalityDimension dim, float delta) {
        vec.put(dim, vec.getOrDefault(dim, 0.0F) + delta);
    }

    private static float clamp11(float v) {
        return Math.max(-1.0F, Math.min(1.0F, v));
    }

    private static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }
}
