package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionClientSettings;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionLineLayout;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionProfile;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionSourceResolver;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Performs all translation, styling, wrapping and page measurement outside steady-state drawing. */
public final class DialoguePresentationBuilder {

    public record Model(
            long offerRevision,
            int screenWidth,
            int screenHeight,
            int fontLineHeight,
            List<FormattedCharSequence> questionLines,
            EmotionLineLayout questionLayout,
            List<Component> answers,
            List<List<FormattedCharSequence>> answerLines,
            List<Integer> normalHeights,
            List<Integer> compactHeights,
            DialogueChoiceLayout.PageMap pageMap,
            DialogueChoiceLayout.HeaderSpec header,
            int numberColumn,
            boolean footer
    ) {
        public Model {
            questionLines = List.copyOf(questionLines);
            answers = List.copyOf(answers);
            answerLines = answerLines.stream().map(List::copyOf).toList();
            normalHeights = List.copyOf(normalHeights);
            compactHeights = List.copyOf(compactHeights);
        }

        public Model(
                long offerRevision,
                int screenWidth,
                int screenHeight,
                int fontLineHeight,
                List<FormattedCharSequence> questionLines,
                List<Component> answers,
                List<List<FormattedCharSequence>> answerLines,
                List<Integer> normalHeights,
                List<Integer> compactHeights,
                DialogueChoiceLayout.PageMap pageMap,
                DialogueChoiceLayout.HeaderSpec header,
                int numberColumn,
                boolean footer) {
            this(offerRevision, screenWidth, screenHeight, fontLineHeight, questionLines, null,
                    answers, answerLines, normalHeights, compactHeights, pageMap, header, numberColumn, footer);
        }

        /**
         * Re-packs pages for a different footer reservation. Only the page map depends on whether a
         * footer strip is reserved, so this reuses the wrapped text rather than splitting every
         * answer a second time.
         */
        public Model withFooter(boolean footer) {
            if (footer == this.footer) {
                return this;
            }
            // Reserving a footer changes how much height is left, which can be the difference
            // between the portrait fitting and not, so the header is re-resolved rather than kept.
            DialogueChoiceLayout.HeaderSpec resolved = DialogueChoiceLayout.headerFor(screenWidth,
                    screenHeight, fontLineHeight, header.hasPortrait(), footer, false);
            return new Model(offerRevision, screenWidth, screenHeight, fontLineHeight, questionLines,
                    questionLayout, answers, answerLines, normalHeights, compactHeights,
                    DialogueChoiceLayout.packPages(screenHeight, questionLines.size(), fontLineHeight,
                            normalHeights, compactHeights, footer, resolved),
                    resolved, numberColumn, footer);
        }
    }

    /**
     * Development-preview seam. Production resolves an answer through its dialogue translation key;
     * the preview screen substitutes literal fixture text so wrapping and paging can be exercised at
     * controlled lengths without shipping preview strings in the language files. Null in production,
     * and only ever installed for the duration of one scoped call.
     */
    private static Function<String, Component> answerTextOverride;

    private DialoguePresentationBuilder() {
    }

    /** Runs {@code body} with answer text resolved by {@code resolver} instead of by translation. */
    public static void withAnswerText(Function<String, Component> resolver, Runnable body) {
        Function<String, Component> previous = answerTextOverride;
        answerTextOverride = resolver;
        try {
            body.run();
        } finally {
            answerTextOverride = previous;
        }
    }

    /**
     * 1.8.3: the hub's attention entry names the signal it opens — its icon, "New" and the category's
     * allowed label — when this villager has one for this player; otherwise MCA's generic label stands.
     */
    static java.util.Optional<Component> attentionLabel(ClientChoiceState.ClientChoiceOffer offer, String answerId) {
        if (!"conversations".equals(offer.questionId()) || !"attention".equals(answerId) || offer.villagerId() == null) {
            return java.util.Optional.empty();
        }
        try {
            return dev.otectus.mcaconversations.client.attention.SignalGlyphs.entryLabel(offer.villagerId());
        } catch (Throwable t) {
            return java.util.Optional.empty();
        }
    }

    public static Model prepare(Font font, int screenWidth, int screenHeight,
                                FormattedText exactQuestion,
                                List<FormattedCharSequence> legacyQuestion,
                                Component speakerName, boolean silent,
                                ClientChoiceState.ClientChoiceOffer offer,
                                boolean footer, boolean portrait,
                                DialogueStyleProfile profile) {
        DialogueChoiceLayout.HeaderSpec header = DialogueChoiceLayout.headerFor(
                screenWidth, screenHeight, font.lineHeight, portrait, footer, false);
        FormattedText question = exactQuestion != null ? exactQuestion
                : SpeakerTextStyler.fromLegacy(legacyQuestion);
        EmotionMarkupParser.ParsedDialogue parsedQuestion = EmotionSourceResolver
                .resolve(question, speakerName, silent)
                .withLeadingSpeakerAccent(speakerName, silent, ClientChoiceController.speakerNameAccent());
        EmotionLineLayout questionLayout = EmotionLineLayout.build(
                parsedQuestion,
                font,
                DialogueChoiceLayout.questionTextWidth(screenWidth, header),
                EmotionProfile.SurfaceTone.DARK,
                EmotionClientSettings.formattingEnabled(),
                ClientChoiceController.questionRevealMode(),
                McaConversationsConfig.textSpeedMultiplier(),
                EmotionClientSettings.typewriterPacingEnabled(),
                offer.revision());
        List<FormattedCharSequence> questionLines = questionLayout.staticSequences().isEmpty()
                ? List.of(FormattedCharSequence.EMPTY)
                : questionLayout.staticSequences();

        // The badge gutter follows the active font, so a wide font widens the column rather than
        // letting the badge sit underneath the first character of every answer.
        int numberColumn = DialogueChoiceLayout.numberColumn(font.width("9."), profile);
        int answerWidth = DialogueChoiceLayout.answerTextWidth(screenWidth, numberColumn);
        List<Component> answers = new ArrayList<>(offer.answerIds().size());
        List<List<FormattedCharSequence>> lines = new ArrayList<>(offer.answerIds().size());
        List<Integer> normal = new ArrayList<>(offer.answerIds().size());
        List<Integer> compact = new ArrayList<>(offer.answerIds().size());
        for (String answerId : offer.answerIds()) {
            Component rawAnswer = answerTextOverride != null
                    ? answerTextOverride.apply(answerId)
                    : attentionLabel(offer, answerId)
                            .orElseGet(() -> Component.translatable("dialogue." + offer.questionId() + "." + answerId));
            Component answer = EmotionMarkupParser.stripToPlainComponent(rawAnswer);
            List<FormattedCharSequence> wrapped = List.copyOf(font.split(answer, answerWidth));
            if (wrapped.isEmpty()) {
                wrapped = List.of(FormattedCharSequence.EMPTY);
            }
            answers.add(answer);
            lines.add(wrapped);
            normal.add(DialogueChoiceLayout.rowHeight(wrapped.size(), font.lineHeight, false));
            compact.add(DialogueChoiceLayout.rowHeight(wrapped.size(), font.lineHeight, true));
        }
        DialogueChoiceLayout.PageMap pages = DialogueChoiceLayout.packPages(screenHeight,
                questionLines.size(), font.lineHeight, normal, compact, footer, header);
        return new Model(offer.revision(), screenWidth, screenHeight, font.lineHeight,
                questionLines, questionLayout, answers, lines, normal, compact, pages, header, numberColumn, footer);
    }

    public static PreparedDialogueCard page(Model model, ClientChoiceState state) {
        return page(model, state, null);
    }

    /**
     * Lays out the current page inside the fixed frame.
     *
     * <p>{@code reading} contributes only two things: which row is expanded to its full text, and how
     * far the one response viewport is scrolled. Neither can change the panel, the question region or
     * the footer, so expanding a response and collapsing it again returns the card to the pixels it
     * started on.
     */
    public static PreparedDialogueCard page(Model model, ClientChoiceState state,
                                            DialogueReadingState reading) {
        if (model.pageMap().pages().isEmpty()) {
            return null;
        }
        state.updatePages(model.pageMap().pages());
        int pageIndex = Math.max(0, Math.min(state.page(), model.pageMap().pages().size() - 1));
        DialogueChoiceLayout.ChoicePage page = model.pageMap().pages().get(pageIndex);
        boolean compact = model.pageMap().compact();
        List<Integer> sourceHeights = compact ? model.compactHeights() : model.normalHeights();
        int expanded = reading == null ? -1 : reading.expandedIndex();
        int scroll = reading == null ? 0 : reading.responseScroll();
        List<Integer> visibleHeights = new ArrayList<>(page.size());
        for (int absolute = page.firstInclusive(); absolute < page.lastExclusive(); absolute++) {
            visibleHeights.add(absolute == expanded
                    ? DialogueChoiceLayout.rowHeight(model.answerLines().get(absolute).size(),
                            model.fontLineHeight(), compact)
                    : sourceHeights.get(absolute));
        }
        DialogueChoiceLayout.Layout layout = DialogueChoiceLayout.create(
                model.screenWidth(), model.screenHeight(), model.questionLines().size(),
                model.fontLineHeight(), visibleHeights, model.footer(), compact,
                pageIndex > 0, pageIndex + 1 < model.pageMap().pages().size(), model.header(), scroll);
        List<PreparedChoiceRow> rows = new ArrayList<>(page.size());
        for (int i = 0; i < page.size(); i++) {
            int absolute = page.firstInclusive() + i;
            DialogueChoiceLayout.Rect rect = layout.rows().get(i);
            // Every answer is laid out at its full height, so a row is never internally clipped.
            // What can happen is that the document is taller than the viewport and part of a row is
            // outside it; that is what the reading affordance is offered for.
            DialogueChoiceLayout.Rect viewport = layout.responseViewport();
            boolean outside = viewport != null && (rect.y() < viewport.y()
                    || rect.y() + rect.height() > viewport.y() + viewport.height());
            rows.add(new PreparedChoiceRow(absolute, i + 1, rect, rect,
                    model.answers().get(absolute), model.answerLines().get(absolute),
                    outside, absolute == expanded));
        }
        return new PreparedDialogueCard(model.offerRevision(), layout, model.questionLines(), model.questionLayout(), rows,
                DialogueChoiceLayout.lineStep(model.fontLineHeight()), model.numberColumn(), compact);
    }
}
