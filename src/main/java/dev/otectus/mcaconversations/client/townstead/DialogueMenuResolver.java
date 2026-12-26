package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.ClientPresentation;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Single client-side source of truth for which dialogue interface opens when Townstead may be
 * installed alongside MCA: Conversations.
 *
 * <p>Reads {@code [display] overrideTownsteadDialogueGui} ({@code true} = MCA: Conversations,
 * {@code false} = Townstead RPG) without altering Townstead's files or losing saved Conversations
 * presentation preferences.
 */
public final class DialogueMenuResolver {

    public enum Choice {
        CONVERSATIONS,
        TOWNSTEAD_RPG
    }

    public enum FallbackReason {
        NONE,
        TOWNSTEAD_ABSENT,
        UNSUPPORTED_TOWNSTEAD,
        TOWNSTEAD_RPG_DISABLED
    }

    public record Resolution(
            Choice configured,
            Choice active,
            FallbackReason fallbackReason,
            boolean townsteadLoaded,
            boolean townsteadRpgEnabled) {

        public boolean isFallback() {
            return configured != active;
        }

        public boolean isTownsteadActive() {
            return active == Choice.TOWNSTEAD_RPG;
        }
    }

    private static final String TOWNSTEAD_MOD_ID = "townstead";
    private static final String TOWNSTEAD_CONFIG_CLASS = "com.aetherianartificer.townstead.TownsteadConfig";
    private static final String RPG_DIALOGUE_SCREEN_CLASS =
            "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen";

    private static final ThreadLocal<Boolean> BYPASS_CONFIG_MIXIN = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile Boolean cachedSupported;
    private static volatile boolean configHandleResolved;
    private static volatile Method cachedIsRpgEnabledMethod;
    private static volatile Field cachedUseRpgField;
    private static volatile boolean legacyNoRpgGate;
    private static volatile String lastNotifiedFallbackKey;

    private DialogueMenuResolver() {
    }

    public static Choice configuredChoice() {
        return McaConversationsConfig.overrideTownsteadDialogueGui()
                ? Choice.CONVERSATIONS
                : Choice.TOWNSTEAD_RPG;
    }

    public static boolean isBypassingConfigMixin() {
        return Boolean.TRUE.equals(BYPASS_CONFIG_MIXIN.get());
    }

    public static boolean isTownsteadLoaded() {
        try {
            return ModList.get() != null && ModList.get().isLoaded(TOWNSTEAD_MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isTownsteadSupported() {
        if (!isTownsteadLoaded()) {
            return false;
        }
        Boolean cached = cachedSupported;
        if (cached != null) {
            return cached;
        }
        boolean ok;
        try {
            Class.forName(RPG_DIALOGUE_SCREEN_CLASS, false, DialogueMenuResolver.class.getClassLoader());
            ok = true;
        } catch (Throwable ignored) {
            ok = false;
        }
        cachedSupported = ok;
        return ok;
    }

    /**
     * True when Townstead is installed and lacks {@code TownsteadConfig.isRpgDialogueEnabled()} /
     * {@code USE_RPG_DIALOGUE} (Townstead 0.7.x legacy generation).
     */
    public static boolean isLegacyTownsteadNoRpgGate() {
        if (!isTownsteadLoaded() || !isTownsteadSupported()) {
            return false;
        }
        resolveTownsteadConfigHandles();
        return legacyNoRpgGate;
    }

    /**
     * Reads Townstead's own {@code [dialogue] useRpgDialogue} state directly, bypassing our
     * config mixin so turning Townstead back on always reads Townstead's real client config.
     */
    public static boolean isTownsteadRpgEnabledRaw() {
        if (!isTownsteadLoaded() || !isTownsteadSupported()) {
            return false;
        }
        resolveTownsteadConfigHandles();
        if (legacyNoRpgGate) {
            return true;
        }
        BYPASS_CONFIG_MIXIN.set(Boolean.TRUE);
        try {
            if (cachedIsRpgEnabledMethod != null) {
                Object result = cachedIsRpgEnabledMethod.invoke(null);
                return result instanceof Boolean b && b;
            }
            if (cachedUseRpgField != null) {
                Object value = cachedUseRpgField.get(null);
                if (value instanceof Supplier<?> supplier) {
                    Object got = supplier.get();
                    return got instanceof Boolean b && b;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        } finally {
            BYPASS_CONFIG_MIXIN.set(Boolean.FALSE);
        }
    }

    private static void resolveTownsteadConfigHandles() {
        if (configHandleResolved) {
            return;
        }
        synchronized (DialogueMenuResolver.class) {
            if (configHandleResolved) {
                return;
            }
            try {
                Class<?> configClass = Class.forName(
                        TOWNSTEAD_CONFIG_CLASS, false, DialogueMenuResolver.class.getClassLoader());
                Method getter = null;
                try {
                    getter = configClass.getDeclaredMethod("isRpgDialogueEnabled");
                    getter.setAccessible(true);
                } catch (NoSuchMethodException ignored) {
                }
                Field field = null;
                try {
                    field = configClass.getDeclaredField("USE_RPG_DIALOGUE");
                    field.setAccessible(true);
                } catch (NoSuchFieldException ignored) {
                }
                cachedIsRpgEnabledMethod = getter;
                cachedUseRpgField = field;
                legacyNoRpgGate = getter == null && field == null;
            } catch (Throwable ignored) {
                cachedIsRpgEnabledMethod = null;
                cachedUseRpgField = null;
                legacyNoRpgGate = false;
            }
            configHandleResolved = true;
        }
    }

    public static Resolution resolveCurrent() {
        return resolve(
                McaConversationsConfig.overrideTownsteadDialogueGui(),
                isTownsteadLoaded(),
                isTownsteadSupported(),
                isTownsteadRpgEnabledRaw());
    }

    public static Resolution resolve(
            boolean overrideTownsteadDialogueGui,
            boolean townsteadLoaded,
            boolean townsteadSupported,
            boolean townsteadRpgEnabled) {
        Choice configured = overrideTownsteadDialogueGui ? Choice.CONVERSATIONS : Choice.TOWNSTEAD_RPG;
        if (configured == Choice.CONVERSATIONS) {
            return new Resolution(
                    Choice.CONVERSATIONS,
                    Choice.CONVERSATIONS,
                    FallbackReason.NONE,
                    townsteadLoaded,
                    townsteadRpgEnabled);
        }
        if (!townsteadLoaded) {
            return new Resolution(
                    Choice.TOWNSTEAD_RPG,
                    Choice.CONVERSATIONS,
                    FallbackReason.TOWNSTEAD_ABSENT,
                    false,
                    false);
        }
        if (!townsteadSupported) {
            return new Resolution(
                    Choice.TOWNSTEAD_RPG,
                    Choice.CONVERSATIONS,
                    FallbackReason.UNSUPPORTED_TOWNSTEAD,
                    true,
                    townsteadRpgEnabled);
        }
        if (!townsteadRpgEnabled) {
            return new Resolution(
                    Choice.TOWNSTEAD_RPG,
                    Choice.CONVERSATIONS,
                    FallbackReason.TOWNSTEAD_RPG_DISABLED,
                    true,
                    false);
        }
        return new Resolution(
                Choice.TOWNSTEAD_RPG,
                Choice.TOWNSTEAD_RPG,
                FallbackReason.NONE,
                true,
                true);
    }

    public static void setChoice(Choice choice) {
        boolean override = choice != Choice.TOWNSTEAD_RPG;
        try {
            McaConversationsConfig.CLIENT.overrideTownsteadDialogueGui.set(override);
            McaConversationsConfig.CLIENT_SPEC.save();
            ClientPresentation.sendCapabilities();
        } catch (Throwable err) {
            McaConversations.LOGGER.warn("Could not save client dialogue menu choice: {}", err.toString());
        }
        lastNotifiedFallbackKey = null;
    }

    public static Optional<Component> consumeOneShotFallbackNotice() {
        return consumeOneShotFallbackNotice(resolveCurrent());
    }

    static Optional<Component> consumeOneShotFallbackNotice(Resolution resolution) {
        if (resolution == null || !resolution.isFallback()) {
            lastNotifiedFallbackKey = null;
            return Optional.empty();
        }
        String key = resolution.configured().name() + ":" + resolution.fallbackReason().name();
        if (key.equals(lastNotifiedFallbackKey)) {
            return Optional.empty();
        }
        lastNotifiedFallbackKey = key;
        return Optional.of(fallbackNote(resolution));
    }

    static void resetNoticeForTest() {
        lastNotifiedFallbackKey = null;
    }

    public static void clearFallbackNoticeLatch() {
        lastNotifiedFallbackKey = null;
    }

    public static Component choiceLabel(Choice choice) {
        return Component.translatable(choice == Choice.TOWNSTEAD_RPG
                ? "gui.mcaconversations.settings.dialogue_menu.townstead"
                : "gui.mcaconversations.settings.dialogue_menu.conversations");
    }

    public static Component activeSummary(Resolution resolution) {
        return Component.translatable("gui.mcaconversations.settings.dialogue_menu.active",
                choiceLabel(resolution.active()));
    }

    public static Component fallbackReasonText(FallbackReason reason) {
        String key = switch (reason) {
            case TOWNSTEAD_ABSENT -> "gui.mcaconversations.settings.dialogue_menu.reason.absent";
            case UNSUPPORTED_TOWNSTEAD -> "gui.mcaconversations.settings.dialogue_menu.reason.unsupported";
            case TOWNSTEAD_RPG_DISABLED -> "gui.mcaconversations.settings.dialogue_menu.reason.rpg_disabled";
            case NONE -> "gui.mcaconversations.settings.dialogue_menu.reason.none";
        };
        return Component.translatable(key);
    }

    public static Component fallbackNote(Resolution resolution) {
        return Component.translatable(
                "gui.mcaconversations.settings.dialogue_menu.fallback",
                choiceLabel(resolution.active()),
                fallbackReasonText(resolution.fallbackReason()));
    }

    public static Component statusNote(Resolution resolution) {
        if (resolution == null) {
            return null;
        }
        if (resolution.isFallback()) {
            return fallbackNote(resolution);
        }
        if (resolution.isTownsteadActive()) {
            return Component.translatable("gui.mcaconversations.settings.townstead");
        }
        if (resolution.townsteadLoaded()) {
            return Component.translatable("gui.mcaconversations.settings.townstead_overridden");
        }
        return null;
    }

    public static String diagnoseLine() {
        Resolution res = resolveCurrent();
        return "dialogueMenu=" + res.configured()
                + ", activeMenu=" + res.active()
                + ", fallback=" + res.fallbackReason()
                + ", townsteadLoaded=" + res.townsteadLoaded()
                + ", townsteadRpgRaw=" + res.townsteadRpgEnabled();
    }
}
