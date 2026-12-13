package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * SPI for external companion mods (such as a future MCA: Activities) to orchestrate specialized
 * shared social activities while Conversations owns invitations, relationships, and memories.
 */
public interface SocialActivityAdapter {

    record ActivitySpec(
            ResourceLocation activityId,
            Component title,
            int minParticipants,
            int maxParticipants,
            int defaultTargetSteps,
            boolean requiresLocation) {
    }

    ResourceLocation activityId();

    ActivitySpec spec();

    default boolean canStart(
            ServerLevel level,
            UUID hostVillagerId,
            Set<UUID> participants,
            Optional<BlockPos> location) {
        return true;
    }

    default boolean onStep(ServerLevel level, ActivitySessionView session, ServerPlayer actor) {
        return true;
    }

    default void onComplete(ServerLevel level, ActivitySessionView session, boolean completedNormally) {
    }
}
