package dev.otectus.mcaconversations.compat.policy;

import dev.otectus.mcaconversations.compat.TownsteadProbe;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Decision;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Evidence;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Facts;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Reason;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Route;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Story;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InteractionPolicyTest {

    private static Facts facts(Evidence evidence, TownsteadProbe costume, Story story) {
        return new Facts(evidence, true, costume, story, true, false);
    }

    private static void expect(Route route, Reason reason, Facts facts) {
        Decision decision = InteractionPolicy.decide(facts, 7L, 3L);
        assertEquals(route, decision.route(), String.valueOf(facts));
        assertEquals(reason, decision.reason(), String.valueOf(facts));
        assertEquals(7L, decision.revision());
        assertEquals(3L, decision.generation());
    }

    @Test
    void withoutPersonasEverySubjectIsGeneric() {
        expect(Route.GENERIC, Reason.BASELINE, facts(Evidence.ABSENT, TownsteadProbe.UNKNOWN, Story.UNKNOWN));
        expect(Route.GENERIC, Reason.BASELINE,
                facts(Evidence.LEGACY_NO_PERSONAS, TownsteadProbe.UNKNOWN, Story.UNKNOWN));
    }

    @Test
    void anOrdinaryVillagerWithNothingOwningItIsGeneric() {
        Decision decision = InteractionPolicy.decide(facts(Evidence.ORDINARY, TownsteadProbe.NO, Story.NONE), 1L, 1L);
        assertEquals(Route.GENERIC, decision.route());
        assertEquals(Reason.READY, decision.reason());
        assertTrue(decision.allowFollowup() && decision.allowPublicReference() && decision.allowEffects());
    }

    @Test
    void authoredCostumedAndStoryActorsBelongToTownstead() {
        expect(Route.NATIVE, Reason.AUTHOR_OWNS, facts(Evidence.PERSONA, TownsteadProbe.NO, Story.NONE));
        expect(Route.NATIVE, Reason.COSTUME, facts(Evidence.ORDINARY, TownsteadProbe.YES, Story.NONE));
        expect(Route.NATIVE, Reason.STORY_OWNS, facts(Evidence.ORDINARY, TownsteadProbe.NO, Story.OFFER));
        expect(Route.NATIVE, Reason.STORY_OWNS, facts(Evidence.ORDINARY, TownsteadProbe.NO, Story.ACTIVE));
    }

    @Test
    void aPersonaOutranksEveryOtherFact() {
        expect(Route.NATIVE, Reason.AUTHOR_OWNS, facts(Evidence.PERSONA, TownsteadProbe.UNKNOWN, Story.UNKNOWN));
    }

    @Test
    void whatCannotBeKnownIsNeverGeneric() {
        expect(Route.DEFER, Reason.LOADING, facts(Evidence.PENDING, TownsteadProbe.NO, Story.NONE));
        expect(Route.DEFER, Reason.RISK, facts(Evidence.INDETERMINATE, TownsteadProbe.NO, Story.NONE));
        expect(Route.DEFER, Reason.NO_CONTRACT,
                new Facts(Evidence.INDETERMINATE, true, TownsteadProbe.NO, Story.NONE, false, false));
        expect(Route.DEFER, Reason.RISK, facts(Evidence.ORDINARY, TownsteadProbe.UNKNOWN, Story.NONE));
        expect(Route.DEFER, Reason.RISK, facts(Evidence.ORDINARY, TownsteadProbe.NO, Story.UNKNOWN));
    }

    @Test
    void staleAndFormBlockedComeFirst() {
        expect(Route.DEFER, Reason.STALE,
                new Facts(Evidence.ABSENT, true, TownsteadProbe.NO, Story.NONE, true, true));
        expect(Route.SILENT, Reason.FORM_BLOCKED,
                new Facts(Evidence.ABSENT, false, TownsteadProbe.NO, Story.NONE, true, false));
        expect(Route.DEFER, Reason.STALE, null);
    }

    @Test
    void onlyAGenericRouteAllowsAnything() {
        for (Route route : Route.values()) {
            Decision decision = Decision.of(route, Reason.READY, 0L, 0L);
            boolean generic = route == Route.GENERIC;
            assertEquals(generic, decision.allowFollowup());
            assertEquals(generic, decision.allowPublicReference());
            assertEquals(generic, decision.allowEffects());
        }
    }

    @Test
    void wireCodesAreFixedAndRoundTrip() {
        assertEquals(0, Route.DEFER.wire());
        assertEquals(1, Route.GENERIC.wire());
        assertEquals(2, Route.NATIVE.wire());
        assertEquals(3, Route.SILENT.wire());
        for (Route route : Route.values()) {
            assertEquals(route, Route.fromWire(route.wire()));
        }
        assertEquals(null, Route.fromWire(4));
        assertFalse(Route.fromWire(-1) != null);
    }
}
