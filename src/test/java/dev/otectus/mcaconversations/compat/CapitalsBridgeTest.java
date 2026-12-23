package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.FeatureId;
import dev.otectus.mcaconversations.support.TestPaths;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The MCA Capitals seam with Capitals absent, which is the state most installs are in and the state
 * the rest of this suite runs in.
 *
 * <p>{@code CapitalsCompat.init()} itself is deliberately not exercised: it calls
 * {@code ModList.get()}, which needs a running NeoForge. The discipline that actually matters here is
 * checked by source scanning instead, exactly as {@code TownsteadBridgeTest} does for Townstead.
 */
class CapitalsBridgeTest {

    private static final Path SOURCE_ROOT = TestPaths.of("src/main/java/dev/otectus/mcaconversations");

    @AfterEach
    void restoreDefault() {
        CapitalsCompat.resetForTest();
    }

    // --- the absent-mod contract -----------------------------------------------------------------

    @Test
    void theBridgeIsNeverNull() {
        assertNotNull(CapitalsBridge.Holder.get(),
                "Query code is written against a real object rather than a null facade; a null here "
                        + "would mean a branch at every call site, and eventually a missed one.");
    }

    @Test
    void absenceIsQuietAndNeutral() {
        CapitalsBridge bridge = CapitalsBridge.Holder.get();

        assertEquals(CapitalsStatus.ABSENT, bridge.status());
        assertFalse(bridge.isAvailable());
        assertTrue(bridge.capabilities().isEmpty());
        assertTrue(bridge.unresolvedMembers().isEmpty(),
                "An absent mod is not a partial binding; nothing should be reported as a miss.");
        for (CapitalsCapability capability : CapitalsCapability.values()) {
            assertFalse(bridge.has(capability), capability + " must not report as bound when absent");
        }
    }

    @Test
    void everyReadIsEmptyRatherThanNullOrThrowing() {
        CapitalsBridge bridge = CapitalsBridge.Holder.get();
        UUID anyone = UUID.randomUUID();

        assertTrue(bridge.courtOfVillage(null, 7).isEmpty());
        assertTrue(bridge.courtOfResident(null, anyone).isEmpty());
        assertTrue(bridge.allCourts(null).isEmpty());
        assertTrue(bridge.levelOf(null, null).isEmpty());
        assertSame(CapitalStandingView.none(), bridge.standingOf(null, null, anyone, null));
        assertTrue(bridge.relationsOf(null, null).isEmpty());
        assertTrue(bridge.chronicleSince(null, null, 0, 5).isEmpty());
        assertTrue(bridge.declaredCapitalOf(null, anyone).isEmpty());
        assertEquals("", bridge.displayName(null, null, anyone));
    }

    @Test
    void theNeutralStandingReadsAsNoTitleAndNoHouse() {
        CapitalStandingView standing = CapitalStandingView.none();

        assertEquals("none", standing.titleId());
        assertEquals(0, standing.titleRank());
        assertEquals("none", standing.office());
        // "unknown", not "neutral": a villager the Crown has no opinion of is neutral, but with the
        // mod absent we have not asked, and content must be able to tell those apart.
        assertEquals("unknown", standing.crownStanding());
        assertFalse(standing.royalHousehold());
        assertFalse(standing.royalGuard());
        assertFalse(standing.disgraced());
        assertFalse(standing.hasHouse());
    }

    @Test
    void aTestBridgeCanBeInstalledAndCleared() {
        CapitalsCompat.setBridgeForTest(new StubBridge());
        assertEquals(CapitalsStatus.FULL, CapitalsBridge.Holder.get().status());

        CapitalsCompat.resetForTest();
        assertEquals(CapitalsStatus.ABSENT, CapitalsBridge.Holder.get().status());
    }

    // --- source discipline -----------------------------------------------------------------------

    /**
     * Deliberately looks for an {@code import}, not for any mention of the package. The seam classes
     * talk about Capitals' package in their javadoc, because the rule they exist to enforce is worth
     * stating where someone editing them will read it, and prose is not linkage. What would be
     * linkage is an import, so that is what this rejects; anything subtler is caught in bytecode by
     * {@code NoCapitalsStaticLinkTest}.
     */
    @Test
    void nothingAnywhereImportsCapitals() throws IOException {
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(SOURCE_ROOT)) {
            paths.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                try {
                    if (Files.readString(p, StandardCharsets.UTF_8)
                            .contains("import com.majesttyx.mcacapitals")) {
                        offenders.add(SOURCE_ROOT.relativize(p).toString().replace('\\', '/'));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        assertEquals(List.of(), offenders,
                "CapitalsBinding resolves every member by name; importing one would hard-link this "
                        + "mod to a single MCA package layout through Capitals descriptors.");
    }

    @Test
    void theGateChecksModListAndSwallowsEverything() throws IOException {
        String source = Files.readString(SOURCE_ROOT.resolve("compat/CapitalsCompat.java"),
                StandardCharsets.UTF_8);

        assertTrue(source.contains("ModList.get().isLoaded(MOD_ID)"),
                "The implementation must only be reached after Forge confirms Capitals is loaded.");
        assertTrue(source.contains("Class.forName("),
                "The implementation class must be named as a string, never referenced.");
        assertTrue(source.contains("catch (Throwable"),
                "A broken integration must disable itself, not take the mod down with it.");
        assertFalse(source.contains("com/majesttyx"),
                "The package root must be stored dotted so the bytecode tripwire needs no exemption.");
    }

    /**
     * Each capital feature must be a constant of the closed {@link FeatureId} registry. An id with no
     * constant does not resolve at all, so a {@code conversations_enabled} on it scores 0 and the
     * capital content it gates would simply never appear.
     */
    @Test
    void everyCapitalFeatureIdHasItsOwnConstant() throws IOException {
        for (String feature : List.of("capitals", "capital_topics", "capital_news",
                "capital_diplomacy")) {
            assertTrue(FeatureId.parse(feature).isPresent(),
                    feature + " is not a FeatureId, so it can neither be read nor switched off.");
        }
        String source = Files.readString(SOURCE_ROOT.resolve("McaConversationsConfig.java"),
                StandardCharsets.UTF_8);
        assertTrue(source.contains("b.push(\"capitals\")"),
                "The [capitals] config section must exist for those switches to read.");
    }

    @Test
    void capitalsIsDeclaredOptionalAndOrderedAfter() throws IOException {
        String toml = Files.readString(TestPaths.of("src/main/resources/META-INF/neoforge.mods.toml"),
                StandardCharsets.UTF_8);
        int block = toml.indexOf("modId=\"mcacapitals\"");

        assertTrue(block > 0, "mods.toml must declare the optional mcacapitals dependency.");
        String declaration = toml.substring(block, Math.min(toml.length(), block + 220));
        assertTrue(declaration.contains("type=\"optional\""),
                "Capitals must never become a hard dependency.");
        assertTrue(declaration.contains("ordering=\"AFTER\""),
                "We read Capitals' registry, so it must load first.");
    }

    @Test
    void missingMcaIntegrationBridgeDoesNotRevokeNamesCapability() throws Exception {
        // MC-005: CapitalNameService#resolveDisplayName must stay bound and keep CapitalsCapability.NAMES
        // active even when optional fallback util.MCAIntegrationBridge is absent.
        String pkg = "com.majesttyx.mcacapitals.".replace('.', '/');
        byte[] managerBytes = emitClass(pkg + "capital/CapitalManager", null, null);
        byte[] namesBytes = emitClass(pkg + "capital/CapitalNameService",
                "resolveDisplayName", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/String;");

        ClassLoader synthetic = new ClassLoader(CapitalsBridgeTest.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                if ((pkg + "capital/CapitalManager").replace('/', '.').equals(name)) {
                    return defineClass(name, managerBytes, 0, managerBytes.length);
                }
                if ((pkg + "capital/CapitalNameService").replace('/', '.').equals(name)) {
                    return defineClass(name, namesBytes, 0, namesBytes.length);
                }
                throw new ClassNotFoundException(name);
            }
        };

        dev.otectus.mcaconversations.compat.capitals.CapitalsBinding.Resolution res =
                dev.otectus.mcaconversations.compat.capitals.CapitalsBinding.resolveAgainst(synthetic);
        assertTrue(res.has(CapitalsCapability.NAMES),
                "CapitalsCapability.NAMES must stay active when CapitalNameService resolves without MCAIntegrationBridge");
        assertTrue(res.has(dev.otectus.mcaconversations.compat.capitals.CapitalsBinding.RESOLVE_DISPLAY_NAME));
        assertFalse(res.has(dev.otectus.mcaconversations.compat.capitals.CapitalsBinding.FAMILY_NODE_NAME));
        assertFalse(res.has(dev.otectus.mcaconversations.compat.capitals.CapitalsBinding.VILLAGE_NAME));
        assertTrue(res.unresolved().stream().noneMatch(u -> u.contains("MCAIntegrationBridge")),
                "Optional MCAIntegrationBridge misses must not pollute unresolved required members: " + res.unresolved());
    }

    private static byte[] emitClass(String internalName, String staticMethod, String methodDesc) {
        org.objectweb.asm.ClassWriter cw = new org.objectweb.asm.ClassWriter(0);
        cw.visit(org.objectweb.asm.Opcodes.V17, org.objectweb.asm.Opcodes.ACC_PUBLIC,
                internalName, null, "java/lang/Object", null);
        if (staticMethod != null && methodDesc != null) {
            org.objectweb.asm.MethodVisitor mv = cw.visitMethod(
                    org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                    staticMethod, methodDesc, null, null);
            mv.visitCode();
            mv.visitLdcInsn("Capital Test");
            mv.visitInsn(org.objectweb.asm.Opcodes.ARETURN);
            mv.visitMaxs(1, 3);
            mv.visitEnd();
        }
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A bridge that claims everything bound, for the install-and-clear test only. */
    private static final class StubBridge implements CapitalsBridge {

        @Override
        public CapitalsStatus status() {
            return CapitalsStatus.FULL;
        }

        @Override
        public Set<CapitalsCapability> capabilities() {
            return Set.of(CapitalsCapability.values());
        }

        @Override
        public Optional<CapitalCourtView> courtOfVillage(net.minecraft.server.level.ServerLevel level,
                                                         int villageId) {
            return Optional.empty();
        }

        @Override
        public Optional<CapitalCourtView> courtOfResident(net.minecraft.server.level.ServerLevel level,
                                                          UUID villager) {
            return Optional.empty();
        }

        @Override
        public List<CapitalCourtView> allCourts(net.minecraft.server.MinecraftServer server) {
            return List.of();
        }

        @Override
        public Optional<net.minecraft.server.level.ServerLevel> levelOf(
                net.minecraft.server.MinecraftServer server, CapitalCourtView court) {
            return Optional.empty();
        }

        @Override
        public CapitalStandingView standingOf(net.minecraft.server.level.ServerLevel level,
                                              CapitalCourtView court, UUID villager,
                                              net.minecraft.world.entity.Entity loadedEntity) {
            return CapitalStandingView.none();
        }

        @Override
        public List<CapitalRelationView> relationsOf(net.minecraft.server.level.ServerLevel level,
                                                     CapitalCourtView court) {
            return List.of();
        }

        @Override
        public List<CapitalChronicleEventView> chronicleSince(
                net.minecraft.server.level.ServerLevel level, CapitalCourtView court, int fromIndex,
                int max) {
            return List.of();
        }

        @Override
        public Optional<UUID> declaredCapitalOf(net.minecraft.server.level.ServerLevel level,
                                                UUID player) {
            return Optional.empty();
        }

        @Override
        public String displayName(net.minecraft.server.level.ServerLevel level, CapitalCourtView court,
                                  UUID entity) {
            return "";
        }
    }
}
