package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.InvitationView;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * SPI for custom social invitation types and acceptance checks.
 */
public interface InvitationTypeProvider {

    record InvitationSpec(
            ResourceLocation kindId,
            Component displayTitle,
            boolean defaultStrict,
            long defaultDurationTicks) {
    }

    ResourceLocation kindId();

    Optional<InvitationSpec> describe();

    default boolean canAccept(ServerPlayer player, InvitationView invitation) {
        return true;
    }
}
