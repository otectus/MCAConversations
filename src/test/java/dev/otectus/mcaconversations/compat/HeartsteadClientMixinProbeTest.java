package dev.otectus.mcaconversations.compat;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exact target/member probe for every Heartstead ({@code pueblovivo}) server and client mixin
 * point, verifying that every injected method name and reflected field exists on the real jar.
 */
class HeartsteadClientMixinProbeTest {

    private static final String HEARTSTEAD_JAR_PROP = "mcaconversations.heartstead.probe.jar";
    private static final String MCA_JARS_PROP = "mcaconversations.probe.jars";

    @Test
    void allHeartsteadMixinTargetsAndClientBridgeSymbolsExist() throws Exception {
        String raw = System.getProperty(HEARTSTEAD_JAR_PROP, "").trim();
        Assumptions.assumeFalse(raw.isEmpty(), "No Heartstead jar supplied via -PheartsteadJar=...");
        Path jar = Path.of(raw);
        assertTrue(Files.isRegularFile(jar), "Missing Heartstead probe jar: " + jar);

        List<URL> urls = new ArrayList<>();
        urls.add(jar.toUri().toURL());
        for (String entry : System.getProperty(MCA_JARS_PROP, "").split(File.pathSeparator)) {
            if (!entry.isBlank()) {
                Path p = Path.of(entry.trim());
                if (Files.isRegularFile(p)) {
                    urls.add(p.toUri().toURL());
                }
            }
        }

        List<String> problems = new ArrayList<>();
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), getClass().getClassLoader())) {
            // Common mixins: Talk & Gifts
            Class<?> talk = Class.forName("com.delirium.pueblovivo.life.Talk", false, loader);
            checkUniqueMethod(problems, talk, "onChat", 2);

            Class<?> gifts = Class.forName("com.delirium.pueblovivo.life.Gifts", false, loader);
            checkUniqueMethod(problems, gifts, "onGift", 2);

            // Client mixins: DialogueUi, Bubbles, Animator, Voice
            Class<?> dialogueUi = Class.forName("com.delirium.pueblovivo.client.DialogueUi", false, loader);
            checkUniqueMethod(problems, dialogueUi, "frame", 0);
            checkUniqueMethod(problems, dialogueUi, "before", 3);
            checkUniqueMethod(problems, dialogueUi, "after", 9);
            checkUniqueMethod(problems, dialogueUi, "click", 4);
            checkUniqueMethod(problems, dialogueUi, "key", 1);
            checkUniqueMethod(problems, dialogueUi, "hideHud", 0);
            checkUniqueMethod(problems, dialogueUi, "zoom", 0);
            checkUniqueMethod(problems, dialogueUi, "villagerId", 0);
            checkUniqueMethod(problems, dialogueUi, "replies", 1);
            checkUniqueMethod(problems, dialogueUi, "villagerMessage", 2);
            checkField(problems, dialogueUi, "open");
            checkField(problems, dialogueUi, "villagerId");
            checkField(problems, dialogueUi, "NONE");

            Class<?> bubbles = Class.forName("com.delirium.pueblovivo.client.Bubbles", false, loader);
            checkUniqueMethod(problems, bubbles, "render", 1);
            checkUniqueMethod(problems, bubbles, "showing", 1);

            Class<?> animator = Class.forName("com.delirium.pueblovivo.client.Animator", false, loader);
            checkUniqueMethod(problems, animator, "animate", 7);

            Class<?> voice = Class.forName("com.delirium.pueblovivo.client.Voice", false, loader);
            checkUniqueMethod(problems, voice, "blip", 3);
            checkUniqueMethod(problems, voice, "say", 2);

            // Client bridge screens/states
            Class<?> clientState = Class.forName("com.delirium.pueblovivo.client.ClientState", false, loader);
            checkUniqueMethod(problems, clientState, "get", 1);
            checkUniqueMethod(problems, clientState, "peek", 1);
            Class<?> stateEntry = Class.forName("com.delirium.pueblovivo.client.ClientState$E", false, loader);
            for (String f : List.of("emotion", "gesture", "gestureStart", "gestureLen",
                    "hold", "bubble", "bubbleUntil", "face", "faceUntil", "thought", "thoughtUntil")) {
                checkField(problems, stateEntry, f);
            }

            Class<?> aerialCam = Class.forName("com.delirium.pueblovivo.client.aerial.AerialCam", false, loader);
            checkField(problems, aerialCam, "active");

            Class<?> aerialScreen = Class.forName("com.delirium.pueblovivo.client.aerial.AerialScreen", false, loader);
            checkField(problems, aerialScreen, "classic");

            Class<?> misiones = Class.forName("com.delirium.pueblovivo.client.misiones.MisionesClient", false, loader);
            checkField(problems, misiones, "MARCAS");
            Class<?> misionScreen = Class.forName("com.delirium.pueblovivo.client.misiones.MisionScreen", false, loader);
            checkUniqueMethod(problems, misionScreen, "request", 1);

            Class<?> rpgClient = Class.forName("com.delirium.pueblovivo.client.rpg.RpgClient", false, loader);
            checkUniqueMethod(problems, rpgClient, "combatiente", 1);
            checkUniqueMethod(problems, rpgClient, "mark", 1);
            Class<?> skillScreen = Class.forName("com.delirium.pueblovivo.client.rpg.SkillTreeScreen", false, loader);
            checkUniqueMethod(problems, skillScreen, "request", 1);

            Class<?> sheet = Class.forName("com.delirium.pueblovivo.client.ui.Sheet", false, loader);
            checkField(problems, sheet, "CACHE");
            checkUniqueMethod(problems, sheet, "request", 1);
        }
        assertTrue(problems.isEmpty(), String.join(System.lineSeparator(), problems));
    }

    private static void checkUniqueMethod(List<String> problems, Class<?> cls, String name, int arity) {
        long total = Arrays.stream(cls.getDeclaredMethods()).filter(m -> m.getName().equals(name)).count();
        if (total == 0) {
            problems.add(cls.getName() + "#" + name + " missing");
            return;
        }
        if (total > 1) {
            problems.add(cls.getName() + "#" + name + " expected unique by name for safe descriptor-less @Inject, found " + total);
            return;
        }
        var m = Arrays.stream(cls.getDeclaredMethods()).filter(x -> x.getName().equals(name)).findFirst().orElseThrow();
        if (m.getParameterCount() != arity) {
            problems.add(cls.getName() + "#" + name + " expected arity " + arity + ", got " + m.getParameterCount());
        }
        if (!Modifier.isStatic(m.getModifiers())) {
            problems.add(cls.getName() + "#" + name + " expected static method");
        }
    }

    private static void checkField(List<String> problems, Class<?> cls, String name) {
        boolean found = Arrays.stream(cls.getDeclaredFields()).anyMatch(f -> f.getName().equals(name));
        if (!found) {
            problems.add(cls.getName() + "." + name + " missing");
        }
    }
}
