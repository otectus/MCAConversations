package dev.otectus.mcaconversations.client.emotecraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * An explicit, optional import of one clip from the player's installed Emotecraft collection (handoff
 * §7.3, §8.3). Client-only, lazy, and used for nothing but a resource-pack manifest entry that names a
 * clip by its UUID — never by name, and never "the first one called Wave".
 *
 * <p>Reads only this client's own {@code emotes/} folder (the directory Emotecraft keeps its
 * collection in), only while Emotecraft is installed, only {@code .json} files, at most
 * {@value #MAX_FILES} of them and each within the caller's size bound. The bytes are handed back for
 * Conversations' own embedded parser: no Emotecraft class is loaded and no object of Emotecraft's
 * crosses into this mod. Nothing from the server can name a path here, and the collection is never
 * enumerated to the server.
 */
public final class EmotecraftClipImport {

    static final int MAX_FILES = 256;

    private EmotecraftClipImport() {
    }

    public static Optional<byte[]> find(UUID uuid, long maxBytes) {
        if (uuid == null || !ModList.get().isLoaded("emotecraft")) {
            return Optional.empty();
        }
        Path folder = FMLPaths.GAMEDIR.get().resolve("emotes");
        if (!Files.isDirectory(folder)) {
            return Optional.empty();
        }
        List<Path> files;
        try (Stream<Path> listing = Files.list(folder)) {
            files = listing.filter(path -> path.getFileName().toString().endsWith(".json")).sorted()
                    .limit(MAX_FILES).toList();
        } catch (Exception unreadable) {
            return Optional.empty();
        }
        for (Path file : files) {
            try {
                if (Files.size(file) > maxBytes) {
                    continue;
                }
                byte[] bytes;
                try (InputStream in = Files.newInputStream(file)) {
                    bytes = in.readNBytes((int) maxBytes + 1);
                }
                if (bytes.length > maxBytes) {
                    continue;
                }
                JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
                if (json.isJsonObject() && json.getAsJsonObject().has("uuid")
                        && uuid.toString().equalsIgnoreCase(json.getAsJsonObject().get("uuid").getAsString())) {
                    return Optional.of(bytes);
                }
            } catch (Exception skipped) {
                // Someone's half-written emote: not ours to report, and not the one asked for.
            }
        }
        return Optional.empty();
    }
}
