package dev.otectus.mcaconversations.locale;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Set;

/**
 * The locales this mod ships a <em>complete</em> set of personality overlays for, and which
 * translation keys those overlays actually cover.
 *
 * <p>Kept as plain data with no Minecraft or MCA types so both the client locale hooks and the
 * resource lint tests can agree on one contract. Adding a locale to
 * {@link #WITH_PERSONALITY_OVERLAYS} without also shipping every {@code <personality>.dialogue.*} key
 * for it would make villagers of that locale fall back to English mid-conversation, so
 * {@code LocaleParityTest} fails the build if the two disagree.
 *
 * <p>Similarly, widening MCA's personality-overlay gate for keys this mod does <em>not</em> overlay
 * (such as MCA's own {@code dialogue.main*}, {@code dialogue.greet*}, {@code dialogue.chat.success/*})
 * causes MCA's English-only {@code mca_dialogue_<personality>} packs to shadow localized base
 * translations in {@code pt_br} ({@code 1.8.7} fix). So {@link MCAClientMixin} only widens when
 * {@link #activeKeyHasOverlay()} confirms the current {@code DialogueType.applyFallback} key belongs
 * to the prefixes overlaid by this mod.
 *
 * <p>{@code en_us} and {@code ru_ru} are MCA's own two; {@code BASE_SHIPPED_LOCALES} covers every
 * locale for which this mod ships full UI + base dialogue files ({@code en_us}, {@code pt_br},
 * {@code pt_pt}).
 */
public final class OverlayLocales {

    /** Locales with full personality-overlay coverage. Lowercase MC language codes. */
    public static final Set<String> WITH_PERSONALITY_OVERLAYS = Set.of("en_us", "pt_br", "pt_pt");

    /** Locales this mod itself authors personality overlays for (i.e. excluding MCA's own). */
    public static final Set<String> AUTHORED_BY_THIS_MOD = Set.of("en_us", "pt_br", "pt_pt");

    /**
     * Locales with full shipped base translations ({@code mcaconversations}, {@code mca_dialogue},
     * {@code data/mcaconversations}, and Townstead emotions sidecar). Includes {@code pt_pt}, which
     * uses localized base dialogue and UI without {@code pt_br} personality overlays.
     */
    public static final Set<String> BASE_SHIPPED_LOCALES = Set.of("en_us", "pt_br", "pt_pt");

    private static final int MAX_FALLBACK_DEPTH = 16;
    private static final ThreadLocal<Deque<String>> ACTIVE_FALLBACK_KEYS = new ThreadLocal<>();
    private static final java.util.Set<String> EXTRA_OVERLAY_PREFIXES = new java.util.concurrent.CopyOnWriteArraySet<>();

    /** Registers a custom dialogue key prefix (e.g. {@code "dialogue.runecraft."}) for personality overlay widening. */
    public static void registerOverlayPrefix(String prefix) {
        if (prefix != null) {
            String trimmed = prefix.trim();
            if (!trimmed.isEmpty()) {
                EXTRA_OVERLAY_PREFIXES.add(trimmed);
            }
        }
    }

    /** Clears extra registered overlay prefixes; for isolated test cleanup. */
    public static void clearExtraOverlayPrefixesForTesting() {
        EXTRA_OVERLAY_PREFIXES.clear();
    }

    private OverlayLocales() {
    }

    /** True when {@code languageCode} has complete personality overlays shipped with this mod. */
    public static boolean shipsPersonalityOverlays(String languageCode) {
        return languageCode != null
                && WITH_PERSONALITY_OVERLAYS.contains(languageCode.toLowerCase(Locale.ROOT));
    }

    /** True when {@code languageCode} has complete base localization shipped with this mod. */
    public static boolean shipsBaseLocale(String languageCode) {
        return languageCode != null
                && BASE_SHIPPED_LOCALES.contains(languageCode.toLowerCase(Locale.ROOT));
    }

    /** Records entry into {@code DialogueType.applyFallback(key, ...)} on the current thread. */
    public static void enterFallbackKey(String rawKey) {
        Deque<String> stack = ACTIVE_FALLBACK_KEYS.get();
        if (stack == null) {
            stack = new ArrayDeque<>(2);
            ACTIVE_FALLBACK_KEYS.set(stack);
        } else if (stack.size() >= MAX_FALLBACK_DEPTH) {
            stack.clear();
        }
        stack.push(rawKey == null ? "" : rawKey);
    }

    /** Pops the current {@code DialogueType.applyFallback} key when returning on the current thread. */
    public static void exitFallbackKey() {
        Deque<String> stack = ACTIVE_FALLBACK_KEYS.get();
        if (stack == null) {
            return;
        }
        if (!stack.isEmpty()) {
            stack.pop();
        }
        if (stack.isEmpty()) {
            ACTIVE_FALLBACK_KEYS.remove();
        }
    }

    /** The raw key currently being resolved inside {@code DialogueType.applyFallback}, or null. */
    public static String activeFallbackKey() {
        Deque<String> stack = ACTIVE_FALLBACK_KEYS.get();
        return stack == null || stack.isEmpty() ? null : stack.peek();
    }

    /** True when the active fallback resolution is for a key covered by this mod's personality overlays. */
    public static boolean activeKeyHasOverlay() {
        return shipsOverlayForKey(activeFallbackKey());
    }

    /**
     * Drops MCA's leading dot-delimited {@code #T…}/{@code #E…}/{@code #P…}/{@code #G…} marker tokens
     * from a translation key. Returns empty string for null or marker-only input.
     */
    public static String stripMcaMarkers(String rawKey) {
        if (rawKey == null || rawKey.isEmpty()) {
            return "";
        }
        int i = 0;
        while (i < rawKey.length() && rawKey.charAt(i) == '#') {
            int dot = rawKey.indexOf('.', i);
            if (dot < 0) {
                return "";
            }
            i = dot + 1;
        }
        return rawKey.substring(i);
    }

    /**
     * True iff {@code rawKey} resolves to a dialogue key family whose personality variants this mod
     * actually ships in its {@code mca_dialogue_<personality>} overlays. Native MCA keys (e.g.
     * {@code dialogue.main*}, {@code dialogue.greet*}, {@code dialogue.chat.success/*}) return false
     * so MCA never resolves upstream English-only personality files when playing in non-English
     * locales.
     */
    public static boolean shipsOverlayForKey(String rawKey) {
        String stripped = stripMcaMarkers(rawKey);
        if (stripped.isEmpty()) {
            return false;
        }
        if (stripped.equals("dialogue.conversations")
                || stripped.startsWith("dialogue.conversations.")
                || stripped.startsWith("dialogue.conversations/")
                || stripped.startsWith("dialogue.chatmode.")
                || stripped.equals("dialogue.chat")
                || stripped.startsWith("dialogue.chat/")) {
            return true;
        }
        for (String extra : EXTRA_OVERLAY_PREFIXES) {
            if (stripped.equals(extra) || stripped.startsWith(extra)) {
                return true;
            }
        }
        return false;
    }
}
