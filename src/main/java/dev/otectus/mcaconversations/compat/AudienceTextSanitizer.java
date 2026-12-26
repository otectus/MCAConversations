package dev.otectus.mcaconversations.compat;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Side-safe sanitizer that prevents raw translation keys (standalone or embedded inside spoken
 * conversational frames such as {@code "I'm afraid that won't work just yet—realm.mcakingdoms.petition.refused.no_hardship"})
 * from ever reaching players in chat, cinematic dialogue, or overlays.
 */
public final class AudienceTextSanitizer {

    /**
     * Matches standalone or embedded translation keys belonging to MCA: Kingdoms, MCA: Conversations,
     * Townstead, or MCA dialogue namespaces while avoiding decimal numbers, version strings, and prose.
     */
    private static final Pattern KEY_TOKEN = Pattern.compile(
            "(?<![A-Za-z0-9_./:-])("
                    + "(?:realm|politics|interaction|civic|warfare|organization|progression|condition|evolution"
                    + "|dynasty|development|heraldry|task|menu|screen|gui|command|notice|message|text|kingdom"
                    + "|unavailable|document|guide|worldcontext|waystones|external|steward|facts|reload|subtitles)"
                    + "\\.(?:mcakingdoms|mcareputation|mcaquests|mcacrime|mcamobcompat|pueblovivo|mcaromanticexpansion|mcasocial)"
                    + "\\.[a-z0-9_]+(?:\\.[a-z0-9_]+)*"
                    + "|(?:mcakingdoms|mcaconversations|townstead|mcareputation|mcaquests|mcacrime|mcamobcompat"
                    + "|pueblovivo|mcaromanticexpansion|mcasocial|gui\\.mcaconversations|dialogue\\.conversations)"
                    + "\\.[a-z0-9_]+(?:\\.[a-z0-9_]+)*"
                    + ")(?![A-Za-z0-9_./-])");

    private static final Pattern FULL_DOTTED_KEY = Pattern.compile("^[a-z][a-z0-9_-]*(?:\\.[a-z0-9_-]+){2,}$");

    private static final List<String> LEDGER_PREFIXES = List.of(
            "Refused:", "Denied:", "Declined:", "Granted:", "Heard:", "Noted:",
            "Denegado:", "Denegada:", "Rechazado:", "Rechazada:",
            "Concedido:", "Concedida:", "Escuchado:", "Anotado:",
            "Recusada:", "Recusado:", "Ouvida:", "Registrada:", "Registrado:",
            "驳回：", "拒绝：", "已批准：", "已受理：", "已记录："
    );

    private static final List<String> HUMANIZE_STRIP_PREFIXES = List.of(
            "realm.mcakingdoms.petition.refused.",
            "realm.mcakingdoms.petition.granted.appointed.",
            "realm.mcakingdoms.petition.granted.",
            "realm.mcakingdoms.petition.",
            "realm.mcakingdoms.court.",
            "realm.mcakingdoms.fiscal.",
            "realm.mcakingdoms.refusal.",
            "realm.mcakingdoms.store.",
            "realm.mcakingdoms.news.",
            "realm.mcakingdoms.tax.",
            "realm.mcakingdoms.",
            "politics.mcakingdoms.",
            "interaction.mcakingdoms.realm.done.",
            "interaction.mcakingdoms.",
            "civic.mcakingdoms.",
            "warfare.mcakingdoms.",
            "mcakingdoms.",
            "mcaconversations.ambition.",
            "mcaconversations.activity.recipe_note.",
            "mcaconversations.recipe_note.",
            "mcaconversations.audience.chat.",
            "mcaconversations.",
            "gui.mcaconversations.",
            "dialogue.conversations.",
            "townstead.",
            "mcareputation.",
            "mcaquests.",
            "mcacrime.",
            "mcamobcompat.",
            "pueblovivo.",
            "mcaromanticexpansion.",
            "mcasocial."
    );

    private AudienceTextSanitizer() {
    }

    /** True when the entire string is a bare translation key token (no spaces). */
    public static boolean looksLikeTranslationKey(@Nullable String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.indexOf(' ') >= 0 || trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\t') >= 0) {
            return false;
        }
        return KEY_TOKEN.matcher(trimmed).matches() || FULL_DOTTED_KEY.matcher(trimmed).matches();
    }

    /** True when the text is or contains a raw mod translation key token. */
    public static boolean containsTranslationKey(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        return looksLikeTranslationKey(raw) || KEY_TOKEN.matcher(raw).find();
    }

    /**
     * Resolves any standalone or embedded translation keys using the supplied translation lookup.
     * When a key is embedded after a spoken lead-in (for example an em-dash), redundant ledger
     * prefixes such as {@code "Refused:"} are stripped and sentence case is adjusted so the result
     * reads like natural speech.
     */
    public static String sanitize(@Nullable String raw,
                                  @Nullable Predicate<String> hasTranslation,
                                  @Nullable Function<String, String> translate) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String trimmed = raw.trim();
        if (looksLikeTranslationKey(trimmed)) {
            if (hasTranslation != null && translate != null && hasTranslation.test(trimmed)) {
                String resolved = translate.apply(trimmed);
                if (resolved != null && !resolved.isBlank() && !resolved.equals(trimmed)) {
                    return resolved;
                }
            }
            return humanizeKey(trimmed, false);
        }

        Matcher matcher = KEY_TOKEN.matcher(raw);
        if (!matcher.find()) {
            return raw;
        }
        StringBuilder out = new StringBuilder(raw.length() + 32);
        int cursor = 0;
        do {
            String before = raw.substring(cursor, matcher.start());
            out.append(before);
            String key = matcher.group(1);
            boolean afterClauseLeadIn = isClauseLeadIn(out);
            String replacement = resolveSingleKey(key, afterClauseLeadIn, hasTranslation, translate);
            out.append(replacement);
            cursor = matcher.end();
        } while (matcher.find());
        out.append(raw.substring(cursor));
        return out.toString();
    }

    /**
     * Converts server-side text into a {@link Component} that never sends a raw translation key to
     * players. Standalone keys become {@link Component#translatableWithFallback} so each client
     * translates in its own locale; embedded keys are resolved against the server language table
     * when present, or spliced as {@link Component#translatableWithFallback} segments when absent.
     */
    public static Component toServerComponent(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return Component.empty();
        }
        String trimmed = raw.trim();
        if (looksLikeTranslationKey(trimmed)) {
            return Component.translatableWithFallback(trimmed, humanizeKey(trimmed, false));
        }

        Matcher matcher = KEY_TOKEN.matcher(raw);
        if (!matcher.find()) {
            return Component.literal(raw);
        }

        Language lang = safeServerLanguage();
        MutableComponent out = Component.empty();
        StringBuilder textSoFar = new StringBuilder();
        int cursor = 0;
        do {
            String before = raw.substring(cursor, matcher.start());
            if (!before.isEmpty()) {
                out.append(Component.literal(before));
                textSoFar.append(before);
            }
            String key = matcher.group(1);
            boolean afterLeadIn = isClauseLeadIn(textSoFar);
            String fallback = (lang != null && lang.has(key))
                    ? adaptResolvedValue(lang.getOrDefault(key), afterLeadIn)
                    : humanizeKey(key, afterLeadIn);
            out.append(Component.translatableWithFallback(key, fallback));
            textSoFar.append(fallback);
            cursor = matcher.end();
        } while (matcher.find());
        if (cursor < raw.length()) {
            out.append(Component.literal(raw.substring(cursor)));
        }
        return out;
    }

    /** Converts an unresolved dotted key into readable English text without internal prefixes. */
    public static String humanizeKey(@Nullable String key, boolean lowercaseLeading) {
        if (key == null || key.isBlank()) {
            return "";
        }
        String s = key.trim();
        String lower = s.toLowerCase(Locale.ROOT);
        boolean stripped = false;
        for (String prefix : HUMANIZE_STRIP_PREFIXES) {
            if (lower.startsWith(prefix)) {
                s = s.substring(prefix.length());
                stripped = true;
                break;
            }
        }
        if (!stripped && s.contains(".")) {
            String[] parts = s.split("\\.");
            s = parts[parts.length - 1];
        } else if (s.contains(".")) {
            s = s.replace('.', ' ');
        }
        s = s.replace('_', ' ').replace('-', ' ').trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) {
            return lowercaseLeading ? "that cannot be done right now" : "That cannot be done right now.";
        }
        if (lowercaseLeading) {
            return s.toLowerCase(Locale.ROOT);
        }
        return Character.toUpperCase(s.charAt(0)) + (s.length() > 1 ? s.substring(1).toLowerCase(Locale.ROOT) : "");
    }

    private static String resolveSingleKey(String key,
                                           boolean afterClauseLeadIn,
                                           @Nullable Predicate<String> hasTranslation,
                                           @Nullable Function<String, String> translate) {
        if (hasTranslation != null && translate != null && hasTranslation.test(key)) {
            String resolved = translate.apply(key);
            if (resolved != null && !resolved.isBlank() && !resolved.equals(key)) {
                return adaptResolvedValue(resolved, afterClauseLeadIn);
            }
        }
        return humanizeKey(key, afterClauseLeadIn);
    }

    private static String adaptResolvedValue(String value, boolean afterClauseLeadIn) {
        String s = value == null ? "" : value.trim();
        if (!afterClauseLeadIn || s.isEmpty()) {
            return s;
        }
        for (String prefix : LEDGER_PREFIXES) {
            if (s.regionMatches(true, 0, prefix, 0, prefix.length())) {
                String rest = s.substring(prefix.length()).trim();
                if (!rest.isEmpty()) {
                    s = rest;
                }
                break;
            }
        }
        if (s.length() >= 2
                && s.charAt(0) >= 'A' && s.charAt(0) <= 'Z'
                && Character.isLowerCase(s.charAt(1))
                && !(s.charAt(0) == 'I' && (s.charAt(1) == ' ' || s.charAt(1) == '\''))) {
            s = Character.toLowerCase(s.charAt(0)) + s.substring(1);
        }
        return s;
    }

    private static boolean isClauseLeadIn(CharSequence prefixSoFar) {
        int i = prefixSoFar.length() - 1;
        while (i >= 0 && Character.isWhitespace(prefixSoFar.charAt(i))) {
            i--;
        }
        if (i < 0) {
            return false;
        }
        char last = prefixSoFar.charAt(i);
        return last == '\u2014' || last == '\u2013' || last == '-' || last == ':' || last == ',';
    }

    @Nullable
    private static Language safeServerLanguage() {
        try {
            return Language.getInstance();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
