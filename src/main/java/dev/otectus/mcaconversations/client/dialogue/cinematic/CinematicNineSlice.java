package dev.otectus.mcaconversations.client.dialogue.cinematic;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-geometry + alpha-safe nine-slice, three-slice, and sprite blitting helpers for CINEMATIC UI.
 *
 * <p>Always restores {@code GuiGraphics.setColor(1, 1, 1, 1)} and disables blend in a {@code finally}
 * block so live entity portraits and sibling screens never inherit translucent tint state.
 */
public final class CinematicNineSlice {

    /** One pixel-aligned blit region. */
    public record Patch(int x, int y, int width, int height,
                        int u, int v, int uWidth, int vHeight) {
    }

    private CinematicNineSlice() {
    }

    /**
     * Computes exact non-overlapping patches covering {@code (x, y, width, height)} from source
     * rectangle {@code (u0, v0, srcWidth, srcHeight)} with unscaled {@code corner} borders.
     */
    public static List<Patch> computePatches(
            int u0, int v0, int srcWidth, int srcHeight, int corner,
            int x, int y, int width, int height) {
        List<Patch> patches = new ArrayList<>(9);
        if (width <= 0 || height <= 0 || srcWidth <= 0 || srcHeight <= 0) {
            return patches;
        }
        int safeCorner = Math.max(0, Math.min(corner, Math.min(srcWidth, srcHeight) / 2));
        int c = Math.min(safeCorner, Math.min(width, height) / 2);
        int srcMidW = Math.max(1, srcWidth - safeCorner * 2);
        int srcMidH = Math.max(1, srcHeight - safeCorner * 2);
        if (c <= 0) {
            patches.add(new Patch(x, y, width, height, u0 + safeCorner, v0 + safeCorner, srcMidW, srcMidH));
            return patches;
        }
        int midW = width - c * 2;
        int midH = height - c * 2;
        int right = x + width - c;
        int bottom = y + height - c;
        int farU = u0 + srcWidth - c;
        int farV = v0 + srcHeight - c;

        // 4 corners (unscaled up to clamped c)
        patches.add(new Patch(x, y, c, c, u0, v0, c, c));
        patches.add(new Patch(right, y, c, c, farU, v0, c, c));
        patches.add(new Patch(x, bottom, c, c, u0, farV, c, c));
        patches.add(new Patch(right, bottom, c, c, farU, farV, c, c));

        // Top & bottom edges
        if (midW > 0) {
            patches.add(new Patch(x + c, y, midW, c, u0 + safeCorner, v0, srcMidW, c));
            patches.add(new Patch(x + c, bottom, midW, c, u0 + safeCorner, farV, srcMidW, c));
        }
        // Left & right edges
        if (midH > 0) {
            patches.add(new Patch(x, y + c, c, midH, u0, v0 + safeCorner, c, srcMidH));
            patches.add(new Patch(right, y + c, c, midH, farU, v0 + safeCorner, c, srcMidH));
        }
        // Center fill
        if (midW > 0 && midH > 0) {
            patches.add(new Patch(x + c, y + c, midW, midH, u0 + safeCorner, v0 + safeCorner, srcMidW, srcMidH));
        }
        return patches;
    }

    public static void blitNineSlice(
            GuiGraphics graphics,
            ResourceLocation texture,
            int srcWidth, int srcHeight, int corner,
            int x, int y, int width, int height,
            float alpha) {
        blitNineSliceRegion(graphics, texture, 0, 0, srcWidth, srcHeight, corner,
                srcWidth, srcHeight, x, y, width, height, alpha);
    }

    public static void blitNineSliceRegion(
            GuiGraphics graphics,
            ResourceLocation texture,
            int u0, int v0, int srcWidth, int srcHeight, int corner,
            int textureWidth, int textureHeight,
            int x, int y, int width, int height,
            float alpha) {
        if (texture == null || width <= 0 || height <= 0 || alpha <= 0.005F) {
            return;
        }
        List<Patch> patches = computePatches(u0, v0, srcWidth, srcHeight, corner, x, y, width, height);
        if (patches.isEmpty()) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1.0F, 1.0F, 1.0F, Math.max(0.0F, Math.min(1.0F, alpha)));
            for (int i = 0; i < patches.size(); i++) {
                Patch p = patches.get(i);
                graphics.blit(texture, p.x(), p.y(), p.width(), p.height(),
                        (float) p.u(), (float) p.v(), p.uWidth(), p.vHeight(),
                        textureWidth, textureHeight);
            }
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    public static void blitThreeSliceVertical(
            GuiGraphics graphics,
            ResourceLocation texture,
            int u0, int v0, int width, int srcHeight, int capHeight,
            int textureWidth, int textureHeight,
            int x, int y, int targetHeight,
            float alpha) {
        if (texture == null || targetHeight <= 0 || alpha <= 0.005F) {
            return;
        }
        int cap = Math.min(capHeight, targetHeight / 2);
        int midH = targetHeight - cap * 2;
        int srcMidH = Math.max(1, srcHeight - capHeight * 2);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1.0F, 1.0F, 1.0F, Math.max(0.0F, Math.min(1.0F, alpha)));
            if (cap > 0) {
                graphics.blit(texture, x, y, width, cap, (float) u0, (float) v0, width, cap, textureWidth, textureHeight);
                graphics.blit(texture, x, y + targetHeight - cap, width, cap,
                        (float) u0, (float) (v0 + srcHeight - cap), width, cap, textureWidth, textureHeight);
            }
            if (midH > 0) {
                graphics.blit(texture, x, y + cap, width, midH,
                        (float) u0, (float) (v0 + capHeight), width, srcMidH, textureWidth, textureHeight);
            }
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    public static void blitSprite(
            GuiGraphics graphics,
            ResourceLocation texture,
            int x, int y, int drawWidth, int drawHeight,
            int u, int v, int srcWidth, int srcHeight,
            int textureWidth, int textureHeight,
            float alpha) {
        if (texture == null || drawWidth <= 0 || drawHeight <= 0 || alpha <= 0.005F) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1.0F, 1.0F, 1.0F, Math.max(0.0F, Math.min(1.0F, alpha)));
            graphics.blit(texture, x, y, drawWidth, drawHeight,
                    (float) u, (float) v, srcWidth, srcHeight, textureWidth, textureHeight);
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }
}
