package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner.ActiveSession;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialDialogueRewardTest {

    private static ActiveSession at(String node, boolean rewarding, Set<String> answered) {
        return new ActiveSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, null, "topic", node,
                List.of(), 1, Set.of("yes"), "Ada", "badge", 0L, rewarding, answered);
    }

    @Test
    void onlyTheFirstAnswerToANodeTakesEffect() {
        assertTrue(at("start", true, Set.of()).answerTakesEffect());
        assertFalse(at("start", true, Set.of("start")).answerTakesEffect(), "answered again after Back");
        assertTrue(at("second", true, Set.of("start")).answerTakesEffect());
        assertFalse(at("second", false, Set.of()).answerTakesEffect(), "reopened while on cooldown");
    }
}
