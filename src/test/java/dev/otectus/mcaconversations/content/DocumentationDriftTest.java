package dev.otectus.mcaconversations.content;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the guides tell players and pack authors must be what this build does. */
class DocumentationDriftTest {

    private static final Path SOURCES = TestPaths.of("src/main/java");

    @Test
    void theSocialDialogueExampleInTheDatapackGuideLoadsWithoutProblems() throws IOException {
        Matcher example = Pattern.compile("<!-- social-dialogue-example -->\\s*```json\\R(.*?)```", Pattern.DOTALL)
                .matcher(Files.readString(TestPaths.of("DATAPACK.md")));
        assertTrue(example.find(), "DATAPACK.md must keep its social dialogue example");
        SocialDialogueCatalog.ParseOutcome outcome = SocialDialogueCatalog.parseAndValidate(Map.of(
                new ResourceOrigin(null, "guide", "DATAPACK.md"),
                JsonParser.parseString(example.group(1)).getAsJsonObject()));
        assertEquals(List.of(), outcome.problems());
        assertEquals(1, outcome.catalog().size());
    }

    /** An option nobody reads is a promise the config file makes and the mod breaks. */
    @Test
    void everyConfigOptionIsReadSomewhere() throws IOException {
        Path config = SOURCES.resolve("dev/otectus/mcaconversations/McaConversationsConfig.java");
        String declarations = Files.readString(config);
        StringBuilder rest = new StringBuilder();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java") && !f.equals(config)).toList()) {
                rest.append(Files.readString(file)).append('\n');
            }
        }
        Set<String> usedNames = new TreeSet<>();
        Matcher names = Pattern.compile("\\.\\s*(\\w+)\\b").matcher(rest);
        while (names.find()) {
            usedNames.add(names.group(1));
        }
        // An option counts as read when other code uses it, or uses an accessor whose body does.
        String[] methods = declarations.split("(?m)^    (?=public static |private static |static )");
        List<String> unread = new ArrayList<>();
        Matcher option = Pattern.compile("public final \\w+ConfigSpec\\.\\w+(?:<[^;]*>)? (\\w+);").matcher(declarations);
        int options = 0;
        while (option.find()) {
            options++;
            String name = option.group(1);
            if (!usedNames.contains(name) && !readThroughAccessor(name, methods, usedNames)) {
                unread.add(name);
            }
        }
        assertTrue(options > 200, "expected to find the config options, found " + options);
        assertEquals(List.of(), unread);
    }

    private static boolean readThroughAccessor(String option, String[] methods, Set<String> usedNames) {
        Pattern reads = Pattern.compile("\\." + option + "\\b");
        Pattern signature = Pattern.compile("^[^(]*?(\\w+)\\(");
        for (String method : methods) {
            Matcher name = signature.matcher(method);
            if (reads.matcher(method).find() && name.find() && usedNames.contains(name.group(1))) {
                return true;
            }
        }
        return false;
    }
}
