package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.McaConversationsConfig.DialogueMenuStyle;
import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal;

/**
 * The pane's binding to the Forge client configuration: {@code set} on the value, then one
 * {@code save} on the spec, which is how a {@code ForgeConfigSpec} expects to be written at runtime.
 *
 * <p>Every read is defensive. The pane can be opened before the client config has loaded — a config
 * screen is a screen like any other — and a pane that threw there would take the dialogue down with
 * it, so an unreadable value reads as the recommended one instead.
 */
public final class ConfigPresentationStore implements PresentationSettings.Store {

    public static final ConfigPresentationStore INSTANCE = new ConfigPresentationStore();

    private ConfigPresentationStore() {
    }

    @Override
    public DialogueMenuStyle style() {
        try {
            return McaConversationsConfig.CLIENT.dialogueMenuStyle.get();
        } catch (Throwable ignored) {
            return McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE;
        }
    }

    @Override
    public void style(DialogueMenuStyle value) {
        write(() -> McaConversationsConfig.CLIENT.dialogueMenuStyle.set(value));
    }

    @Override
    public MotionMode motion() {
        return ClientChoiceController.motionMode();
    }

    @Override
    public void motion(MotionMode value) {
        write(() -> McaConversationsConfig.CLIENT.motionMode.set(value));
    }

    @Override
    public QuestionReveal reveal() {
        return ClientChoiceController.questionRevealMode();
    }

    @Override
    public void reveal(QuestionReveal value) {
        write(() -> McaConversationsConfig.CLIENT.questionRevealMode.set(value));
    }

    @Override
    public double volume() {
        return ClientChoiceController.uiSoundVolume();
    }

    @Override
    public void volume(double value) {
        write(() -> McaConversationsConfig.CLIENT.uiSoundVolume.set(value));
    }

    @Override
    public boolean hints() {
        return ClientChoiceController.showHints();
    }

    @Override
    public void hints(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.showResponseControlHints.set(value));
    }

    @Override
    public boolean legacyOverride() {
        try {
            return !McaConversationsConfig.CLIENT.numberedResponses.get();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public void clearLegacyOverride() {
        write(() -> McaConversationsConfig.CLIENT.numberedResponses.set(true));
    }

    @Override
    public void legacyOverride(boolean active) {
        write(() -> McaConversationsConfig.CLIENT.numberedResponses.set(!active));
    }

    @Override
    public boolean townsteadPresent() {
        return dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver
                .resolveCurrent().isTownsteadActive();
    }

    @Override
    public boolean townsteadLoaded() {
        return dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.isTownsteadLoaded();
    }

    @Override
    public boolean townsteadSupported() {
        return dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.isTownsteadSupported();
    }

    @Override
    public boolean townsteadRpgEnabled() {
        return dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.isTownsteadRpgEnabledRaw();
    }

    @Override
    public boolean overrideTownsteadDialogueGui() {
        return McaConversationsConfig.overrideTownsteadDialogueGui();
    }

    @Override
    public void overrideTownsteadDialogueGui(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.overrideTownsteadDialogueGui.set(value));
    }

    @Override
    public McaConversationsConfig.VillagerGestures gestures() {
        try {
            return McaConversationsConfig.CLIENT.villagerGestures.get();
        } catch (Throwable ignored) {
            return McaConversationsConfig.VillagerGestures.FOLLOW_MOTION;
        }
    }

    @Override
    public void gestures(McaConversationsConfig.VillagerGestures value) {
        write(() -> McaConversationsConfig.CLIENT.villagerGestures.set(value));
    }

    @Override
    public boolean signals() {
        return McaConversationsConfig.attentionBubbles();
    }

    @Override
    public void signals(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.attentionBubbles.set(value));
    }

    @Override
    public boolean spokenLines() {
        return McaConversationsConfig.spokenLineBubbles();
    }

    @Override
    public void spokenLines(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.spokenLineBubbles.set(value));
    }

    @Override
    public java.util.Optional<String> partnerSignal() {
        return partnerEntry().map(dev.otectus.mcaconversations.network.AttentionEntry::category);
    }

    @Override
    public java.util.Optional<String> partnerSignalLabel() {
        return partnerEntry().map(dev.otectus.mcaconversations.network.AttentionEntry::labelKey);
    }

    @Override
    public boolean snoozePartner(boolean mute) {
        java.util.UUID partner = ClientChoiceMessages.currentRef().villagerId();
        return partner != null && dev.otectus.mcaconversations.client.ClientPresentation.snooze(partner, mute);
    }

    @Override
    public boolean categoryMuted(String category) {
        return McaConversationsConfig.mutedSignalCategories().contains(category);
    }

    @Override
    public void muteCategory(String category, boolean muted) {
        java.util.Set<String> current = new java.util.TreeSet<>(McaConversationsConfig.mutedSignalCategories());
        if (muted) {
            current.add(category);
        } else {
            current.remove(category);
        }
        write(() -> McaConversationsConfig.CLIENT.mutedSignalCategories.set(java.util.List.copyOf(current)));
    }

    @Override
    public boolean cinematicCamera() {
        return McaConversationsConfig.cinematicCameraEnabled();
    }

    @Override
    public void cinematicCamera(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.cinematicCameraEnabled.set(value));
    }

    @Override
    public boolean cinematicHideHud() {
        return McaConversationsConfig.cinematicHideHud();
    }

    @Override
    public void cinematicHideHud(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.cinematicHideHud.set(value));
    }

    @Override
    public boolean cinematicAutoOpenDialogue() {
        return McaConversationsConfig.cinematicAutoOpenDialogue();
    }

    @Override
    public void cinematicAutoOpenDialogue(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.cinematicAutoOpenDialogue.set(value));
    }

    @Override
    public double textSpeed() {
        return McaConversationsConfig.textSpeedMultiplier();
    }

    @Override
    public void textSpeed(double value) {
        write(() -> McaConversationsConfig.CLIENT.textSpeedMultiplier.set(value));
    }

    @Override
    public boolean emotionalDialogue() {
        return McaConversationsConfig.emotionalDialogueEnabled();
    }

    @Override
    public void emotionalDialogue(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.emotionalDialogueEnabled.set(value));
    }

    @Override
    public boolean emotionAnimations() {
        return McaConversationsConfig.emotionAnimationsEnabled();
    }

    @Override
    public void emotionAnimations(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.emotionAnimationsEnabled.set(value));
    }

    @Override
    public double emotionIntensity() {
        return McaConversationsConfig.emotionAnimationIntensity();
    }

    @Override
    public void emotionIntensity(double value) {
        write(() -> McaConversationsConfig.CLIENT.emotionAnimationIntensity.set(value));
    }

    @Override
    public double emotionDurationSeconds() {
        return McaConversationsConfig.emotionAnimationDurationSeconds();
    }

    @Override
    public void emotionDurationSeconds(double value) {
        write(() -> McaConversationsConfig.CLIENT.emotionAnimationDurationSeconds.set(value));
    }

    @Override
    public boolean emotionPacing() {
        return McaConversationsConfig.emotionTypewriterPacing();
    }

    @Override
    public void emotionPacing(boolean value) {
        write(() -> McaConversationsConfig.CLIENT.emotionTypewriterPacing.set(value));
    }

    private static java.util.Optional<dev.otectus.mcaconversations.network.AttentionEntry> partnerEntry() {
        try {
            java.util.UUID partner = ClientChoiceMessages.currentRef().villagerId();
            return partner == null ? java.util.Optional.empty()
                    : dev.otectus.mcaconversations.client.attention.ClientAttentionState.entry(partner);
        } catch (Throwable ignored) {
            return java.util.Optional.empty();
        }
    }

    @Override
    public void save() {
        trySave();
    }

    @Override
    public boolean trySave() {
        try {
            McaConversationsConfig.CLIENT_SPEC.save();
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("presentation setting could not be saved: {}", t.toString());
            return false;
        }
        // The server skips gestures and signals this client says it will not draw.
        dev.otectus.mcaconversations.client.ClientPresentation.sendCapabilities();
        return true;
    }

    private static void write(Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            // A setting that cannot be stored is a setting that does not change; it is never a
            // reason to break the conversation the pane was opened from.
            McaConversations.LOGGER.debug("presentation setting could not be written", t);
        }
    }
}
