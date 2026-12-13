package dev.otectus.mcaconversations.social.group;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.network.NpcRelationEdge;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Multi-participant conversation coordinator supporting bounded groups (up to 4 NPCs and 4 players),
 * real NPC-to-NPC conversational turns, privacy containment, and clean interruption teardown.
 */
public final class GroupConversationManager {

    public record TurnEntry(
            UUID speakerId,
            Optional<UUID> audienceId,
            String toneTag,
            String lineKey,
            long gameTick) {
    }

    public static final class GroupSession {
        private final UUID sessionId;
        private final boolean privateSession;
        private final LinkedHashSet<UUID> npcParticipants = new LinkedHashSet<>();
        private final LinkedHashSet<UUID> playerParticipants = new LinkedHashSet<>();
        private final LinkedHashSet<UUID> invitedPlayers = new LinkedHashSet<>();
        private final List<TurnEntry> turns = new ArrayList<>();
        private UUID activeSpeakerId;
        private Optional<UUID> intendedAudienceId = Optional.empty();
        private long lastTurnTick;

        GroupSession(UUID sessionId, UUID hostNpcId, UUID firstPlayerId, boolean privateSession, long nowTick) {
            this.sessionId = sessionId;
            this.privateSession = privateSession;
            this.npcParticipants.add(hostNpcId);
            this.playerParticipants.add(firstPlayerId);
            this.invitedPlayers.add(firstPlayerId);
            this.activeSpeakerId = hostNpcId;
            this.intendedAudienceId = Optional.of(firstPlayerId);
            this.lastTurnTick = nowTick;
        }

        public UUID sessionId() {
            return sessionId;
        }

        public boolean isPrivate() {
            return privateSession;
        }

        public Set<UUID> npcParticipants() {
            return Collections.unmodifiableSet(new LinkedHashSet<>(npcParticipants));
        }

        public Set<UUID> playerParticipants() {
            return Collections.unmodifiableSet(new LinkedHashSet<>(playerParticipants));
        }

        public UUID activeSpeakerId() {
            return activeSpeakerId;
        }

        public Optional<UUID> intendedAudienceId() {
            return intendedAudienceId;
        }

        public List<TurnEntry> turns() {
            return List.copyOf(turns);
        }

        public long lastTurnTick() {
            return lastTurnTick;
        }

        void invitePlayer(UUID playerId) {
            if (playerId != null) {
                invitedPlayers.add(playerId);
            }
        }

        boolean addNpc(UUID npcId) {
            if (npcId == null || npcParticipants.contains(npcId)
                    || npcParticipants.size() >= SocialBudgets.GROUP_MAX_NPCS) {
                return false;
            }
            return npcParticipants.add(npcId);
        }

        boolean addPlayer(UUID playerId) {
            if (playerId == null || playerParticipants.contains(playerId)
                    || playerParticipants.size() >= SocialBudgets.GROUP_MAX_PLAYERS) {
                return false;
            }
            if (privateSession && !invitedPlayers.contains(playerId)) {
                return false;
            }
            return playerParticipants.add(playerId);
        }

        void recordTurn(UUID speakerId, Optional<UUID> audienceId, String toneTag, String lineKey, long nowTick) {
            this.activeSpeakerId = speakerId;
            this.intendedAudienceId = audienceId == null ? Optional.empty() : audienceId;
            this.lastTurnTick = nowTick;
            turns.add(new TurnEntry(speakerId, this.intendedAudienceId, toneTag, lineKey, nowTick));
            while (turns.size() > 32) {
                turns.remove(0);
            }
        }

        boolean removeParticipant(UUID id) {
            boolean removed = npcParticipants.remove(id) || playerParticipants.remove(id);
            if (id != null && id.equals(activeSpeakerId) && !npcParticipants.isEmpty()) {
                activeSpeakerId = npcParticipants.iterator().next();
            }
            return removed;
        }

        boolean isExhausted() {
            return npcParticipants.isEmpty() || playerParticipants.isEmpty();
        }
    }

    private static final int MAX_ACTIVE_GROUP_SESSIONS = 256;
    private static final ResourceLocation SOURCE_GROUP = ResourceLocation.tryBuild("mcaconversations", "group");
    private static final Map<UUID, GroupSession> SESSIONS = Collections.synchronizedMap(
            new LinkedHashMap<>(32, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, GroupSession> eldest) {
                    return size() > MAX_ACTIVE_GROUP_SESSIONS;
                }
            });

    private GroupConversationManager() {
    }

    public static void reset() {
        SESSIONS.clear();
    }

    public static GroupSession create(UUID hostNpcId, UUID playerId, boolean privateSession, long nowTick) {
        if (hostNpcId == null || playerId == null) {
            throw new IllegalArgumentException("Group conversation requires hostNpcId and playerId");
        }
        UUID id = UUID.randomUUID();
        GroupSession session = new GroupSession(id, hostNpcId, playerId, privateSession, nowTick);
        SESSIONS.put(id, session);
        return session;
    }

    public static Optional<GroupSession> session(UUID sessionId) {
        return sessionId == null ? Optional.empty() : Optional.ofNullable(SESSIONS.get(sessionId));
    }

    public static boolean invitePlayer(UUID sessionId, UUID playerId) {
        GroupSession session = SESSIONS.get(sessionId);
        if (session == null || playerId == null) {
            return false;
        }
        session.invitePlayer(playerId);
        return true;
    }

    public static boolean joinNpc(UUID sessionId, UUID npcId) {
        GroupSession session = SESSIONS.get(sessionId);
        return session != null && session.addNpc(npcId);
    }

    public static boolean joinPlayer(UUID sessionId, UUID playerId) {
        GroupSession session = SESSIONS.get(sessionId);
        return session != null && session.addPlayer(playerId);
    }

    /** Records an NPC speaking directly to a player or another NPC participant, reflecting their edge tone. */
    public static Optional<TurnEntry> recordTurn(
            MinecraftServer server,
            UUID sessionId,
            UUID speakerNpcId,
            Optional<UUID> targetAudienceId,
            String lineKey,
            long nowTick) {
        GroupSession session = SESSIONS.get(sessionId);
        if (session == null || speakerNpcId == null || !session.npcParticipants().contains(speakerNpcId)
                || lineKey == null || lineKey.isBlank()) {
            return Optional.empty();
        }
        String tone = "polite_neutral";
        if (targetAudienceId.isPresent() && session.npcParticipants().contains(targetAudienceId.get())
                && server != null) {
            UUID targetNpc = targetAudienceId.get();
            Optional<NpcRelationEdge> edge = SocialNetworkSavedData.get(server).peek(speakerNpcId, targetNpc);
            if (edge.isPresent()) {
                NpcRelationEdge rel = edge.get();
                if (rel.rivalry() >= 0.45F || rel.roles().contains("rival")) {
                    tone = "tense_rival";
                } else if (rel.familiarity() >= 0.55F && rel.trust() >= 0.35F) {
                    tone = "warm_friend";
                } else if (rel.roles().contains("colleague")) {
                    tone = "collegial";
                }
            }
            if (server != null) {
                long today = WorldClock.dayOf(nowTick);
                SocialNetworkSavedData.get(server).recordInteraction(
                        speakerNpcId, targetNpc, "acquaintance", 0.03F, 0.02F, 0.02F, 0.0F, 0.0F, today);
                SocialEventBus.emit(SocialEventType.CONVERSATION_INITIATED, SOURCE_GROUP,
                        Optional.of(speakerNpcId), Optional.of(targetNpc),
                        session.npcParticipants(), Optional.empty(), today, nowTick,
                        session.isPrivate() ? SocialEventVisibility.PARTICIPANTS_ONLY : SocialEventVisibility.LOCAL_SETTLEMENT,
                        Map.of("tone", tone, "line", lineKey));
            }
        }
        session.recordTurn(speakerNpcId, targetAudienceId, tone, lineKey, nowTick);
        return Optional.of(session.turns().get(session.turns().size() - 1));
    }

    public static void leaveOrRemove(UUID participantId) {
        if (participantId == null) {
            return;
        }
        synchronized (SESSIONS) {
            var it = SESSIONS.entrySet().iterator();
            while (it.hasNext()) {
                GroupSession session = it.next().getValue();
                if (session.removeParticipant(participantId) && session.isExhausted()) {
                    it.remove();
                }
            }
        }
    }

    public static void close(UUID sessionId) {
        if (sessionId != null) {
            SESSIONS.remove(sessionId);
        }
    }

    public static List<GroupSession> activeSessions() {
        synchronized (SESSIONS) {
            return List.copyOf(SESSIONS.values());
        }
    }
}
