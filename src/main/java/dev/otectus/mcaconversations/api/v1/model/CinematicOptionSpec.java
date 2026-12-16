package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Declares an extensible interaction or dialogue option row inside a CINEMATIC category.
 */
public record CinematicOptionSpec(
        ResourceLocation id,
        ResourceLocation categoryId,
        Component label,
        Component subtitle,
        Component disabledReason,
        ResourceLocation iconTexture,
        int iconU,
        int iconV,
        int iconWidth,
        int iconHeight,
        int textureWidth,
        int textureHeight,
        boolean enabled,
        boolean newlyUnlocked,
        boolean highlighted,
        int sortOrder,
        String badgeText) {

    public CinematicOptionSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(categoryId, "categoryId");
        label = label == null ? Component.empty() : label;
        iconWidth = iconWidth <= 0 ? 16 : iconWidth;
        iconHeight = iconHeight <= 0 ? 16 : iconHeight;
        textureWidth = Math.max(1, textureWidth);
        textureHeight = Math.max(1, textureHeight);
        badgeText = badgeText == null ? "" : badgeText;
    }

    /** Backward-compatible constructor defaulting source icon size to 16x16. */
    public CinematicOptionSpec(
            ResourceLocation id,
            ResourceLocation categoryId,
            Component label,
            Component subtitle,
            Component disabledReason,
            ResourceLocation iconTexture,
            int iconU,
            int iconV,
            int textureWidth,
            int textureHeight,
            boolean enabled,
            boolean newlyUnlocked,
            boolean highlighted,
            int sortOrder,
            String badgeText) {
        this(id, categoryId, label, subtitle, disabledReason, iconTexture,
                iconU, iconV, 16, 16, textureWidth, textureHeight,
                enabled, newlyUnlocked, highlighted, sortOrder, badgeText);
    }

    /** Convenience factory for a standalone 16x16 icon texture. */
    public static CinematicOptionSpec simple(
            ResourceLocation id,
            ResourceLocation categoryId,
            Component label,
            ResourceLocation iconTexture,
            boolean enabled,
            int sortOrder) {
        return new CinematicOptionSpec(id, categoryId, label, null, null, iconTexture,
                0, 0, 16, 16, 16, 16, enabled, false, false, sortOrder, "");
    }
}
