package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Declares an optional contextual utility icon button in the upper-right dialogue header.
 */
public record CinematicHeaderActionSpec(
        ResourceLocation id,
        Component tooltip,
        ResourceLocation iconTexture,
        int iconU,
        int iconV,
        int textureWidth,
        int textureHeight,
        boolean hasBadge,
        int sortOrder) {

    public CinematicHeaderActionSpec {
        Objects.requireNonNull(id, "id");
        tooltip = tooltip == null ? Component.empty() : tooltip;
        textureWidth = Math.max(1, textureWidth);
        textureHeight = Math.max(1, textureHeight);
    }

    /** Convenience factory for a standalone 16x16 icon texture. */
    public static CinematicHeaderActionSpec simple(
            ResourceLocation id,
            Component tooltip,
            ResourceLocation iconTexture,
            boolean hasBadge,
            int sortOrder) {
        return new CinematicHeaderActionSpec(id, tooltip, iconTexture, 0, 0, 16, 16, hasBadge, sortOrder);
    }
}
