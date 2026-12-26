package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.McaConversationsConfig.DialogueMenuStyle;
import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The small pane of presentation choices, as a model rather than a screen.
 *
 * <p>Everything that decides what the pane says lives here, behind {@link Store}, so the interesting
 * parts — what a row currently reads, what "reset to recommended" would actually change, and what the
 * legacy override does to the style — can be exercised without a running client.
 *
 * <p>Two things this pane deliberately does not claim. It never presents the configured style as the
 * effective one while {@code numberedResponses=false} forces MCA_ORIGINAL, and it never offers to
 * change Townstead's presentation: Townstead draws its own dialogue screen with its own camera and
 * typewriter, and a setting here that appeared to govern them would be a lie.
 */
public final class PresentationSettings {

    /** Where the pane reads and writes. The client binding writes the Forge client spec. */
    public interface Store {

        DialogueMenuStyle style();

        void style(DialogueMenuStyle value);

        MotionMode motion();

        void motion(MotionMode value);

        QuestionReveal reveal();

        void reveal(QuestionReveal value);

        double volume();

        void volume(double value);

        boolean hints();

        void hints(boolean value);

        /** True while the deprecated {@code numberedResponses=false} override is in force. */
        boolean legacyOverride();

        /** Clears the deprecated {@code numberedResponses=false} override when restoring custom styles. */
        default void clearLegacyOverride() {
            legacyOverride(false);
        }

        /** Updates the deprecated {@code numberedResponses=false} override state explicitly. */
        default void legacyOverride(boolean active) {
        }

        /** True when Townstead is present and owns a dialogue presentation of its own. */
        boolean townsteadPresent();

        /** True when the Townstead mod is installed (even while Conversations owns the UI). */
        default boolean townsteadLoaded() {
            return townsteadPresent();
        }

        /** True when the installed Townstead jar exposes its RPG dialogue screen. */
        default boolean townsteadSupported() {
            return true;
        }

        /** True when Townstead's own {@code [dialogue] useRpgDialogue} switch is enabled. */
        default boolean townsteadRpgEnabled() {
            return true;
        }

        /** {@code [display] overrideTownsteadDialogueGui}: true = MCA: Conversations, false = Townstead RPG. */
        default boolean overrideTownsteadDialogueGui() {
            return !townsteadPresent();
        }

        default void overrideTownsteadDialogueGui(boolean value) {
        }

        // --- 1.8.3: villager gestures and attention signals. Defaults keep older stores working. ---

        default McaConversationsConfig.VillagerGestures gestures() {
            return McaConversationsConfig.VillagerGestures.FOLLOW_MOTION;
        }

        default void gestures(McaConversationsConfig.VillagerGestures value) {
        }

        default boolean signals() {
            return true;
        }

        default void signals(boolean value) {
        }

        /** {@code [signals] spokenLineBubbles}: villager lines shown in overhead bubbles instead of chat. */
        default boolean spokenLines() {
            return true;
        }

        default void spokenLines(boolean value) {
        }

        /** The category key of the current partner's signal for this player, when they have one. */
        default java.util.Optional<String> partnerSignal() {
            return java.util.Optional.empty();
        }

        /** The label key of that signal, for the row that names it. */
        default java.util.Optional<String> partnerSignalLabel() {
            return java.util.Optional.empty();
        }

        /** "Remind me later", or with {@code mute} "hide this villager's signals". True when sent. */
        default boolean snoozePartner(boolean mute) {
            return false;
        }

        default boolean categoryMuted(String category) {
            return false;
        }

        default void muteCategory(String category, boolean muted) {
        }

        // --- 2.0.0+ CINEMATIC preferences. Defaults keep older stores and tests working cleanly. ---

        default boolean cinematicCamera() {
            return true;
        }

        default void cinematicCamera(boolean value) {
        }

        default boolean cinematicHideHud() {
            return true;
        }

        default void cinematicHideHud(boolean value) {
        }

        default boolean cinematicAutoOpenDialogue() {
            return true;
        }

        default void cinematicAutoOpenDialogue(boolean value) {
        }

        default double textSpeed() {
            return 1.0D;
        }

        default void textSpeed(double value) {
        }

        default boolean emotionalDialogue() {
            return true;
        }

        default void emotionalDialogue(boolean value) {
        }

        default boolean emotionAnimations() {
            return true;
        }

        default void emotionAnimations(boolean value) {
        }

        default double emotionIntensity() {
            return 1.0D;
        }

        default void emotionIntensity(double value) {
        }

        default double emotionDurationSeconds() {
            return 6.0D;
        }

        default void emotionDurationSeconds(double value) {
        }

        default boolean emotionPacing() {
            return true;
        }

        default void emotionPacing(boolean value) {
        }

        /** Persists whatever was changed. */
        void save();

        /** Persists whatever was changed, returning false if disk persistence failed. */
        default boolean trySave() {
            save();
            return true;
        }
    }

    /** Outcome of a style or dialogue-host mutation, re-read from authoritative store state after save. */
    public record UpdateResult(
            boolean changed,
            boolean saved,
            DialogueMenuStyle configuredStyle,
            DialogueMenuStyle effectiveStyle,
            boolean legacyOverride,
            dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Resolution menuResolution,
            Component statusMessage) {
    }

    static final double[] EMOTION_DURATION_PRESETS = {0.0D, 3.0D, 6.0D, 10.0D, 15.0D, 30.0D};

    /** Volume steps, so one key press is a usable change rather than a hundredth. */
    static final double VOLUME_STEP = 0.05D;

    public record Row(String id, Component label, Component value, Component tooltip) {
        public Row(String id, Component label, Component value) {
            this(id, label, value, null);
        }
    }

    private final Store store;

    public PresentationSettings(Store store) {
        this.store = store;
    }

    public dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Resolution dialogueMenuResolution() {
        return dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.resolve(
                store.overrideTownsteadDialogueGui(),
                store.townsteadLoaded(),
                store.townsteadSupported(),
                store.townsteadRpgEnabled());
    }

    public Component dialogueMenuValue() {
        return dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.choiceLabel(
                dialogueMenuResolution().configured());
    }

    public DialogueMenuStyle configuredStyle() {
        return store.style();
    }

    public DialogueMenuStyle effectiveStyle() {
        return ClientChoiceController.resolve(!store.legacyOverride(), store.style());
    }

    public boolean hasLegacyOverride() {
        return store.legacyOverride() && store.style() != DialogueMenuStyle.MCA_ORIGINAL;
    }

    /**
     * Single point of truth for setting the dialogue presentation style across config screens,
     * card drawers, native settings overlay, and client commands.
     *
     * <p>Choosing any custom style clears a conflicting legacy {@code numberedResponses=false}
     * override coherently; choosing {@link DialogueMenuStyle#MCA_ORIGINAL} selects the explicit
     * enum without inventing a permanent legacy override trap. Rolls back in-memory state if disk
     * persistence fails.
     */
    public UpdateResult selectStyle(DialogueMenuStyle wanted) {
        DialogueMenuStyle target = wanted == null ? McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE : wanted;
        DialogueMenuStyle prevConfigured = store.style();
        boolean prevLegacy = store.legacyOverride();
        DialogueMenuStyle prevEffective = ClientChoiceController.resolve(!prevLegacy, prevConfigured);

        boolean needsWrite = prevConfigured != target || (prevLegacy && target != DialogueMenuStyle.MCA_ORIGINAL);
        if (!needsWrite) {
            return new UpdateResult(
                    false,
                    true,
                    prevConfigured,
                    prevEffective,
                    prevLegacy,
                    dialogueMenuResolution(),
                    Component.translatable("gui.mcaconversations.settings.style.unchanged",
                            styleName(prevEffective)));
        }

        store.style(target);
        if (prevLegacy && target != DialogueMenuStyle.MCA_ORIGINAL) {
            store.clearLegacyOverride();
        }
        if (!store.trySave()) {
            store.style(prevConfigured);
            store.legacyOverride(prevLegacy);
            return new UpdateResult(
                    false,
                    false,
                    store.style(),
                    effectiveStyle(),
                    store.legacyOverride(),
                    dialogueMenuResolution(),
                    Component.translatable("gui.mcaconversations.settings.save_failed"));
        }

        DialogueMenuStyle nowConfigured = store.style();
        DialogueMenuStyle nowEffective = effectiveStyle();
        return new UpdateResult(
                nowEffective != prevEffective || nowConfigured != prevConfigured || store.legacyOverride() != prevLegacy,
                true,
                nowConfigured,
                nowEffective,
                store.legacyOverride(),
                dialogueMenuResolution(),
                Component.translatable("gui.mcaconversations.settings.style.saved", styleName(nowEffective)));
    }

    /**
     * Single-purpose recovery action: restores the default {@link DialogueMenuStyle#CINEMATIC}
     * style (and clears any legacy override) without resetting unrelated motion, TTS, menu host,
     * expression, or HUD preferences.
     */
    public UpdateResult restoreDefaultStyle() {
        DialogueMenuStyle defaultStyle = McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE;
        if (effectiveStyle() == defaultStyle && configuredStyle() == defaultStyle && !store.legacyOverride()) {
            return new UpdateResult(
                    false,
                    true,
                    configuredStyle(),
                    effectiveStyle(),
                    false,
                    dialogueMenuResolution(),
                    Component.translatable("gui.mcaconversations.settings.style.already_default",
                            styleName(defaultStyle)));
        }
        UpdateResult res = selectStyle(defaultStyle);
        if (!res.saved()) {
            return res;
        }
        return new UpdateResult(
                true,
                true,
                res.configuredStyle(),
                res.effectiveStyle(),
                res.legacyOverride(),
                res.menuResolution(),
                Component.translatable("gui.mcaconversations.settings.style.restored",
                        styleName(res.effectiveStyle())));
    }

    /**
     * Single point of truth for selecting the dialogue menu host ({@code MCA: Conversations} vs
     * {@code Townstead RPG}). Rolls back on save failure and reports effective fallback honestly.
     */
    public UpdateResult selectMenuHost(
            dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Choice choice,
            boolean dialogueOpen) {
        var target = choice == null
                ? dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Choice.CONVERSATIONS
                : choice;
        boolean prevOverride = store.overrideTownsteadDialogueGui();
        boolean wantedOverride = target
                == dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Choice.CONVERSATIONS;
        store.overrideTownsteadDialogueGui(wantedOverride);
        if (!store.trySave()) {
            store.overrideTownsteadDialogueGui(prevOverride);
            return new UpdateResult(
                    false,
                    false,
                    configuredStyle(),
                    effectiveStyle(),
                    store.legacyOverride(),
                    dialogueMenuResolution(),
                    Component.translatable("gui.mcaconversations.settings.save_failed"));
        }
        dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.clearFallbackNoticeLatch();
        var resolution = dialogueMenuResolution();
        Component status;
        if (resolution.isFallback()) {
            status = dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.fallbackNote(resolution);
        } else if (dialogueOpen) {
            status = Component.translatable("gui.mcaconversations.settings.dialogue_menu.saved_next",
                    dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.choiceLabel(resolution.active()));
        } else {
            status = Component.translatable("gui.mcaconversations.settings.dialogue_menu.saved");
        }
        return new UpdateResult(
                prevOverride != wantedOverride,
                true,
                configuredStyle(),
                effectiveStyle(),
                store.legacyOverride(),
                resolution,
                status);
    }

    public List<Row> rows() {
        List<Row> rows = new ArrayList<>(6);
        var menuResolution = dialogueMenuResolution();
        if (menuResolution.townsteadLoaded()
                || menuResolution.configured()
                        == dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Choice.TOWNSTEAD_RPG) {
            rows.add(new Row("dialogue_menu",
                    Component.translatable("gui.mcaconversations.settings.dialogue_menu"),
                    dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.choiceLabel(
                            menuResolution.configured()),
                    Component.translatable("gui.mcaconversations.settings.dialogue_menu.tooltip")));
        }
        rows.add(new Row("style", Component.translatable("gui.mcaconversations.settings.style"),
                styleValue(),
                Component.translatable("gui.mcaconversations.settings.style.tooltip")));
        rows.add(new Row("motion", Component.translatable("gui.mcaconversations.settings.motion"),
                motionName(store.motion())));
        rows.add(new Row("reveal", Component.translatable("gui.mcaconversations.settings.reveal"),
                revealName(store.reveal())));
        if (store.reveal() != QuestionReveal.OFF) {
            rows.add(new Row("text_speed", Component.translatable("gui.mcaconversations.settings.text_speed"),
                    Component.literal(String.format(java.util.Locale.ROOT, "%.2fx", store.textSpeed()))));
        }
        rows.add(new Row("emotion_formatting",
                Component.translatable("gui.mcaconversations.settings.emotion_formatting"),
                onOff(store.emotionalDialogue())));
        if (store.emotionalDialogue()) {
            rows.add(new Row("emotion_animations",
                    Component.translatable("gui.mcaconversations.settings.emotion_animations"),
                    onOff(store.emotionAnimations())));
            if (store.emotionAnimations()) {
                rows.add(new Row("emotion_intensity",
                        Component.translatable("gui.mcaconversations.settings.emotion_intensity"),
                        Component.literal(Math.round(store.emotionIntensity() * 100.0D) + "%")));
                rows.add(new Row("emotion_duration",
                        Component.translatable("gui.mcaconversations.settings.emotion_duration"),
                        emotionDurationValue(store.emotionDurationSeconds())));
            }
            if (store.reveal() != QuestionReveal.OFF) {
                rows.add(new Row("emotion_pacing",
                        Component.translatable("gui.mcaconversations.settings.emotion_pacing"),
                        onOff(store.emotionPacing())));
            }
        }
        if (effectiveStyle() == DialogueMenuStyle.CINEMATIC) {
            rows.add(new Row("cinematic_camera", Component.translatable("gui.mcaconversations.settings.cinematic_camera"),
                    onOff(store.cinematicCamera())));
            rows.add(new Row("cinematic_hide_hud", Component.translatable("gui.mcaconversations.settings.cinematic_hide_hud"),
                    onOff(store.cinematicHideHud())));
            rows.add(new Row("cinematic_auto_dialogue", Component.translatable("gui.mcaconversations.settings.cinematic_auto_dialogue"),
                    onOff(store.cinematicAutoOpenDialogue())));
        }
        rows.add(new Row("volume", Component.translatable("gui.mcaconversations.settings.volume"),
                Component.literal(Math.round(store.volume() * 100.0D) + "%")));
        rows.add(new Row("hints", Component.translatable("gui.mcaconversations.settings.hints"),
                onOff(store.hints())));
        rows.add(new Row("gestures", Component.translatable("gui.mcaconversations.settings.gestures"),
                gesturesName(store.gestures())));
        rows.add(new Row("signals", Component.translatable("gui.mcaconversations.settings.signals"),
                onOff(store.signals())));
        rows.add(new Row("spoken_lines", Component.translatable("gui.mcaconversations.settings.spoken_lines"),
                onOff(store.spokenLines())));
        // The current partner's signal, if any: cosmetic preferences only. None of these changes the
        // villager, the relationship, a quest or anybody else's signals.
        java.util.Optional<String> signal = store.partnerSignal();
        if (signal.isPresent()) {
            Component label = Component.translatable(store.partnerSignalLabel()
                    .orElse("gui.mcaconversations.signal.generic"));
            rows.add(new Row("remind_later", Component.translatable("gui.mcaconversations.settings.remind_later"), label));
            rows.add(new Row("mute_villager", Component.translatable("gui.mcaconversations.settings.mute_villager"),
                    Component.empty()));
            rows.add(new Row("mute_category", Component.translatable(store.categoryMuted(signal.get())
                    ? "gui.mcaconversations.settings.unmute_category" : "gui.mcaconversations.settings.mute_category"),
                    label));
        }
        return List.copyOf(rows);
    }

    /**
     * The style row's value. When the legacy switch is forcing MCA's own menu the row states both
     * numbers: what is configured, and what is actually being drawn.
     */
    public Component styleValue() {
        DialogueMenuStyle configured = store.style();
        DialogueMenuStyle effective = ClientChoiceController.resolve(!store.legacyOverride(), configured);
        if (configured == effective) {
            return styleName(configured);
        }
        return Component.translatable("gui.mcaconversations.settings.style_overridden",
                styleName(configured), styleName(effective));
    }

    /** Status note about Townstead/Conversations dialogue menu ownership or fallback reason, or null. */
    public Component townsteadNote() {
        return dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.statusNote(
                dialogueMenuResolution());
    }

    /** Cycles one row by {@code direction}; true when the stored value actually changed. */
    public boolean cycle(int rowIndex, int direction) {
        if (direction == 0 || rowIndex < 0 || rowIndex >= rows().size()) {
            return false;
        }
        switch (rows().get(rowIndex).id()) {
            case "dialogue_menu" -> {
                var current = dialogueMenuResolution().configured();
                var wanted = current == dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Choice.TOWNSTEAD_RPG
                        ? dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Choice.CONVERSATIONS
                        : dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Choice.TOWNSTEAD_RPG;
                return selectMenuHost(wanted, true).saved();
            }
            case "style" -> {
                DialogueMenuStyle nextStyle = next(DialogueMenuStyle.values(), effectiveStyle(), direction);
                return selectStyle(nextStyle).saved();
            }
            case "motion" -> store.motion(next(MotionMode.values(), store.motion(), direction));
            case "reveal" -> store.reveal(next(QuestionReveal.values(), store.reveal(), direction));
            case "text_speed" -> {
                double wanted = Math.max(0.5D, Math.min(3.0D,
                        Math.round((store.textSpeed() + direction * 0.25D) * 100.0D) / 100.0D));
                if (wanted == store.textSpeed()) {
                    return false;
                }
                store.textSpeed(wanted);
            }
            case "emotion_formatting" -> store.emotionalDialogue(!store.emotionalDialogue());
            case "emotion_animations" -> store.emotionAnimations(!store.emotionAnimations());
            case "emotion_intensity" -> {
                double wanted = Math.max(0.0D, Math.min(1.5D,
                        Math.round((store.emotionIntensity() + direction * 0.25D) * 100.0D) / 100.0D));
                if (wanted == store.emotionIntensity()) {
                    return false;
                }
                store.emotionIntensity(wanted);
            }
            case "emotion_duration" -> store.emotionDurationSeconds(
                    nextDurationPreset(store.emotionDurationSeconds(), direction));
            case "emotion_pacing" -> store.emotionPacing(!store.emotionPacing());
            case "cinematic_camera" -> store.cinematicCamera(!store.cinematicCamera());
            case "cinematic_hide_hud" -> store.cinematicHideHud(!store.cinematicHideHud());
            case "cinematic_auto_dialogue" -> store.cinematicAutoOpenDialogue(!store.cinematicAutoOpenDialogue());
            case "volume" -> {
                double wanted = Math.max(0.0D, Math.min(1.0D,
                        Math.round((store.volume() + direction * VOLUME_STEP) * 100.0D) / 100.0D));
                if (wanted == store.volume()) {
                    return false;
                }
                store.volume(wanted);
            }
            case "hints" -> store.hints(!store.hints());
            case "gestures" -> store.gestures(next(McaConversationsConfig.VillagerGestures.values(), store.gestures(),
                    direction));
            case "signals" -> store.signals(!store.signals());
            case "spoken_lines" -> store.spokenLines(!store.spokenLines());
            case "remind_later" -> {
                return store.snoozePartner(false);
            }
            case "mute_villager" -> {
                return store.snoozePartner(true);
            }
            case "mute_category" -> {
                java.util.Optional<String> signal = store.partnerSignal();
                if (signal.isEmpty()) {
                    return false;
                }
                store.muteCategory(signal.get(), !store.categoryMuted(signal.get()));
            }
            default -> {
                return false;
            }
        }
        return store.trySave();
    }

    public static Component gesturesName(McaConversationsConfig.VillagerGestures gestures) {
        return Component.translatable(switch (gestures == null
                ? McaConversationsConfig.VillagerGestures.FOLLOW_MOTION : gestures) {
            case FOLLOW_MOTION -> "gui.mcaconversations.settings.gestures.follow_motion";
            case ON -> "gui.mcaconversations.settings.on";
            case OFF -> "gui.mcaconversations.settings.off";
        });
    }

    /**
     * What "reset to recommended" would change, one sentence per row, so the action can be read
     * before it is taken. Empty means the recommended presentation is already in force.
     */
    public List<Component> recommendedChanges() {
        List<Component> changes = new ArrayList<>(5);
        if (effectiveStyle() != McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE
                || store.style() != McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE
                || store.legacyOverride()) {
            changes.add(change("gui.mcaconversations.settings.style", styleValue(),
                    styleName(McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE)));
        }
        if (store.motion() != McaConversationsConfig.DEFAULT_MOTION_MODE) {
            changes.add(change("gui.mcaconversations.settings.motion", motionName(store.motion()),
                    motionName(McaConversationsConfig.DEFAULT_MOTION_MODE)));
        }
        if (store.reveal() != QuestionReveal.OFF) {
            changes.add(change("gui.mcaconversations.settings.reveal", revealName(store.reveal()),
                    revealName(QuestionReveal.OFF)));
        }
        if (!store.hints()) {
            changes.add(change("gui.mcaconversations.settings.hints", onOff(false), onOff(true)));
        }
        if (store.gestures() != McaConversationsConfig.VillagerGestures.FOLLOW_MOTION) {
            changes.add(change("gui.mcaconversations.settings.gestures",
                    gesturesName(store.gestures()),
                    gesturesName(McaConversationsConfig.VillagerGestures.FOLLOW_MOTION)));
        }
        if (!store.signals()) {
            changes.add(change("gui.mcaconversations.settings.signals", onOff(false), onOff(true)));
        }
        if (!store.spokenLines()) {
            changes.add(change("gui.mcaconversations.settings.spoken_lines", onOff(false), onOff(true)));
        }
        if (!store.emotionalDialogue()) {
            changes.add(change("gui.mcaconversations.settings.emotion_formatting", onOff(false), onOff(true)));
        }
        if (!store.emotionAnimations()) {
            changes.add(change("gui.mcaconversations.settings.emotion_animations", onOff(false), onOff(true)));
        }
        if (Math.abs(store.emotionIntensity() - 1.0D) > 0.01D) {
            changes.add(change("gui.mcaconversations.settings.emotion_intensity",
                    Component.literal(Math.round(store.emotionIntensity() * 100.0D) + "%"),
                    Component.literal("100%")));
        }
        if (Math.abs(store.emotionDurationSeconds() - 6.0D) > 0.01D) {
            changes.add(change("gui.mcaconversations.settings.emotion_duration",
                    emotionDurationValue(store.emotionDurationSeconds()),
                    emotionDurationValue(6.0D)));
        }
        if (!store.emotionPacing()) {
            changes.add(change("gui.mcaconversations.settings.emotion_pacing", onOff(false), onOff(true)));
        }
        return List.copyOf(changes);
    }

    /**
     * Applies the recommended presentation. Deliberately separate from {@link #recommendedChanges()}:
     * the pane lists what will change first and applies it only on a second, explicit action.
     */
    public boolean applyRecommended() {
        if (recommendedChanges().isEmpty()) {
            return false;
        }
        store.style(McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE);
        store.clearLegacyOverride();
        store.motion(McaConversationsConfig.DEFAULT_MOTION_MODE);
        store.reveal(QuestionReveal.OFF);
        store.hints(true);
        store.gestures(McaConversationsConfig.VillagerGestures.FOLLOW_MOTION);
        store.signals(true);
        store.spokenLines(true);
        store.emotionalDialogue(true);
        store.emotionAnimations(true);
        store.emotionIntensity(1.0D);
        store.emotionDurationSeconds(6.0D);
        store.emotionPacing(true);
        return store.trySave();
    }

    public static Component emotionDurationValue(double seconds) {
        if (seconds <= 0.01D) {
            return Component.translatable("gui.mcaconversations.settings.emotion_duration_continuous");
        }
        long rounded = Math.round(seconds);
        String text = Math.abs(seconds - rounded) < 0.05D
                ? Long.toString(rounded)
                : String.format(java.util.Locale.ROOT, "%.1f", seconds);
        return Component.translatable("gui.mcaconversations.settings.emotion_duration_seconds", text);
    }

    private static double nextDurationPreset(double current, int direction) {
        int closest = 0;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < EMOTION_DURATION_PRESETS.length; i++) {
            double d = Math.abs(EMOTION_DURATION_PRESETS[i] - current);
            if (d < bestDist) {
                bestDist = d;
                closest = i;
            }
        }
        return EMOTION_DURATION_PRESETS[Math.floorMod(closest + (direction < 0 ? -1 : 1),
                EMOTION_DURATION_PRESETS.length)];
    }

    private static Component change(String labelKey, Component from, Component to) {
        return Component.translatable("gui.mcaconversations.settings.change",
                Component.translatable(labelKey), from, to);
    }

    public static Component styleName(DialogueMenuStyle style) {
        return Component.translatable(switch (style == null
                ? McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE : style) {
            case CINEMATIC -> "gui.mcaconversations.responses.style.cinematic";
            case RESPONSIVE -> "gui.mcaconversations.responses.style.responsive";
            case MINIMAL -> "gui.mcaconversations.responses.style.minimal";
            case MCA_ORIGINAL -> "gui.mcaconversations.responses.style.mca_original";
        });
    }

    public static Component motionName(MotionMode mode) {
        return Component.translatable(switch (mode == null
                ? McaConversationsConfig.DEFAULT_MOTION_MODE : mode) {
            case FULL -> "gui.mcaconversations.responses.motion.full";
            case REDUCED -> "gui.mcaconversations.responses.motion.reduced";
            case OFF -> "gui.mcaconversations.responses.motion.off";
        });
    }

    public static Component revealName(QuestionReveal reveal) {
        if (reveal == QuestionReveal.FAST) {
            return Component.translatable("gui.mcaconversations.settings.reveal_fast");
        }
        if (reveal == QuestionReveal.NORMAL) {
            return Component.translatable("gui.mcaconversations.settings.reveal_normal");
        }
        return Component.translatable("gui.mcaconversations.settings.reveal_off");
    }

    private static Component onOff(boolean on) {
        return Component.translatable(on
                ? "gui.mcaconversations.settings.on" : "gui.mcaconversations.settings.off");
    }

    private static <T> T next(T[] values, T current, int direction) {
        int at = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) {
                at = i;
            }
        }
        return values[Math.floorMod(at + (direction < 0 ? -1 : 1), values.length)];
    }
}
