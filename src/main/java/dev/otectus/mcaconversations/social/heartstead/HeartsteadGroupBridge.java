package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadScheduleView;
import dev.otectus.mcaconversations.social.group.GroupConversationManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * Coordinates Heartstead's autonomous NPC encounters with Conversations' bounded group-conversation
 * sessions, preventing overlapping encounter storms and preserving private group isolation.
 */
public final class HeartsteadGroupBridge {

    private HeartsteadGroupBridge() {
    }

    public static boolean tryStartEncounter(Entity initiator, Entity partner, String encounterKind) {
        if (initiator == null || partner == null || initiator.getUUID().equals(partner.getUUID())
                || !Heartstead.active() || !McaConversationsConfig.heartsteadNpcGroupCoordination()
                || !dev.otectus.mcaconversations.compat.Townstead.canTalk(initiator)
                || !dev.otectus.mcaconversations.compat.Townstead.canTalk(partner)) {
            return false;
        }
        HeartsteadScheduleView aSched = Heartstead.schedule(initiator);
        HeartsteadScheduleView bSched = Heartstead.schedule(partner);
        if ((aSched.known() && !aSched.activityInterruptible())
                || (bSched.known() && !bSched.activityInterruptible())) {
            return false;
        }
        return Heartstead.bridge().startNpcEncounter(initiator, partner, encounterKind);
    }

    public static Optional<GroupConversationManager.GroupSession> joinOngoingEncounter(
            ServerPlayer player,
            Entity hostVillager,
            @Nullable Entity partnerVillager) {
        if (player == null || hostVillager == null || !Heartstead.active()
                || !McaConversationsConfig.heartsteadNpcGroupCoordination()
                || !dev.otectus.mcaconversations.compat.Townstead.canTalk(hostVillager)) {
            return Optional.empty();
        }
        long now = player.serverLevel().getGameTime();
        HeartsteadScheduleView hostSched = Heartstead.schedule(hostVillager);
        boolean privateSession = false;
        GroupConversationManager.GroupSession session = GroupConversationManager.create(
                hostVillager.getUUID(), player.getUUID(), privateSession, now);
        if (partnerVillager != null && !partnerVillager.getUUID().equals(hostVillager.getUUID())
                && dev.otectus.mcaconversations.compat.Townstead.canTalk(partnerVillager)) {
            GroupConversationManager.joinNpc(session.sessionId(), partnerVillager.getUUID());
        }
        GroupConversationManager.recordTurn(
                player.server,
                session.sessionId(),
                hostVillager.getUUID(),
                Optional.of(player.getUUID()),
                "mcaconversations.group.heartstead_join",
                now);
        return Optional.of(session);
    }

    public static boolean canJoinPublicSession(@Nullable GroupConversationManager.GroupSession session, UUID playerId) {
        if (session == null || playerId == null) {
            return false;
        }
        if (session.isPrivate()) {
            return session.playerParticipants().contains(playerId);
        }
        return true;
    }
}
