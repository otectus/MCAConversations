package dev.otectus.mcaconversations.compat;

import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Skips the mixin targets that do not exist in the installed build, before Mixin goes looking for them.
 *
 * <p>Some declared targets cannot all exist at once. On Forge every MCA mixin names both of MCA's
 * package roots ({@code forge.net.mca} and {@code forge.net.conczin.mca}), and exactly one of them is in
 * any MCA jar; on either loader the Townstead client mixins name a mod that may not be installed.
 * {@code @Pseudo} stops a missing target from being an error, but not from being looked up: Mixin
 * resolves every declared target through {@code ClassInfo.forName}, which logs
 * {@code WARN Error loading class} for each miss — 27 lines on every Forge server start, each
 * indistinguishable in a bug report from a genuinely broken hook.
 *
 * <p>Mixin asks {@link #shouldApplyMixin} per declared target <em>before</em> that lookup, so answering
 * "no" for a class the owning mod's jar does not contain removes the noise and nothing else. The check
 * reads the jar's file listing through {@link LoadingModList} (the ordinary {@code ModList} does not
 * exist yet when mixins are prepared): no class is loaded or transformed. Anything this plugin cannot
 * decide — an unknown owner, a lookup that fails — answers "apply", which is exactly the behaviour the
 * configuration had without a plugin; the {@code require = 0} injectors and
 * {@code MixinTargetProbeTest} keep governing what happens next.
 *
 * <p>Deliberately outside the {@code mixin} package: a config plugin is constructed before its own
 * configuration's package is processed. Names only dotted strings, never an MCA or Townstead type.
 */
public final class MixinTargetPlugin implements IMixinConfigPlugin {

    /**
     * Target package prefix → the mod whose jar must contain the class. Every package root MCA has
     * shipped under (the four {@code McaBinding} probes), so one table serves both loaders.
     */
    private static final Map<String, String> OWNERS = Map.of(
            "forge.net.conczin.mca.", "mca",
            "forge.net.mca.", "mca",
            "net.conczin.mca.", "mca",
            "net.mca.", "mca",
            "com.aetherianartificer.townstead.", "townstead",
            "com.delirium.pueblovivo.", "pueblovivo");

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    /**
     * The legacy number-badge decoration of Townstead's choice panel (shadows of private layout
     * fields). It is kept only for Townstead builds without the public client API: on 0.8.0 and later
     * Townstead draws its own numbers at Conversations' request, and a second set of badges, or a
     * marker interface that turns Townstead's native numbering off, must not be added.
     */
    static final String LEGACY_PANEL_MIXIN = "dev.otectus.mcaconversations.mixin.client.TownsteadChoicePanelMixin";
    /** The class whose presence in Townstead's jar means it publishes the v1 client API. */
    static final String CLIENT_API_V1 = "com.aetherianartificer.townstead.api.v1.client.TownsteadClientApiV1";

    /** The two movement holds, one per shape of {@code InteractTask.followPlayer} (1.8.4). */
    static final String MOVEMENT_MIXIN = "dev.otectus.mcaconversations.mixin.InteractTaskMovementMixin";
    static final String MOVEMENT_TIMED_MIXIN = "dev.otectus.mcaconversations.mixin.InteractTaskMovementTimedMixin";

    /** The two fallback-scope hooks, one per shape of {@code DialogueType.applyFallback} (1.8.7). */
    static final String FALLBACK_SCOPE_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.DialogueTypeOverlayScopeMixin";
    static final String FALLBACK_GATED_SCOPE_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.DialogueTypeGatedOverlayScopeMixin";

    /** Optional Townstead RPG-dialogue gate override (0.8.0+; skipped cleanly on 0.7.6). */
    static final String TOWNSTEAD_CONFIG_OVERRIDE_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.TownsteadConfigDialogueOverrideMixin";

    /** Priority-900 legacy Talk guard (0.7.x Townstead without isRpgDialogueEnabled; skipped on 0.8.0+ or when Townstead is absent). */
    static final String LEGACY_TOWNSTEAD_TALK_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.InteractScreenLegacyTalkMixin";
    static final String TOWNSTEAD_CONFIG = "com.aetherianartificer.townstead.TownsteadConfig";

    /** Priority-900 guard capturing MCA InteractScreen state before Heartstead clears dialogQuestionText. */
    static final String HEARTSTEAD_INTERACT_GUARD_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.HeartsteadInteractGuardMixin";
    static final String HEARTSTEAD_DIALOGUE_UI = "com.delirium.pueblovivo.client.DialogueUi";

    /** Optional Heartstead mixins guarded with ASM signature/shadow verification. */
    static final String HEARTSTEAD_DIALOGUE_UI_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.HeartsteadDialogueUiMixin";
    static final String HEARTSTEAD_BUBBLES_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.HeartsteadBubblesMixin";
    static final String HEARTSTEAD_VOICE_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.HeartsteadVoiceMixin";
    static final String HEARTSTEAD_GIFTS_MIXIN =
            "dev.otectus.mcaconversations.mixin.HeartsteadGiftsMixin";
    static final String HEARTSTEAD_ANIMATOR_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.HeartsteadAnimatorMixin";
    static final String TOWNSTEAD_RPG_SCREEN_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.TownsteadRpgDialogueScreenMixin";
    static final String BREEDABLE_REL_MIXIN =
            "dev.otectus.mcaconversations.mixin.BreedableRelationshipMixin";
    static final String NETWORK_HANDLER_MIXIN =
            "dev.otectus.mcaconversations.mixin.NetworkHandlerMixin";
    static final String QUESTION_MIXIN =
            "dev.otectus.mcaconversations.mixin.QuestionMixin";
    static final String DIALOGUES_MIXIN =
            "dev.otectus.mcaconversations.mixin.DialoguesMixin";
    static final String INTERACT_SCREEN_CHOICE_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.InteractScreenChoiceMixin";
    static final String DIALOGUE_LINE_FALLBACK_MIXIN =
            "dev.otectus.mcaconversations.mixin.client.DialogueLineFallbackMixin";
    /** The shapes of {@code followPlayer} this mod has a handler for. */
    public enum FollowShape { VILLAGER, VILLAGER_AND_TIME }

    /** The shapes of {@code DialogueType.applyFallback} this mod has a handler for. */
    public enum ApplyFallbackShape { KEY_ONLY, KEY_AND_GATE }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String owner = ownerOf(targetClassName);
        if (owner == null) {
            return true;
        }
        if (!applies(present(owner, targetClassName))) {
            return false;
        }
        if (MOVEMENT_MIXIN.equals(mixinClassName) || MOVEMENT_TIMED_MIXIN.equals(mixinClassName)) {
            // A handler that does not match its target's parameters is a startup crash, not a no-op, so
            // only the mixin written for the installed shape applies; an unknown or unreadable shape
            // applies neither and the villager follows, as it does without this mod.
            FollowShape shape = followShape(classBytes(owner, targetClassName));
            return shape != null && mixinClassName.equals(shape == FollowShape.VILLAGER ? MOVEMENT_MIXIN : MOVEMENT_TIMED_MIXIN);
        }
        if (FALLBACK_SCOPE_MIXIN.equals(mixinClassName) || FALLBACK_GATED_SCOPE_MIXIN.equals(mixinClassName)) {
            ApplyFallbackShape shape = applyFallbackShape(classBytes(owner, targetClassName));
            return shape != null && mixinClassName.equals(
                    shape == ApplyFallbackShape.KEY_ONLY ? FALLBACK_SCOPE_MIXIN : FALLBACK_GATED_SCOPE_MIXIN);
        }
        if (TOWNSTEAD_CONFIG_OVERRIDE_MIXIN.equals(mixinClassName)) {
            byte[] bytes = classBytes(owner, targetClassName);
            return bytes != null && hasIsRpgDialogueEnabled(bytes);
        }
        if (LEGACY_TOWNSTEAD_TALK_MIXIN.equals(mixinClassName)) {
            if (!Boolean.TRUE.equals(present("townstead", TOWNSTEAD_CONFIG))) {
                return false;
            }
            byte[] configBytes = classBytes("townstead", TOWNSTEAD_CONFIG);
            if (configBytes == null || hasIsRpgDialogueEnabled(configBytes)) {
                return false;
            }
            byte[] screenBytes = classBytes(owner, targetClassName);
            return hasButtonPressedMethod(screenBytes);
        }
        if (HEARTSTEAD_INTERACT_GUARD_MIXIN.equals(mixinClassName)) {
            if (!Boolean.TRUE.equals(present("pueblovivo", HEARTSTEAD_DIALOGUE_UI))) {
                return false;
            }
            byte[] bytes = classBytes(owner, targetClassName);
            return bytes == null || verifyMixinContract(mixinClassName, bytes);
        }
        if (LEGACY_PANEL_MIXIN.equals(mixinClassName) && Boolean.TRUE.equals(present("townstead", CLIENT_API_V1))) {
            return false;
        }
        byte[] bytes = classBytes(owner, targetClassName);
        if (bytes != null && !verifyMixinContract(mixinClassName, bytes)) {
            return false;
        }
        return true;
    }

    /**
     * Verifies ASM method-arity and declared {@code @Shadow} invariants for {@code @Pseudo} mixins
     * that use {@code @Coerce} or descriptor-less targets so reshaped dependency jars skip cleanly
     * instead of crashing JVM startup with {@code InvalidInjectionException}.
     */
    public static boolean verifyMixinContract(String mixinClassName, byte[] bytes) {
        if (mixinClassName == null || bytes == null) {
            return false;
        }
        ClassNode node = parseNode(bytes);
        if (node == null) {
            return false;
        }
        return switch (mixinClassName) {
            case TOWNSTEAD_RPG_SCREEN_MIXIN ->
                    hasField(node, "villagerUUID")
                            && hasField(node, "userInitiatedClose")
                            && hasExactMethod(node, "closeByUser", false, "()V")
                            && matchesUniqueArityIfPresent(node, "<init>", false, 1, "V");
            case HEARTSTEAD_INTERACT_GUARD_MIXIN ->
                    hasField(node, "dialogQuestionText")
                            && hasField(node, "inGiftMode")
                            && matchesUniqueArityIfPresent(node, "<init>", false, 1, "V");
            case HEARTSTEAD_DIALOGUE_UI_MIXIN ->
                    matchesUniqueArityIfPresent(node, "before", true, 3, "V")
                            && matchesUniqueArityIfPresent(node, "after", true, 9, "Ljava/lang/String;")
                            && matchesUniqueArityIfPresent(node, "click", true, 4, null);
            case HEARTSTEAD_BUBBLES_MIXIN ->
                    matchesUniqueArityIfPresent(node, "render", true, 1, "V");
            case HEARTSTEAD_VOICE_MIXIN ->
                    matchesUniqueArityIfPresent(node, "blip", true, 3, "V");
            case HEARTSTEAD_GIFTS_MIXIN ->
                    matchesUniqueArityIfPresent(node, "onGift", true, 2, "V");
            case HEARTSTEAD_ANIMATOR_MIXIN ->
                    matchesUniqueArityIfPresent(node, "animate", true, 7, "V");
            case BREEDABLE_REL_MIXIN ->
                    matchesUniqueArityIfPresent(node, "giveGift", false, 3, "V")
                            && matchesUniqueArityIfPresent(node, "acceptGift", false, 2, "V");
            case NETWORK_HANDLER_MIXIN ->
                    matchesUniqueArityIfPresent(node, "sendToPlayer", true, 2, "V")
                            && matchesUniqueArityIfPresent(node, "sendToServer", true, 1, "V");
            case QUESTION_MIXIN ->
                    matchesUniqueArityIfPresent(node, "getValidAnswers", false, 2, "Ljava/util/List;");
            case DIALOGUES_MIXIN ->
                    matchesUniqueArityIfPresent(node, "getQuestion", false, 1, null);
            case INTERACT_SCREEN_CHOICE_MIXIN ->
                    matchesUniqueArityIfPresent(node, "<init>", false, 1, "V")
                            && matchesUniqueArityIfPresent(node, "setSpouse", false, 2, "V")
                            && matchesUniqueArityIfPresent(node, "buttonPressed", false, 1, "V");
            case DIALOGUE_LINE_FALLBACK_MIXIN ->
                    matchesUniqueArityIfPresent(node, "handleDialogueQuestionResponse", false, 1, "V");
            default -> true;
        };
    }

    private static ClassNode parseNode(byte[] bytes) {
        try {
            ClassNode node = new ClassNode();
            new org.objectweb.asm.ClassReader(bytes).accept(node, org.objectweb.asm.ClassReader.SKIP_CODE);
            return node;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean hasField(ClassNode node, String fieldName) {
        if (node.fields == null) return false;
        for (org.objectweb.asm.tree.FieldNode f : node.fields) {
            if (fieldName.equals(f.name)) return true;
        }
        return false;
    }

    private static boolean hasExactMethod(ClassNode node, String methodName, boolean isStatic, String desc) {
        if (node.methods == null) return false;
        for (org.objectweb.asm.tree.MethodNode m : node.methods) {
            boolean mStatic = (m.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0;
            if (methodName.equals(m.name) && mStatic == isStatic && desc.equals(m.desc)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns {@code true} when either no method named {@code methodName} exists (safe for
     * {@code require = 0}) or exactly one non-bridge method exists with the expected staticness,
     * parameter count, and optional return descriptor. Returns {@code false} if reshaped or overloaded.
     */
    private static boolean matchesUniqueArityIfPresent(
            ClassNode node, String methodName, boolean isStatic, int expectedArity, String expectedReturnDesc) {
        if (node.methods == null) return true;
        int seen = 0;
        for (org.objectweb.asm.tree.MethodNode m : node.methods) {
            if (!methodName.equals(m.name)) continue;
            if ((m.access & org.objectweb.asm.Opcodes.ACC_BRIDGE) != 0
                    || (m.access & org.objectweb.asm.Opcodes.ACC_SYNTHETIC) != 0) {
                continue;
            }
            boolean mStatic = (m.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0;
            if (mStatic != isStatic) return false;
            org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(m.desc);
            if (args.length != expectedArity) return false;
            if (expectedReturnDesc != null
                    && !expectedReturnDesc.equals(org.objectweb.asm.Type.getReturnType(m.desc).getDescriptor())) {
                return false;
            }
            seen++;
            if (seen > 1) return false;
        }
        return true;
    }

    /** The mod that ships this target, or null when it is not one this plugin knows how to check. */
    static String ownerOf(String targetClassName) {
        if (targetClassName == null) {
            return null;
        }
        for (Map.Entry<String, String> entry : OWNERS.entrySet()) {
            if (targetClassName.startsWith(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** Only a definite "not here" skips a target; "cannot tell" applies it, as before this plugin. */
    static boolean applies(Boolean present) {
        return present == null || present;
    }

    /**
     * Whether the owning mod's jar contains the class: false when the mod or the class is absent, null
     * when that cannot be determined (no loading mod list, as in unit tests, or a lookup that fails).
     */
    static Boolean present(String ownerModId, String targetClassName) {
        try {
            LoadingModList mods = LoadingModList.get();
            if (mods == null) {
                return null;
            }
            ModFileInfo file = mods.getModFileById(ownerModId);
            if (file == null) {
                return Boolean.FALSE;
            }
            return Files.exists(file.getFile().findResource(targetClassName.replace('.', '/') + ".class"));
        } catch (Throwable t) {
            return null;
        }
    }

    /** The bytes of a class in the owning mod's jar, or null when they cannot be read. */
    static byte[] classBytes(String ownerModId, String targetClassName) {
        try {
            LoadingModList mods = LoadingModList.get();
            ModFileInfo file = mods == null ? null : mods.getModFileById(ownerModId);
            if (file == null) {
                return null;
            }
            return Files.readAllBytes(file.getFile().findResource(targetClassName.replace('.', '/') + ".class"));
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * The shape of {@code followPlayer} in these class bytes: the villager alone, the villager and a
     * {@code long}, or null for anything else (absent, overloaded, reshaped again, unreadable). Read with
     * ASM from the bytes alone; no class is loaded and no MCA type is named.
     */
    public static FollowShape followShape(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        try {
            ClassNode node = new ClassNode();
            new org.objectweb.asm.ClassReader(bytes).accept(node, org.objectweb.asm.ClassReader.SKIP_CODE);
            FollowShape found = null;
            for (org.objectweb.asm.tree.MethodNode method : node.methods) {
                if (!"followPlayer".equals(method.name)) continue;
                if ((method.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0) continue;
                if (!org.objectweb.asm.Type.VOID_TYPE.equals(org.objectweb.asm.Type.getReturnType(method.desc))) {
                    return null;
                }
                org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(method.desc);
                FollowShape shape = args.length == 1 && args[0].getSort() == org.objectweb.asm.Type.OBJECT ? FollowShape.VILLAGER
                        : args.length == 2 && args[0].getSort() == org.objectweb.asm.Type.OBJECT
                                && args[1].getSort() == org.objectweb.asm.Type.LONG ? FollowShape.VILLAGER_AND_TIME : null;
                if (shape == null || found != null) return null;
                found = shape;
            }
            return found;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * The shape of {@code DialogueType.applyFallback} in these class bytes: {@code (String) -> String},
     * {@code (String, BooleanSupplier) -> String}, or null for anything else. Read with ASM from the
     * bytes alone so no MCA type is loaded or named.
     */
    public static ApplyFallbackShape applyFallbackShape(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        try {
            ClassNode node = new ClassNode();
            new org.objectweb.asm.ClassReader(bytes).accept(node, org.objectweb.asm.ClassReader.SKIP_CODE);
            ApplyFallbackShape found = null;
            for (org.objectweb.asm.tree.MethodNode method : node.methods) {
                if (!"applyFallback".equals(method.name)) continue;
                if ((method.access & org.objectweb.asm.Opcodes.ACC_STATIC) == 0) continue;
                if (!"Ljava/lang/String;".equals(org.objectweb.asm.Type.getReturnType(method.desc).getDescriptor())) {
                    continue;
                }
                org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(method.desc);
                ApplyFallbackShape shape = args.length == 1
                        && "Ljava/lang/String;".equals(args[0].getDescriptor())
                        ? ApplyFallbackShape.KEY_ONLY
                        : args.length == 2
                        && "Ljava/lang/String;".equals(args[0].getDescriptor())
                        && "Ljava/util/function/BooleanSupplier;".equals(args[1].getDescriptor())
                        ? ApplyFallbackShape.KEY_AND_GATE : null;
                if (shape == null || found != null) {
                    return null;
                }
                found = shape;
            }
            return found;
        } catch (Throwable t) {
            return null;
        }
    }

    /** True when {@code TownsteadConfig} declares static {@code boolean isRpgDialogueEnabled()}. */
    public static boolean hasIsRpgDialogueEnabled(byte[] bytes) {
        if (bytes == null) {
            return false;
        }
        try {
            ClassNode node = new ClassNode();
            new org.objectweb.asm.ClassReader(bytes).accept(node, org.objectweb.asm.ClassReader.SKIP_CODE);
            for (org.objectweb.asm.tree.MethodNode method : node.methods) {
                if ("isRpgDialogueEnabled".equals(method.name)
                        && (method.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0
                        && "()Z".equals(method.desc)) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * True when {@code InteractScreen} declares a unique non-static void 1-object-arg
     * {@code buttonPressed} method matching {@code InteractScreenLegacyTalkMixin}.
     */
    public static boolean hasButtonPressedMethod(byte[] bytes) {
        if (bytes == null) {
            return false;
        }
        try {
            ClassNode node = new ClassNode();
            new org.objectweb.asm.ClassReader(bytes).accept(node, org.objectweb.asm.ClassReader.SKIP_CODE);
            boolean found = false;
            for (org.objectweb.asm.tree.MethodNode method : node.methods) {
                if (!"buttonPressed".equals(method.name)
                        || (method.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0) {
                    continue;
                }
                if (!org.objectweb.asm.Type.VOID_TYPE.equals(org.objectweb.asm.Type.getReturnType(method.desc))) {
                    return false;
                }
                org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(method.desc);
                if (args.length != 1 || args[0].getSort() != org.objectweb.asm.Type.OBJECT || found) {
                    return false;
                }
                found = true;
            }
            return found;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
