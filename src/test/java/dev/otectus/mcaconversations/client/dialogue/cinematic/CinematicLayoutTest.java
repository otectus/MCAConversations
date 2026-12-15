package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout.Rect;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicLayoutTest {

    @Test
    void standardAndUltrawideResolutionsKeepAllRegionsInsideBoundsWithoutOverlap() {
        int[][] sizes = {
                {427, 240},
                {640, 360},
                {854, 480},
                {1280, 720},
                {1920, 1080},
                {2560, 1080}
        };
        double[] scales = {0.75D, 1.0D, 1.5D};

        for (int[] size : sizes) {
            for (double scale : scales) {
                for (boolean portrait : new boolean[]{true, false}) {
                    for (boolean hints : new boolean[]{true, false}) {
                        for (boolean crumb : new boolean[]{true, false}) {
                            CinematicLayout.Layout l = CinematicLayout.compute(
                                    size[0], size[1], 9, scale, hints, portrait, crumb, 72, 12, 4);

                            assertWithin(size[0], size[1], l.dialogueBox(), "dialogueBox");
                            assertWithin(size[0], size[1], l.lowerPanel(), "lowerPanel");
                            assertFalse(overlaps(l.dialogueBox(), l.lowerPanel()),
                                    "dialogueBox must not overlap lowerPanel at " + size[0] + "x" + size[1] + " scale=" + scale);

                            Rect tail = l.speechTail();
                            assertWithin(size[0], size[1], tail, "speechTail");
                            assertEquals(24, tail.width());
                            assertEquals(18, tail.height());
                            assertEquals(l.dialogueBox().y() + l.dialogueBox().height() - 6, tail.y());
                            assertTrue(tail.x() >= l.dialogueBox().x() + 8);
                            assertFalse(overlaps(tail, l.lowerPanel()));

                            if (portrait) {
                                assertNotNull(l.portraitFrame());
                                assertTrue(l.dialogueBody().y() >= l.nameplate().y() + l.nameplate().height(),
                                        "dialogue body must start below nameplate");
                            } else {
                                assertNull(l.portraitFrame());
                            }

                            assertEquals(4, l.utilityButtons().size());
                            for (int i = 0; i < l.utilityButtons().size(); i++) {
                                Rect b = l.utilityButtons().get(i);
                                assertWithin(size[0], size[1], b, "utilityButton");
                                assertFalse(overlaps(l.nameplate(), b),
                                        "nameplate must not collide with utility button " + i);
                            }

                            assertTrue(l.optionsViewport().x() > l.dividerX(),
                                    "optionsViewport must sit right of divider");
                            assertTrue(l.categoryPane().x() + l.categoryPane().width() < l.dividerX(),
                                    "categoryPane must sit left of divider");

                            if (crumb) {
                                assertNotNull(l.optionsHeader());
                                assertTrue(l.optionsViewport().y() >= l.optionsHeader().y() + l.optionsHeader().height());
                            } else {
                                assertNull(l.optionsHeader());
                            }

                            if (hints) {
                                assertNotNull(l.hintsBar());
                                assertWithin(size[0], size[1], l.hintsBar(), "hintsBar");
                                assertFalse(overlaps(l.lowerPanel(), l.hintsBar()),
                                        "hintsBar must sit cleanly below lowerPanel");
                            } else {
                                assertNull(l.hintsBar());
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void narrowViewportsCollapseSidebarIntoCompactIconStripAndClampUtilities() {
        CinematicLayout.Layout l = CinematicLayout.compute(
                320, 200, 9, 1.0D, true, true, false, 60, 3, 6);
        assertTrue(l.compactCategories());
        assertTrue(l.categoryPane().width() <= 36);
        assertTrue(l.optionsViewport().width() >= 48);
        assertEquals(6, l.utilityButtons().size());
    }

    private static void assertWithin(int w, int h, Rect r, String label) {
        assertTrue(r.width() > 0 && r.height() > 0, label + " must have positive size");
        assertTrue(r.x() >= 0 && r.y() >= 0 && r.x() + r.width() <= w && r.y() + r.height() <= h,
                label + " out of bounds " + r + " in " + w + "x" + h);
    }

    private static boolean overlaps(Rect a, Rect b) {
        return a.x() < b.x() + b.width()
                && a.x() + a.width() > b.x()
                && a.y() < b.y() + b.height()
                && a.y() + a.height() > b.y();
    }
}
