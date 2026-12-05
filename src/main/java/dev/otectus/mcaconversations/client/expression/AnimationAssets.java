package dev.otectus.mcaconversations.client.expression;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.emotecraft.EmotecraftClipImport;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The client's expression clips, rebuilt on every resource reload away from the render path (handoff
 * §7.5): manifests are read, every mapped clip is parsed and validated once, and the result is published
 * as one immutable generation on the client thread.
 *
 * <p>Presentation has its own failure boundary. A malformed clip, a hash mismatch or a missing file
 * costs that one profile — the server's fallback chain picks another, or nothing plays — and never a
 * line of dialogue. Each problem is logged once per generation, at most {@value #MAX_WARNINGS} lines.
 * Active playbacks are cancelled when a generation is published, so nothing keeps sampling a clip that
 * a pack just removed.
 */
public final class AnimationAssets extends SimplePreparableReloadListener<AnimationAssets.Generation> {

    public static final AnimationAssets INSTANCE = new AnimationAssets();

    static final int MAX_WARNINGS = 64;
    static final long MAX_CLIP_BYTES = 256L * 1024L;
    static final int MAX_PROFILES = 512;

    /** One published set of clips. */
    public record Generation(int id, Map<String, ClipCodec.Clip> clips, List<String> problems, long digest) {
        static final Generation EMPTY = new Generation(0, Map.of(), List.of(), 0L);
    }

    private static volatile Generation current = Generation.EMPTY;
    private static int nextId = 1;

    private AnimationAssets() {
    }

    /** The clip that plays {@code profile} on this client, if any. */
    public static Optional<ClipCodec.Clip> clip(String profile) {
        return profile == null ? Optional.empty() : Optional.ofNullable(current.clips().get(profile));
    }

    public static Generation current() {
        return current;
    }

    @Override
    protected Generation prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<String> problems = new ArrayList<>();
        Map<String, ExpressionManifest.Mapping> mappings = new TreeMap<>();
        try {
            Map<ResourceLocation, Resource> manifests = manager.listResources("expressions",
                    path -> path.getPath().equals("expressions/manifest.json"));
            for (Map.Entry<ResourceLocation, Resource> entry : new TreeMap<>(manifests).entrySet()) {
                try (Reader reader = entry.getValue().openAsReader()) {
                    JsonElement json = JsonParser.parseReader(reader);
                    mappings.putAll(ExpressionManifest.read(entry.getKey().getNamespace(), json, problems,
                            entry.getValue().sourcePackId()));
                } catch (Exception malformed) {
                    problems.add(entry.getKey() + ": unreadable manifest (" + malformed.getMessage() + ")");
                }
            }
        } catch (Exception listing) {
            problems.add("expression manifests could not be listed: " + listing.getMessage());
        }
        Map<String, ClipCodec.Clip> clips = new TreeMap<>();
        for (ExpressionManifest.Mapping mapping : mappings.values()) {
            if (clips.size() >= MAX_PROFILES) {
                problems.add("more than " + MAX_PROFILES + " expression profiles mapped; the rest are ignored");
                break;
            }
            try {
                byte[] bytes = bytes(manager, mapping, problems);
                ClipCodec.Clip clip;
                try (Reader reader = new StringReader(new String(bytes, StandardCharsets.UTF_8))) {
                    clip = ClipCodec.parse(reader);
                }
                for (String ignored : clip.ignoredTracks()) {
                    problems.add(mapping.profile() + ": track ignored, " + ignored);
                }
                clips.put(mapping.profile(), clip);
            } catch (Exception broken) {
                problems.add(mapping.profile() + ": " + broken.getMessage());
            }
        }
        long digest = 1125899906842597L;
        for (String profile : clips.keySet()) {
            digest = 31 * digest + profile.hashCode();
        }
        return new Generation(0, Map.copyOf(clips), List.copyOf(problems), digest);
    }

    @Override
    protected void apply(Generation prepared, ResourceManager manager, ProfilerFiller profiler) {
        Generation published = new Generation(nextId++, prepared.clips(), prepared.problems(), prepared.digest());
        current = published;
        int logged = 0;
        for (String problem : published.problems()) {
            if (logged++ >= MAX_WARNINGS) {
                McaConversations.LOGGER.warn("[expressions] {} further asset problem(s) not shown",
                        published.problems().size() - MAX_WARNINGS);
                break;
            }
            McaConversations.LOGGER.warn("[expressions] {}", problem);
        }
        McaConversations.LOGGER.info("[expressions] client clip generation {}: {} profile(s), {} problem(s)",
                published.id(), published.clips().size(), published.problems().size());
        // Nothing may keep sampling a clip from the generation that was just replaced.
        VillagerExpressionController.clear();
        dev.otectus.mcaconversations.client.ClientPresentation.sendCapabilities();
    }

    private static byte[] bytes(ResourceManager manager, ExpressionManifest.Mapping mapping, List<String> notes)
            throws Exception {
        byte[] bytes;
        Optional<String> expected;
        if (mapping.emotecraftUuid().isPresent()) {
            bytes = EmotecraftClipImport.find(mapping.emotecraftUuid().get(), MAX_CLIP_BYTES)
                    .orElseThrow(() -> new IllegalArgumentException("Emotecraft clip "
                            + mapping.emotecraftUuid().get() + " is not in the installed collection"));
            expected = mapping.emotecraftSha256();
        } else {
            ResourceLocation clip = ResourceLocation.tryParse(mapping.clip().orElseThrow());
            if (clip == null) {
                throw new IllegalArgumentException("clip id is malformed");
            }
            ResourceLocation file = ResourceLocation.fromNamespaceAndPath(clip.getNamespace(), "expressions/clips/" + clip.getPath() + ".json");
            Resource resource = manager.getResource(file)
                    .orElseThrow(() -> new IllegalArgumentException("clip " + file + " is missing"));
            try (InputStream in = resource.open()) {
                bytes = in.readNBytes((int) MAX_CLIP_BYTES + 1);
            }
            if (bytes.length > MAX_CLIP_BYTES) {
                throw new IllegalArgumentException("clip " + file + " is larger than " + MAX_CLIP_BYTES + " bytes");
            }
            expected = mapping.sha256();
            if (expected.isPresent() && !mapping.pack().isEmpty() && !mapping.pack().equals(resource.sourcePackId())) {
                // A higher-priority pack substituted this clip on purpose; the manifest's hash pins the
                // bundled one, not the substitute.
                notes.add(mapping.profile() + ": clip substituted by pack " + resource.sourcePackId());
                expected = Optional.empty();
            }
        }
        if (expected.isPresent()) {
            String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            if (!actual.equals(expected.get())) {
                throw new IllegalArgumentException("content hash " + actual.substring(0, 12)
                        + "... does not match the manifest's " + expected.get().substring(0, 12) + "...");
            }
        }
        return bytes;
    }

    /** Test seam: parse a clip the same way a reload does. */
    static ClipCodec.Clip parseForTest(InputStream in) throws Exception {
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return ClipCodec.parse(reader);
        }
    }
}
