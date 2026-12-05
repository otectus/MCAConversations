package dev.otectus.mcaconversations.expression;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * The validation every expression and attention schema shares (handoff §7.5): explicit schema
 * versions, namespaced ids that match the file they came from, bounded numbers and arrays, and no
 * field this build does not understand. An unknown field is refused rather than ignored, so a typo in
 * a pack is a reported problem instead of a rule that silently does something else.
 *
 * <p>Pure, and free of Minecraft types beyond Gson, so the client's manifest reader and the authoring
 * compiler hold content to the same rules the server does.
 */
public final class ExpressionJson {

    /** Longest namespaced id accepted anywhere in these schemas, and on the wire. */
    public static final int MAX_ID_LENGTH = 128;

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private ExpressionJson() {
    }

    public static boolean isId(String raw) {
        return raw != null && raw.length() <= MAX_ID_LENGTH && ID.matcher(raw).matches();
    }

    public static void requireSchema(JsonObject json, int supported) {
        if (!json.has("schema_version")) {
            throw new IllegalArgumentException("schema_version is required");
        }
        int version = json.get("schema_version").getAsInt();
        if (version != supported) {
            throw new IllegalArgumentException("schema_version " + version + " is not supported (this build reads "
                    + supported + ")");
        }
    }

    /** An explicit {@code id} must equal the id the file's path gives it; whole-file replacement is the override. */
    public static void requireMatchingId(JsonObject json, String expected) {
        if (json.has("id") && !json.get("id").getAsString().equals(expected)) {
            throw new IllegalArgumentException("id '" + json.get("id").getAsString() + "' does not match its file ("
                    + expected + "); a pack replaces an entry by shipping the same path");
        }
    }

    public static void allowOnly(JsonObject json, String... fields) {
        Set<String> allowed = Set.of(fields);
        for (String key : json.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException("unknown field '" + key + "'");
            }
        }
    }

    public static String requireId(JsonObject json, String field) {
        if (!json.has(field) || !json.get(field).isJsonPrimitive()) {
            throw new IllegalArgumentException(field + " is required");
        }
        String value = json.get(field).getAsString();
        if (!isId(value)) {
            throw new IllegalArgumentException(field + " '" + value + "' is not a namespaced id");
        }
        return value;
    }

    public static int requireInt(JsonObject json, String field, int min, int max) {
        if (!json.has(field) || !json.get(field).isJsonPrimitive() || !json.get(field).getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(field + " must be a number");
        }
        double raw = json.get(field).getAsDouble();
        if (!Double.isFinite(raw) || raw != Math.rint(raw) || raw < min || raw > max) {
            throw new IllegalArgumentException(field + " must be a whole number in [" + min + ", " + max + "]");
        }
        return (int) raw;
    }

    public static double requireDouble(JsonObject json, String field, double min, double max) {
        if (!json.has(field) || !json.get(field).isJsonPrimitive() || !json.get(field).getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(field + " must be a number");
        }
        double raw = json.get(field).getAsDouble();
        if (!Double.isFinite(raw) || raw < min || raw > max) {
            throw new IllegalArgumentException(field + " must be in [" + min + ", " + max + "]");
        }
        return raw;
    }

    public static JsonArray requireArray(JsonObject json, String field, int minSize, int maxSize) {
        if (!json.has(field) || !json.get(field).isJsonArray()) {
            throw new IllegalArgumentException(field + " must be an array");
        }
        JsonArray array = json.getAsJsonArray(field);
        if (array.size() < minSize || array.size() > maxSize) {
            throw new IllegalArgumentException(field + " must hold " + minSize + " to " + maxSize + " entries");
        }
        for (JsonElement element : array) {
            if (element == null || element.isJsonNull()) {
                throw new IllegalArgumentException(field + " holds a null entry");
            }
        }
        return array;
    }

    public static boolean enabled(JsonObject json) {
        return !json.has("enabled") || json.get("enabled").getAsBoolean();
    }
}
