package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.chat.TownsteadChatPolicy;
import dev.otectus.mcaconversations.chat.TownsteadChatPolicy.Facts;
import dev.otectus.mcaconversations.chat.TownsteadChatPolicy.Greeting;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientV1;
import dev.otectus.mcaconversations.conversation.DepthClass;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Attention priorities, Switchboard gating of query fields and topics, and the digit-to-row rule for
 * Townstead's own screen: the API v1 policies that need no running game.
 */
class TownsteadV1PolicyTest {

    private static Facts facts(boolean collapsed, boolean crisis, boolean working, boolean visiting) {
        return new Facts(false, false, false, collapsed, crisis, working, false, false, visiting);
    }

    @Test
    void aCrisisReleasesAttentionAndKeepsChatterAway() {
        Facts crisis = facts(false, true, false, false);
        assertEquals(Greeting.SUPPRESS, TownsteadChatPolicy.greeting(crisis));
        assertFalse(TownsteadChatPolicy.ambientEligible(crisis), "ambient talk must not keep a villager in danger");
        assertTrue(TownsteadChatPolicy.lookOnly(crisis), "a hold never pins a villager who needs relief");
        assertTrue(TownsteadChatPolicy.defersTopic(crisis, DepthClass.DEEP));
        assertFalse(TownsteadChatPolicy.defersTopic(crisis, DepthClass.QUICK), "a brief, caring reply stays possible");
    }

    @Test
    void aHangoutVisitGetsBriefTalkButNeverLosesItsSeatOrWalk() {
        Facts visiting = facts(false, false, false, true);
        assertEquals(Greeting.BRIEF, TownsteadChatPolicy.greeting(visiting));
        assertTrue(TownsteadChatPolicy.ambientEligible(visiting));
        assertEquals(TownsteadChatPolicy.WORKING_AMBIENT_WEIGHT, TownsteadChatPolicy.ambientWeight(visiting));
        assertTrue(TownsteadChatPolicy.lookOnly(visiting));
        assertTrue(TownsteadChatPolicy.defersTopic(visiting, DepthClass.RELATIONSHIP));
        assertFalse(TownsteadChatPolicy.lookOnly(Facts.NONE), "without Townstead nothing changes");
    }

    @Test
    void aFieldWhoseSystemIsOffNeverMatches() {
        TownsteadQuery tier = TownsteadQuery.fromJson(com.google.gson.JsonParser.parseString(
                "{\"source\":\"villager\",\"path\":\"profession.tier\",\"op\":\"gte\",\"value\":1}"));
        assertTrue(tier.systemAllowed(system -> true));
        assertFalse(tier.systemAllowed(system -> !TownsteadSystems.CAREERS.equals(system)));
        TownsteadQuery hunger = TownsteadQuery.fromJson(com.google.gson.JsonParser.parseString(
                "{\"source\":\"villager\",\"path\":\"needs.hunger_state\",\"op\":\"eq\",\"value\":\"hungry\"}"));
        assertTrue(hunger.systemAllowed(system -> false), "needs have no Switchboard system of their own");
    }

    @Test
    void careerTierIsMissingForATradeWithoutATrack() {
        TownsteadSnapshot untracked = snapshotWithCareer(new TownsteadCareerView(true, "townstead:herbalist", null,
                false, false, 0, 0, 0, 0, List.of(), "", Set.of(), Set.of(), Set.of(), Map.of()));
        TownsteadQuery exists = TownsteadQuery.fromJson(com.google.gson.JsonParser.parseString(
                "{\"source\":\"career\",\"path\":\"tier\",\"op\":\"exists\"}"));
        assertFalse(exists.matches(untracked), "no track means no tier, never tier one");
        TownsteadQuery training = TownsteadQuery.fromJson(com.google.gson.JsonParser.parseString(
                "{\"source\":\"career\",\"path\":\"training\",\"op\":\"eq\",\"value\":\"untracked\"}"));
        assertTrue(training.matches(untracked));
        TownsteadSnapshot seven = snapshotWithCareer(new TownsteadCareerView(true, "mod:sage", null, false, true,
                6, 7, 10, 5, List.of(), "", Set.of(), Set.of(), Set.of(), Map.of()));
        TownsteadQuery max = TownsteadQuery.fromJson(com.google.gson.JsonParser.parseString(
                "{\"source\":\"career\",\"path\":\"max_tier\",\"op\":\"eq\",\"value\":7}"));
        assertTrue(max.matches(seven), "the track's own top tier, not an assumed five");
        assertFalse(TownsteadQuery.fromJson(com.google.gson.JsonParser.parseString(
                "{\"source\":\"career\",\"path\":\"training\",\"op\":\"exists\"}")).matches(
                snapshotWithCareer(TownsteadCareerView.EMPTY)), "an unread career is unknown");
    }

    @Test
    void topicsAboutASwitchedOffSystemAreHiddenAndNothingElseIs() {
        assertFalse(dev.otectus.mcaconversations.conversation.TownsteadTopicsAccess.systemsOn("mastery",
                system -> !TownsteadSystems.CAREERS.equals(system)));
        assertTrue(dev.otectus.mcaconversations.conversation.TownsteadTopicsAccess.systemsOn("wellbeing",
                system -> false), "wellbeing depends on no Switchboard system");
        assertFalse(dev.otectus.mcaconversations.conversation.TownsteadTopicsAccess.systemsOn("calendar",
                system -> !TownsteadSystems.CALENDAR.equals(system)));
    }

    @Test
    void aNumberKeySelectsTheNthVisibleRowByItsOwnIndex() {
        // Scrolled: the first visible row is the panel's fourth entry.
        List<Integer> visible = List.of(3, 4, 5);
        assertEquals(3, TownsteadClientV1.rowForDigit(visible, 1));
        assertEquals(5, TownsteadClientV1.rowForDigit(visible, 3));
        assertEquals(-1, TownsteadClientV1.rowForDigit(visible, 4), "no fourth visible row: nothing selected");
        assertEquals(-1, TownsteadClientV1.rowForDigit(List.of(), 1));
    }

    private static TownsteadSnapshot snapshotWithCareer(TownsteadCareerView career) {
        return TownsteadSnapshot.of(TownsteadFixtures.villager(), TownsteadCalendarView.EMPTY,
                TownsteadBuildingView.EMPTY, TownsteadRootView.EMPTY, TownsteadSpiritView.EMPTY, Set.of(), career,
                TownsteadWorkView.EMPTY, TownsteadHangoutView.EMPTY, TownsteadVillageView.EMPTY,
                TownsteadGovernanceView.EMPTY);
    }
}
