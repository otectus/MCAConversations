package dev.otectus.mcaconversations.authoring;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.expression.ExpressionBone;
import dev.otectus.mcaconversations.expression.ExpressionProfile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Compiles {@code src/content/expressions/*.json} — one editable authoring file per gesture — into the
 * three things a gesture is at runtime (handoff §7.1, §7.3), from one source so they cannot disagree:
 *
 * <ul>
 *   <li>the Emotecraft-format clip, {@code assets/mcaconversations/expressions/clips/<id>_v<n>.json};</li>
 *   <li>the server-known profile descriptor, {@code data/mcaconversations/conversation_expression_profiles/<id>.json},
 *       whose duration, bones, hands and fallback are derived from the clip, never typed twice;</li>
 *   <li>its entry in {@code assets/mcaconversations/expressions/manifest.json}, with the clip's SHA-256 and
 *       its provenance.</li>
 * </ul>
 *
 * <p>Refuses the whole compilation on anything a clip must not be: a part this release does not apply
 * (torso, legs, the root), keyframes out of order, an axis that is not anchored at the first keyframe
 * (so its blend-in would start from the core's zero instead of the native pose), an unknown easing name
 * (the core would silently fall back to linear), a release longer than the hard cap, a duration outside
 * the authored target window, an angle beyond a half turn, or a fallback chain that loops or names
 * nothing. Owns its three output locations outright and removes anything in them it did not produce.
 */
final class ExpressionPackCompiler {

    static final String NAMESPACE = "mcaconversations";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** The easing names anim-core 0.4.0's {@code Easing.easeFromString} resolves exactly. */
    static final Set<String> EASINGS = Set.of("linear", "constant", "easeInSine", "easeOutSine", "easeInOutSine",
            "easeInQuad", "easeOutQuad", "easeInOutQuad", "easeInCubic", "easeOutCubic", "easeInOutCubic",
            "easeInBack", "easeOutBack", "easeInOutBack");
    /** The parts shipped clips may move in this release (see McaPoseAdapter). */
    static final Set<String> SHIPPED_BONES = Set.of("head", "right_arm", "left_arm");

    private final Path contentRoot;
    private final Map<String, JsonObject> clips = new TreeMap<>();
    private final Map<String, JsonObject> profiles = new TreeMap<>();
    private final Map<String, JsonObject> manifest = new TreeMap<>();

    ExpressionPackCompiler(Path contentRoot) {
        this.contentRoot = contentRoot;
    }

    int profileCount() {
        return profiles.size();
    }

    void compile() {
        Path directory = contentRoot.resolve("expressions");
        if (!Files.isDirectory(directory)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> stream = Files.list(directory)) {
            files = stream.filter(path -> path.toString().endsWith(".json")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Map<String, String> fallbacks = new TreeMap<>();
        for (Path file : files) {
            JsonObject source = ContentCompiler.read(file);
            compileOne(source, file.getFileName().toString(), fallbacks);
        }
        for (Map.Entry<String, String> entry : fallbacks.entrySet()) {
            Set<String> seen = new HashSet<>();
            String current = entry.getKey();
            while (current != null) {
                if (!seen.add(current)) {
                    throw new IllegalStateException("expression fallback chain loops through " + current);
                }
                if (!profiles.containsKey(current.substring(NAMESPACE.length() + 1))) {
                    throw new IllegalStateException("expression fallback " + current + " (from " + entry.getKey()
                            + ") names no authored profile");
                }
                current = fallbacks.get(current);
            }
            if (seen.size() > dev.otectus.mcaconversations.expression.ExpressionCatalog.MAX_FALLBACK_DEPTH + 1) {
                throw new IllegalStateException("expression fallback chain from " + entry.getKey() + " is too deep");
            }
        }
    }

    private void compileOne(JsonObject source, String file, Map<String, String> fallbacks) {
        String where = "src/content/expressions/" + file;
        String id = ContentCompiler.require(source, "profile", where);
        if (!id.matches("[a-z0-9_]+") || !file.equals(id + ".json")) {
            throw new IllegalStateException(where + ": profile must be a simple id matching the file name");
        }
        String profileId = NAMESPACE + ":" + id;
        int version = source.has("clip_version") ? source.get("clip_version").getAsInt() : 1;
        String clipPath = id + "_v" + version;
        String intensity = source.has("intensity") ? source.get("intensity").getAsString() : "restrained";
        if (!Set.of("restrained", "expressive").contains(intensity)) {
            throw new IllegalStateException(where + ": intensity must be restrained or expressive");
        }
        JsonArray target = source.getAsJsonArray("target_seconds");
        if (target == null || target.size() != 2) {
            throw new IllegalStateException(where + ": target_seconds [min, max] is required");
        }
        double minSeconds = target.get(0).getAsDouble();
        double maxSeconds = target.get(1).getAsDouble();
        JsonArray keys = source.getAsJsonArray("keys");
        if (keys == null || keys.size() < 2) {
            throw new IllegalStateException(where + ": at least two keyframes are required");
        }
        int blendOut = source.has("blend_out") ? source.get("blend_out").getAsInt() : 5;
        if (blendOut < 4 || blendOut > 6) {
            throw new IllegalStateException(where + ": blend_out must be 4-6 ticks");
        }
        Map<String, Set<String>> axesByBone = new LinkedHashMap<>();
        JsonArray moves = new JsonArray();
        int previous = -1;
        int first = -1;
        for (int i = 0; i < keys.size(); i++) {
            JsonObject key = keys.get(i).getAsJsonObject();
            int tick = key.get("t").getAsInt();
            if (tick <= previous) {
                throw new IllegalStateException(where + ": keyframe ticks must increase (" + tick + ")");
            }
            if (first < 0) {
                first = tick;
                if (tick < 3 || tick > 5) {
                    throw new IllegalStateException(where + ": the first keyframe is the blend-in and must be at tick 3-5");
                }
            }
            previous = tick;
            String ease = key.has("ease") ? key.get("ease").getAsString()
                    : source.has("ease") ? source.get("ease").getAsString() : "easeInOutSine";
            if (!EASINGS.contains(ease)) {
                throw new IllegalStateException(where + ": easing '" + ease + "' is not one anim-core resolves exactly");
            }
            JsonObject move = new JsonObject();
            move.addProperty("tick", tick);
            move.addProperty("easing", ease);
            for (String field : key.keySet()) {
                if (field.equals("t") || field.equals("ease")) {
                    continue;
                }
                if (!SHIPPED_BONES.contains(field)) {
                    throw new IllegalStateException(where + ": '" + field + "' is not a part shipped clips may move");
                }
                JsonArray rotation = key.getAsJsonArray(field);
                if (rotation == null || rotation.size() != 3) {
                    throw new IllegalStateException(where + ": " + field + " needs [pitch, yaw, roll] in degrees");
                }
                JsonObject part = new JsonObject();
                String[] axes = {"pitch", "yaw", "roll"};
                for (int a = 0; a < 3; a++) {
                    double degrees = rotation.get(a).getAsDouble();
                    if (!Double.isFinite(degrees) || Math.abs(degrees) > 180.0D) {
                        throw new IllegalStateException(where + ": " + field + " " + axes[a] + " is not within a half turn");
                    }
                    part.addProperty(axes[a], degrees);
                }
                Set<String> known = axesByBone.computeIfAbsent(field, ignored -> new LinkedHashSet<>());
                if (i == 0) {
                    known.add(field);
                } else if (!known.contains(field)) {
                    throw new IllegalStateException(where + ": " + field + " is not anchored at the first keyframe, so "
                            + "its blend-in would start from zero rather than the villager's own pose");
                }
                move.add(ExpressionBone.byName(field).orElseThrow().clipName(), part);
            }
            moves.add(move);
        }
        JsonObject last = keys.get(keys.size() - 1).getAsJsonObject();
        for (String bone : axesByBone.keySet()) {
            if (!last.has(bone)) {
                throw new IllegalStateException(where + ": " + bone + " must also be keyed on the last keyframe");
            }
        }
        int stop = previous + blendOut;
        if (stop > ExpressionProfile.HARD_MAX_TICKS) {
            throw new IllegalStateException(where + ": " + stop + " ticks exceeds the " + ExpressionProfile.HARD_MAX_TICKS
                    + "-tick hard cap");
        }
        double seconds = stop / 20.0D;
        if (seconds < minSeconds - 1.0E-9 || seconds > maxSeconds + 1.0E-9) {
            throw new IllegalStateException(where + ": " + seconds + " s is outside its target " + minSeconds + "-"
                    + maxSeconds + " s");
        }

        JsonObject emote = new JsonObject();
        emote.addProperty("beginTick", first);
        emote.addProperty("endTick", previous);
        emote.addProperty("stopTick", stop);
        emote.addProperty("isLoop", false);
        emote.addProperty("returnTick", 0);
        emote.addProperty("nsfw", false);
        emote.addProperty("degrees", true);
        emote.addProperty("easeBeforeKeyframe", false);
        emote.add("moves", moves);
        JsonObject clip = new JsonObject();
        clip.addProperty("version", 3);
        clip.addProperty("name", ContentCompiler.require(source, "name", where));
        clip.addProperty("author", "otectus (MCA: Conversations)");
        clip.addProperty("description", ContentCompiler.require(source, "description", where));
        clip.addProperty("uuid", UUID.nameUUIDFromBytes((NAMESPACE + ":expressions/clips/" + clipPath)
                .getBytes(StandardCharsets.UTF_8)).toString());
        clip.add("emote", emote);
        clips.put(clipPath, clip);

        JsonObject profile = new JsonObject();
        profile.addProperty("schema_version", ExpressionProfile.SCHEMA_VERSION);
        profile.addProperty("comment", "Generated by ContentCompiler from " + where + "; edit the source and run "
                + "./gradlew generateConversationContent.");
        profile.addProperty("id", profileId);
        profile.addProperty("clip", NAMESPACE + ":" + clipPath);
        if (source.has("fallback")) {
            String fallback = NAMESPACE + ":" + source.get("fallback").getAsString();
            profile.addProperty("fallback_profile", fallback);
            fallbacks.put(profileId, fallback);
        } else {
            fallbacks.put(profileId, null);
        }
        profile.addProperty("rig", ExpressionProfile.RIG);
        JsonArray bones = new JsonArray();
        axesByBone.keySet().forEach(bones::add);
        profile.add("bones", bones);
        profile.addProperty("root_motion", false);
        profile.addProperty("allow_movement", !source.has("allow_movement") || source.get("allow_movement").getAsBoolean());
        profile.addProperty("max_duration_ticks", stop);
        profile.addProperty("blend_in_ticks", first);
        profile.addProperty("blend_out_ticks", blendOut);
        JsonArray hands = new JsonArray();
        ContentCompiler.strings(source, "requires_free_hands").forEach(hand -> {
            if (!Set.of("right", "left", "both").contains(hand)) {
                throw new IllegalStateException(where + ": unknown hand " + hand);
            }
            hands.add(hand);
        });
        profile.add("requires_free_hands", hands);
        profile.addProperty("repeat", "once");
        profile.addProperty("intensity", intensity);
        if (source.has("romantic") && source.get("romantic").getAsBoolean()) {
            profile.addProperty("requires_romantic_context", true);
        }
        profiles.put(id, profile);

        JsonObject entry = new JsonObject();
        entry.addProperty("clip", NAMESPACE + ":" + clipPath);
        entry.addProperty("sha256", sha256(clipBytes(clip)));
        entry.addProperty("duration_ticks", stop);
        entry.addProperty("source", "original");
        entry.addProperty("author", "otectus (MCA: Conversations)");
        entry.addProperty("license", "GPL-3.0-only, as the rest of MCA: Conversations");
        JsonArray references = new JsonArray();
        ContentCompiler.strings(source, "references").forEach(references::add);
        entry.add("references", references);
        entry.addProperty("modifications", "none; authored for this mod");
        entry.addProperty("attribution", "THIRD_PARTY_NOTICES.md");
        manifest.put(profileId, entry);
    }

    void write(Path resourceRoot) throws IOException {
        if (profiles.isEmpty()) {
            return;
        }
        Path clipsDirectory = resourceRoot.resolve("assets/" + NAMESPACE + "/expressions/clips");
        Path profilesDirectory = resourceRoot.resolve("data/" + NAMESPACE + "/conversation_expression_profiles");
        Set<Path> written = new HashSet<>();
        for (Map.Entry<String, JsonObject> clip : clips.entrySet()) {
            Path file = clipsDirectory.resolve(clip.getKey() + ".json");
            Files.createDirectories(file.getParent());
            Files.write(file, clipBytes(clip.getValue()));
            written.add(file);
        }
        for (Map.Entry<String, JsonObject> profile : profiles.entrySet()) {
            Path file = profilesDirectory.resolve(profile.getKey() + ".json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(profile.getValue()) + "\n");
            written.add(file);
        }
        JsonObject root = new JsonObject();
        root.addProperty("schema_version", 1);
        root.addProperty("comment", "Generated by ContentCompiler from src/content/expressions. Which clip plays each "
                + "profile on the client, its SHA-256 and its provenance. A resource pack replaces this file to swap clips.");
        JsonObject body = new JsonObject();
        manifest.forEach(body::add);
        root.add("profiles", body);
        Path manifestFile = resourceRoot.resolve("assets/" + NAMESPACE + "/expressions/manifest.json");
        Files.writeString(manifestFile, GSON.toJson(root) + "\n");
        prune(clipsDirectory, written);
        prune(profilesDirectory, written);
    }

    private static void prune(Path directory, Set<Path> keep) throws IOException {
        if (!Files.isDirectory(directory)) {
            return;
        }
        List<Path> stale = new ArrayList<>();
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(path -> path.toString().endsWith(".json") && !keep.contains(path)).forEach(stale::add);
        }
        for (Path path : stale) {
            Files.delete(path);
        }
    }

    static byte[] clipBytes(JsonObject clip) {
        return (GSON.toJson(clip) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** For tests: the staged clip JSON by clip path. */
    Map<String, JsonObject> clips() {
        return clips;
    }

    Map<String, JsonObject> profiles() {
        return profiles;
    }

    static JsonElement parse(String json) {
        return JsonParser.parseString(json);
    }
}
