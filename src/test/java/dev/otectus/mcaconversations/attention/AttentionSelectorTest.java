package dev.otectus.mcaconversations.attention;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** One category per villager, ranked by meaning, and steady on screen. */
class AttentionSelectorTest {

    private static AttentionSelector.Ranked ranked(String source, AttentionCategory category, int priority, long revision) {
        AttentionRule rule = new AttentionRule("mcaconversations:" + source, AttentionRule.Provider.CONTINUATION,
                Optional.empty(), category, priority, PreviewDisclosure.CATEGORY, false, false, -1, Optional.empty(), 1);
        AttentionCandidate candidate = new AttentionCandidate(AttentionRule.Provider.CONTINUATION, "", source, revision,
                false, "work", PreviewDisclosure.CATEGORY, 0L, 50);
        return new AttentionSelector.Ranked(candidate, rule, category);
    }

    @Test
    void followUpsOutrankMilestonesWhichOutrankNews() {
        var news = ranked("news", AttentionCategory.NEWS, 99, 1);
        var family = ranked("family", AttentionCategory.FAMILY, 10, 1);
        var follow = ranked("follow", AttentionCategory.FOLLOW_UP, 1, 1);
        assertEquals("follow", AttentionSelector.choose(List.of(news, family, follow), Optional.empty(), 0L)
                .orElseThrow().candidate().source());
        assertEquals("family", AttentionSelector.choose(List.of(news, family), Optional.empty(), 0L)
                .orElseThrow().candidate().source());
    }

    @Test
    void ties_breakOnTheSourceIdSoTheChoiceIsStable() {
        var b = ranked("b", AttentionCategory.NEWS, 50, 1);
        var a = ranked("a", AttentionCategory.NEWS, 50, 1);
        assertEquals("a", AttentionSelector.choose(List.of(b, a), Optional.empty(), 0L).orElseThrow().candidate().source());
        assertEquals("a", AttentionSelector.choose(List.of(a, b), Optional.empty(), 0L).orElseThrow().candidate().source());
    }

    @Test
    void aShownSignalHoldsUnlessSomethingStrictlyMoreUrgentArrives() {
        var shownNews = ranked("news_1", AttentionCategory.NEWS, 10, 1);
        var betterNews = ranked("news_0", AttentionCategory.NEWS, 90, 1);
        var followUp = ranked("follow", AttentionCategory.FOLLOW_UP, 1, 1);
        var current = Optional.of(new AttentionSelector.Shown("news_1", 1, AttentionCategory.NEWS.rankClass(), 1000L));
        assertEquals("news_1", AttentionSelector.choose(List.of(shownNews, betterNews), current, 1050L)
                .orElseThrow().candidate().source(), "the same class never flickers within the hold");
        assertEquals("follow", AttentionSelector.choose(List.of(shownNews, followUp), current, 1050L)
                .orElseThrow().candidate().source(), "a more urgent class preempts");
        assertEquals("news_0", AttentionSelector.choose(List.of(shownNews, betterNews), current,
                1000L + AttentionSelector.HOLD_TICKS).orElseThrow().candidate().source(), "after the hold, the best wins");
    }
}
