package dev.otectus.mcaconversations.client.expression;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.expression.ExpressionJson;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * {@code assets/<namespace>/expressions/manifest.json}: which clip plays each logical profile on this
 * client, and where that clip came from (handoff §7.1, §2.3). A resource pack replaces the file by
 * shipping the same path; only the manifest in a profile's own namespace may map it, so two packs can
 * never both claim one profile.
 *
 * <p>A mapping names either a bundled or resource-pack clip ({@code clip}) or an explicitly selected
 * clip from the player's installed Emotecraft collection ({@code emotecraft_uuid}, with its expected
 * {@code emotecraft_sha256}). The provenance fields ({@code source}, {@code author}, {@code license},
 * {@code references}, {@code modifications}, {@code attribution}) are carried for review and ignored at
 * runtime; {@code sha256}, when present, is enforced against the clip's bytes whenever the clip comes from
 * the same pack as this manifest. A higher-priority resource pack that ships the same clip path has
 * substituted the clip on purpose, and that is reported rather than refused.
 */
public final class ExpressionManifest {

    public static final int SCHEMA_VERSION = 1;
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    /** One profile's client mapping. Exactly one of {@code clip} and {@code emotecraftUuid} is present. */
    public record Mapping(String profile, Optional<String> clip, Optional<String> sha256,
                          Optional<UUID> emotecraftUuid, Optional<String> emotecraftSha256, String pack) {
    }

    private ExpressionManifest() {
    }

    /**
     * Reads one manifest from namespace {@code namespace}. Problems are appended one line per entry and
     * the entry is skipped; the rest of the manifest stands.
     */
    public static Map<String, Mapping> read(String namespace, JsonElement json, List<String> problems) {
        return read(namespace, json, problems, "");
    }

    /** As above, recording which pack the manifest came from (for the substitution rule in AnimationAssets). */
    public static Map<String, Mapping> read(String namespace, JsonElement json, List<String> problems, String pack) {
        Map<String, Mapping> out = new LinkedHashMap<>();
        if (json == null || !json.isJsonObject()) {
            problems.add(namespace + " manifest: root must be an object");
            return out;
        }
        JsonObject root = json.getAsJsonObject();
        try {
            ExpressionJson.requireSchema(root, SCHEMA_VERSION);
        } catch (IllegalArgumentException wrong) {
            problems.add(namespace + " manifest: " + wrong.getMessage());
            return out;
        }
        if (!root.has("profiles") || !root.get("profiles").isJsonObject()) {
            problems.add(namespace + " manifest: profiles must be an object");
            return out;
        }
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("profiles").entrySet()) {
            String profile = entry.getKey();
            try {
                if (!ExpressionJson.isId(profile) || !profile.startsWith(namespace + ":")) {
                    throw new IllegalArgumentException("a manifest maps only its own namespace's profiles");
                }
                if (!entry.getValue().isJsonObject()) {
                    throw new IllegalArgumentException("entry must be an object");
                }
                JsonObject mapping = entry.getValue().getAsJsonObject();
                ExpressionJson.allowOnly(mapping, "clip", "sha256", "emotecraft_uuid", "emotecraft_sha256", "source",
                        "author", "license", "references", "modifications", "attribution", "duration_ticks", "comment");
                Optional<String> clip = mapping.has("clip") ? Optional.of(ExpressionJson.requireId(mapping, "clip"))
                        : Optional.empty();
                Optional<UUID> uuid = mapping.has("emotecraft_uuid")
                        ? Optional.of(UUID.fromString(mapping.get("emotecraft_uuid").getAsString())) : Optional.empty();
                if (clip.isPresent() == uuid.isPresent()) {
                    throw new IllegalArgumentException("needs exactly one of clip, emotecraft_uuid");
                }
                Optional<String> sha = hash(mapping, "sha256");
                Optional<String> emoteSha = hash(mapping, "emotecraft_sha256");
                out.put(profile, new Mapping(profile, clip, sha, uuid, emoteSha, pack == null ? "" : pack));
            } catch (RuntimeException malformed) {
                problems.add(namespace + " manifest, " + profile + ": " + malformed.getMessage());
            }
        }
        return out;
    }

    private static Optional<String> hash(JsonObject mapping, String field) {
        if (!mapping.has(field)) {
            return Optional.empty();
        }
        String value = mapping.get(field).getAsString().toLowerCase(java.util.Locale.ROOT);
        if (!SHA256.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be 64 hex digits");
        }
        return Optional.of(value);
    }
}
