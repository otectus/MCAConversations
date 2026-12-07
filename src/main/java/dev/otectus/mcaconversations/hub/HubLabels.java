package dev.otectus.mcaconversations.hub;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What a dynamic hub entry is called, and what a player can say to pick it (spec §14.2).
 *
 * <p>Eleven labels, all authored: five ways of saying "about what we were discussing", five of saying
 * "may I ask about that", and one neutral "what's on your mind?". None of them can be more specific
 * than a domain, which is what makes the privacy rule structural rather than a thing content has to
 * remember — there is no wording available to a label that could name a person or a secret.
 *
 * <p>The continuation wording is deliberately flat. A villager picking a subject back up has no way
 * of knowing whether the player left it four days ago or was interrupted mid-sentence, so the label
 * says only that there was something, and the authored resume scene says what.
 *
 * <p>The phrases are the matching side of the same eleven entries. They are checked before the
 * ordinary intent matcher, because a live hub entry is an exact offer the player has just been shown
 * and should not have to compete with the general corpus for it.
 */
public final class HubLabels {

    private HubLabels() {
    }

    /** The lang key for one entry's label. */
    public static String langKey(HubSlot slot) {
        return slot == null ? "" : "mcaconversations.hub." + keyOf(slot);
    }

    /** The lang key for a kind and domain, for the locale tests and the compiler. */
    public static String langKey(HubSlot.Kind kind, HubDomain domain) {
        return "mcaconversations.hub." + keyOf(kind, domain);
    }

    /** Every label key this build can show, so a locale test can check them all exist. */
    public static List<String> allLangKeys() {
        List<String> keys = new ArrayList<>();
        keys.add(langKey(HubSlot.Kind.MIND, HubDomain.WORK));
        for (HubSlot.Kind kind : List.of(HubSlot.Kind.CONTINUE, HubSlot.Kind.ASK)) {
            for (HubDomain domain : HubDomain.values()) {
                keys.add(langKey(kind, domain));
            }
        }
        return List.copyOf(keys);
    }

    /**
     * The phrases that pick this entry in chat.
     *
     * <p>Short and unmistakable on purpose. These are checked ahead of the general matcher, so a
     * phrase that could plausibly mean something else would quietly shadow a real topic — which is
     * why none of them is a bare word.
     */
    public static List<String> phrases(HubSlot slot) {
        if (slot == null) {
            return List.of();
        }
        if (slot.kind() == HubSlot.Kind.MIND) {
            return MIND_PHRASES;
        }
        String domain = slot.domain().key();
        List<String> out = new ArrayList<>();
        if (slot.kind() != HubSlot.Kind.CONTINUE) {
            out.add("ask about your " + domain);
            out.add("can i ask about the " + domain);
            out.add("tell me about your " + domain);
            out.addAll(portugueseAskPhrases(slot.domain()));
            return List.copyOf(out);
        }
        // The label's own wording first, so a player who types back what the villager offered is
        // taken at their word, then the shorter ways of saying the same thing.
        String noun = continuationNoun(slot.domain());
        if (noun.isEmpty()) {
            out.add("about what we were discussing");
            out.add("where were we");
            out.add("go on about your " + domain);
        } else {
            out.add("about what we were discussing " + noun);
            out.add("about what we were discussing");
            out.add("where were we");
            out.add("go on about your " + domain);
            out.add("carry on about the " + domain);
        }
        out.addAll(portugueseContinuePhrases(slot.domain()));
        return List.copyOf(out);
    }

    /** Multi-word Portuguese (pt_br & pt_pt) phrases for asking about an offered hub domain. */
    private static List<String> portugueseAskPhrases(HubDomain domain) {
        return switch (domain) {
            case WORK -> List.of("como ta indo o trabalho", "como esta indo o trabalho",
                    "como esta a correr o trabalho", "posso perguntar sobre o trabalho",
                    "me fale do seu trabalho", "fala me do teu trabalho");
            case FAMILY -> List.of("como anda a familia", "posso perguntar sobre a familia",
                    "me fale da sua familia", "fala me da tua familia");
            case VILLAGE -> List.of("como andam as coisas na vila", "o que se passa pela aldeia",
                    "posso perguntar sobre a vila", "posso perguntar sobre a aldeia",
                    "me fale da vila", "fala me da aldeia");
            case EVERYDAY -> List.of("como ta o seu dia", "como esta o seu dia",
                    "como esta a correr o teu dia", "posso perguntar sobre o seu dia",
                    "como vai o seu dia");
            case PERSONAL -> List.of("tem um minuto pra uma pergunta pessoal",
                    "tem um minuto para uma pergunta pessoal",
                    "tens um minuto para uma pergunta pessoal",
                    "posso fazer uma pergunta pessoal");
        };
    }

    /** Multi-word Portuguese (pt_br & pt_pt) phrases for resuming an offered hub thread. */
    private static List<String> portugueseContinuePhrases(HubDomain domain) {
        return switch (domain) {
            case WORK -> List.of("voltando pro seu trabalho do que a gente falava",
                    "voltando para o seu trabalho do que a gente falava",
                    "voltando ao teu trabalho do que falavamos",
                    "sobre o que estavamos falando do trabalho",
                    "continuar falando do trabalho");
            case FAMILY -> List.of("voltando pra sua familia do que a gente falava",
                    "voltando para sua familia do que a gente falava",
                    "voltando a tua familia do que falavamos",
                    "sobre o que estavamos falando da familia",
                    "continuar falando da familia");
            case VILLAGE -> List.of("voltando pra vila do que a gente falava",
                    "voltando para vila do que a gente falava",
                    "voltando a aldeia do que falavamos",
                    "sobre o que estavamos falando da vila",
                    "sobre o que estavamos a falar da aldeia");
            case EVERYDAY -> List.of("voltando pro seu dia do que a gente falava",
                    "voltando para o seu dia do que a gente falava",
                    "voltando ao teu dia do que falavamos",
                    "continuar falando do seu dia");
            case PERSONAL -> List.of("voltando pro que a gente tava falando mais cedo",
                    "voltando para o que a gente estava falando mais cedo",
                    "voltando ao que estavamos a falar ha pouco",
                    "sobre o que estavamos falando",
                    "sobre o que estavamos a falar",
                    "onde paramos");
        };
    }

    /**
     * How a continuation label names its domain, or empty when it names nothing.
     *
     * <p>Restrained on purpose. "About what we were discussing" is the whole of the personal entry,
     * because a label that said which personal thing would be saying it to a player who has not been
     * told — and the other four say no more than the domain the hub already allows them.
     */
    static String continuationNoun(HubDomain domain) {
        return switch (domain) {
            case WORK -> "your work";
            case FAMILY -> "your family";
            case VILLAGE -> "the village";
            case EVERYDAY -> "your day";
            case PERSONAL -> "";
        };
    }

    private static final List<String> MIND_PHRASES = List.of(
            "what is on your mind", "whats on your mind", "anything on your mind",
            "ta pensando em alguma coisa", "esta pensando em alguma coisa", "o que esta pensando",
            "o que esta na sua mente", "tens alguma coisa em mente", "algo em mente",
            "alguma coisa em mente");

    /**
     * 1.8.3: what a player may type to open the conversation a villager's attention signal advertises.
     * The hub's own "what's on your mind" phrases, plus the attention entry's label, so typing back what
     * the menu shows works exactly as pressing it.
     */
    private static final List<String> ATTENTION_PHRASES = List.of(
            "what is on your mind", "whats on your mind", "anything on your mind", "something on your mind",
            "something new",
            "ta pensando em alguma coisa", "esta pensando em alguma coisa", "o que esta pensando",
            "o que esta na sua mente", "tens alguma coisa em mente", "algo em mente",
            "alguma coisa em mente", "algo novo", "alguma novidade");

    /** True when {@code typed} asks for the villager's advertised signal. */
    public static boolean asksForAttention(String typed) {
        if (typed == null) {
            return false;
        }
        String needle = normalize(typed);
        for (String phrase : ATTENTION_PHRASES) {
            if (needle.equals(normalize(phrase))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The slot a typed line picks out of the ones currently offered, if any.
     *
     * <p>Deliberately an exact-ish match rather than a scored one: a hub entry is an offer the player
     * has this moment been shown, and something that merely resembles it should fall through to the
     * ordinary matcher rather than be treated as a selection.
     */
    public static Optional<HubSlot> resolve(HubPlan plan, String typed) {
        if (plan == null || plan.isEmpty() || typed == null) {
            return Optional.empty();
        }
        String needle = normalize(typed);
        if (needle.isEmpty()) {
            return Optional.empty();
        }
        for (HubSlot slot : plan.slots()) {
            for (String phrase : phrases(slot)) {
                if (needle.equals(normalize(phrase))) {
                    return Optional.of(slot);
                }
            }
        }
        return Optional.empty();
    }

    private static String keyOf(HubSlot slot) {
        return keyOf(slot.kind(), slot.domain());
    }

    private static String keyOf(HubSlot.Kind kind, HubDomain domain) {
        return kind == HubSlot.Kind.MIND ? kind.key() : kind.key() + "." + domain.key();
    }

    private static String normalize(String text) {
        String folded = java.text.Normalizer.normalize(text.toLowerCase(Locale.ROOT),
                java.text.Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        StringBuilder out = new StringBuilder(folded.length());
        for (char c : folded.toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                out.append(c);
            } else if (Character.isWhitespace(c) && out.length() > 0 && out.charAt(out.length() - 1) != ' ') {
                out.append(' ');
            }
        }
        return out.toString().trim();
    }
}
