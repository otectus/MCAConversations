package dev.otectus.mcaconversations.compat;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The exact insertion point 1.8.3's guarded Townstead pose route relies on (handoff §9.2), probed in a
 * supplied Townstead jar: the animation bridge, its two {@code apply} overloads, {@code applyRig},
 * {@code clearStaleResidue}, and {@code syncMcaDependentParts(HumanoidModel, ModelPart, float, float,
 * float)}, with the private {@code apply} calling the latter two. Run through {@code townsteadProbeTest};
 * skipped without a jar, and a skip is an unrun matrix cell, not a pass.
 */
class TownsteadAnimationProbeTest {

    private static final String TOWNSTEAD_JARS = "mcaconversations.townstead.probe.jars";
    private static final String MCA_JARS = "mcaconversations.probe.jars";
    private static final String BRIDGE = "com.aetherianartificer.townstead.client.animation.McaAnimationBridge";

    @Test
    void theBridgeStillHasTheInsertionPointThePoseRouteUses() throws Exception {
        List<Path> townstead = paths(TOWNSTEAD_JARS);
        Assumptions.assumeFalse(townstead.isEmpty(), "No Townstead jar supplied to the optional probe");
        List<URL> urls = new ArrayList<>();
        for (Path path : townstead) urls.add(path.toUri().toURL());
        for (Path path : paths(MCA_JARS)) urls.add(path.toUri().toURL());
        List<String> problems = new ArrayList<>();
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), getClass().getClassLoader())) {
            Class<?> bridge = Class.forName(BRIDGE, false, loader);
            Class<?> humanoid = Class.forName("net.minecraft.client.model.HumanoidModel", false, loader);
            Class<?> part = Class.forName("net.minecraft.client.model.geom.ModelPart", false, loader);
            Method sync = bridge.getDeclaredMethod("syncMcaDependentParts", humanoid, part, float.class, float.class,
                    float.class);
            if (!Modifier.isStatic(sync.getModifiers())) problems.add("syncMcaDependentParts is no longer static");
            long applies = Arrays.stream(bridge.getDeclaredMethods()).filter(m -> m.getName().equals("apply")).count();
            if (applies != 2) problems.add("expected two apply overloads, found " + applies);
            if (Arrays.stream(bridge.getDeclaredMethods()).noneMatch(m -> m.getName().equals("applyRig"))) {
                problems.add("applyRig is missing");
            }
            boolean hasResidueClear = Arrays.stream(bridge.getDeclaredMethods())
                    .anyMatch(m -> m.getName().equals("clearStaleResidue")
                            || m.getName().equals("clearHostResidue"));
            if (!hasResidueClear) {
                problems.add("clearStaleResidue/clearHostResidue is missing");
            }
            Method privateApply = Arrays.stream(bridge.getDeclaredMethods())
                    .filter(m -> m.getName().equals("apply") && m.getParameterCount() == 9).findFirst().orElse(null);
            if (privateApply == null || !Modifier.isStatic(privateApply.getModifiers())) {
                problems.add("the nine-argument static apply is missing");
            }
            try (InputStream in = loader.getResourceAsStream(BRIDGE.replace('.', '/') + ".class")) {
                String pool = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
                if (!pool.contains("clearStaleResidue") && !pool.contains("clearHostResidue")) {
                    problems.add("constant pool no longer names clearStaleResidue or clearHostResidue");
                }
                for (String name : List.of("syncMcaDependentParts", "applyRig")) {
                    if (!pool.contains(name)) problems.add("constant pool no longer names " + name);
                }
            }
        }
        System.out.println("[probe] Townstead animation bridge: " + (problems.isEmpty() ? "insertion point present"
                : problems));
        assertTrue(problems.isEmpty(), String.join(System.lineSeparator(), problems));
    }

    private static List<Path> paths(String property) {
        List<Path> paths = new ArrayList<>();
        for (String value : System.getProperty(property, "").split(File.pathSeparator)) {
            if (!value.isBlank()) {
                Path path = Path.of(value.trim());
                if (Files.isRegularFile(path)) paths.add(path);
            }
        }
        return paths;
    }
}
