package dev.otectus.mcaconversations.client.attention;

import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves where a villager's world-space bubble (spoken line or attention icon) should anchor so
 * low ceilings, roof overhangs, awnings, and doorway lintels do not hide it.
 *
 * <p>Preserves ordinary depth testing and wall occlusion: if the villager's own head and torso are
 * hidden behind an opaque wall, the bubble stays at {@link Side#TOP} and never peeks out around
 * cover. Only when the villager is visible to the camera and the overhead bubble is obstructed does
 * it shift to the clearest open side ({@link Side#SIDE_RIGHT} or {@link Side#SIDE_LEFT}), with a
 * bounded doorway fallback and short hysteresis to prevent flickering near block edges.
 */
final class BubblePlacement {

    enum Side {
        TOP,
        SIDE_RIGHT,
        SIDE_LEFT
    }

    /** Resolved world-space anchor, orientation, and downward local-pixel shift for tall side bubbles. */
    record Resolved(Side side, Vec3 anchor, float shiftDownPx) {
    }

    /** Geometry-only world probe so placement logic is testable without a live Minecraft level. */
    interface SpaceProbe {
        /** True when the segment from {@code from} to {@code to} hits no visually-occluding block. */
        boolean isClear(Vec3 from, Vec3 to);

        /**
         * Lowest visually-occluding ceiling Y in {@code [startY, maxY]} directly above {@code (x, z)},
         * or {@code maxY} when completely unobstructed.
         */
        double ceilingY(double x, double startY, double z, double maxY);
    }

    private record Memory(Side side, long topClearSinceTick) {
    }

    private record Candidate(Side side, Vec3 anchor, float shiftDownPx, int clearSamples, boolean forwardNudged) {
    }

    /** Total sample points tested per bubble rectangle (center + top/bottom + 4 inset corners). */
    static final int SAMPLE_COUNT = 7;
    /** Extra depth past each bubble sample away from the camera to catch flush/background-offset clipping. */
    static final double DEPTH_MARGIN = 0.05D;
    /** Horizontal gap between the villager's bounding edge and the side-tail tip. */
    static final double SIDE_MARGIN = 0.18D;
    /** Minimum horizontal camera distance before the cramped-doorway forward nudge is eligible. */
    static final double MIN_FORWARD_CAMERA_DIST = 1.5D;
    /** Maximum forward nudge toward the camera when both pure sides are boxed in by a narrow doorway. */
    static final double MAX_FORWARD_NUDGE = 0.55D;
    /** Continuous clear ticks required before returning from a clear side back to {@link Side#TOP}. */
    static final long RETURN_TO_TOP_TICKS = 6L;
    private static final double CEILING_MARGIN = 0.08D;
    private static final double FLOOR_MARGIN = 0.12D;

    private static final Map<UUID, Memory> MEMORY = new HashMap<>();

    private BubblePlacement() {
    }

    /**
     * Computes the world-space anchor and side orientation for one bubble.
     *
     * @param avoidCeiling when false, skips occlusion probing and always returns {@link Side#TOP}
     */
    static Resolved resolve(
            UUID actor,
            Vec3 entityBase,
            double entityHeight,
            double entityWidth,
            double topLift,
            float unit,
            float topOuterW,
            float topOuterH,
            float sideOuterW,
            float sideOuterH,
            float sideInnerH,
            Vec3 cameraPosition,
            Vec3 right,
            Vec3 up,
            Vec3 horizRight,
            long nowTick,
            boolean avoidCeiling,
            SpaceProbe probe) {
        Vec3 topAnchor = entityBase.add(0.0D, topLift, 0.0D);
        if (!avoidCeiling || probe == null || unit <= 0.0F) {
            MEMORY.remove(actor);
            return new Resolved(Side.TOP, topAnchor, 0.0F);
        }

        int topScore = scoreRect(
                topAnchor,
                -topOuterW * 0.5F, topOuterW * 0.5F,
                -topOuterH, 0.0F,
                unit, cameraPosition, right, up, probe);

        Memory previous = actor == null ? null : MEMORY.get(actor);
        Vec3 headPos = entityBase.add(0.0D, headSampleHeight(entityHeight), 0.0D);

        if (topScore == SAMPLE_COUNT) {
            if (previous != null && previous.side() != Side.TOP) {
                Candidate held = evaluateSide(
                        previous.side(), entityBase, entityHeight, entityWidth, headPos,
                        sideOuterW, sideOuterH, sideInnerH, unit, cameraPosition, right, up, horizRight,
                        Vec3.ZERO, false, probe);
                if (held != null && held.clearSamples() == SAMPLE_COUNT) {
                    long since = previous.topClearSinceTick() >= 0L ? previous.topClearSinceTick() : nowTick;
                    if (nowTick - since < RETURN_TO_TOP_TICKS) {
                        remember(actor, new Memory(previous.side(), since));
                        return new Resolved(held.side(), held.anchor(), held.shiftDownPx());
                    }
                }
            }
            remember(actor, new Memory(Side.TOP, -1L));
            return new Resolved(Side.TOP, topAnchor, 0.0F);
        }

        // Overhead bubble is obscured; only relocate if the villager themselves is visible to the viewer.
        Vec3 chestPos = entityBase.add(0.0D, entityHeight * 0.55D, 0.0D);
        if (!probe.isClear(cameraPosition, headPos) && !probe.isClear(cameraPosition, chestPos)) {
            remember(actor, new Memory(Side.TOP, -1L));
            return new Resolved(Side.TOP, topAnchor, 0.0F);
        }

        Candidate rightCand = evaluateSide(
                Side.SIDE_RIGHT, entityBase, entityHeight, entityWidth, headPos,
                sideOuterW, sideOuterH, sideInnerH, unit, cameraPosition, right, up, horizRight,
                Vec3.ZERO, false, probe);
        Candidate leftCand = evaluateSide(
                Side.SIDE_LEFT, entityBase, entityHeight, entityWidth, headPos,
                sideOuterW, sideOuterH, sideInnerH, unit, cameraPosition, right, up, horizRight,
                Vec3.ZERO, false, probe);

        Side preferredSide = previous != null && previous.side() != Side.TOP ? previous.side() : Side.SIDE_RIGHT;
        Candidate bestSide = pickBetterSide(rightCand, leftCand, preferredSide);

        // Cramped doorway / booth fallback: when both pure sides clip adjacent walls, test a modest step
        // forward toward the camera (only if the path from the villager's head to that anchor is open air).
        if (bestSide == null || bestSide.clearSamples() < SAMPLE_COUNT) {
            Vec3 toCamHoriz = new Vec3(cameraPosition.x - entityBase.x, 0.0D, cameraPosition.z - entityBase.z);
            double horizDist = toCamHoriz.length();
            if (horizDist >= MIN_FORWARD_CAMERA_DIST) {
                double forwardStep = Math.min(MAX_FORWARD_NUDGE, horizDist * 0.25D);
                Vec3 forwardNudge = toCamHoriz.scale(forwardStep / horizDist);
                Candidate rightFwd = evaluateSide(
                        Side.SIDE_RIGHT, entityBase, entityHeight, entityWidth, headPos,
                        sideOuterW, sideOuterH, sideInnerH, unit, cameraPosition, right, up, horizRight,
                        forwardNudge, true, probe);
                Candidate leftFwd = evaluateSide(
                        Side.SIDE_LEFT, entityBase, entityHeight, entityWidth, headPos,
                        sideOuterW, sideOuterH, sideInnerH, unit, cameraPosition, right, up, horizRight,
                        forwardNudge, true, probe);
                Candidate bestFwd = pickBetterSide(rightFwd, leftFwd, preferredSide);
                if (bestFwd != null && (bestSide == null || bestFwd.clearSamples() > bestSide.clearSamples())) {
                    bestSide = bestFwd;
                }
            }
        }

        if (bestSide != null && bestSide.clearSamples() > topScore) {
            remember(actor, new Memory(bestSide.side(), -1L));
            return new Resolved(bestSide.side(), bestSide.anchor(), bestSide.shiftDownPx());
        }

        remember(actor, new Memory(Side.TOP, -1L));
        return new Resolved(Side.TOP, topAnchor, 0.0F);
    }

    /** Clamps a downward local-pixel shift so the side tail at {@code y = 0} stays attached to the box edge. */
    static float clampSideShift(float shiftDownPx, float innerBoxHeightPx) {
        if (innerBoxHeightPx <= 6.0F) {
            return 0.0F;
        }
        float maxShift = Math.max(0.0F, innerBoxHeightPx * 0.5F - 3.0F);
        return Math.max(-maxShift, Math.min(maxShift, shiftDownPx));
    }

    private static Candidate evaluateSide(
            Side side,
            Vec3 entityBase,
            double entityHeight,
            double entityWidth,
            Vec3 headPos,
            float sideOuterW,
            float sideOuterH,
            float sideInnerH,
            float unit,
            Vec3 cameraPosition,
            Vec3 right,
            Vec3 up,
            Vec3 horizRight,
            Vec3 forwardNudge,
            boolean forwardNudged,
            SpaceProbe probe) {
        double dir = side == Side.SIDE_RIGHT ? 1.0D : -1.0D;
        double sideOffset = entityWidth * 0.5D + SIDE_MARGIN;
        double tailHeight = sideTailHeight(entityHeight);
        Vec3 anchor = entityBase
                .add(0.0D, tailHeight, 0.0D)
                .add(horizRight.scale(dir * sideOffset))
                .add(forwardNudge);

        // Anchor must be reachable from the villager's head through open space so bubbles never cross walls.
        if (!probe.isClear(headPos, anchor)) {
            return null;
        }

        double halfHWorld = sideOuterH * 0.5D * unit;
        double maxCheckY = anchor.y + halfHWorld + 0.5D;
        Vec3 midPoint = anchor.add(right.scale(dir * sideOuterW * 0.5D * unit));
        double ceilY = Math.min(
                probe.ceilingY(anchor.x, anchor.y, anchor.z, maxCheckY),
                probe.ceilingY(midPoint.x, anchor.y, midPoint.z, maxCheckY));

        float shiftDownPx = 0.0F;
        double maxTopY = ceilY - CEILING_MARGIN;
        if (anchor.y + halfHWorld > maxTopY) {
            double wantedDown = (anchor.y + halfHWorld) - maxTopY;
            double maxSafeDown = Math.max(0.0D, (anchor.y - halfHWorld) - (entityBase.y + FLOOR_MARGIN));
            double clampedDown = Math.min(wantedDown, maxSafeDown);
            shiftDownPx = clampSideShift((float) (clampedDown / unit), sideInnerH);
        }

        float xMin = side == Side.SIDE_RIGHT ? 0.0F : -sideOuterW;
        float xMax = side == Side.SIDE_RIGHT ? sideOuterW : 0.0F;
        float yMin = shiftDownPx - sideOuterH * 0.5F;
        float yMax = shiftDownPx + sideOuterH * 0.5F;
        int clear = scoreRect(anchor, xMin, xMax, yMin, yMax, unit, cameraPosition, right, up, probe);
        return new Candidate(side, anchor, shiftDownPx, clear, forwardNudged);
    }

    private static Candidate pickBetterSide(Candidate a, Candidate b, Side preferredSide) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        if (a.clearSamples() != b.clearSamples()) {
            return a.clearSamples() > b.clearSamples() ? a : b;
        }
        if (a.forwardNudged() != b.forwardNudged()) {
            return !a.forwardNudged() ? a : b;
        }
        if (a.side() == preferredSide) {
            return a;
        }
        if (b.side() == preferredSide) {
            return b;
        }
        return a.side() == Side.SIDE_RIGHT ? a : b;
    }

    private static int scoreRect(
            Vec3 anchor,
            float xMin,
            float xMax,
            float yMin,
            float yMax,
            float unit,
            Vec3 cameraPosition,
            Vec3 right,
            Vec3 up,
            SpaceProbe probe) {
        float cx = (xMin + xMax) * 0.5F;
        float cy = (yMin + yMax) * 0.5F;
        float hw = (xMax - xMin) * 0.5F;
        float hh = (yMax - yMin) * 0.5F;

        int clear = 0;
        if (sampleClear(anchor, cx, cy, unit, cameraPosition, right, up, probe)) clear++;
        if (sampleClear(anchor, cx, cy - 0.85F * hh, unit, cameraPosition, right, up, probe)) clear++;
        if (sampleClear(anchor, cx, cy + 0.85F * hh, unit, cameraPosition, right, up, probe)) clear++;
        if (sampleClear(anchor, cx - 0.82F * hw, cy - 0.82F * hh, unit, cameraPosition, right, up, probe)) clear++;
        if (sampleClear(anchor, cx + 0.82F * hw, cy - 0.82F * hh, unit, cameraPosition, right, up, probe)) clear++;
        if (sampleClear(anchor, cx - 0.82F * hw, cy + 0.82F * hh, unit, cameraPosition, right, up, probe)) clear++;
        if (sampleClear(anchor, cx + 0.82F * hw, cy + 0.82F * hh, unit, cameraPosition, right, up, probe)) clear++;
        return clear;
    }

    private static boolean sampleClear(
            Vec3 anchor,
            float localX,
            float localY,
            float unit,
            Vec3 cameraPosition,
            Vec3 right,
            Vec3 up,
            SpaceProbe probe) {
        // Local +X is screen-right (+right); local -Y is screen-up (+up).
        double wx = anchor.x + right.x * (localX * unit) + up.x * (-localY * unit);
        double wy = anchor.y + right.y * (localX * unit) + up.y * (-localY * unit);
        double wz = anchor.z + right.z * (localX * unit) + up.z * (-localY * unit);
        double dx = wx - cameraPosition.x;
        double dy = wy - cameraPosition.y;
        double dz = wz - cameraPosition.z;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        Vec3 target = len > 1.0E-4D
                ? new Vec3(wx + dx * (DEPTH_MARGIN / len), wy + dy * (DEPTH_MARGIN / len), wz + dz * (DEPTH_MARGIN / len))
                : new Vec3(wx, wy, wz);
        return probe.isClear(cameraPosition, target);
    }

    private static double headSampleHeight(double entityHeight) {
        return Math.max(0.40D, Math.min(entityHeight * 0.85D, entityHeight - 0.20D));
    }

    private static double sideTailHeight(double entityHeight) {
        return Math.max(0.45D, Math.min(entityHeight * 0.82D, entityHeight - 0.25D));
    }

    private static void remember(UUID actor, Memory memory) {
        if (actor != null) {
            MEMORY.put(actor, memory);
        }
    }

    static void retainOnly(Set<UUID> visibleActors) {
        if (visibleActors == null || visibleActors.isEmpty()) {
            MEMORY.clear();
        } else {
            MEMORY.keySet().retainAll(visibleActors);
        }
    }

    static void forget() {
        MEMORY.clear();
    }
}
