package dev.otectus.mcaconversations.client.dialogue;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Transition-only narration with revision/index deduplication. */
public final class DialogueChoiceNarrator {

    private final Consumer<Component> sink;
    private long offerRevision = -1L;
    private int focusedIndex = -1;
    private int page = -1;
    private int lockedIndex = -1;
    private long waitingRevision = -1L;

    public DialogueChoiceNarrator() {
        this(DialogueChoiceNarrator::sayThroughNarrator);
    }

    /**
     * Test seam. The deduplication rules are the part worth asserting -- narrating the same row
     * twice is the failure players actually hear -- and they cannot be exercised through a live
     * {@code Minecraft} instance.
     */
    public DialogueChoiceNarrator(Consumer<Component> sink) {
        this.sink = sink;
    }

    public void offer(long revision, int responseCount) {
        if (offerRevision == revision) {
            return;
        }
        offerRevision = revision;
        focusedIndex = -1;
        page = -1;
        lockedIndex = -1;
        say(Component.translatable("gui.mcaconversations.responses.count", responseCount));
    }

    public void focus(long revision, int absoluteIndex, int total, Component answer) {
        focus(revision, absoluteIndex, Component.translatable(
                "gui.mcaconversations.responses.narration", absoluteIndex + 1, total, answer));
    }

    /**
     * The same deduplicated announcement from a sentence the caller composed.
     *
     * <p>What a focused response is announced as depends on which controls are enabled, and that is
     * {@link DialogueControlModel}'s single answer rather than a second copy of the rule here.
     */
    public void focus(long revision, int absoluteIndex, Component message) {
        if (offerRevision != revision || focusedIndex == absoluteIndex) {
            return;
        }
        focusedIndex = absoluteIndex;
        say(message);
    }

    /** Narrates a refused answer with the reason it was refused, not a generic lapse. */
    public static void lapsed(dev.otectus.mcaconversations.network.ChoiceClearS2C.Reason reason) {
        sayThroughNarrator(ClientChoiceMessages.explanation(reason));
    }

    /** Announced when the keyboard moves between the card's reading regions. */
    public void region(Component message) {
        say(message);
    }

    public void page(long revision, int current, int total) {
        if (offerRevision != revision || page == current) {
            return;
        }
        page = current;
        say(Component.translatable("gui.mcaconversations.responses.page_narration", current + 1, total));
    }

    public void locked(long revision, int absoluteIndex, Component answer) {
        if (offerRevision != revision || lockedIndex == absoluteIndex) {
            return;
        }
        lockedIndex = absoluteIndex;
        say(Component.translatable("gui.mcaconversations.responses.selected", answer));
    }

    /**
     * Said once when the card's answers have arrived ahead of the line they belong to, so a player
     * who presses a key hears why nothing happened.
     */
    public void waiting(long revision) {
        if (waitingRevision == revision) {
            return;
        }
        waitingRevision = revision;
        say(Component.translatable("gui.mcaconversations.responses.waiting"));
    }

    public void reset() {
        waitingRevision = -1L;
        offerRevision = -1L;
        focusedIndex = -1;
        page = -1;
        lockedIndex = -1;
    }

    /**
     * Announced from the packet sink rather than an instance, because a lapsed offer clears the
     * screen state that would otherwise own the narrator.
     */
    public static void expired() {
        lapsed(dev.otectus.mcaconversations.network.ChoiceClearS2C.Reason.EXPIRED);
    }

    private void say(Component component) {
        try {
            sink.accept(stripForNarration(component));
        } catch (Throwable ignored) {
            // Narration is additive accessibility feedback, never a screen-ownership requirement.
        }
    }

    private static void sayThroughNarrator(Component component) {
        try {
            Minecraft.getInstance().getNarrator().sayNow(stripForNarration(component));
        } catch (Throwable ignored) {
            // Narration is additive accessibility feedback, never a screen-ownership requirement.
        }
    }

    static Component stripForNarration(Component component) {
        if (component == null) {
            return Component.empty();
        }
        Component stripped = stripMarkupTree(component);
        if (dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser
                .containsPotentialMarkup(stripped.getString())) {
            return dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser
                    .stripToPlainComponent(stripped);
        }
        return stripped;
    }

    private static Component stripMarkupTree(Component node) {
        if (node == null) {
            return Component.empty();
        }
        boolean changed = false;
        net.minecraft.network.chat.MutableComponent copy;
        if (node.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) {
            Object[] origArgs = tc.getArgs();
            Object[] nextArgs = origArgs;
            for (int i = 0; i < origArgs.length; i++) {
                if (origArgs[i] instanceof Component argComp) {
                    Component cleanArg = stripMarkupTree(argComp);
                    if (cleanArg != argComp) {
                        if (nextArgs == origArgs) {
                            nextArgs = origArgs.clone();
                        }
                        nextArgs[i] = cleanArg;
                        changed = true;
                    }
                } else if (origArgs[i] instanceof String s
                        && dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser
                                .containsPotentialMarkup(s)) {
                    String clean = dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser
                            .stripToPlainText(s);
                    if (!clean.equals(s)) {
                        if (nextArgs == origArgs) {
                            nextArgs = origArgs.clone();
                        }
                        nextArgs[i] = clean;
                        changed = true;
                    }
                }
            }
            if (!changed && node.getSiblings().isEmpty()) {
                return node;
            }
            copy = tc.getFallback() == null
                    ? Component.translatable(tc.getKey(), nextArgs)
                    : Component.translatableWithFallback(tc.getKey(), tc.getFallback(), nextArgs);
            copy.setStyle(node.getStyle());
        } else if (node.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents lc) {
            String raw = lc.text();
            String clean = dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser
                    .stripToPlainText(raw);
            if (!clean.equals(raw)) {
                changed = true;
                copy = Component.literal(clean).setStyle(node.getStyle());
            } else if (node.getSiblings().isEmpty()) {
                return node;
            } else {
                copy = node.plainCopy().setStyle(node.getStyle());
            }
        } else if (node.getSiblings().isEmpty()) {
            return node;
        } else {
            copy = node.plainCopy().setStyle(node.getStyle());
        }
        for (Component child : node.getSiblings()) {
            Component cleanChild = stripMarkupTree(child);
            if (cleanChild != child) {
                changed = true;
            }
            copy.append(cleanChild);
        }
        return changed ? copy : node;
    }
}
