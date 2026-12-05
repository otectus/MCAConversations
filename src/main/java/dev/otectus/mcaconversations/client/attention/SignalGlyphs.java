package dev.otectus.mcaconversations.client.attention;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.attention.AttentionCategory;
import dev.otectus.mcaconversations.network.AttentionEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The attention icons as inline text glyphs (handoff §5.7, §6.4): {@code assets/mcaconversations/font/signals.json}
 * maps one private-use character per category onto the same PNGs the world bubble draws, so the menu entry
 * that matches a bubble carries the same symbol — in the card, in chat, anywhere text is drawn — with a
 * localized "New" marker and the label its category is allowed to say. Not an emoji: the shape comes from
 * this mod's own pixel art, so every font and every resource pack draws the same thing.
 *
 * <p>{@link #ORDER} must match the font file's provider order; {@code BundledExpressionContentTest} holds them together.
 */
public final class SignalGlyphs {

    public static final ResourceLocation FONT = ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "signals");
    public static final int FIRST_CODEPOINT = 0xE100;
    /** The font's provider order (the order tools/expressions/signal_icons.py writes them in). */
    public static final List<AttentionCategory> ORDER = List.of(AttentionCategory.GENERAL, AttentionCategory.ROMANCE,
            AttentionCategory.FRIENDSHIP, AttentionCategory.FAMILY, AttentionCategory.FOLLOW_UP, AttentionCategory.CONCERN,
            AttentionCategory.GRATITUDE, AttentionCategory.NEWS, AttentionCategory.WORK, AttentionCategory.QUEST,
            AttentionCategory.FOOD, AttentionCategory.DRINK, AttentionCategory.REST, AttentionCategory.TEMPERATURE,
            AttentionCategory.WARNING);

    private SignalGlyphs() {
    }

    /** One category's glyph, in the signals font. Unknown keys draw the general glyph. */
    public static MutableComponent glyph(String categoryKey) {
        AttentionCategory category = AttentionCategory.byId(categoryKey).orElse(AttentionCategory.GENERAL);
        int index = Math.max(0, ORDER.indexOf(category));
        return Component.literal(String.valueOf((char) (FIRST_CODEPOINT + index)))
                .withStyle(style -> style.withFont(FONT));
    }

    /**
     * The menu label for the hub's attention entry while this villager has a signal for this player:
     * the icon, a "New" marker and the category's own label. Empty without a signal, which leaves MCA's
     * generic "Something on your mind?" in place.
     */
    public static Optional<Component> entryLabel(UUID villager) {
        Optional<AttentionEntry> entry = ClientAttentionState.entry(villager);
        if (entry.isEmpty()) {
            return Optional.empty();
        }
        if (!entry.get().fresh()) {
            return Optional.of(glyph(entry.get().category()).append(Component.literal(" "))
                    .append(Component.translatable(entry.get().labelKey())));
        }
        MutableComponent marker = Component.translatable("gui.mcaconversations.signal.new")
                .withStyle(ChatFormatting.BOLD);
        return Optional.of(glyph(entry.get().category()).append(Component.literal(" "))
                .append(Component.translatable("gui.mcaconversations.signal.row", marker,
                        Component.translatable(entry.get().labelKey()))));
    }
}
