package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Declares an extensible category tab in the CINEMATIC dialogue sidebar.
 */
public record CinematicCategorySpec(
        ResourceLocation id,
        String titleTranslationKey,
        ResourceLocation iconTexture,
        int iconU,
        int iconV,
        int iconWidth,
        int iconHeight,
        int textureWidth,
        int textureHeight,
        int sortOrder,
        boolean hideWhenEmpty,
        boolean hasBadge) {

    public CinematicCategorySpec {
        Objects.requireNonNull(id, "id");
        titleTranslationKey = titleTranslationKey == null ? "" : titleTranslationKey;
        iconWidth = Math.max(1, iconWidth);
        iconHeight = Math.max(1, iconHeight);
        textureWidth = Math.max(1, textureWidth);
        textureHeight = Math.max(1, textureHeight);
    }

    public CinematicCategorySpec(
            ResourceLocation id,
            String titleTranslationKey,
            ResourceLocation iconTexture,
            int iconU,
            int iconV,
            int iconWidth,
            int iconHeight,
            int textureWidth,
            int textureHeight,
            int sortOrder,
            boolean hideWhenEmpty) {
        this(id, titleTranslationKey, iconTexture, iconU, iconV, iconWidth, iconHeight,
                textureWidth, textureHeight, sortOrder, hideWhenEmpty, false);
    }

    /** Convenience factory for a standalone 16x16 icon texture. */
    public static CinematicCategorySpec simple(
            ResourceLocation id,
            String titleTranslationKey,
            ResourceLocation iconTexture,
            int sortOrder,
            boolean hideWhenEmpty) {
        return new CinematicCategorySpec(id, titleTranslationKey, iconTexture, 0, 0, 16, 16, 16, 16, sortOrder, hideWhenEmpty, false);
    }
}
