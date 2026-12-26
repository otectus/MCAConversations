package dev.otectus.mcaconversations;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.Shadow;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import dev.otectus.mcaconversations.support.MixinClassLoader;
import dev.otectus.mcaconversations.support.TestPaths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What {@code McaBindingProbeTest} does for the reflective binding, this does for the mixins.
 *
 * <h2>Why it has to exist</h2>
 *
 * <p>Every MCA-targeting mixin here is declared {@code require = 0}, so if MCA renames or reshapes an
 * injection point the injector silently does nothing. That is the correct <em>runtime</em> behaviour —
 * a reshaped API should cost one feature, not a startup crash — but it means the compiler and the game
 * are both silent about the breakage, and the first person to notice is a player whose villagers
 * stopped replying. The binding probe cannot help: it walks {@code McaBinding.MANIFEST}, which by
 * construction contains nothing a mixin targets.
 *
 * <p>So the two invariants below are asserted against every MCA build in the probe fleet:
 *
 * <ol>
 *   <li><b>Every mixin resolves exactly one target per MCA jar.</b> Each mixin lists both known
 *       package roots; a jar must match one of them. Zero matches means a root was forgotten (the
 *       regression that broke this mod on 7.7.1); two would mean a jar somehow shipped both.</li>
 *   <li><b>Every injection point still exists</b> on the target that did resolve — including private
 *       methods ({@code acceptGift}) and constructors. Searched up the superclass chain, because an
 *       injector may legitimately land on an inherited method.</li>
 *   <li><b>Every {@code @Shadow}ed member is declared on the target itself</b> — <em>not</em> merely
 *       inherited. This one is strict, and the strictness is the whole point.</li>
 * </ol>
 *
 * <h2>Why the shadow check is strict</h2>
 *
 * <p>Because a lenient version of it shipped a startup crash. {@code BreedableRelationshipMixin} used
 * to shadow {@code getWorld()} and {@code getUUID()}; both were listed below and both passed, because
 * the check walked the superclass chain and found them on {@code Relationship}. But a {@code @Pseudo}
 * mixin can only shadow members declared <em>directly</em> on its target — Mixin has no guaranteed
 * view of a pseudo target's supertypes — so the real game threw {@code InvalidMixinException} while
 * applying the mixin and never reached the main menu. That is not a silent feature loss that
 * {@code require = 0} absorbs: shadow resolution happens in pre-processing, long before any injector
 * option is consulted, and the config is {@code "required": true}.
 *
 * <p>Shadowed members are therefore discovered by reflection rather than restated below —
 * {@code @Shadow} is the one Mixin annotation with {@code RUNTIME} retention, so the list cannot drift
 * out of step with the code the way a hand-maintained one did.
 *
 * <p>Target strings are read out of the compiled mixin classes rather than restated here, so a mixin
 * that loses a root cannot also quietly lose its test coverage.
 */
class MixinTargetProbeTest {

    private static final String JARS_PROPERTY = "mcaconversations.probe.jars";
    private static final String MIXIN_PACKAGE = "dev.otectus.mcaconversations.mixin";
    // Resolved against the project root: ModDevGradle's unitTest runs from build/minecraft-junit,
    // not the project directory, so a relative path would miss (see support.TestPaths).
    private static final Path MAIN_CLASSES = TestPaths.of("build/classes/java/main");
    private static final Path MIXIN_CLASSES =
            MAIN_CLASSES.resolve("dev/otectus/mcaconversations/mixin");

    // Not the test classloader: FML is booted here, so Mixin refuses to hand out any class listed in
    // mcaconversations.mixins.json. See support.MixinClassLoader.
    private static final MixinClassLoader MIXIN_LOADER =
            new MixinClassLoader(MAIN_CLASSES, MixinTargetProbeTest.class.getClassLoader());

    /** Any MCA class name a mixin could name, in the dotted form an annotation value carries. */
    private static final Pattern MCA_TARGET =
            Pattern.compile("(?:forge\\.)?net\\.(?:conczin\\.)?mca\\.[A-Za-z0-9.$]+");

    /**
     * The members each mixin <em>injects into</em>, keyed by mixin class name. Restated here on
     * purpose: these are the names {@code require = 0} would otherwise let fail silently, and there is
     * no way to recover an {@code @Inject(method = ..)} value from the constant pool unambiguously.
     *
     * <p>Shadowed members are deliberately absent — they are read off the compiled mixin by
     * reflection and checked strictly instead.
     */
    private static final Map<String, List<String>> INJECTION_POINTS = new LinkedHashMap<>();

    static {
        INJECTION_POINTS.put("NetworkHandlerMixin", List.of("sendToPlayer"));
        INJECTION_POINTS.put("DialoguesMixin", List.of("getQuestion"));
        INJECTION_POINTS.put("QuestionMixin", List.of("getValidAnswers"));
        INJECTION_POINTS.put("EntityCommandHandlerMixin", List.of("stopInteracting"));
        INJECTION_POINTS.put("InteractionDialogueInitMessageMixin", List.of("handleServer"));
        // 1.21.1 MCA: InteractionDialogueMessage is a record payload; the server entry point is
        // handleServer(ServerPlayer), which replaced the 1.20.1 receive(...).
        INJECTION_POINTS.put("InteractionDialogueMessageMixin", List.of("handleServer"));
        INJECTION_POINTS.put("InteractionVillagerMessageMixin", List.of("handleServer"));
        // MCA's walk-toward-the-player step, cancelled while a managed discussion holds the villager.
        // Private, and deliberately chosen over the Behavior lifecycle methods, whose names differ
        // across the MCA line; followPlayer is the one name stable on every probed build of both
        // lines, so a rename here has to fail the build rather than stop holding villagers.
        INJECTION_POINTS.put("InteractTaskMovementMixin", List.of("followPlayer"));
        INJECTION_POINTS.put("InteractTaskMovementTimedMixin", List.of("followPlayer"));
        // MCA's tokenless close, a record payload on 1.21.1: handleServer(ServerPlayer) replaced the
        // 1.20.1 receive(...). Present on 7.7.33+1.21.1 and 7.7.36-beta.3+1.21.1; the guard is a
        // silent no-op if it is renamed, which is exactly what this entry turns into a build failure.
        INJECTION_POINTS.put("McaInteractionCloseMixin", List.of("handleServer"));
        INJECTION_POINTS.put("BreedableRelationshipMixin", List.of("acceptGift"));
        INJECTION_POINTS.put("MCAClientMixin", List.of("useExpandedPersonalityTranslations"));
        INJECTION_POINTS.put("DialogueTypeOverlayScopeMixin", List.of("applyFallback"));
        INJECTION_POINTS.put("DialogueTypeGatedOverlayScopeMixin", List.of("applyFallback"));
        // VillagerMessageMixin is deliberately absent on 1.21.1: VillagerMessage is a record of
        // Components and the JSON re-parse bug it worked around no longer exists (PORT_STATUS.md,
        // Deviation 2). The speech association repair hooks the client handler instead (Deviation 25).
        INJECTION_POINTS.put("VillagerMessageSpeechMixin", List.of("handleVillagerMessage"));
        INJECTION_POINTS.put("DialogueLineFallbackMixin", List.of("handleDialogueQuestionResponse"));
        INJECTION_POINTS.put("InteractScreenChoiceMixin", List.of("<init>", "render", "keyPressed",
                "mouseClicked", "mouseScrolled", "onClose", "tick", "setLastPhrase", "setSpouse",
                "buttonPressed"));
    }

    @Test
    void everyMixinResolvesExactlyOneTargetInEveryProbedMcaJar() throws Exception {
        List<Path> jars = probeJars();
        Assumptions.assumeFalse(jars.isEmpty(),
                "No MCA jar to probe (" + JARS_PROPERTY + "); run via Gradle to exercise this.");
        assertTrue(Files.isDirectory(MIXIN_CLASSES),
                MIXIN_CLASSES + " does not exist; run `./gradlew compileJava` first.");

        Map<String, CompiledMixin> declared = declaredTargets();
        assertTrue(declared.size() >= INJECTION_POINTS.size(),
                "found " + declared.size() + " compiled mixins but " + INJECTION_POINTS.size()
                        + " are described here: " + declared.keySet());

        List<String> problems = new ArrayList<>();
        for (Path jar : jars) {
            try (URLClassLoader loader = new URLClassLoader(new URL[] {jar.toUri().toURL()},
                    MixinTargetProbeTest.class.getClassLoader())) {
                for (Map.Entry<String, CompiledMixin> mixin : declared.entrySet()) {
                    checkMixin(jar, loader, mixin.getKey(), mixin.getValue(), problems);
                }
            }
        }
        assertTrue(problems.isEmpty(), "Mixin targets do not line up with MCA:\n  "
                + String.join("\n  ", problems));
    }

    private static void checkMixin(Path jar, ClassLoader loader, String mixin, CompiledMixin compiled,
                                   List<String> problems) {
        Set<String> targets = compiled.targets();
        List<Class<?>> resolved = new ArrayList<>();
        for (String target : targets) {
            try {
                // initialize = false: a probe must not run MCA's static initialisers.
                resolved.add(Class.forName(target, false, loader));
            } catch (Throwable ignored) {
                // The other root, as expected.
            }
        }
        if (resolved.size() != 1) {
            problems.add(jar.getFileName() + ": " + mixin + " resolved " + resolved.size()
                    + " of its " + targets.size() + " declared targets " + targets
                    + " (expected exactly 1 — a 0 means a package root is missing from the @Mixin)");
            return;
        }
        Class<?> target = resolved.get(0);
        for (String member : INJECTION_POINTS.getOrDefault(mixin, List.of())) {
            if (!hasMember(target, member)) {
                problems.add(jar.getFileName() + ": " + mixin + " injects into '" + member
                        + "', which no longer exists on " + target.getName()
                        + " — require = 0 means this would fail silently in game");
            }
        }
        if (mixin.equals("InteractTaskMovementMixin") || mixin.equals("InteractTaskMovementTimedMixin")) {
            checkFollowPlayerShape(jar, target, problems);
        }
        if (mixin.equals("DialogueTypeOverlayScopeMixin") || mixin.equals("DialogueTypeGatedOverlayScopeMixin")) {
            checkApplyFallbackShape(jar, target, problems);
        }
        if (mixin.equals("InteractScreenChoiceMixin")) {
            checkQuestionCapture(jar, target, problems);
        }
        if (mixin.equals("VillagerMessageSpeechMixin")) {
            checkSpeechHandOff(jar, target, problems);
        }
        if (mixinActiveForJar(jar, mixin, target)) {
            checkDeclaredInjectTargets(jar, mixin, compiled.classFile(), target, problems);
            checkBytecodeContracts(jar, mixin, compiled.classFile(), target, problems);
        }
        checkDialogueSecurityPriority(mixin, compiled.classFile(), problems);
        checkShadows(jar, mixin, compiled.binaryName(), target, problems);
    }

    /**
     * Mirrors {@link dev.otectus.mcaconversations.compat.MixinTargetPlugin}'s shape gating so
     * shape-split mixins are contract-checked against the MCA versions where they actually apply.
     */
    private static boolean mixinActiveForJar(Path jar, String mixin, Class<?> target) {
        if (mixin.equals("InteractTaskMovementMixin") || mixin.equals("InteractTaskMovementTimedMixin")) {
            var shape = dev.otectus.mcaconversations.compat.MixinTargetPlugin.followShape(readJarClassBytes(jar, target));
            if (shape == null) {
                return false;
            }
            return mixin.equals(shape == dev.otectus.mcaconversations.compat.MixinTargetPlugin.FollowShape.VILLAGER
                    ? "InteractTaskMovementMixin"
                    : "InteractTaskMovementTimedMixin");
        }
        if (mixin.equals("DialogueTypeOverlayScopeMixin") || mixin.equals("DialogueTypeGatedOverlayScopeMixin")) {
            var shape = dev.otectus.mcaconversations.compat.MixinTargetPlugin.applyFallbackShape(
                    readJarClassBytes(jar, target));
            if (shape == null) {
                return false;
            }
            return mixin.equals(shape == dev.otectus.mcaconversations.compat.MixinTargetPlugin.ApplyFallbackShape.KEY_ONLY
                    ? "DialogueTypeOverlayScopeMixin"
                    : "DialogueTypeGatedOverlayScopeMixin");
        }
        if (mixin.equals("InteractScreenLegacyTalkMixin")) {
            return dev.otectus.mcaconversations.compat.MixinTargetPlugin.hasButtonPressedMethod(
                    readJarClassBytes(jar, target));
        }
        return true;
    }

    private static byte[] readJarClassBytes(Path jar, Class<?> target) {
        String entryName = target.getName().replace('.', '/') + ".class";
        try (JarFile opened = new JarFile(jar.toFile())) {
            java.util.jar.JarEntry entry = opened.getJarEntry(entryName);
            return entry == null ? null : opened.getInputStream(entry).readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Full bytecode-level verification for every active MCA mixin on {@code jar}:
     * <ul>
     *   <li>Every {@code @Inject} handler's staticness, {@code CallbackInfo}/{@code CallbackInfoReturnable},
     *       arity, and parameter descriptors (respecting {@code @Coerce}) must match EVERY resolved
     *       target method (including overloads and synthetic/bridge methods).</li>
     *   <li>Every {@code @Inject}/{@code @ModifyArg} {@code @At(INVOKE)} target must actually be
     *       invoked inside the matched target method's bytecode, with valid argument index and types.</li>
     *   <li>Every {@code @Shadow} field/method must match the target's erased descriptor, staticness,
     *       and {@code @Final} status.</li>
     * </ul>
     */
    private static void checkBytecodeContracts(Path jar, String mixin, Path mixinClassFile,
                                               Class<?> target, List<String> problems) {
        byte[] targetBytes = readJarClassBytes(jar, target);
        if (targetBytes == null) {
            problems.add(jar.getFileName() + ": missing bytecode for " + target.getName());
            return;
        }
        ClassNode targetNode = new ClassNode();
        new ClassReader(targetBytes).accept(targetNode, 0);
        ClassNode mixinNode = new ClassNode();
        try {
            new ClassReader(Files.readAllBytes(mixinClassFile)).accept(mixinNode, 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        // @Shadow fields: erased descriptor, staticness, and @Final parity.
        for (FieldNode mf : mixinNode.fields) {
            if (findAnn(mf.visibleAnnotations, mf.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;") == null) {
                continue;
            }
            FieldNode tf = targetNode.fields.stream().filter(f -> f.name.equals(mf.name)).findFirst().orElse(null);
            if (tf == null) {
                continue; // already reported by checkShadows
            }
            if (!tf.desc.equals(mf.desc)) {
                problems.add(jar.getFileName() + ": " + mixin + " @Shadow field '" + mf.name
                        + "' descriptor mismatch: mixin=" + mf.desc + " target=" + tf.desc);
            }
            if (((tf.access & Opcodes.ACC_STATIC) != 0) != ((mf.access & Opcodes.ACC_STATIC) != 0)) {
                problems.add(jar.getFileName() + ": " + mixin + " @Shadow field '" + mf.name + "' static mismatch");
            }
            boolean targetFinal = (tf.access & Opcodes.ACC_FINAL) != 0;
            boolean mixinFinal = findAnn(mf.visibleAnnotations, mf.invisibleAnnotations,
                    "Lorg/spongepowered/asm/mixin/Final;") != null;
            if (targetFinal && !mixinFinal) {
                problems.add(jar.getFileName() + ": " + mixin + " @Shadow field '" + mf.name
                        + "' is final on " + target.getName() + " but missing @Final");
            }
        }

        // @Shadow methods, @Inject, and @ModifyArg contracts.
        for (MethodNode mm : mixinNode.methods) {
            if (findAnn(mm.visibleAnnotations, mm.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;") != null) {
                boolean exact = targetNode.methods.stream()
                        .anyMatch(tm -> tm.name.equals(mm.name) && tm.desc.equals(mm.desc)
                                && (((tm.access & Opcodes.ACC_STATIC) != 0) == ((mm.access & Opcodes.ACC_STATIC) != 0)));
                if (!exact) {
                    problems.add(jar.getFileName() + ": " + mixin + " @Shadow method " + mm.name + mm.desc
                            + " does not match any declared method on " + target.getName());
                }
            }
            AnnotationNode inj = findAnn(mm.visibleAnnotations, mm.invisibleAnnotations,
                    "Lorg/spongepowered/asm/mixin/injection/Inject;");
            if (inj != null) {
                verifyInjectContract(jar, mixin, mm, inj, targetNode, problems);
            }
            AnnotationNode modArg = findAnn(mm.visibleAnnotations, mm.invisibleAnnotations,
                    "Lorg/spongepowered/asm/mixin/injection/ModifyArg;");
            if (modArg != null) {
                verifyModifyArgContract(jar, mixin, mm, modArg, targetNode, problems);
            }
        }
    }

    private static void verifyInjectContract(Path jar, String mixin, MethodNode handler, AnnotationNode inj,
                                             ClassNode targetNode, List<String> problems) {
        List<String> selectors = getStringListAttr(inj, "method");
        List<MethodNode> matched = resolveDeclaredMethods(selectors, targetNode);
        if (matched.isEmpty()) {
            problems.add(jar.getFileName() + ": " + mixin + "." + handler.name + " @Inject targets " + selectors
                    + " matched 0 methods on " + targetNode.name);
            return;
        }
        Type[] handlerArgs = Type.getArgumentTypes(handler.desc);
        boolean handlerStatic = (handler.access & Opcodes.ACC_STATIC) != 0;
        if (handlerArgs.length == 0) {
            problems.add(jar.getFileName() + ": " + mixin + "." + handler.name + " missing CallbackInfo parameter");
            return;
        }
        String lastInternal = handlerArgs[handlerArgs.length - 1].getInternalName();
        boolean isCi = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo".equals(lastInternal);
        boolean isCir = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable".equals(lastInternal);
        if (!isCi && !isCir) {
            problems.add(jar.getFileName() + ": " + mixin + "." + handler.name
                    + " last parameter must be CallbackInfo/CallbackInfoReturnable, found " + lastInternal);
            return;
        }
        int handlerTargetArgs = handlerArgs.length - 1;
        Set<Integer> coerced = coercedParamIndices(handler);

        for (MethodNode tm : matched) {
            boolean targetStatic = (tm.access & Opcodes.ACC_STATIC) != 0;
            if (targetStatic != handlerStatic) {
                problems.add(jar.getFileName() + ": " + mixin + "." + handler.name + " static mismatch for "
                        + targetNode.name + "." + tm.name + tm.desc);
            }
            Type targetRet = Type.getReturnType(tm.desc);
            if (targetRet == Type.VOID_TYPE && !isCi) {
                problems.add(jar.getFileName() + ": " + mixin + "." + handler.name
                        + " expects CallbackInfoReturnable for void target " + tm.name + tm.desc);
            } else if (targetRet != Type.VOID_TYPE && !isCir) {
                problems.add(jar.getFileName() + ": " + mixin + "." + handler.name
                        + " expects CallbackInfo for non-void target " + tm.name + tm.desc);
            }
            Type[] targetArgs = Type.getArgumentTypes(tm.desc);
            if (handlerTargetArgs != 0 && handlerTargetArgs != targetArgs.length) {
                problems.add(jar.getFileName() + ": " + mixin + "." + handler.name + handler.desc
                        + " parameter count mismatch on " + targetNode.name + "." + tm.name + tm.desc
                        + " (InvalidInjectionException risk)");
            } else if (handlerTargetArgs == targetArgs.length) {
                for (int i = 0; i < targetArgs.length; i++) {
                    String td = targetArgs[i].getDescriptor();
                    String hd = handlerArgs[i].getDescriptor();
                    if (!td.equals(hd)) {
                        if (coerced.contains(i)) {
                            if (targetArgs[i].getSort() != Type.OBJECT && targetArgs[i].getSort() != Type.ARRAY) {
                                problems.add(jar.getFileName() + ": " + mixin + "." + handler.name
                                        + " @Coerce on primitive arg " + i + " of " + tm.name + tm.desc);
                            }
                        } else {
                            problems.add(jar.getFileName() + ": " + mixin + "." + handler.name
                                    + " arg " + i + " descriptor mismatch on " + targetNode.name + "." + tm.name
                                    + tm.desc + ": target=" + td + ", handler=" + hd);
                        }
                    }
                }
            }
        }

        for (AnnotationNode at : getAnnListAttr(inj, "at")) {
            if ("INVOKE".equals(getStringAttr(at, "value"))) {
                String targetSel = getStringAttr(at, "target");
                if (findMatchingInvokes(targetSel, matched).isEmpty()) {
                    problems.add(jar.getFileName() + ": " + mixin + "." + handler.name
                            + " @At(INVOKE, target=" + targetSel + ") not found in " + targetNode.name + "." + selectors);
                }
            }
        }
    }

    private static void verifyModifyArgContract(Path jar, String mixin, MethodNode handler, AnnotationNode modArg,
                                                ClassNode targetNode, List<String> problems) {
        List<String> selectors = getStringListAttr(modArg, "method");
        List<MethodNode> matched = resolveDeclaredMethods(selectors, targetNode);
        if (matched.isEmpty()) {
            problems.add(jar.getFileName() + ": " + mixin + "." + handler.name + " @ModifyArg targets " + selectors
                    + " matched 0 methods on " + targetNode.name);
            return;
        }
        Object atObj = getAttr(modArg, "at");
        if (atObj instanceof AnnotationNode at && "INVOKE".equals(getStringAttr(at, "value"))) {
            String targetSel = getStringAttr(at, "target");
            List<MethodInsnNode> insns = findMatchingInvokes(targetSel, matched);
            if (insns.isEmpty()) {
                problems.add(jar.getFileName() + ": " + mixin + "." + handler.name
                        + " @ModifyArg @At(INVOKE, target=" + targetSel + ") not found in " + targetNode.name);
                return;
            }
            Object idxObj = getAttr(modArg, "index");
            int idx = idxObj instanceof Integer i ? i : -1;
            Type[] hArgs = Type.getArgumentTypes(handler.desc);
            Type hRet = Type.getReturnType(handler.desc);
            for (MethodInsnNode mi : insns) {
                Type[] callArgs = Type.getArgumentTypes(mi.desc);
                if (idx >= 0 && (idx >= callArgs.length || !callArgs[idx].equals(hRet)
                        || (hArgs.length > 0 && !callArgs[idx].equals(hArgs[0])))) {
                    problems.add(jar.getFileName() + ": " + mixin + "." + handler.name
                            + " @ModifyArg index=" + idx + " type mismatch on " + mi.owner + "." + mi.name + mi.desc);
                }
            }
        }
    }

    private static List<MethodNode> resolveDeclaredMethods(List<String> selectors, ClassNode targetNode) {
        List<MethodNode> out = new ArrayList<>();
        for (String raw : selectors) {
            String name = extractInjectMethodName(raw);
            int paren = raw.indexOf('(');
            String desc = paren >= 0 ? raw.substring(paren).trim() : null;
            for (MethodNode m : targetNode.methods) {
                if (!m.name.equals(name)) {
                    continue;
                }
                if (desc != null && !m.desc.equals(desc)) {
                    continue;
                }
                if (!out.contains(m)) {
                    out.add(m);
                }
            }
        }
        return out;
    }

    private static List<MethodInsnNode> findMatchingInvokes(String rawTarget, List<MethodNode> methods) {
        if (rawTarget == null) {
            return List.of();
        }
        String s = rawTarget.trim();
        String wantOwner = null;
        int semi = s.indexOf(';');
        if (semi > 0 && s.startsWith("L")) {
            wantOwner = s.substring(1, semi);
            s = s.substring(semi + 1);
        }
        int paren = s.indexOf('(');
        String wantName = paren >= 0 ? s.substring(0, paren) : s;
        String wantDesc = paren >= 0 ? s.substring(paren) : null;
        List<MethodInsnNode> out = new ArrayList<>();
        for (MethodNode m : methods) {
            for (AbstractInsnNode insn : m.instructions) {
                if (insn instanceof MethodInsnNode mi
                        && mi.name.equals(wantName)
                        && (wantOwner == null || mi.owner.equals(wantOwner))
                        && (wantDesc == null || mi.desc.equals(wantDesc))) {
                    out.add(mi);
                }
            }
        }
        return out;
    }

    private static Set<Integer> coercedParamIndices(MethodNode handler) {
        Set<Integer> out = new java.util.HashSet<>();
        collectCoerced(handler.visibleParameterAnnotations, out);
        collectCoerced(handler.invisibleParameterAnnotations, out);
        return out;
    }

    private static void collectCoerced(List<AnnotationNode>[] paramAnns, Set<Integer> out) {
        if (paramAnns == null) {
            return;
        }
        for (int i = 0; i < paramAnns.length; i++) {
            if (paramAnns[i] == null) {
                continue;
            }
            for (AnnotationNode a : paramAnns[i]) {
                if ("Lorg/spongepowered/asm/mixin/injection/Coerce;".equals(a.desc)) {
                    out.add(i);
                }
            }
        }
    }

    private static AnnotationNode findAnn(List<AnnotationNode> vis, List<AnnotationNode> invis, String desc) {
        if (vis != null) {
            for (AnnotationNode a : vis) {
                if (desc.equals(a.desc)) {
                    return a;
                }
            }
        }
        if (invis != null) {
            for (AnnotationNode a : invis) {
                if (desc.equals(a.desc)) {
                    return a;
                }
            }
        }
        return null;
    }

    private static Object getAttr(AnnotationNode a, String key) {
        if (a == null || a.values == null) {
            return null;
        }
        for (int i = 0; i < a.values.size(); i += 2) {
            if (key.equals(a.values.get(i))) {
                return a.values.get(i + 1);
            }
        }
        return null;
    }

    private static String getStringAttr(AnnotationNode a, String key) {
        Object v = getAttr(a, key);
        return v instanceof String s ? s : null;
    }

    private static List<String> getStringListAttr(AnnotationNode a, String key) {
        Object v = getAttr(a, key);
        if (v instanceof List<?> l) {
            List<String> out = new ArrayList<>();
            for (Object e : l) {
                if (e instanceof String s) {
                    out.add(s);
                }
            }
            return out;
        }
        return v instanceof String s ? List.of(s) : List.of();
    }

    private static List<AnnotationNode> getAnnListAttr(AnnotationNode a, String key) {
        Object v = getAttr(a, key);
        if (v instanceof List<?> l) {
            List<AnnotationNode> out = new ArrayList<>();
            for (Object e : l) {
                if (e instanceof AnnotationNode an) {
                    out.add(an);
                }
            }
            return out;
        }
        return v instanceof AnnotationNode an ? List.of(an) : List.of();
    }

    /**
     * Strict: every {@code @Inject(method = ...)} annotation on an MCA mixin must resolve at least
     * one declared method name directly on {@code target} (not merely inherited from a superclass
     * like {@code Screen}), so {@code require = 0} cannot silently leave dead hooks (MC-001).
     */
    private static void checkDeclaredInjectTargets(Path jar, String mixin, Path classFile,
                                                   Class<?> target, List<String> problems) {
        try {
            byte[] bytes = Files.readAllBytes(classFile);
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String methodName, String desc,
                                                 String sig, String[] exceptions) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public AnnotationVisitor visitAnnotation(String annDesc, boolean visible) {
                            if (!"Lorg/spongepowered/asm/mixin/injection/Inject;".equals(annDesc)) {
                                return null;
                            }
                            List<String> rawTargets = new ArrayList<>();
                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public AnnotationVisitor visitArray(String name) {
                                    if (!"method".equals(name)) {
                                        return null;
                                    }
                                    return new AnnotationVisitor(Opcodes.ASM9) {
                                        @Override
                                        public void visit(String ignored, Object value) {
                                            if (value instanceof String s) {
                                                rawTargets.add(s);
                                            }
                                        }
                                    };
                                }

                                @Override
                                public void visitEnd() {
                                    if (rawTargets.isEmpty()) {
                                        return;
                                    }
                                    boolean anyDeclared = false;
                                    for (String raw : rawTargets) {
                                        String mName = extractInjectMethodName(raw);
                                        if ("<init>".equals(mName)
                                                ? target.getDeclaredConstructors().length > 0
                                                : declaresMethod(target, mName)) {
                                            anyDeclared = true;
                                            break;
                                        }
                                    }
                                    if (!anyDeclared) {
                                        problems.add(jar.getFileName() + ": " + mixin + "." + methodName
                                                + " @Inject targets " + rawTargets
                                                + ", none of which are declared directly on " + target.getName()
                                                + " (inherited methods fail silently with require = 0)");
                                    }
                                }
                            };
                        }
                    };
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Enforces XM-001 priority ordering (< 1000) so MCAMobCompatibility security gates execute first. */
    private static void checkDialogueSecurityPriority(String mixin, Path classFile, List<String> problems) {
        if (!"InteractionDialogueInitMessageMixin".equals(mixin)
                && !"InteractionDialogueMessageMixin".equals(mixin)) {
            return;
        }
        try {
            int[] priority = {1000};
            new ClassReader(Files.readAllBytes(classFile)).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String annDesc, boolean visible) {
                    if (!"Lorg/spongepowered/asm/mixin/Mixin;".equals(annDesc)) {
                        return null;
                    }
                    return new AnnotationVisitor(Opcodes.ASM9) {
                        @Override
                        public void visit(String name, Object value) {
                            if ("priority".equals(name) && value instanceof Integer p) {
                                priority[0] = p;
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            if (priority[0] >= 1000) {
                problems.add(mixin + " must declare @Mixin(priority < 1000) (found " + priority[0]
                        + ") so MCAMobCompatibility/McaDialogueHook security gates execute first (XM-001)");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String extractInjectMethodName(String raw) {
        String s = raw == null ? "" : raw.trim();
        int semi = s.indexOf(';');
        if (semi >= 0 && s.startsWith("L")) {
            s = s.substring(semi + 1);
        }
        int paren = s.indexOf('(');
        if (paren >= 0) {
            s = s.substring(0, paren);
        }
        return s;
    }

    /**
     * Mixin rejects a handler whose parameters do not match its target, whatever {@code require} says, so
     * a reshaped {@code followPlayer} is a startup crash, not a silent no-op (MCA 7.8.0-beta.1 added a
     * {@code long}). The config plugin reads the shape from the jar and applies the matching movement
     * mixin; this asserts every probed MCA has a shape one of them handles.
     */
    private static void checkFollowPlayerShape(Path jar, Class<?> target, List<String> problems) {
        String entryName = target.getName().replace('.', '/') + ".class";
        try (JarFile opened = new JarFile(jar.toFile())) {
            java.util.jar.JarEntry entry = opened.getJarEntry(entryName);
            byte[] bytes = entry == null ? null : opened.getInputStream(entry).readAllBytes();
            if (dev.otectus.mcaconversations.compat.MixinTargetPlugin.followShape(bytes) == null) {
                problems.add(jar.getFileName() + ": " + target.getName() + ".followPlayer has a shape neither "
                        + "InteractTaskMovementMixin nor InteractTaskMovementTimedMixin handles; add a mixin for it");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void checkApplyFallbackShape(Path jar, Class<?> target, List<String> problems) {
        String entryName = target.getName().replace('.', '/') + ".class";
        try (JarFile opened = new JarFile(jar.toFile())) {
            java.util.jar.JarEntry entry = opened.getJarEntry(entryName);
            byte[] bytes = entry == null ? null : opened.getInputStream(entry).readAllBytes();
            if (dev.otectus.mcaconversations.compat.MixinTargetPlugin.applyFallbackShape(bytes) == null) {
                problems.add(jar.getFileName() + ": " + target.getName() + ".applyFallback has a shape neither "
                        + "DialogueTypeOverlayScopeMixin nor DialogueTypeGatedOverlayScopeMixin handles; "
                        + "add a mixin for it");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The new speaker hierarchy depends on one exact vanilla call inside MCA's soft-failing hook. */
    private static void checkQuestionCapture(Path jar, Class<?> target, List<String> problems) {
        try {
            // 1.21.1 descriptor: setLastPhrase(Lnet/minecraft/network/chat/Component;Z)V.
            target.getDeclaredMethod("setLastPhrase",
                    net.minecraft.network.chat.Component.class, boolean.class);
        } catch (NoSuchMethodException e) {
            problems.add(jar.getFileName() + ": " + target.getName()
                    + ".setLastPhrase no longer has (Component, boolean)");
            return;
        }
        String entryName = target.getName().replace('.', '/') + ".class";
        try (JarFile opened = new JarFile(jar.toFile())) {
            java.util.jar.JarEntry entry = opened.getJarEntry(entryName);
            if (entry == null) {
                problems.add(jar.getFileName() + ": missing bytecode entry " + entryName);
                return;
            }
            byte[] bytes = opened.getInputStream(entry).readAllBytes();
            if (!new String(bytes, StandardCharsets.ISO_8859_1).contains("split")) {
                problems.add(jar.getFileName() + ": setLastPhrase no longer invokes production Font.split"
                        + "; exact speaker capture would soft-fail");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The speech association repair modifies two calls inside {@code handleVillagerMessage}: the chat
     * log's {@code ChatListener.handleSystemMessage(Component, boolean)}, and MCA's
     * {@code SpeechManager.onChatMessage(Component, UUID)}, which the mixin names without its owner.
     * Both must still be there, and the speech call must still be MCA's own.
     */
    private static void checkSpeechHandOff(Path jar, Class<?> target, List<String> problems) {
        String entryName = target.getName().replace('.', '/') + ".class";
        try (JarFile opened = new JarFile(jar.toFile())) {
            java.util.jar.JarEntry entry = opened.getJarEntry(entryName);
            if (entry == null) {
                problems.add(jar.getFileName() + ": missing bytecode entry " + entryName);
                return;
            }
            String bytes = new String(opened.getInputStream(entry).readAllBytes(), StandardCharsets.ISO_8859_1);
            for (String needle : List.of("handleSystemMessage", "onChatMessage",
                    "(Lnet/minecraft/network/chat/Component;Ljava/util/UUID;)V",
                    "net/conczin/mca/client/tts/SpeechManager")) {
                if (!bytes.contains(needle)) {
                    problems.add(jar.getFileName() + ": " + target.getName() + " no longer references '"
                            + needle + "'; the speech association repair would soft-fail");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Strict: a shadowed member must be <em>declared</em> on the target, never merely inherited.
     * Anything else is a crash on startup rather than a degraded feature — see the class javadoc.
     */
    private static void checkShadows(Path jar, String mixin, String binaryName, Class<?> target,
                                     List<String> problems) {
        Class<?> mixinClass;
        try {
            mixinClass = Class.forName(binaryName, false, MIXIN_LOADER);
        } catch (Throwable t) {
            problems.add("could not load compiled mixin " + binaryName + ": " + t);
            return;
        }
        for (java.lang.reflect.Method m : mixinClass.getDeclaredMethods()) {
            if (m.isAnnotationPresent(Shadow.class) && !declaresMethod(target, m.getName())) {
                problems.add(jar.getFileName() + ": " + mixin + " @Shadows method '" + m.getName()
                        + "', which " + target.getName() + " inherits rather than declares — a @Pseudo "
                        + "mixin cannot shadow an inherited member, so this crashes on startup. Reach it "
                        + "through McaBinding/McaHandles instead (see McaHandles#relationshipVillager).");
            }
        }
        for (java.lang.reflect.Field f : mixinClass.getDeclaredFields()) {
            if (f.isAnnotationPresent(Shadow.class) && !declaresField(target, f.getName())) {
                problems.add(jar.getFileName() + ": " + mixin + " @Shadows field '" + f.getName()
                        + "', which " + target.getName() + " inherits rather than declares — a @Pseudo "
                        + "mixin cannot shadow an inherited member, so this crashes on startup.");
            }
        }
    }

    private static boolean declaresMethod(Class<?> target, String name) {
        for (java.lang.reflect.Method m : target.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean declaresField(Class<?> target, String name) {
        for (java.lang.reflect.Field f : target.getDeclaredFields()) {
            if (f.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** {@code #name} is a field; {@code <init>} a constructor; anything else a method, private included. */
    private static boolean hasMember(Class<?> target, String member) {
        if (member.startsWith("#")) {
            String field = member.substring(1);
            for (Class<?> c = target; c != null; c = c.getSuperclass()) {
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (f.getName().equals(field)) {
                        return true;
                    }
                }
            }
            return false;
        }
        if ("<init>".equals(member)) {
            return target.getDeclaredConstructors().length > 0;
        }
        for (Class<?> c = target; c != null; c = c.getSuperclass()) {
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(member)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A compiled mixin: its binary name, class file path, and the MCA classes it names as targets. */
    private record CompiledMixin(String binaryName, Path classFile, Set<String> targets) {
    }

    /** Mixin simple name to the MCA class names its compiled form mentions. */
    private static Map<String, CompiledMixin> declaredTargets() throws IOException {
        Map<String, CompiledMixin> out = new LinkedHashMap<>();
        try (Stream<Path> paths = Files.walk(MIXIN_CLASSES)) {
            paths.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                String name = p.getFileName().toString().replace(".class", "");
                if (name.contains("$")) {
                    return; // inner/lambda classes carry no @Mixin annotation of their own
                }
                try {
                    // ISO-8859-1 keeps every byte a distinct char, so constant-pool UTF8 entries
                    // survive the decode intact and the regex sees them exactly as stored.
                    String body = new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1);
                    Matcher m = MCA_TARGET.matcher(body);
                    Set<String> targets = new TreeSet<>();
                    while (m.find()) {
                        targets.add(m.group());
                    }
                    if (!targets.isEmpty()) {
                        // Mixins may sit in a client/ subpackage, so rebuild the binary name from the
                        // path rather than assuming everything is directly under the mixin package.
                        String relative = MIXIN_CLASSES.relativize(p).toString().replace('\\', '/');
                        String binaryName = MIXIN_PACKAGE + "."
                                + relative.substring(0, relative.length() - ".class".length())
                                        .replace('/', '.');
                        out.put(name, new CompiledMixin(binaryName, p, targets));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        return out;
    }

    private static List<Path> probeJars() {
        List<Path> jars = new ArrayList<>();
        for (String entry : System.getProperty(JARS_PROPERTY, "").split(File.pathSeparator)) {
            if (!entry.isBlank()) {
                Path path = Paths.get(entry.trim());
                if (Files.isRegularFile(path)) {
                    jars.add(path);
                }
            }
        }
        return jars;
    }
}
