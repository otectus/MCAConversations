package dev.otectus.mcaconversations.conversation;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads one datapack directory into staged, attributed documents.
 *
 * <p>This replaces the scanning {@link net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener}
 * inherited for the eleven owned sections. That inherited scan drops a file whose JSON will not parse
 * before any loader sees it, and it hands {@code apply} a bare map with no pack id — the two things
 * the boundary note (§6) named as unobtainable. Reading the manager directly makes a malformed file a
 * recorded, attributed problem instead of a silent absence, and supplies the pack the winning
 * resource came from.
 *
 * <p>Only the <em>effective</em> resource for each id is parsed: an identical-resource override from a
 * higher pack hides the lower file completely, so a malformed file underneath a valid override never
 * rejects anything. That a lower file was hidden is recorded informationally, not as a failure.
 */
public final class ContentSources {

    private static final Gson GSON = new Gson();
    private static final String SUFFIX = ".json";

    private ContentSources() {
    }

    /**
     * Every effective {@code .json} document under {@code data/<ns>/<directory>}, ordered by
     * {@link ResourceLocation#compareTo}, with each document's pack and physical path attached.
     *
     * <p>Ordering is established here rather than per loader: four of the eleven sections used to
     * iterate the incoming map directly, so "last id wins" meant whatever the pack stack happened to
     * produce. It now means the same thing for all eleven, on every machine.
     */
    public static Staged read(ResourceManager manager, ContentSection section) {
        return read(manager, section, java.util.Set.of());
    }

    /** Reads effective documents for {@code section}, optionally excluding quarantined packs. */
    public static Staged read(ResourceManager manager, ContentSection section, java.util.Set<String> excludedPacks) {
        List<StagedResource> documents = new ArrayList<>();
        List<ContentProblem> problems = new ArrayList<>();
        if (manager == null) {
            return new Staged(List.of(), List.of());
        }
        String directory = section.directory();
        String prefix = directory + "/";
        Map<ResourceLocation, Resource> effective = new TreeMap<>(ResourceLocation::compareTo);
        try {
            effective.putAll(manager.listResources(directory, path -> path.getPath().endsWith(SUFFIX)));
        } catch (Throwable t) {
            problems.add(ContentProblem.of(section, ResourceOrigin.unknownPack(null), "", "",
                    ContentSeverity.REFUSED, "directory_unreadable",
                    "could not list " + directory + ": " + t));
            return new Staged(List.of(), problems);
        }
        Map<ResourceLocation, List<Resource>> stacks;
        try {
            stacks = manager.listResourceStacks(directory, path -> path.getPath().endsWith(SUFFIX));
        } catch (Throwable t) {
            stacks = Map.of();
        }

        for (Map.Entry<ResourceLocation, Resource> entry : effective.entrySet()) {
            ResourceLocation file = entry.getKey();
            Resource resource = entry.getValue();
            if (excludedPacks != null && !excludedPacks.isEmpty()) {
                List<Resource> stack = stacks.get(file);
                if (excludedPacks.contains(resource.sourcePackId())) {
                    Resource fallback = null;
                    if (stack != null) {
                        for (int i = stack.size() - 1; i >= 0; i--) {
                            Resource candidate = stack.get(i);
                            if (!excludedPacks.contains(candidate.sourcePackId())) {
                                fallback = candidate;
                                break;
                            }
                        }
                    }
                    if (fallback == null) {
                        continue;
                    }
                    resource = fallback;
                }
            }
            ResourceLocation id = idOf(file, prefix);
            ResourceOrigin origin = new ResourceOrigin(id, resource.sourcePackId(), file.getPath());
            List<Resource> stack = stacks.get(file);
            if (stack != null && stack.size() > 1) {
                // A normal pack override. Informational: the hidden file is not parsed at all, so
                // whatever is wrong with it cannot reject this reload.
                problems.add(ContentProblem.of(section, origin, "", "", ContentSeverity.INFO,
                        "resource_overridden",
                        (stack.size() - 1) + " lower-priority copy/copies of " + file + " are hidden by pack "
                                + resource.sourcePackId()));
            }
            try (BufferedReader reader = resource.openAsReader()) {
                JsonElement json = section == ContentSection.SOCIAL_DIALOGUES || section == ContentSection.SUPERNATURAL_DIALOGUES
                        ? readDialogueDocument(reader) : GsonHelper.fromJson(GSON, reader, JsonElement.class);
                if (json == null || json.isJsonNull()) {
                    problems.add(ContentProblem.of(section, origin, "", "", ContentSeverity.REFUSED,
                            "resource_empty", "the file parsed to nothing"));
                    continue;
                }
                documents.add(new StagedResource(origin, json));
            } catch (JsonParseException e) {
                problems.add(ContentProblem.ofSyntax(section, origin, "", ContentSeverity.REFUSED,
                        "resource_malformed", e));
            } catch (Throwable t) {
                problems.add(ContentProblem.of(section, origin, "", "", ContentSeverity.REFUSED,
                        "resource_unreadable", String.valueOf(t)));
            }
        }
        return new Staged(documents, problems);
    }

    /** {@code <ns>:<directory>/a/b.json} becomes {@code <ns>:a/b}, the id the loaders reported before. */
    static ResourceLocation idOf(ResourceLocation file, String prefix) {
        String path = file.getPath();
        if (path.startsWith(prefix)) {
            path = path.substring(prefix.length());
        }
        if (path.endsWith(SUFFIX)) {
            path = path.substring(0, path.length() - SUFFIX.length());
        }
        return new ResourceLocation(file.getNamespace(), path);
    }

    /**
     * The pack id this mod's own jar reports for its resources, or null without a mod list.
     *
     * <p>{@link Resource#sourcePackId()} is the id of the {@code PackResources} a resource came from, not
     * the pack's repository name. Forge 1.20.1 builds a mod's as
     * {@code new PathPackResources(file.getFileName(), ...)} ({@code ResourcePackLoader.createPackForMod}),
     * so there it is the jar's file name; NeoForge 21.1 names it {@code mod/<id>}. This is the
     * loader-specific half of recognising this mod's own content ({@link ContentStaging#bundledPack}).
     */
    static String ownPackFileName() {
        try {
            return net.minecraftforge.fml.ModList.get()
                    .getModFileById(dev.otectus.mcaconversations.McaConversations.MOD_ID)
                    .getFile().getFileName();
        } catch (Throwable t) {
            // No mod list (unit tests, tooling): only the loader-named pack forms can match.
            return null;
        }
    }

    /** One directory's effective documents plus everything that went wrong reading them. */
    public record Staged(List<StagedResource> documents, List<ContentProblem> problems) {

        public Staged {
            documents = documents == null ? List.of() : List.copyOf(documents);
            problems = problems == null ? List.of() : List.copyOf(problems);
        }

        /** True when a file in this directory could not be read or parsed at all. */
        public boolean fatal() {
            return problems.stream().anyMatch(p -> p.severity().fatal());
        }
    }

    // A JsonObject alone cannot detect duplicate members because Gson keeps only the last one.
    static JsonElement readDialogueDocument(java.io.Reader input) throws java.io.IOException {
        try {
            return parseDialogue(input);
        } catch (com.google.gson.stream.MalformedJsonException | java.io.EOFException malformed) {
            throw new JsonParseException(malformed);
        }
    }

    private static JsonElement parseDialogue(java.io.Reader input) throws java.io.IOException {
        var reader = new com.google.gson.stream.JsonReader(input);
        JsonElement value = readElement(reader, "$", 0);
        if (reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT) throw new JsonParseException("Trailing input");
        return value;
    }

    private static JsonElement readElement(com.google.gson.stream.JsonReader reader, String path, int depth)
            throws java.io.IOException {
        if (depth > 32) throw new JsonParseException("Excessive nesting at " + path);
        switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                var object = new com.google.gson.JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (object.has(key)) throw new JsonParseException("Duplicate key " + path + "." + key);
                    object.add(key, readElement(reader, path + "." + key, depth + 1));
                }
                reader.endObject();
                return object;
            }
            case BEGIN_ARRAY -> {
                var array = new com.google.gson.JsonArray();
                reader.beginArray();
                while (reader.hasNext()) array.add(readElement(reader, path + "[" + array.size() + "]", depth + 1));
                reader.endArray();
                return array;
            }
            default -> { return com.google.gson.JsonParser.parseReader(reader); }
        }
    }
}
