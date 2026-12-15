package dev.otectus.mcaconversations.social.chronicle;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Renders chronicle and "while you were away" summary lines in three distinct narrative voices
 * while guaranteeing zero numeric social meters leak into player-facing prose (CONV-207).
 */
public final class PerspectiveVoiceRenderer {

    private static final Pattern METER_LEAK = Pattern.compile("\\b(?:trust|respect|affection|familiarity|score)\\s*[:=]\\s*[-+]?\\d+(?:\\.\\d+)?", Pattern.CASE_INSENSITIVE);

    public enum Voice {
        FIRST_PERSON_CONTACT,
        SETTLEMENT_CHRONICLER,
        NEUTRAL_LEDGER
    }

    private PerspectiveVoiceRenderer() {
    }

    public static String renderLine(
            Voice voice,
            String contactName,
            String settlementName,
            String rawSummary,
            boolean secretRedacted) {
        Voice safeVoice = voice == null ? Voice.SETTLEMENT_CHRONICLER : voice;
        String safeContact = contactName == null || contactName.isBlank() ? "A neighbor" : contactName.trim();
        String safeSettlement = settlementName == null || settlementName.isBlank() ? "the settlement" : settlementName.trim();
        String cleanSummary = secretRedacted
                ? "private matters remained confidential"
                : sanitizeNoMeters(rawSummary);

        return switch (safeVoice) {
            case FIRST_PERSON_CONTACT -> safeContact + " writes from " + safeSettlement + ": \"" + cleanSummary + "\"";
            case SETTLEMENT_CHRONICLER -> "In " + safeSettlement + ", " + safeContact + " — " + cleanSummary + ".";
            case NEUTRAL_LEDGER -> "[" + safeSettlement + "] " + safeContact + ": " + cleanSummary;
        };
    }

    public static String sanitizeNoMeters(String input) {
        if (input == null || input.isBlank()) {
            return "quiet days passed without formal incident";
        }
        String sanitized = METER_LEAK.matcher(input.trim()).replaceAll("[noted]");
        return sanitized.toLowerCase(Locale.ROOT).equals(sanitized) ? sanitized : sanitized;
    }
}
