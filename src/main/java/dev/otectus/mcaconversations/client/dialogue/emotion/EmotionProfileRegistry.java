package dev.otectus.mcaconversations.client.dialogue.emotion;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Resource-pack-driven registry of {@link EmotionProfile} definitions and aliases.
 *
 * <p>Reads {@code assets/<namespace>/emotion_profiles/*.json} in stack order on every client
 * resource reload, layering partial overrides cleanly over built-in defaults and allowing custom
 * packs to register additional emotion tags.
 */
public final class EmotionProfileRegistry implements ResourceManagerReloadListener {

    public static final EmotionProfileRegistry INSTANCE = new EmotionProfileRegistry();

    private static final String DEFAULTS_PATH = "mcaconversations:emotion_profiles/defaults.json";
    private static final AtomicInteger GENERATION = new AtomicInteger(1);

    public record Snapshot(Map<String, EmotionProfile> profiles, Map<String, String> aliases, int generation) {
        public Snapshot {
            profiles = Map.copyOf(profiles);
            aliases = Map.copyOf(aliases);
        }

        public static Snapshot defaults(int generation) {
            return new Snapshot(EmotionProfile.defaults(), Map.of(), generation);
        }
    }

    private static volatile Snapshot current = Snapshot.defaults(1);

    private EmotionProfileRegistry() {
    }

    public static Snapshot snapshot() {
        return current;
    }

    public static int generation() {
        return current.generation();
    }

    public static boolean isKnownTag(String rawName) {
        return resolveId(rawName).isPresent();
    }

    public static Optional<String> resolveId(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return Optional.empty();
        }
        String norm = rawName.trim().toLowerCase(Locale.ROOT);
        Snapshot snap = current;
        if (snap.profiles().containsKey(norm)) {
            return Optional.of(norm);
        }
        String aliased = snap.aliases().get(norm);
        if (aliased != null && snap.profiles().containsKey(aliased)) {
            return Optional.of(aliased);
        }
        return Optional.empty();
    }

    public static EmotionProfile get(String id) {
        if (id == null || id.isBlank()) {
            return EmotionProfile.NORMAL;
        }
        Snapshot snap = current;
        String norm = id.trim().toLowerCase(Locale.ROOT);
        EmotionProfile direct = snap.profiles().get(norm);
        if (direct != null) {
            return direct;
        }
        String aliased = snap.aliases().get(norm);
        if (aliased != null) {
            EmotionProfile target = snap.profiles().get(aliased);
            if (target != null) {
                return target;
            }
        }
        return EmotionProfile.NORMAL;
    }

    public static Set<String> allIds() {
        return current.profiles().keySet();
    }

    public static void installForTest(Snapshot snapshot) {
        current = snapshot == null ? Snapshot.defaults(GENERATION.incrementAndGet()) : snapshot;
    }

    public static void resetToDefaults() {
        current = Snapshot.defaults(GENERATION.incrementAndGet());
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        if (resourceManager == null) {
            resetToDefaults();
            return;
        }
        List<JsonObject> layers = new ArrayList<>();
        try {
            Map<ResourceLocation, List<Resource>> stacks = resourceManager.listResourceStacks(
                    "emotion_profiles", rl -> rl.getPath().endsWith(".json"));
            List<ResourceLocation> keys = new ArrayList<>(stacks.keySet());
            keys.sort(Comparator.comparing((ResourceLocation rl) -> DEFAULTS_PATH.equals(rl.toString()) ? 0 : 1)
                    .thenComparing(ResourceLocation::toString));
            for (ResourceLocation rl : keys) {
                for (Resource resource : stacks.get(rl)) {
                    try (Reader reader = resource.openAsReader()) {
                        JsonElement parsed = JsonParser.parseReader(reader);
                        if (parsed != null && parsed.isJsonObject()) {
                            layers.add(parsed.getAsJsonObject());
                        }
                    } catch (Exception e) {
                        McaConversations.LOGGER.warn("Ignoring malformed emotion profile file {}", rl, e);
                    }
                }
            }
        } catch (Exception e) {
            McaConversations.LOGGER.warn("Failed reading emotion_profiles resource packs; keeping built-in defaults", e);
        }
        current = parseOverlay(Snapshot.defaults(GENERATION.get()), layers, GENERATION.incrementAndGet());
    }

    /** Pure overlay builder for tests and resource loading. */
    public static Snapshot parseOverlay(Snapshot base, List<JsonObject> layers, int nextGeneration) {
        Map<String, EmotionProfile> profiles = new LinkedHashMap<>(
                base == null ? EmotionProfile.defaults() : base.profiles());
        Map<String, String> aliases = new LinkedHashMap<>(base == null ? Map.of() : base.aliases());
        if (layers != null) {
            for (JsonObject layer : layers) {
                applyLayer(layer, profiles, aliases);
            }
        }
        return new Snapshot(profiles, aliases, nextGeneration);
    }

    private static void applyLayer(JsonObject layer, Map<String, EmotionProfile> profiles, Map<String, String> aliases) {
        if (layer == null) {
            return;
        }
        JsonObject entries = layer.has("profiles") && layer.get("profiles").isJsonObject()
                ? layer.getAsJsonObject("profiles")
                : layer;
        for (Map.Entry<String, JsonElement> entry : entries.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.startsWith("_") || "schema_version".equals(key) || "aliases".equals(key)) {
                continue;
            }
            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            String id = key.trim().toLowerCase(Locale.ROOT);
            if (id.isEmpty()) {
                continue;
            }
            JsonObject obj = entry.getValue().getAsJsonObject();
            EmotionProfile fallback = profiles.getOrDefault(id, new EmotionProfile(
                    id,
                    EmotionProfile.INHERIT_COLOR,
                    EmotionProfile.INHERIT_COLOR,
                    null,
                    null,
                    null,
                    1.0F,
                    1.0F,
                    EmotionProfile.AnimationKind.NONE,
                    0.0F,
                    0.0F,
                    1.0F,
                    0.0F,
                    0.0F,
                    0.0F,
                    1.0F,
                    0.05F,
                    1.0F
            ));
            EmotionProfile merged = mergeProfile(id, fallback, obj);
            profiles.put(id, merged);
            if (obj.has("aliases") && obj.get("aliases").isJsonArray()) {
                JsonArray arr = obj.getAsJsonArray("aliases");
                for (JsonElement el : arr) {
                    if (el.isJsonPrimitive()) {
                        String alias = el.getAsString().trim().toLowerCase(Locale.ROOT);
                        if (!alias.isEmpty() && !alias.equals(id)) {
                            aliases.put(alias, id);
                        }
                    }
                }
            }
        }
        if (layer.has("aliases") && layer.get("aliases").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : layer.getAsJsonObject("aliases").entrySet()) {
                if (entry.getValue().isJsonPrimitive()) {
                    String alias = entry.getKey().trim().toLowerCase(Locale.ROOT);
                    String target = entry.getValue().getAsString().trim().toLowerCase(Locale.ROOT);
                    if (!alias.isEmpty() && profiles.containsKey(target)) {
                        aliases.put(alias, target);
                    }
                }
            }
        }
    }

    private static EmotionProfile mergeProfile(String id, EmotionProfile base, JsonObject obj) {
        int singleColor = readColor(obj, "color", -2);
        int darkColor = readColor(obj, "dark_color", -2);
        int lightColor = readColor(obj, "light_color", -2);
        if (singleColor != -2) {
            if (darkColor == -2) {
                darkColor = singleColor < 0
                        ? EmotionProfile.INHERIT_COLOR
                        : EmotionProfile.adaptForSurface(singleColor, EmotionProfile.SurfaceTone.DARK);
            }
            if (lightColor == -2) {
                lightColor = singleColor < 0
                        ? EmotionProfile.INHERIT_COLOR
                        : EmotionProfile.adaptForSurface(singleColor, EmotionProfile.SurfaceTone.LIGHT);
            }
        }
        if (darkColor == -2) {
            darkColor = base.darkColorRgb();
        }
        if (lightColor == -2) {
            lightColor = base.lightColorRgb();
        }
        Boolean bold = readNullableBool(obj, "bold", base.bold());
        Boolean italic = readNullableBool(obj, "italic", base.italic());
        Boolean underlined = readNullableBool(obj, "underlined", base.underlined());
        float alpha = readFloat(obj, "alpha", base.alpha());
        float scale = readFloat(obj, "scale", base.scale());
        EmotionProfile.AnimationKind anim = obj.has("animation") && obj.get("animation").isJsonPrimitive()
                ? EmotionProfile.AnimationKind.parse(obj.get("animation").getAsString())
                : base.animation();
        float ampX = readFloat(obj, "amplitude_x", base.amplitudeX());
        float ampY = readFloat(obj, "amplitude_y", base.amplitudeY());
        float speed = readFloat(obj, "speed", base.speed());
        float phaseStep = readFloat(obj, "phase_step", base.phaseStep());
        float pulse = readFloat(obj, "pulse_strength", base.pulseStrength());
        float duration = readFloat(obj, "duration_seconds", base.durationSeconds());
        float twSpeed = readFloat(obj, "typewriter_speed", base.typewriterSpeed());
        float jitter = readFloat(obj, "jitter_variance", base.jitterVariance());
        float punctPause = readFloat(obj, "punctuation_pause", base.punctuationPause());
        return new EmotionProfile(id, darkColor, lightColor, bold, italic, underlined,
                alpha, scale, anim, ampX, ampY, speed, phaseStep, pulse, duration,
                twSpeed, jitter, punctPause);
    }

    private static int readColor(JsonObject obj, String key, int sentinel) {
        if (!obj.has(key)) {
            return sentinel;
        }
        JsonElement el = obj.get(key);
        if (el.isJsonNull()) {
            return EmotionProfile.INHERIT_COLOR;
        }
        if (el.isJsonPrimitive()) {
            if (el.getAsJsonPrimitive().isNumber()) {
                return el.getAsInt() & 0x00FFFFFF;
            }
            String s = el.getAsString().trim();
            if ("inherit".equalsIgnoreCase(s) || s.isEmpty()) {
                return EmotionProfile.INHERIT_COLOR;
            }
            if (s.startsWith("#")) {
                s = s.substring(1);
            } else if (s.startsWith("0x") || s.startsWith("0X")) {
                s = s.substring(2);
            }
            try {
                return Integer.parseInt(s, 16) & 0x00FFFFFF;
            } catch (NumberFormatException ignored) {
                return sentinel;
            }
        }
        return sentinel;
    }

    private static Boolean readNullableBool(JsonObject obj, String key, Boolean fallback) {
        if (!obj.has(key)) {
            return fallback;
        }
        JsonElement el = obj.get(key);
        if (el.isJsonNull()) {
            return null;
        }
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isBoolean()) {
            return el.getAsBoolean();
        }
        return fallback;
    }

    private static float readFloat(JsonObject obj, String key, float fallback) {
        if (!obj.has(key)) {
            return fallback;
        }
        JsonElement el = obj.get(key);
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            float v = el.getAsFloat();
            return Float.isFinite(v) ? v : fallback;
        }
        return fallback;
    }
}
