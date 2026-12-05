package dev.otectus.mcaconversations.expression;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Small builders shared by the expression tests. */
final class ExpressionTestData {

    private ExpressionTestData() {
    }

    static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    static ExpressionProfile profile(String id, String fallback, String hands, boolean romantic) {
        return ExpressionProfile.fromJson("mcaconversations:" + id, json("{\"schema_version\":1,\"clip\":\"mcaconversations:"
                + id + "_v1\",\"bones\":[\"head\",\"right_arm\"],\"max_duration_ticks\":30"
                + (fallback == null ? "" : ",\"fallback_profile\":\"mcaconversations:" + fallback + "\"")
                + (hands == null ? "" : ",\"requires_free_hands\":[\"" + hands + "\"]")
                + (romantic ? ",\"requires_romantic_context\":true" : "") + "}"));
    }

    static ExpressionRule rule(String id, String trigger, String when, int priority, String choices) {
        return ExpressionRule.fromJson("mcaconversations:" + id, json("{\"schema_version\":1,\"trigger\":\"" + trigger
                + "\"" + (when == null ? "" : ",\"when\":" + when) + ",\"priority\":" + priority
                + ",\"choices\":" + choices + "}"));
    }

    /** acknowledge, grateful (right hand, falls back to acknowledge), warm, romantic_warm, amused, hurt. */
    static ExpressionCatalog catalog(ExpressionRule... rules) {
        Map<String, ExpressionProfile> profiles = new TreeMap<>();
        for (ExpressionProfile profile : new ExpressionProfile[] {
                profile("acknowledge", null, null, false),
                profile("grateful", "acknowledge", "right", false),
                profile("warm", "acknowledge", null, false),
                profile("romantic_warm", "acknowledge", "right", true),
                profile("amused", null, null, false),
                profile("hurt", null, null, false),
                profile("wave_a", null, null, false),
                profile("wave_b", null, null, false),
                profile("wave_c", null, null, false)}) {
            profiles.put(profile.id(), profile);
        }
        Map<String, ExpressionRule> byId = new TreeMap<>();
        for (ExpressionRule rule : rules) {
            byId.put(rule.id(), rule);
        }
        return ExpressionCatalog.build(profiles, byId, new java.util.ArrayList<>());
    }

    static ExpressionContext reply(String semantic, boolean romantic) {
        return new ExpressionContext(ExpressionTrigger.DIALOGUE_DELIVERED, Optional.ofNullable(semantic),
                Optional.empty(), true, "friend", romantic, false, "");
    }
}
