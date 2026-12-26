package dev.otectus.mcaconversations.conversation;

import java.util.List;

/**
 * The seventeen datapack sections this mod owns, with the directory each is read from and the class the
 * boundary note inventories it under. One enum so the coordinator, the diagnostics and the inventory
 * test all name the same fifteen things in the same order.
 *
 * <p>The order is the registration order the eleven separate listeners used to have, preserved so a
 * log read against the old boundary note still lines up; the Townstead holiday mapping, added in
 * 1.8.0, follows them, and the three presentation sections of 1.8.3 come last. Those three are the
 * only sections whose malformed entries are {@link ContentSeverity#SKIPPED} rather than refused: a
 * broken gesture or signal rule costs that gesture or signal, never the dialogue it decorates.
 */
public enum ContentSection {

    CHAT_INTENTS("chat_intents", "ChatIntentLoader"),
    CONVERSATION_CATALOG("conversation_catalog", "ConversationCatalogLoader"),
    CONVERSATION_BEATS("conversation_beats", "BeatContractLoader"),
    PROFESSION_PROFILES("profession_profiles", "ProfessionProfileLoader"),
    INTERIORITY("interiority", "Interiority"),
    IDENTITY_TOKENS("identity_tokens", "IdentityCatalogLoader"),
    CONVERSATION_SCENES("conversation_scenes", "SceneCatalogLoader"),
    VILLAGE_CULTURE("village_culture", "VillageCultureCatalogLoader"),
    EPISODE_TEMPLATES("episode_templates", "NarrativeCatalogLoader$Episodes"),
    THREAD_TEMPLATES("thread_templates", "NarrativeCatalogLoader$Threads"),
    COMMITMENT_TEMPLATES("commitment_templates", "NarrativeCatalogLoader$Commitments"),
    TOWNSTEAD_HOLIDAYS("townstead_holidays", "TownsteadHolidays"),
    /** 1.8.3: expression rules (handoff §7.2). Cosmetic: a bad entry is skipped, never refuses the bundle. */
    CONVERSATION_EXPRESSIONS("conversation_expressions", "ExpressionCatalog$Rules"),
    /** 1.8.3: server-known expression profile descriptors (handoff §7.3). Cosmetic, like the rules. */
    EXPRESSION_PROFILES("conversation_expression_profiles", "ExpressionCatalog$Profiles"),
    /** 1.8.3: attention signal rules (handoff §7.4). Presentation of availability, skipped when broken. */
    CONVERSATION_ATTENTION("conversation_attention", "AttentionCatalog"),
    /** 2.0.0: declarative multi-turn social dialogues with predicate and cycle validation. */
    SOCIAL_DIALOGUES("social_dialogues", "SocialDialogueLoader"),
    SUPERNATURAL_DIALOGUES("supernatural_dialogues", "NativeNpcDialogueRegistry");

    private final String directory;
    private final String listener;

    ContentSection(String directory, String listener) {
        this.directory = directory;
        this.listener = listener;
    }

    /**
     * True for the presentation sections (expressions, profiles, attention): their problems never refuse
     * an attempt, because no dialogue depends on them (handoff §7.5).
     */
    public boolean cosmetic() {
        return this == CONVERSATION_EXPRESSIONS || this == EXPRESSION_PROFILES || this == CONVERSATION_ATTENTION;
    }

    /** A problem in a cosmetic section, softened from refused to skipped; anything else unchanged. */
    public List<ContentProblem> soften(List<ContentProblem> problems) {
        if (!cosmetic()) {
            return problems;
        }
        List<ContentProblem> out = new java.util.ArrayList<>(problems.size());
        for (ContentProblem problem : problems) {
            out.add(problem.severity().fatal() ? problem.withSeverity(ContentSeverity.SKIPPED) : problem);
        }
        return out;
    }

    /** {@code data/<namespace>/<directory>/*.json}. */
    public String directory() {
        return directory;
    }

    /** The class the boundary note inventories this section under, for the {@code listener} field. */
    public String listener() {
        return listener;
    }
}
