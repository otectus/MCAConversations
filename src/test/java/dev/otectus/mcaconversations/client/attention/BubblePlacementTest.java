package dev.otectus.mcaconversations.client.attention;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Geometric contracts for {@link BubblePlacement}: overhead detection under low ceilings/overhangs,
 * cleanest side selection, tall-bubble vertical clamping, doorway forward fallback, wall-occlusion
 * preservation, and anti-flicker hysteresis.
 */
class BubblePlacementTest {

    // Camera stands at (0, 1.62, 4.0) looking north (-Z) at villager at (0, 0, 0):
    // screen-right = +X, screen-up = +Y.
    private static final Vec3 CAMERA = new Vec3(0.0D, 1.62D, 4.0D);
    private static final Vec3 BASE = new Vec3(0.0D, 0.0D, 0.0D);
    private static final Vec3 RIGHT = new Vec3(1.0D, 0.0D, 0.0D);
    private static final Vec3 UP = new Vec3(0.0D, 1.0D, 0.0D);
    private static final double ENTITY_H = 1.95D;
    private static final double ENTITY_W = 0.60D;
    private static final double LIFT = 2.50D;
    private static final float SPOKEN_UNIT = AttentionRenderer.PIXEL * AttentionRenderer.TEXT_SCALE;

    @AfterEach
    void reset() {
        BubblePlacement.forget();
    }

    @Test
    void openSkyKeepsOverheadAnchor() {
        UUID actor = UUID.randomUUID();
        BoxWorld world = new BoxWorld(List.of());
        BubblePlacement.Resolved res = resolveSpoken(actor, 100, 3, 10L, true, world);

        assertEquals(BubblePlacement.Side.TOP, res.side());
        assertEquals(BASE.y + LIFT, res.anchor().y, 1.0E-6D);
        assertEquals(0.0F, res.shiftDownPx(), 1.0E-6F);
    }

    @Test
    void lowOverhangMovesBubbleToSideAndClampsTallBubbleBelowCeiling() {
        UUID actor = UUID.randomUUID();
        // Solid roof overhang right above villager head at y in [2.0, 3.0], open air below to left and right.
        BoxWorld overhang = new BoxWorld(List.of(new Box(-4.0D, 2.0D, -2.0D, 4.0D, 3.0D, 2.0D)));

        // Tall 7-row spoken bubble (~1.14 blocks tall) must shift down cleanly beneath y = 2.0.
        BubblePlacement.Resolved res = resolveSpoken(actor, 130, 7, 10L, true, overhang);

        assertEquals(BubblePlacement.Side.SIDE_RIGHT, res.side());
        assertTrue(res.anchor().x > ENTITY_W * 0.5D, "side-right anchor sits outside villager width");
        assertTrue(res.anchor().y < 2.0D, "tail anchor sits below the overhang");
        assertTrue(res.shiftDownPx() > 0.0F, "tall bubble shifts down to clear the 2-block ceiling");

        float innerH = (7 * 9 - 1) + 2 * AttentionRenderer.PAD_Y;
        float outerH = innerH + 2.0F;
        double topY = res.anchor().y + (outerH * 0.5F - res.shiftDownPx()) * SPOKEN_UNIT;
        double bottomY = res.anchor().y - (outerH * 0.5F + res.shiftDownPx()) * SPOKEN_UNIT;
        assertTrue(topY < 2.0D, "bubble top (" + topY + ") must stay below the 2.0 overhang");
        assertTrue(bottomY > 0.0D, "bubble bottom (" + bottomY + ") must stay above the floor");
    }

    @Test
    void rightWallWithLowCeilingChoosesOpenLeftSide() {
        UUID actor = UUID.randomUUID();
        BoxWorld roomCorner = new BoxWorld(List.of(
                new Box(-4.0D, 2.0D, -2.0D, 4.0D, 3.0D, 2.0D), // low ceiling
                new Box(0.6D, 0.0D, -2.0D, 2.0D, 3.0D, 2.0D)   // wall immediately on screen-right
        ));

        BubblePlacement.Resolved res = resolveSpoken(actor, 110, 3, 10L, true, roomCorner);

        assertEquals(BubblePlacement.Side.SIDE_LEFT, res.side());
        assertTrue(res.anchor().x < -ENTITY_W * 0.5D, "side-left anchor sits on villager's left");
    }

    @Test
    void villagerBehindOpaqueWallNeverPeeksOut() {
        UUID actor = UUID.randomUUID();
        // Solid wall between camera (z = 4) and villager (z = 0) completely hiding the villager.
        BoxWorld walled = new BoxWorld(List.of(new Box(-4.0D, 0.0D, 1.5D, 4.0D, 4.0D, 2.5D)));

        BubblePlacement.Resolved res = resolveSpoken(actor, 100, 2, 10L, true, walled);

        assertEquals(BubblePlacement.Side.TOP, res.side(),
                "hidden villager must keep TOP so normal depth testing hides the bubble behind the wall");
    }

    @Test
    void crampedDoorwayUsesForwardNudgedSideWhenWallsBlockBothSides() {
        UUID actor = UUID.randomUUID();
        // 1-block-wide doorway at x in [-0.5, 0.5], z in [-0.5, 0.5] with lintel at y >= 2.0.
        BoxWorld doorway = new BoxWorld(List.of(
                new Box(-3.0D, 2.0D, -0.5D, 3.0D, 4.0D, 0.5D),  // lintel above doorway
                new Box(-3.0D, 0.0D, -0.5D, -0.5D, 2.0D, 0.5D), // left jamb wall
                new Box(0.5D, 0.0D, -0.5D, 3.0D, 2.0D, 0.5D)    // right jamb wall
        ));

        BubblePlacement.Resolved res = resolveSpoken(actor, 90, 2, 10L, true, doorway);

        assertNotEquals(BubblePlacement.Side.TOP, res.side());
        assertTrue(res.anchor().z > 0.5D,
                "cramped doorway should nudge bubble slightly toward camera into open air (z=" + res.anchor().z + ")");
    }

    @Test
    void hysteresisHoldsClearSideBrieflyAndPreservesActiveSideOnTies() {
        UUID actor = UUID.randomUUID();
        BoxWorld ceilingAndRightWall = new BoxWorld(List.of(
                new Box(-4.0D, 2.0D, -2.0D, 4.0D, 3.0D, 2.0D),
                new Box(0.6D, 0.0D, -2.0D, 2.0D, 3.0D, 2.0D)
        ));
        BoxWorld ceilingOnly = new BoxWorld(List.of(
                new Box(-4.0D, 2.0D, -2.0D, 4.0D, 3.0D, 2.0D)
        ));
        BoxWorld openSky = new BoxWorld(List.of());

        // Forced to SIDE_LEFT because ceiling + right wall block TOP and SIDE_RIGHT.
        assertEquals(BubblePlacement.Side.SIDE_LEFT,
                resolveSpoken(actor, 90, 2, 100L, true, ceilingAndRightWall).side());

        // Right wall clears while still under ceiling: both sides now tie, so SIDE_LEFT is kept stably.
        assertEquals(BubblePlacement.Side.SIDE_LEFT,
                resolveSpoken(actor, 90, 2, 101L, true, ceilingOnly).side());

        // Villager steps into open sky: TOP is clear, but SIDE_LEFT holds briefly to prevent edge flicker.
        assertEquals(BubblePlacement.Side.SIDE_LEFT,
                resolveSpoken(actor, 90, 2, 102L, true, openSky).side());
        assertEquals(BubblePlacement.Side.SIDE_LEFT,
                resolveSpoken(actor, 90, 2, 102L + BubblePlacement.RETURN_TO_TOP_TICKS - 1L, true, openSky).side());

        // Once TOP stays continuously clear for RETURN_TO_TOP_TICKS, return cleanly to TOP.
        assertEquals(BubblePlacement.Side.TOP,
                resolveSpoken(actor, 90, 2, 102L + BubblePlacement.RETURN_TO_TOP_TICKS, true, openSky).side());
    }

    @Test
    void disabledOptionAlwaysStaysOverhead() {
        UUID actor = UUID.randomUUID();
        BoxWorld overhang = new BoxWorld(List.of(new Box(-4.0D, 2.0D, -2.0D, 4.0D, 3.0D, 2.0D)));

        BubblePlacement.Resolved res = resolveSpoken(actor, 100, 3, 10L, false, overhang);

        assertEquals(BubblePlacement.Side.TOP, res.side());
        assertEquals(BASE.y + LIFT, res.anchor().y, 1.0E-6D);
    }

    private static BubblePlacement.Resolved resolveSpoken(
            UUID actor, int textW, int rows, long tick, boolean avoidCeiling, BubblePlacement.SpaceProbe probe) {
        int textH = Math.max(1, rows * 9 - 1);
        float innerW = textW + 2 * AttentionRenderer.PAD_X;
        float innerH = textH + 2 * AttentionRenderer.PAD_Y;
        return BubblePlacement.resolve(
                actor, BASE, ENTITY_H, ENTITY_W, LIFT, SPOKEN_UNIT,
                innerW + 2.0F, innerH + AttentionRenderer.TAIL + 1.0F,
                innerW + AttentionRenderer.TAIL + 1.0F, innerH + 2.0F, innerH,
                CAMERA, RIGHT, UP, RIGHT, tick, avoidCeiling, probe);
    }

    private record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        boolean intersectsSegment(Vec3 from, Vec3 to) {
            double dx = to.x - from.x;
            double dy = to.y - from.y;
            double dz = to.z - from.z;
            double tMin = 0.0D;
            double tMax = 1.0D;

            double[] mins = {minX, minY, minZ};
            double[] maxs = {maxX, maxY, maxZ};
            double[] orig = {from.x, from.y, from.z};
            double[] dir = {dx, dy, dz};
            for (int axis = 0; axis < 3; axis++) {
                if (Math.abs(dir[axis]) < 1.0E-9D) {
                    if (orig[axis] < mins[axis] || orig[axis] > maxs[axis]) {
                        return false;
                    }
                } else {
                    double inv = 1.0D / dir[axis];
                    double t1 = (mins[axis] - orig[axis]) * inv;
                    double t2 = (maxs[axis] - orig[axis]) * inv;
                    if (t1 > t2) {
                        double tmp = t1;
                        t1 = t2;
                        t2 = tmp;
                    }
                    tMin = Math.max(tMin, t1);
                    tMax = Math.min(tMax, t2);
                    if (tMin > tMax) {
                        return false;
                    }
                }
            }
            return true;
        }
    }

    private record BoxWorld(List<Box> boxes) implements BubblePlacement.SpaceProbe {
        @Override
        public boolean isClear(Vec3 from, Vec3 to) {
            for (Box box : boxes) {
                if (box.intersectsSegment(from, to)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public double ceilingY(double x, double startY, double z, double maxY) {
            double lowest = maxY;
            for (Box box : boxes) {
                if (x >= box.minX && x <= box.maxX && z >= box.minZ && z <= box.maxZ
                        && box.maxY >= startY && box.minY <= lowest) {
                    lowest = Math.min(lowest, Math.max(startY, box.minY));
                }
            }
            return lowest;
        }
    }
}
