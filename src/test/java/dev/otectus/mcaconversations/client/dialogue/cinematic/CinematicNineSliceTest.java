package dev.otectus.mcaconversations.client.dialogue.cinematic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicNineSliceTest {

    @Test
    void largeBoxesEmitAllNineNonOverlappingPatchesCoveringExactArea() {
        List<CinematicNineSlice.Patch> patches = CinematicNineSlice.computePatches(
                0, 0, 48, 48, 12, 20, 30, 180, 96);
        assertEquals(9, patches.size());
        assertExactCoverage(patches, 20, 30, 180, 96);

        // Corners stay unscaled 12x12
        for (int i = 0; i < 4; i++) {
            assertEquals(12, patches.get(i).width());
            assertEquals(12, patches.get(i).height());
        }
    }

    @Test
    void smallBoxesClampCornersWithoutNegativeSizesOrOverlaps() {
        List<CinematicNineSlice.Patch> exact = CinematicNineSlice.computePatches(
                0, 0, 36, 24, 8, 10, 10, 16, 16);
        assertEquals(4, exact.size());
        assertExactCoverage(exact, 10, 10, 16, 16);

        List<CinematicNineSlice.Patch> tiny = CinematicNineSlice.computePatches(
                0, 0, 32, 20, 6, 4, 8, 9, 7);
        assertFalse(tiny.isEmpty());
        assertExactCoverage(tiny, 4, 8, 9, 7);
    }

    @Test
    void zeroSizedBoxesEmitNothing() {
        assertTrue(CinematicNineSlice.computePatches(0, 0, 48, 48, 12, 0, 0, 0, 20).isEmpty());
        assertTrue(CinematicNineSlice.computePatches(0, 0, 48, 48, 12, 0, 0, 20, -4).isEmpty());
    }

    @Test
    void horizontalThreeSliceCoversNormalNarrowExactAndZeroWidthsWithoutOverlaps() {
        List<CinematicNineSlice.Patch> normal = CinematicNineSlice.computeHorizontalThreeSlice(
                0, 18, 24, 6, 3, 10, 20, 80);
        assertEquals(3, normal.size());
        assertExactCoverage(normal, 10, 20, 80, 6);
        assertAllPositiveSourceSizes(normal);

        List<CinematicNineSlice.Patch> exactCaps = CinematicNineSlice.computeHorizontalThreeSlice(
                0, 18, 24, 6, 3, 5, 7, 6);
        assertEquals(2, exactCaps.size());
        assertExactCoverage(exactCaps, 5, 7, 6, 6);
        assertAllPositiveSourceSizes(exactCaps);

        List<CinematicNineSlice.Patch> narrow = CinematicNineSlice.computeHorizontalThreeSlice(
                28, 18, 24, 4, 2, 12, 14, 4);
        assertEquals(2, narrow.size());
        assertExactCoverage(narrow, 12, 14, 4, 4);
        assertAllPositiveSourceSizes(narrow);

        assertTrue(CinematicNineSlice.computeHorizontalThreeSlice(
                0, 18, 24, 6, 3, 0, 0, 0).isEmpty());
    }

    private static void assertAllPositiveSourceSizes(List<CinematicNineSlice.Patch> patches) {
        for (CinematicNineSlice.Patch p : patches) {
            assertTrue(p.uWidth() > 0 && p.vHeight() > 0, "source rect must be positive: " + p);
        }
    }

    private static void assertExactCoverage(
            List<CinematicNineSlice.Patch> patches, int x, int y, int width, int height) {
        int areaSum = 0;
        for (int i = 0; i < patches.size(); i++) {
            CinematicNineSlice.Patch a = patches.get(i);
            assertTrue(a.width() > 0 && a.height() > 0);
            assertTrue(a.x() >= x && a.y() >= y
                    && a.x() + a.width() <= x + width
                    && a.y() + a.height() <= y + height);
            areaSum += a.width() * a.height();
            for (int j = i + 1; j < patches.size(); j++) {
                CinematicNineSlice.Patch b = patches.get(j);
                boolean overlaps = a.x() < b.x() + b.width()
                        && a.x() + a.width() > b.x()
                        && a.y() < b.y() + b.height()
                        && a.y() + a.height() > b.y();
                assertFalse(overlaps, "patches overlap: " + a + " and " + b);
            }
        }
        assertEquals(width * height, areaSum);
    }
}
