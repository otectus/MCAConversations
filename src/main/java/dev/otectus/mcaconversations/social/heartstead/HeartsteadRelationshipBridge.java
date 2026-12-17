package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.HeartsteadSocialView;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/**
 * Mirrors Heartstead NPC-to-NPC friendships, rivalries, and recent fights into Conversations'
 * bounded {@link SocialNetworkSavedData} graph without duplicating MCA hearts or marriage state.
 */
public final class HeartsteadRelationshipBridge {

    private HeartsteadRelationshipBridge() {
    }

    public static int syncNpcTies(
            MinecraftServer server,
            UUID villagerUuid,
            HeartsteadSocialView social,
            HeartsteadBridgeSavedData watermarks) {
        if (server == null || villagerUuid == null || social == null || !social.known()
                || !McaConversationsConfig.heartsteadRelationshipSync()) {
            return 0;
        }
        long today = WorldClock.gameDay(server);
        SocialNetworkSavedData net = SocialNetworkSavedData.get(server);
        int updates = 0;
        for (HeartsteadSocialView.NpcTie tie : social.notableTies()) {
            if (tie.otherUuid() == null || villagerUuid.equals(tie.otherUuid())) {
                continue;
            }
            int digest = tieDigest(tie);
            if (!watermarks.recordTieDigestIfChanged(villagerUuid, tie.otherUuid(), digest)) {
                continue;
            }
            float famDelta = tie.familiarity() > 10.0F ? 0.08F : 0.03F;
            float trustDelta = tie.friendly() ? 0.06F : (tie.hostile() ? -0.06F : 0.0F);
            float respectDelta = tie.friendly() ? 0.05F : 0.0F;
            float rivalryDelta = tie.hostile() || tie.fights() > 0 ? 0.10F : 0.0F;
            float gratDelta = tie.romantic() ? 0.05F : 0.0F;
            net.recordInteraction(
                    villagerUuid,
                    tie.otherUuid(),
                    tie.relationId(),
                    famDelta,
                    trustDelta,
                    respectDelta,
                    rivalryDelta,
                    gratDelta,
                    today);
            updates++;
        }
        return updates;
    }

    private static int tieDigest(HeartsteadSocialView.NpcTie tie) {
        int h = tie.relationId().hashCode();
        h = 31 * h + Math.round(tie.affinity() * 10.0F);
        h = 31 * h + Math.round(tie.familiarity() * 10.0F);
        h = 31 * h + tie.fights();
        return h;
    }
}
