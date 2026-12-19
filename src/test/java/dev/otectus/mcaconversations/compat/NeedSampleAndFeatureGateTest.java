package dev.otectus.mcaconversations.compat;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NeedSampleAndFeatureGateTest {

    private static TownsteadNeedsView dynamic(TownsteadNeedLevel... levels) {
        Map<String, TownsteadNeedLevel> map = new java.util.LinkedHashMap<>();
        for (TownsteadNeedLevel level : levels) {
            map.put(level.needId(), level);
        }
        return new TownsteadNeedsView(60, 0f, 0f, 10, 10, 0f, 5, false, false, map, true);
    }

    @Test
    void onlyAKnownEnabledReadingIsUsable() {
        TownsteadNeedsView needs = dynamic(
                new TownsteadNeedLevel(TownsteadNeedLevel.HUNGER, 40, 0, 100, 100, "hungry", false, true),
                new TownsteadNeedLevel(TownsteadNeedLevel.THIRST, 0, 0, 20, 20, "", false, false),
                new TownsteadNeedLevel(TownsteadNeedLevel.ENERGY, 50, 0, 20, 20, "", false, true));
        assertTrue(NeedSample.of(needs, TownsteadNeedLevel.HUNGER, 0, 0).usable());
        assertEquals(NeedSample.ReadState.DISABLED, NeedSample.of(needs, TownsteadNeedLevel.THIRST, 0, 0).readState());
        assertEquals(NeedSample.ReadState.MALFORMED, NeedSample.of(needs, TownsteadNeedLevel.ENERGY, 0, 0).readState());
        assertEquals(NeedSample.ReadState.UNAVAILABLE,
                NeedSample.of(needs, TownsteadNeedLevel.TEMPERATURE, 0, 0).readState());
        assertEquals(NeedSample.ReadState.UNAVAILABLE,
                NeedSample.of(TownsteadNeedsView.EMPTY, TownsteadNeedLevel.HUNGER, 0, 0).readState());
    }

    @Test
    void samplesCompareOnlyWithinOneSourceAndGeneration() {
        TownsteadNeedsView classic = new TownsteadNeedsView(40, 0f, 0f, 10, 10, 0f, 5, false, false);
        TownsteadNeedsView dyn = dynamic(new TownsteadNeedLevel(TownsteadNeedLevel.HUNGER, 60, 0, 100, 100, "", false, true));
        NeedSample a = NeedSample.of(classic, TownsteadNeedLevel.HUNGER, 0, 1);
        assertTrue(NeedSample.of(classic, TownsteadNeedLevel.HUNGER, 5, 1).comparableTo(a));
        assertFalse(NeedSample.of(classic, TownsteadNeedLevel.HUNGER, 5, 2).comparableTo(a), "generation changed");
        assertFalse(NeedSample.of(dyn, TownsteadNeedLevel.HUNGER, 5, 1).comparableTo(a), "source changed");
    }

    @Test
    void aClassicGatedThirstIsDisabledNotQuenched() {
        TownsteadNeedsView gated = new TownsteadNeedsView(60, 0f, 0f, 20, 20, 0f, 5, false, true);
        assertEquals(NeedSample.ReadState.DISABLED, NeedSample.of(gated, TownsteadNeedLevel.THIRST, 0, 0).readState());
        assertEquals(FeatureGate.Verdict.OFF, FeatureGate.need(gated, TownsteadNeedLevel.THIRST).verdict());
        assertEquals(FeatureGate.Verdict.UNKNOWN,
                FeatureGate.need(TownsteadNeedsView.EMPTY, TownsteadNeedLevel.THIRST).verdict());
    }

    @Test
    void theSwitchboardGateNeverAssertsWhatItCannotRead() {
        TownsteadSettingsView known = new TownsteadSettingsView(TownsteadSettingsView.Source.KNOWN,
                Set.of("careers", "spirit"), Set.of("spirit"), true, 0L);
        assertEquals(FeatureGate.Verdict.ALLOW, FeatureGate.system(known, true, false, "careers").verdict());
        assertEquals(FeatureGate.Verdict.OFF, FeatureGate.system(known, true, false, "spirit").verdict());
        assertEquals(FeatureGate.Verdict.ALLOW, FeatureGate.system(known, true, false, "calendar").verdict());
        assertEquals(FeatureGate.Verdict.UNKNOWN,
                FeatureGate.system(TownsteadSettingsView.failed(0L), true, false, "careers").verdict());
        assertEquals(FeatureGate.Verdict.UNKNOWN, FeatureGate.system(null, true, false, "careers").verdict());
        assertEquals(FeatureGate.Verdict.UNKNOWN, FeatureGate.system(null, false, false, "careers").verdict());
        assertEquals(FeatureGate.Verdict.ALLOW, FeatureGate.system(null, false, true, "careers").verdict(),
                "a legacy install has no Switchboard and keeps its defaults");
    }

    @Test
    void primaryNeedWordsMapToNeedIds() {
        assertEquals(TownsteadNeedLevel.ENERGY, FeatureGate.needIdFor("fatigue"));
        assertEquals("", FeatureGate.needIdFor("collapsed"));
    }
}
