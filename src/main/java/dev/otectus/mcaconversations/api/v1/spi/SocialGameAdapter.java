package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;

/**
 * Specialized SPI extension of {@link SocialActivityAdapter} for structured turn-based social games
 * such as chess or dice.
 */
public interface SocialGameAdapter extends SocialActivityAdapter {

    record GameMoveResult(
            boolean accepted,
            boolean finished,
            Optional<UUID> winnerId,
            Optional<Component> narration) {
        public GameMoveResult {
            winnerId = winnerId == null ? Optional.empty() : winnerId;
            narration = narration == null ? Optional.empty() : narration;
        }
    }

    GameMoveResult submitMove(
            ServerLevel level,
            ActivitySessionView session,
            ServerPlayer player,
            String moveNotation);
}
