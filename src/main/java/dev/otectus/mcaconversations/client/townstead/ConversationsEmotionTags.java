package dev.otectus.mcaconversations.client.townstead;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.ClientUiResourceGeneration;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser;
import dev.otectus.mcaconversations.compat.Townstead;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.Reader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sidecar emotion-tag lookup index for Conversations dialogue lines. Client only.
 *
 * <p>Reads {@code assets/mcaconversations/townstead_emotions/<locale>.json} (layered with optional
 * {@code assets/mcaconversations/dialogue_emotions/<locale>.json}) and caches exact-key and
 * unambiguous plain-text lookups across resource/language reloads.
 *
 * <p>Used both by {@link dev.otectus.mcaconversations.mixin.client.TownsteadEmotionTagOverridesMixin}
 * (gated on {@link Townstead#emotionEffectsEnabled()} and filtered to Townstead-native tags) and by
 * Conversations' own expressive dialogue renderer regardless of whether Townstead is installed.
 */
public final class ConversationsEmotionTags {

    private static final Pattern TAG_NAME_PATTERN = Pattern.compile("</?\\s*([A-Za-z][A-Za-z0-9_-]{0,31})\\s*/?>");

    /** Tags Townstead's own EffectTagParser understands. */
    private static final Set<String> TOWNSTEAD_NATIVE_TAGS = Set.of(
            "happy", "angry", "sad", "scared", "whisper", "yell", "frozen",
            "burning", "nervous", "flirty", "mysterious", "drunk", "sleepy", "excited"
    );

    /** Key to tagged line, and plain text to tagged line where the plain text is unambiguous. */
    record Index(Map<String, String> byKey, Map<String, String> byPlain) {
        static final Index EMPTY = new Index(Map.of(), Map.of());
    }

    private static Index index = Index.EMPTY;
    private static String indexedLocale = "";
    private static int indexedGeneration = -1;

    private ConversationsEmotionTags() {
    }

    /** Townstead mixin entry point: tagged line for a translation key, gated by config. */
    public static String byKey(String key) {
        if (!Townstead.emotionEffectsEnabled() || key == null) {
            return null;
        }
        return filterForTownstead(lookupByKey(key));
    }

    /** Townstead mixin entry point: tagged line whose plain text matches (with speaker-prefix fallback). */
    public static String byResolvedText(String plain) {
        if (!Townstead.emotionEffectsEnabled() || plain == null) {
            return null;
        }
        return filterForTownstead(lookupByResolvedText(plain));
    }

    /** Conversations-internal key lookup (works with or without Townstead). */
    public static String lookupByKey(String key) {
        return key == null ? null : current().byKey().get(key);
    }

    /**
     * Conversations-internal plain-text lookup with unambiguous {@code "Speaker: body"} fallback.
     */
    public static String lookupByResolvedText(String plain) {
        return lookupByResolvedText(current(), plain);
    }

    static String lookupByResolvedText(Index idx, String plain) {
        if (idx == null || plain == null || plain.isEmpty()) {
            return null;
        }
        String direct = idx.byPlain().get(plain);
        if (direct != null) {
            return direct;
        }
        int sep = plain.indexOf(": ");
        if (sep > 0 && sep + 2 < plain.length()) {
            String prefix = plain.substring(0, sep + 2);
            String body = plain.substring(sep + 2);
            String bodyTagged = idx.byPlain().get(body);
            if (bodyTagged != null) {
                return prefix + bodyTagged;
            }
        }
        return null;
    }

    static String filterForTownstead(String tagged) {
        if (tagged == null) {
            return null;
        }
        Matcher m = TAG_NAME_PATTERN.matcher(tagged);
        while (m.find()) {
            String name = m.group(1).toLowerCase(Locale.ROOT);
            if (!TOWNSTEAD_NATIVE_TAGS.contains(name)) {
                return null;
            }
        }
        return tagged;
    }

    private static Index current() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            String locale = minecraft.getLanguageManager().getSelected();
            int generation = ClientUiResourceGeneration.current();
            if (!locale.equals(indexedLocale) || generation != indexedGeneration) {
                index = load(minecraft, locale);
                indexedLocale = locale;
                indexedGeneration = generation;
            }
            return index;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Emotion sidecar unavailable; clean text only", t);
            return Index.EMPTY;
        }
    }

    private static Index load(Minecraft minecraft, String locale) {
        Map<String, String> tagged = new HashMap<>();
        List<String> codes = "en_us".equals(locale) ? List.of("en_us") : List.of("en_us", locale);
        for (String code : codes) {
            for (String folder : List.of("townstead_emotions", "dialogue_emotions")) {
                ResourceLocation file = ResourceLocation.tryParse(
                        McaConversations.MOD_ID + ":" + folder + "/" + code + ".json");
                if (file == null) {
                    continue;
                }
                for (Resource resource : minecraft.getResourceManager().getResourceStack(file)) {
                    try (Reader reader = resource.openAsReader()) {
                        JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                            if (!entry.getKey().startsWith("_") && entry.getValue().isJsonPrimitive()) {
                                tagged.put(entry.getKey(), entry.getValue().getAsString());
                            }
                        }
                    } catch (Exception e) {
                        McaConversations.LOGGER.debug("unreadable emotion sidecar {}", file, e);
                    }
                }
            }
        }
        return build(tagged);
    }

    /** Pure: the two lookups for a set of tagged lines. */
    static Index build(Map<String, String> tagged) {
        Map<String, String> byPlain = new HashMap<>();
        Set<String> collided = new HashSet<>();
        for (String line : tagged.values()) {
            String plain = strip(line);
            if (plain.equals(line)) {
                continue;
            }
            String previous = byPlain.putIfAbsent(plain, line);
            if (previous != null && !previous.equals(line)) {
                collided.add(plain);
            }
        }
        collided.forEach(byPlain::remove);
        return new Index(Map.copyOf(tagged), Map.copyOf(byPlain));
    }

    /** The visible text of a tagged line, safely recovering malformed or unclosed tags. */
    public static String strip(String tagged) {
        return EmotionMarkupParser.stripToPlainText(tagged);
    }
}
