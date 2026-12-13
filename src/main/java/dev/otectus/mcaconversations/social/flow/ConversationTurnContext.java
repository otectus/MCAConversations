package dev.otectus.mcaconversations.social.flow;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Temporary per-conversation state tracking turn continuity so an NPC does not repeatedly greet or
 * re-introduce themselves mid-conversation, and can gracefully resume if briefly interrupted.
 */
public final class ConversationTurnContext {

    private final UUID sessionId;
    private final UUID villagerId;
    private final UUID playerId;
    private ConversationPhase phase;
    private boolean greetedThisSession;
    private boolean introducedThisSession;
    private String activeTopicId;
    private String activeNodeId;
    private final Set<String> visitedTopics = new LinkedHashSet<>();
    private final List<PlayerAttitude> attitudesUsed = new ArrayList<>();
    private int turnCount;
    private long lastTurnTick;

    public ConversationTurnContext(UUID sessionId, UUID villagerId, UUID playerId, long nowTick) {
        this.sessionId = sessionId;
        this.villagerId = villagerId;
        this.playerId = playerId;
        this.phase = ConversationPhase.GREETING;
        this.activeTopicId = "";
        this.activeNodeId = "";
        this.lastTurnTick = nowTick;
    }

    public UUID sessionId() {
        return sessionId;
    }

    public UUID villagerId() {
        return villagerId;
    }

    public UUID playerId() {
        return playerId;
    }

    public ConversationPhase phase() {
        return phase;
    }

    public boolean greetedThisSession() {
        return greetedThisSession;
    }

    public boolean introducedThisSession() {
        return introducedThisSession;
    }

    public Optional<String> activeTopicId() {
        return activeTopicId.isEmpty() ? Optional.empty() : Optional.of(activeTopicId);
    }

    public Optional<String> activeNodeId() {
        return activeNodeId.isEmpty() ? Optional.empty() : Optional.of(activeNodeId);
    }

    public Set<String> visitedTopics() {
        return Set.copyOf(visitedTopics);
    }

    public List<PlayerAttitude> attitudesUsed() {
        return List.copyOf(attitudesUsed);
    }

    public int turnCount() {
        return turnCount;
    }

    public long lastTurnTick() {
        return lastTurnTick;
    }

    /** True if a greeting is still appropriate; false once the speaker has greeted this session. */
    public boolean shouldGreetOnTurn() {
        return !greetedThisSession && turnCount == 0;
    }

    /** True only if this villager has not introduced themselves yet in this session. */
    public boolean shouldIntroduceOnTurn(boolean alreadyAcquainted) {
        return !alreadyAcquainted && !introducedThisSession && phase == ConversationPhase.INTRODUCTION;
    }

    public void markGreeted() {
        this.greetedThisSession = true;
        if (this.phase == ConversationPhase.GREETING) {
            this.phase = ConversationPhase.SMALL_TALK;
        }
    }

    public void markIntroduced() {
        this.introducedThisSession = true;
        this.greetedThisSession = true;
    }

    public void advanceTurn(ConversationPhase nextPhase, String topicId, String nodeId,
                            PlayerAttitude playerAttitude, long nowTick) {
        if (nextPhase != null) {
            this.phase = nextPhase;
        }
        if (topicId != null && !topicId.isBlank()) {
            String norm = topicId.trim().toLowerCase(java.util.Locale.ROOT);
            this.activeTopicId = norm;
            this.visitedTopics.add(norm);
        }
        this.activeNodeId = nodeId == null ? "" : nodeId.trim().toLowerCase(java.util.Locale.ROOT);
        if (playerAttitude != null) {
            this.attitudesUsed.add(playerAttitude);
            if (this.attitudesUsed.size() > 32) {
                this.attitudesUsed.remove(0);
            }
        }
        this.greetedThisSession = true;
        this.turnCount++;
        this.lastTurnTick = nowTick;
    }

    public void markInterrupted(long nowTick) {
        this.phase = ConversationPhase.INTERRUPTED;
        this.lastTurnTick = nowTick;
    }

    public void resume(long nowTick) {
        if (this.phase == ConversationPhase.INTERRUPTED) {
            this.phase = activeTopicId.isEmpty() ? ConversationPhase.SMALL_TALK : ConversationPhase.EXPLORATION;
        }
        this.greetedThisSession = true;
        this.lastTurnTick = nowTick;
    }
}
