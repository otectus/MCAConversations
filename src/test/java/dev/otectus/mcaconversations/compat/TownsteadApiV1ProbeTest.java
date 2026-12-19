package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.compat.townstead.TownsteadBinding;
import dev.otectus.mcaconversations.compat.townstead.v1.TownsteadV1Binding;
import dev.otectus.mcaconversations.support.ClassFileConstants;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Field;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Resolves {@link TownsteadV1Binding#MANIFEST} against a real Townstead jar (plan "Extend the existing
 * tests"): the API v1 counterpart of {@code TownsteadBindingProbeTest}, kept separate so a new jar can
 * never pass merely because the legacy probe skipped what it does not know.
 *
 * <p>The jar's own version (its {@code mods.toml}, or {@code -PtownsteadVersion}) decides what is
 * required: a Townstead declaring 0.8 or later that does not publish {@code api.v1} is a failure, not a
 * skip; an older one is skipped here and covered by the legacy probe. Resolution is structural — every
 * member by owner, name and exact parameter list — because obtaining the live API would construct
 * Townstead's implementation, which needs a bootstrapped game this test JVM does not have. Generation and
 * revision are read from the implementation's compile-time constants instead.
 *
 * <pre>./gradlew townsteadProbeTest -PtownsteadJar=/path/townstead-&lt;version&gt;+1.21.1.jar \
 *         -PtownsteadMcaVersion=&lt;the mca-neoforge build it pins&gt;</pre>
 */
class TownsteadApiV1ProbeTest {

    private static final String TOWNSTEAD_JARS = "mcaconversations.townstead.probe.jars";
    private static final String MCA_JARS = "mcaconversations.probe.jars";
    private static final String VERSION = "mcaconversations.townstead.probe.version";
    private static final String IMPL = "com.aetherianartificer.townstead.api.impl.v1.TownsteadApiV1Impl";
    private static final String CLIENT_API = "com.aetherianartificer.townstead.api.v1.client.TownsteadClientApiV1";

    @Test
    void theV1ManifestResolvesAgainstTheRealJar() throws Exception {
        List<Path> townstead = requireJars();
        String version = declaredVersion(townstead);
        try (URLClassLoader loader = loaderFor(withMca(townstead))) {
            boolean v1 = TownsteadV1Binding.present(loader);
            if (!v1) {
                assertTrue(before080(version), "Townstead " + version + " declares 0.8 or later but publishes no "
                        + "api.v1: the v1 adapter would never be selected and the integration would silently "
                        + "fall back to the legacy facade.");
                Assumptions.abort("Townstead " + version + " predates API v1; TownsteadBindingProbeTest covers it.");
            }
            List<String> unresolved = new java.util.ArrayList<>(TownsteadV1Binding.verifyStructure(loader));
            // The Persona registry must resolve on every 0.8 build: it is what unloaded mail is decided by.
            assertTrue(unresolved.stream().noneMatch(m -> m.startsWith("persona.PersonaInstances")),
                    "Townstead " + version + " lacks the exact PersonaInstances.get/isPersona signatures: " + unresolved);
            // Documented version gates: the capability is simply unbound on these builds.
            if (version.startsWith("0.8.0")) {
                List<String> gated = unresolved.stream()
                        .filter(m -> m.startsWith("story.StoryService#inScene[")).toList();
                unresolved.removeAll(gated);
                if (!gated.isEmpty()) {
                    System.out.println("[probe] Townstead " + version + ": story_scene unbound as documented: " + gated);
                }
            }
            assertEquals(List.of(), unresolved, "Townstead " + version + " lacks API v1 member(s) the manifest "
                    + "binds. A missing member silently disables its capability; update the manifest or give the "
                    + "capability a fallback. Jars: " + townstead);
            Integer generation = constant(townstead, IMPL, "API_VERSION");
            Integer revision = constant(townstead, IMPL, "API_REVISION");
            assertNotNull(generation, "TownsteadApiV1Impl.API_VERSION is no longer a constant");
            assertEquals(TownsteadV1Binding.SUPPORTED_GENERATION, generation.intValue(),
                    "a different API generation is a different contract");
            assertNotNull(revision);
            assertTrue(revision >= TownsteadV1Binding.VERIFIED_REVISION, "revision " + revision + " predates the "
                    + "settings and politics facades this adapter binds");
            assertTrue(TownsteadCompat.v1Present(loader), "TownsteadCompat would not select the v1 adapter");
            System.out.println("[probe] Townstead " + version + ": API v" + generation + " revision " + revision
                    + ", " + TownsteadV1Binding.MANIFEST.size() + " members, "
                    + TownsteadV1Binding.DECLARED_CAPABILITIES.size() + " capabilities");
        }
    }

    /**
     * The members whose overloads collide must resolve to the intended one: the viewer-scoped tags,
     * not the villager-wide ones; a village by its {@code VillageId}, not by a level and bare int.
     */
    @Test
    void collidingOverloadsAreTellApart() throws Exception {
        try (URLClassLoader loader = v1Loader()) {
            assertOverload(loader, "SocialApi", "contextTags", "net.minecraft.server.level.ServerLevel",
                    "net.minecraft.world.entity.LivingEntity");
            assertOverload(loader, "SocialApi", "contextTags", "net.minecraft.server.level.ServerLevel",
                    "net.minecraft.world.entity.LivingEntity", "net.minecraft.server.level.ServerPlayer");
            assertOverload(loader, "VillagesApi", "village", "net.minecraft.server.MinecraftServer",
                    "com.aetherianartificer.townstead.api.v1.model.VillageId");
            assertOverload(loader, "VillagesApi", "village", "net.minecraft.server.level.ServerLevel", "int");
        }
    }

    /** The client surface the input shim and the numbering request use, by exact signature. */
    @Test
    void theClientApiExposesTheChoiceSurface() throws Exception {
        try (URLClassLoader loader = v1Loader()) {
            Class<?> api = Class.forName(CLIENT_API, false, loader);
            Class<?> screen = Class.forName("net.minecraft.client.gui.screens.Screen", false, loader);
            assertNotNull(api.getMethod("isDialogueScreen", screen));
            assertNotNull(api.getMethod("visibleChoices", screen));
            assertNotNull(api.getMethod("selectChoice", screen, int.class));
            assertNotNull(api.getMethod("setChoiceNumbering", java.util.function.BooleanSupplier.class));
            assertEquals(int.class, Class.forName("com.aetherianartificer.townstead.api.v1.client.ChoiceRow", false,
                    loader).getMethod("index").getReturnType());
            Method get = api.getMethod("get");
            assertTrue(Modifier.isStatic(get.getModifiers()));
        }
    }

    /** Thermal content is written against Townstead's own seven bands; a rename must fail here. */
    @Test
    void theThermalBandsAreTownsteads() throws Exception {
        try (URLClassLoader loader = v1Loader()) {
            Class<?> tier = Class.forName("com.aetherianartificer.townstead.temperature.TemperatureData$Tier", false,
                    loader);
            List<String> names = new ArrayList<>();
            for (Field field : tier.getDeclaredFields()) {
                if (field.isEnumConstant()) {
                    names.add(field.getName());
                }
            }
            assertEquals(Arrays.stream(TownsteadThermalBand.values()).map(Enum::name).toList(), names);
        }
    }

    /** Every Switchboard system this build gates on is one Townstead declares. */
    @Test
    void theSystemsWeGateOnAreTownsteads() throws Exception {
        List<Path> jars = requireJars();
        Assumptions.assumeTrue(v1Jar(jars), "API v1 only");
        Set<String> missing = new TreeSet<>();
        String config = classText(jars, "com/aetherianartificer/townstead/TownsteadConfig.class");
        for (String system : TownsteadSystems.CONSUMED) {
            if (!config.contains(system)) {
                missing.add(system);
            }
        }
        assertEquals(Set.of(), missing, "TownsteadConfig no longer names these systems");
        assertTrue(config.contains("townstead.configuration.conversations.enabled"),
                "the conversations.enabled setting moved");
    }

    /** The story-policy fallback is pinned to exact signatures and return types, nothing looser. */
    @Test
    void thePersonaFallbackIsExact() throws Exception {
        try (URLClassLoader loader = v1Loader()) {
            Class<?> voice = Class.forName("com.aetherianartificer.townstead.persona.PersonaVoice", false, loader);
            Method of = voice.getMethod("of", Class.forName("net.minecraft.world.entity.Entity", false, loader));
            assertTrue(Modifier.isStatic(of.getModifiers()));
            assertEquals("net.minecraft.resources.ResourceLocation", of.getReturnType().getName());
            Class<?> mask = Class.forName("com.aetherianartificer.townstead.persona.PersonaNameMask", false, loader);
            assertEquals(java.util.function.UnaryOperator.class, mask.getMethod("forPlayer",
                    Class.forName("net.minecraft.server.level.ServerPlayer", false, loader)).getReturnType());
            assertEquals(java.util.function.UnaryOperator.class, mask.getMethod("forAnyone",
                    Class.forName("net.minecraft.server.MinecraftServer", false, loader)).getReturnType());
            // The by-UUID registry: a static accessor returning the registry itself, and a boolean read.
            Class<?> registry = Class.forName("com.aetherianartificer.townstead.persona.PersonaInstances", false, loader);
            Method get = registry.getMethod("get", Class.forName("net.minecraft.server.MinecraftServer", false, loader));
            assertTrue(Modifier.isStatic(get.getModifiers()));
            assertEquals(registry, get.getReturnType());
            Method isPersona = registry.getMethod("isPersona", java.util.UUID.class);
            assertTrue(!Modifier.isStatic(isPersona.getModifiers()));
            assertEquals(boolean.class, isPersona.getReturnType());
            // activeGivers: a per-player Set of villager UUIDs, the shape storyGivers relies on.
            Class<?> stories = Class.forName("com.aetherianartificer.townstead.story.StoryService", false, loader);
            Method givers = stories.getMethod("activeGivers",
                    Class.forName("net.minecraft.server.level.ServerPlayer", false, loader));
            assertTrue(Modifier.isStatic(givers.getModifiers()));
            assertEquals(java.util.Set.class, givers.getReturnType());
        }
    }

    /**
     * 0.8.0 still ships the old facade. Recorded so a report can say the legacy adapter would also have
     * bound; the v1 adapter is the one selected.
     */
    @Test
    void theLegacyFacadeStillBindsButIsNotSelected() throws Exception {
        try (URLClassLoader loader = v1Loader()) {
            TownsteadBinding.Resolution legacy = TownsteadBinding.resolveAgainst(loader);
            System.out.println("[probe] legacy facade alongside API v1: " + legacy.status()
                    + " (" + legacy.capabilities().size() + " capabilities); selected adapter: api-v1");
            assertTrue(TownsteadCompat.v1Present(loader));
        }
    }

    // --- helpers ---------------------------------------------------------------------------------

    private URLClassLoader v1Loader() throws Exception {
        List<Path> jars = requireJars();
        Assumptions.assumeTrue(v1Jar(jars), "API v1 only");
        return loaderFor(withMca(jars));
    }

    private static void assertOverload(ClassLoader loader, String owner, String name, String... parameters)
            throws Exception {
        Class<?> type = Class.forName("com.aetherianartificer.townstead.api.v1." + owner, false, loader);
        for (Method candidate : type.getMethods()) {
            if (candidate.getName().equals(name) && Arrays.stream(candidate.getParameterTypes()).map(Class::getName)
                    .toList().equals(List.of(parameters))) {
                return;
            }
        }
        fail(owner + "." + name + List.of(parameters) + " is gone");
    }

    private static boolean v1Jar(List<Path> jars) {
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                if (zip.getEntry("com/aetherianartificer/townstead/api/v1/TownsteadApiV1.class") != null) {
                    return true;
                }
            } catch (Exception ignored) {
                // not a readable jar
            }
        }
        return false;
    }

    private static String classText(List<Path> jars, String entry) throws Exception {
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                var found = zip.getEntry(entry);
                if (found != null) {
                    return new String(zip.getInputStream(found).readAllBytes(), StandardCharsets.ISO_8859_1);
                }
            }
        }
        fail(entry + " is not in " + jars);
        return "";
    }

    private static Integer constant(List<Path> jars, String owner, String field) throws Exception {
        for (Path jar : jars) {
            Integer value = ClassFileConstants.staticFinalInt(jar, owner, field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    /**
     * {@code -PtownsteadVersion}, else the jar's own version: {@code META-INF/mods.toml} on Forge,
     * {@code META-INF/neoforge.mods.toml} on NeoForge.
     */
    static String declaredVersion(List<Path> jars) throws Exception {
        String explicit = System.getProperty(VERSION, "").trim();
        if (!explicit.isEmpty()) {
            return explicit;
        }
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                var toml = zip.getEntry("META-INF/mods.toml");
                if (toml == null) {
                    toml = zip.getEntry("META-INF/neoforge.mods.toml");
                }
                if (toml == null) {
                    continue;
                }
                String text = new String(zip.getInputStream(toml).readAllBytes(), StandardCharsets.UTF_8);
                Matcher matcher = Pattern.compile("(?m)^\\s*version\\s*=\\s*\"([^\"]+)\"").matcher(text);
                if (matcher.find()) {
                    return matcher.group(1);
                }
            }
        }
        return "unknown";
    }

    /** True for a version below 0.8; an unparseable one is treated as new, so v1 is required. */
    static boolean before080(String version) {
        Matcher matcher = Pattern.compile("^(\\d+)\\.(\\d+)").matcher(version == null ? "" : version.trim());
        if (!matcher.find()) {
            return false;
        }
        int major = Integer.parseInt(matcher.group(1));
        int minor = Integer.parseInt(matcher.group(2));
        return major == 0 && minor < 8;
    }

    private static List<Path> requireJars() {
        List<Path> jars = paths(TOWNSTEAD_JARS);
        Assumptions.assumeFalse(jars.isEmpty(), "No Townstead jar supplied (" + TOWNSTEAD_JARS + "); run "
                + "`./gradlew townsteadProbeTest -PtownsteadJar=<path> -PtownsteadMcaVersion=<mca>` to exercise this.");
        return jars;
    }

    private static List<Path> withMca(List<Path> townstead) {
        List<Path> all = new ArrayList<>(townstead);
        all.addAll(paths(MCA_JARS));
        return all;
    }

    private static URLClassLoader loaderFor(List<Path> jars) throws Exception {
        List<URL> urls = new ArrayList<>();
        for (Path jar : jars) {
            urls.add(jar.toUri().toURL());
        }
        // The parent hides MCA so the pinned copy the test runtime carries for FML cannot answer for the
        // MCA types in Townstead's signatures; the probe jars supply their own.
        return new URLClassLoader(urls.toArray(URL[]::new),
                new McaHidingClassLoader(TownsteadApiV1ProbeTest.class.getClassLoader()));
    }

    private static List<Path> paths(String property) {
        List<Path> out = new ArrayList<>();
        for (String entry : System.getProperty(property, "").split(File.pathSeparator)) {
            if (!entry.isBlank()) {
                Path path = Path.of(entry.trim());
                if (Files.isRegularFile(path)) {
                    out.add(path);
                }
            }
        }
        return out;
    }
}
