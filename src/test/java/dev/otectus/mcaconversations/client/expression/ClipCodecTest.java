package dev.otectus.mcaconversations.client.expression;

import dev.otectus.mcaconversations.expression.ExpressionBone;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The format test for the embedded anim-core (handoff §6.1, §12.1 "Animation data"): small asymmetric
 * clips with known answers, so a change in the vendored core's conventions fails here, not in a village.
 */
class ClipCodecTest {

    private static final float DEG = (float) (Math.PI / 180.0D);

    private static ClipCodec.Clip clip(String moves, String extra) {
        return ClipCodec.parse(new StringReader("{\"version\":3,\"name\":\"probe\",\"emote\":{\"beginTick\":4,"
                + "\"endTick\":12,\"stopTick\":17,\"isLoop\":false,\"returnTick\":0,\"degrees\":true,"
                + "\"easeBeforeKeyframe\":false" + extra + ",\"moves\":[" + moves + "]}}"));
    }

    private static float[] sample(ClipCodec.Clip clip, int ticks, ExpressionBone bone, float bx, float by, float bz) {
        ClipCodec.Playback playback = ClipCodec.play(clip, 0);
        for (int i = 0; i < ticks; i++) {
            playback.tick();
        }
        float[] out = new float[3];
        playback.rotation(bone, 0.0F, bx, by, bz, out);
        return out;
    }

    @Test
    void degreesBecomeRadiansAndAKeyedBoneHoldsItsValue() {
        ClipCodec.Clip clip = clip("{\"tick\":4,\"easing\":\"linear\",\"rightArm\":{\"pitch\":-90,\"yaw\":0,\"roll\":10}},"
                + "{\"tick\":12,\"easing\":\"linear\",\"rightArm\":{\"pitch\":-90,\"yaw\":0,\"roll\":10}}", "");
        float[] held = sample(clip, 8, ExpressionBone.RIGHT_ARM, 0.0F, 0.0F, 0.0F);
        assertEquals(-90.0F * DEG, held[0], 1.0E-4F);
        assertEquals(10.0F * DEG, held[2], 1.0E-4F);
        assertEquals(Set.of(ExpressionBone.RIGHT_ARM), clip.keyedBones());
        assertEquals(17, clip.lengthTicks());
    }

    @Test
    void theBlendInStartsFromTheNativePoseAndTheReleaseReturnsToIt() {
        ClipCodec.Clip clip = clip("{\"tick\":4,\"easing\":\"linear\",\"rightArm\":{\"pitch\":-90,\"yaw\":0,\"roll\":0}},"
                + "{\"tick\":12,\"easing\":\"linear\",\"rightArm\":{\"pitch\":-90,\"yaw\":0,\"roll\":0}}", "");
        float base = 0.3F;
        assertEquals(base, sample(clip, 0, ExpressionBone.RIGHT_ARM, base, 0.0F, 0.0F)[0], 1.0E-4F,
                "tick 0 is the villager's own pose, not zero");
        float mid = sample(clip, 2, ExpressionBone.RIGHT_ARM, base, 0.0F, 0.0F)[0];
        assertTrue(mid < base && mid > -90.0F * DEG, "half way through the blend-in, got " + mid);
        float released = sample(clip, 16, ExpressionBone.RIGHT_ARM, base, 0.0F, 0.0F)[0];
        assertTrue(Math.abs(released - base) < Math.abs(-90.0F * DEG - base) / 2.0F,
                "most of the way back by the end of the release, got " + released);
    }

    @Test
    void easingIsTheCoresOwnNotLinear() {
        ClipCodec.Clip eased = clip("{\"tick\":4,\"easing\":\"easeInQuad\",\"head\":{\"pitch\":0,\"yaw\":0,\"roll\":0}},"
                + "{\"tick\":12,\"easing\":\"easeInQuad\",\"head\":{\"pitch\":40,\"yaw\":0,\"roll\":0}}", "");
        ClipCodec.Clip linear = clip("{\"tick\":4,\"easing\":\"linear\",\"head\":{\"pitch\":0,\"yaw\":0,\"roll\":0}},"
                + "{\"tick\":12,\"easing\":\"linear\",\"head\":{\"pitch\":40,\"yaw\":0,\"roll\":0}}", "");
        float easedMid = sample(eased, 8, ExpressionBone.HEAD, 0, 0, 0)[0];
        float linearMid = sample(linear, 8, ExpressionBone.HEAD, 0, 0, 0)[0];
        assertTrue(easedMid < linearMid - 1.0E-3F, "ease-in is behind linear at the midpoint: " + easedMid + " vs " + linearMid);
    }

    @Test
    void anUnkeyedBoneKeepsItsOwnPoseAndAKeyedBoneOwnsAllThreeAxes() {
        ClipCodec.Clip clip = clip("{\"tick\":4,\"head\":{\"pitch\":10}},{\"tick\":12,\"head\":{\"pitch\":10}}", "");
        ClipCodec.Playback playback = ClipCodec.play(clip, 0);
        assertFalse(playback.rotation(ExpressionBone.LEFT_ARM, 0.0F, 0, 0, 0, new float[3]),
                "a bone the clip never keys is not owned: the villager keeps its own pose there");
        // anim-core's own semantic (fullyEnablePart): keying one axis of a bone enables all three, and an
        // axis with no keyframes takes the core's default, 0. Emotecraft plays clips the same way. Every
        // shipped clip keys all three axes of every bone it moves, so this never zeroes a native pose.
        float[] head = sample(clip, 8, ExpressionBone.HEAD, 0.0F, 0.25F, -0.5F);
        assertEquals(10.0F * DEG, head[0], 1.0E-4F);
        assertEquals(0.0F, head[1], 1.0E-5F);
        assertEquals(0.0F, head[2], 1.0E-5F);
    }

    @Test
    void theRootBendsAndPositionsAreReportedAndNeverMapped() {
        ClipCodec.Clip clip = clip("{\"tick\":4,\"body\":{\"pitch\":30},\"torso\":{\"pitch\":5},"
                + "\"rightArm\":{\"x\":2,\"bend\":0.5},\"tail\":{\"pitch\":5}},"
                + "{\"tick\":12,\"body\":{\"pitch\":30},\"torso\":{\"pitch\":5},\"rightArm\":{\"x\":2,\"bend\":0.5},"
                + "\"tail\":{\"pitch\":5}}", "");
        String ignored = String.join(" | ", clip.ignoredTracks());
        assertTrue(ignored.contains("body (the root is never moved)"), ignored);
        assertTrue(ignored.contains("rightArm position"), ignored);
        assertTrue(ignored.contains("rightArm bend"), ignored);
        assertTrue(ignored.contains("tail"), ignored);
        assertEquals(Set.of(ExpressionBone.TORSO), clip.keyedBones(), "torso is the torso; body is never the torso");
    }

    @Test
    void malformedDataIsAnOrdinaryRefusal() {
        assertThrows(IllegalArgumentException.class, () -> ClipCodec.parse(new StringReader("{\"emote\":")));
        assertThrows(IllegalArgumentException.class, () -> ClipCodec.parse(new StringReader(
                "{\"version\":3,\"name\":\"x\",\"emote\":{\"endTick\":0,\"moves\":[]}}")));
    }

    @Test
    void aLoopingImportReportsItselfSoTheControllerCanCapIt() {
        ClipCodec.Clip loop = ClipCodec.parse(new StringReader("{\"version\":3,\"name\":\"loop\",\"emote\":{"
                + "\"beginTick\":0,\"endTick\":20,\"stopTick\":2000,\"isLoop\":true,\"returnTick\":5,"
                + "\"degrees\":true,\"moves\":[{\"tick\":0,\"head\":{\"pitch\":5}},{\"tick\":20,\"head\":{\"pitch\":-5}}]}}"));
        assertTrue(loop.looping(), "a looping clip says so; the controller never plays past the event's own expiry");
    }

    @Test
    void wrappingTakesTheShortWayRound() {
        assertEquals(-0.2F, McaPoseAdapter.wrap((float) (Math.PI * 2.0D) - 0.2F), 1.0E-5F);
        assertEquals(0.3F, McaPoseAdapter.wrap(0.3F), 1.0E-6F);
    }
}
