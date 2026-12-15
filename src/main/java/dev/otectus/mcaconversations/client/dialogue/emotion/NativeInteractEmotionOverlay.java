package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.ClientUiResourceGeneration;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates emotional text resolution, reveal skipping, and animated rendering when MCA's native
 * {@code InteractScreen} owns the display ({@code MCA_ORIGINAL} or pre-offer prompts).
 *
 * <p>Kept out of {@link dev.otectus.mcaconversations.mixin.client.InteractScreenChoiceMixin} so the
 * mixin reads config ownership strictly through {@link ClientChoiceController}.
 */
public final class NativeInteractEmotionOverlay {

    private EmotionLineLayout layout;
    private int cacheStamp = -1;
    private int cachedWidth = -1;
    private int ticks;
    private int animationTime;
    private boolean revealComplete;
    private List<FormattedCharSequence> savedQuestion;
    private boolean questionReplaced;

    /** Called from {@code setLastPhrase} to resolve markup and return clean static styled text to MCA. */
    public Component onPhraseCaptured(
            FormattedText question,
            Component speakerName,
            boolean silentQuestion,
            Component[] sanitizedForHistoryOut) {
        layout = null;
        cacheStamp = -1;
        ticks = 0;
        revealComplete = false;
        EmotionMarkupParser.ParsedDialogue parsed = EmotionSourceResolver.resolve(
                question, speakerName, silentQuestion);
        if (sanitizedForHistoryOut != null && sanitizedForHistoryOut.length > 0) {
            sanitizedForHistoryOut[0] = EmotionSourceResolver.sanitizeForStorage(
                    question instanceof Component c ? c : parsed.toPlainComponent(),
                    EmotionProfile.SurfaceTone.DARK,
                    EmotionClientSettings.formattingEnabled());
        }
        return parsed.toStaticStyledComponent(
                EmotionProfile.SurfaceTone.DARK, EmotionClientSettings.formattingEnabled());
    }

    public void tick(boolean activeCardOwnsScreen, boolean hasDialogQuestion) {
        animationTime++;
        if (!activeCardOwnsScreen && hasDialogQuestion) {
            ticks++;
        }
    }

    /**
     * Prepares native MCA question rendering at {@code render} HEAD when animations or typewriter
     * reveal are active. Returns blank placeholders of identical row count if replaced, else {@code null}.
     */
    public List<FormattedCharSequence> beforeNativeRender(
            FormattedText rawQuestion,
            Component speakerName,
            boolean silentQuestion,
            long revisionKey,
            List<FormattedCharSequence> currentDialogQuestion,
            float partialTick) {
        questionReplaced = false;
        savedQuestion = null;
        if (currentDialogQuestion == null || currentDialogQuestion.isEmpty() || rawQuestion == null) {
            return null;
        }
        EmotionLineLayout activeLayout = ensureLayout(rawQuestion, speakerName, silentQuestion, revisionKey, 160);
        McaConversationsConfig.MotionMode motion = ClientChoiceController.motionMode();
        boolean revealDone = revealComplete
                || motion == McaConversationsConfig.MotionMode.OFF
                || ClientChoiceController.questionRevealMode() == McaConversationsConfig.QuestionReveal.OFF
                || activeLayout.typewriter().isComplete(ticks + partialTick);
        if (revealDone) {
            revealComplete = true;
        }
        boolean needsCustomDraw = !revealDone
                || (activeLayout.hasAnimatedGlyphs()
                        && EmotionClientSettings.animationsActive(motion)
                        && !isSettled(activeLayout, motion));
        if (!needsCustomDraw || activeLayout.lines().isEmpty()) {
            return null;
        }
        savedQuestion = currentDialogQuestion;
        int rows = Math.max(currentDialogQuestion.size(), activeLayout.lines().size());
        List<FormattedCharSequence> blanks = new ArrayList<>(rows);
        for (int i = 0; i < rows; i++) {
            blanks.add(FormattedCharSequence.EMPTY);
        }
        questionReplaced = true;
        return blanks;
    }

    /** Restores MCA's question list and renders animated/typewriter lines at {@code render} TAIL. */
    public List<FormattedCharSequence> afterNativeRender(
            GuiGraphics graphics,
            int screenWidth,
            int screenHeight,
            float partialTick) {
        if (!questionReplaced) {
            return null;
        }
        List<FormattedCharSequence> restored = savedQuestion;
        savedQuestion = null;
        questionReplaced = false;
        EmotionLineLayout activeLayout = layout;
        if (activeLayout != null && !activeLayout.lines().isEmpty()) {
            Font font = Minecraft.getInstance().font;
            int n = restored != null && !restored.isEmpty()
                    ? restored.size()
                    : activeLayout.lines().size();
            int topY = screenHeight / 2 - 50 - (n - 1) * 10;
            McaConversationsConfig.MotionMode motion = ClientChoiceController.motionMode();
            float elapsedTicks = ticks + partialTick;
            boolean revealCompleteNow = revealComplete
                    || motion == McaConversationsConfig.MotionMode.OFF
                    || ClientChoiceController.questionRevealMode() == McaConversationsConfig.QuestionReveal.OFF
                    || activeLayout.typewriter().isComplete(elapsedTicks);
            if (revealCompleteNow) {
                revealComplete = true;
            }
            float timeSeconds = (animationTime + partialTick) / 20.0F;
            EmotionTextRenderer.drawLines(
                    graphics, font, activeLayout,
                    0, topY, 10,
                    0, activeLayout.lines().size(),
                    0xFFFFFFFF, 1.0F,
                    true, true, screenWidth / 2,
                    elapsedTicks, timeSeconds, revealCompleteNow, motion);
        }
        return restored;
    }

    public boolean skipRevealIfInProgress(List<FormattedCharSequence> currentDialogQuestion) {
        if (currentDialogQuestion == null || currentDialogQuestion.isEmpty()
                || layout == null
                || revealComplete) {
            return false;
        }
        if (ClientChoiceController.questionRevealMode() == McaConversationsConfig.QuestionReveal.OFF
                || ClientChoiceController.motionMode() == McaConversationsConfig.MotionMode.OFF) {
            return false;
        }
        if (layout.typewriter().isComplete(ticks)) {
            return false;
        }
        revealComplete = true;
        return true;
    }

    public void reset() {
        layout = null;
        savedQuestion = null;
        questionReplaced = false;
        ticks = 0;
        revealComplete = false;
        cacheStamp = -1;
    }

    private EmotionLineLayout ensureLayout(
            FormattedText rawQuestion,
            Component speakerName,
            boolean silentQuestion,
            long revisionKey,
            int width) {
        Font font = Minecraft.getInstance().font;
        int fontId = System.identityHashCode(font);
        int stamp = EmotionClientSettings.cacheStamp() * 31
                + ClientUiResourceGeneration.current() * 97
                + fontId;
        if (layout != null && cacheStamp == stamp && cachedWidth == width) {
            return layout;
        }
        EmotionMarkupParser.ParsedDialogue parsed = EmotionSourceResolver.resolve(
                rawQuestion, speakerName, silentQuestion);
        EmotionLineLayout built = EmotionLineLayout.build(
                parsed,
                font,
                width,
                EmotionProfile.SurfaceTone.DARK,
                EmotionClientSettings.formattingEnabled(),
                ClientChoiceController.questionRevealMode(),
                ClientChoiceController.textSpeedMultiplier(),
                EmotionClientSettings.typewriterPacingEnabled(),
                revisionKey);
        layout = built;
        cacheStamp = stamp;
        cachedWidth = width;
        return built;
    }

    private boolean isSettled(EmotionLineLayout targetLayout, McaConversationsConfig.MotionMode motion) {
        float elapsedSeconds = ticks / 20.0F;
        float maxDuration = EmotionClientSettings.effectiveMaxDurationSeconds(motion);
        for (EmotionLineLayout.Line line : targetLayout.lines()) {
            for (EmotionLineLayout.Glyph glyph : line.glyphs()) {
                if (!EmotionAnimator.isSettled(glyph.profile(), elapsedSeconds, motion, maxDuration)) {
                    return false;
                }
            }
        }
        return true;
    }
}
