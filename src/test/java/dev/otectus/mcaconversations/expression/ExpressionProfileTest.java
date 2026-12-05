package dev.otectus.mcaconversations.expression;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static dev.otectus.mcaconversations.expression.ExpressionTestData.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Profile descriptors are playback contracts: bounded, root-free, and refused when they lie. */
class ExpressionProfileTest {

    private static final String ID = "mcaconversations:probe";

    private static ExpressionProfile parse(String body) {
        return ExpressionProfile.fromJson(ID, json(body));
    }

    @Test
    void aValidDescriptorReadsEveryField() {
        ExpressionProfile profile = parse("{\"schema_version\":1,\"id\":\"mcaconversations:probe\","
                + "\"clip\":\"mcaconversations:probe_v1\",\"fallback_profile\":\"mcaconversations:nod\","
                + "\"bones\":[\"head\",\"rightArm\"],\"max_duration_ticks\":44,\"blend_in_ticks\":4,"
                + "\"blend_out_ticks\":6,\"requires_free_hands\":[\"right\"],\"intensity\":\"expressive\"}");
        assertEquals(Set.of(ExpressionBone.HEAD, ExpressionBone.RIGHT_ARM), profile.bones());
        assertEquals(44, profile.maxDurationTicks());
        assertTrue(profile.freeHands().contains(ExpressionProfile.Hand.RIGHT));
        assertTrue(profile.expressive());
        assertFalse(profile.romantic());
        assertEquals(java.util.Optional.of("mcaconversations:nod"), profile.fallback());
    }

    @Test
    void theRootIsNeverABoneAndRootMotionIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,\"clip\":\"a:b\","
                + "\"bones\":[\"body\"],\"max_duration_ticks\":20}"), "body is the root, not the torso");
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,\"clip\":\"a:b\","
                + "\"bones\":[\"head\"],\"root_motion\":true,\"max_duration_ticks\":20}"));
    }

    @Test
    void durationsAreBoundedAndIncludeTheRelease() {
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,\"clip\":\"a:b\","
                + "\"bones\":[\"head\"],\"max_duration_ticks\":121}"), "the hard cap is 120 ticks");
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,\"clip\":\"a:b\","
                + "\"bones\":[\"head\"],\"max_duration_ticks\":8,\"blend_in_ticks\":5,\"blend_out_ticks\":5}"));
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,\"clip\":\"a:b\","
                + "\"bones\":[\"head\"],\"max_duration_ticks\":20.5}"));
    }

    @Test
    void unknownFieldsAMismatchedIdAndAnotherSchemaAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,\"clip\":\"a:b\","
                + "\"bones\":[\"head\"],\"max_duration_ticks\":20,\"script\":\"x\"}"));
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,\"id\":\"other:id\","
                + "\"clip\":\"a:b\",\"bones\":[\"head\"],\"max_duration_ticks\":20}"));
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":2,\"clip\":\"a:b\","
                + "\"bones\":[\"head\"],\"max_duration_ticks\":20}"));
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,\"clip\":\"a:b\","
                + "\"bones\":[\"head\"],\"max_duration_ticks\":20,\"repeat\":\"loop\"}"));
    }

    @Test
    void cyclicAndDanglingFallbacksAreDroppedNotFatal() {
        Map<String, ExpressionProfile> profiles = new TreeMap<>();
        profiles.put("mcaconversations:a", ExpressionTestData.profile("a", "b", null, false));
        profiles.put("mcaconversations:b", ExpressionTestData.profile("b", "a", null, false));
        profiles.put("mcaconversations:c", ExpressionTestData.profile("c", "missing", null, false));
        List<String> problems = new ArrayList<>();
        ExpressionCatalog catalog = ExpressionCatalog.build(profiles, Map.of(), problems);
        assertTrue(catalog.profile("mcaconversations:a").isEmpty(), "a loop drops the looping profiles");
        assertTrue(catalog.profile("mcaconversations:c").isPresent(), "a dangling fallback keeps the profile");
        assertTrue(catalog.profile("mcaconversations:c").get().fallback().isEmpty());
        assertEquals(3, problems.size(), problems.toString());
    }
}
