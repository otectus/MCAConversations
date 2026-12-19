package dev.otectus.mcaconversations;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/** Apply the bitmap font only to the symbol, preserving the text for narration and copying. */
public final class UiSymbols {
    private static final ResourceLocation FONT = ResourceLocation.tryBuild(McaConversations.MOD_ID, "controls");

    private UiSymbols() {
    }

    public static MutableComponent glyph(String symbol) {
        return Component.literal(symbol).withStyle(style -> style.withFont(FONT).withItalic(false));
    }
}
