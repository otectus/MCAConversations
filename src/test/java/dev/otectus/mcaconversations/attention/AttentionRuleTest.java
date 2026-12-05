package dev.otectus.mcaconversations.attention;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Attention rules bind providers to bubbles; they cannot fabricate opportunities or widen disclosure. */
class AttentionRuleTest {

    private static AttentionRule parse(String body) {
        return AttentionRule.fromJson("mcaconversations:probe", JsonParser.parseString(body).getAsJsonObject());
    }

    @Test
    void romanceAlwaysRequiresAnAdultEligibleSpeaker() {
        AttentionRule rule = parse("{\"schema_version\":1,\"provider\":\"mcaconversations:arc_followup\","
                + "\"opportunity\":\"us\",\"category\":\"mcaconversations:romance\"}");
        assertTrue(rule.adultSpeaker() && rule.romantic(), "an override cannot drop the romance requirements");
    }

    @Test
    void disclosureOnlyNarrows() {
        assertEquals(PreviewDisclosure.GENERIC, PreviewDisclosure.GENERIC.narrowest(PreviewDisclosure.CATEGORY));
        assertEquals(PreviewDisclosure.GENERIC, PreviewDisclosure.CATEGORY.narrowest(PreviewDisclosure.GENERIC));
        assertEquals(PreviewDisclosure.CATEGORY, PreviewDisclosure.KNOWN_SUBJECT.narrowest(PreviewDisclosure.CATEGORY));
        AttentionRule defaulted = parse("{\"schema_version\":1,\"provider\":\"mcaconversations:continuation\","
                + "\"category\":\"mcaconversations:follow_up\"}");
        assertEquals(PreviewDisclosure.GENERIC, defaulted.disclosure(), "generic is the safe default");
    }

    @Test
    void unknownProvidersCategoriesAndRoutelessSignalsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,"
                + "\"provider\":\"mcaconversations:anything\",\"category\":\"mcaconversations:news\"}"));
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,"
                + "\"provider\":\"mcaconversations:continuation\",\"category\":\"mcaconversations:confetti\"}"));
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,"
                + "\"provider\":\"mcaconversations:continuation\",\"category\":\"mcaconversations:news\","
                + "\"requirements\":{\"available_route\":false}}"));
        assertThrows(IllegalArgumentException.class, () -> parse("{\"schema_version\":1,"
                + "\"provider\":\"mcaconversations:continuation\",\"category\":\"mcaconversations:news\","
                + "\"audience\":\"everyone\"}"));
    }

    @Test
    void anOpportunityFilterMatchesOnlyItsOwn() {
        AttentionRule rule = parse("{\"schema_version\":1,\"provider\":\"mcaconversations:townstead_need\","
                + "\"opportunity\":\"mcaconversations:hunger\",\"category\":\"mcaconversations:food\"}");
        assertTrue(rule.wants("hunger"));
        assertTrue(!rule.wants("thirst"));
    }
}
