package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.UUID;

/**
 * SPI allowing external mail/carrier mods to take over physical letter delivery while Conversations
 * manages correspondence origin, state, and social outcomes.
 */
public interface CorrespondenceDeliveryAdapter {

    record DeliveryReceipt(
            boolean handledPhysically,
            Optional<String> trackingId,
            long estimatedDeliveryTicks) {
        public DeliveryReceipt {
            trackingId = trackingId == null ? Optional.empty() : trackingId;
        }
    }

    ResourceLocation id();

    DeliveryReceipt dispatchLetter(
            ServerLevel level,
            UUID senderVillagerId,
            UUID recipientPlayerId,
            String letterKind,
            Component subject,
            Optional<BlockPos> originPos);
}
